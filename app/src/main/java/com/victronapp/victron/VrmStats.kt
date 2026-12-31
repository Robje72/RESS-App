package com.victronapp.victron

import android.content.SharedPreferences
import com.victronapp.data.ConfigRepository
import com.victronapp.victron.CerboStats.Companion.startMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/** Energie per tijdvak (kWh). */
data class EnergySlot(
    val start: Long,
    val consumption: Double,
    val solar: Double,
    val ev: Double?,
    val soc: Double?,
    /** Netto net: afname (Gc+Gb) min teruglevering (Pg+Bg), kWh. Positief = afname, negatief = teruglevering. */
    val gridNet: Double? = null,
    /** Accu geladen (van net Gb + van zon Pb), kWh. */
    val batteryIn: Double = 0.0,
    /** Accu ontladen (naar verbruikers Bc + naar net Bg), kWh. */
    val batteryOut: Double = 0.0,
    /** Van het net (Gc+Gb) en naar het net (Pg+Bg), kWh. */
    val gridIn: Double = 0.0,
    val gridOut: Double = 0.0,
)

/** Totalen over een periode (kWh). */
data class EnergyTotals(
    val fromGrid: Double? = null,
    val toGrid: Double? = null,
    val consumption: Double? = null,
    val solar: Double? = null,
    val batteryIn: Double? = null,
    val batteryOut: Double? = null,
    val ev: Double? = null,
)

/** DESS-planning per kwartier. */
data class DessSlot(val start: Long, val charge: Double, val discharge: Double, val soc: Double?)

/** Energieprijs per kwartier (€/kWh). */
/** Energie per kwartier vandaag (kWh): van het net, naar het net en de laadpaal. */
data class QuarterEnergy(
    val start: Long, val fromGrid: Double, val toGrid: Double, val ev: Double, val solar: Double = 0.0,
    /** Werkelijk geladen van het net (Gb) en ontladen naar het net (Bg), kWh. */
    val gridToBattery: Double = 0.0, val batteryToGrid: Double = 0.0,
)

data class PriceSlot(val start: Long, val buy: Double?, val sell: Double?)

data class DessPlan(
    val slots: List<DessSlot>, val note: String? = null, val prices: List<PriceSlot> = emptyList(),
    /** Verwacht zonoverschot (zon min verbruik) per kwartier in kWh, uit de VRM-voorspelling. */
    val solar: Map<Long, Double> = emptyMap(),
    /** Werkelijke SoC per kwartier tot nu (VRM-historie, bs). */
    val measured: Map<Long, Double> = emptyMap(),
    /** Verwachte zonopbrengst per kwartier in kWh (VRM solar_yield_forecast). */
    val sunForecast: Map<Long, Double> = emptyMap(),
) {
    /** Heeft VRM echte gegevens voor deze dag? */
    val hasData get() = prices.isNotEmpty() || slots.any { it.soc != null || it.charge > 0 || it.discharge > 0 }
}

/** In de volgorde van de knoppen, gelijk aan het RESS-dashboard. */
enum class StatsRange(val label: String) { YESTERDAY("Gisteren"), TODAY("Vandaag"), WEEK("Week"), MONTH("Maand") }

data class StatsState(
    val today: EnergyTotals? = null,
    val range: StatsRange = StatsRange.TODAY,
    val slots: List<EnergySlot> = emptyList(),
    val rangeStart: Long = 0,
    val rangeEnd: Long = 0,
    val dess: DessPlan? = null,
    /** DESS-planning en prijzen voor morgen; leeg zolang VRM ze nog niet heeft. */
    val dessTomorrow: DessPlan? = null,
    /** Voor welke periode de slots horen; null = nog niets opgehaald. */
    val loadedRange: StatsRange? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val updated: Long = 0,
    /** Netto net per kwartier (kWh, + afname, - teruglevering) voor Gisteren; Vandaag komt uit quarters. */
    val gridQuartersYesterday: Map<Long, Double> = emptyMap(),
    /** Kwartieren van vandaag voor de bedragen op het hoofdscherm. */
    val quarters: List<QuarterEnergy> = emptyList(),
    /** Laatste gemeten accustand van Gisteren (%), zoals op het dashboard vanaf RESS build 78; null = alleen gemiddelden per uur bekend. */
    val endSoc: Double? = null,
    /** Waar de slots vandaan komen: Cerbo, VRM of allebei. */
    val source: String = "",
)

/**
 * Statistieken, prijzen en planning voor de app. Eerst uit de eigen metingen van de Cerbo ([RessStore.stats] en het RESS-schema);
 * alleen wat daar ontbreekt komt uit de VRM-API (vrmapi.victronenergy.com/v2) met het VRM-token uit de instellingen:
 * - onderweg zonder VPN, of voor een periode die de Cerbo (nog) niet zelf heeft gemeten;
 * - de DESS-planning, zolang Dynamic ESS aan staat;
 * - de zonverwachting, bij DESS of als het laadvoorstel erom vraagt ([wantForecast]).
 * Afgesloten dagen uit VRM worden bewaard, zodat elke dag maar één keer wordt opgehaald.
 * Codes in type=kwh: P=zon, G=net, B=accu; c=naar verbruikers, b=naar accu, g=naar net.
 */
class VrmStats(
    private val scope: CoroutineScope, private val repo: ConfigRepository, private val prefs: SharedPreferences,
    private val ress: () -> RessStore,
    /** true = rechtstreeks met de Cerbo verbonden (Lokaal of VPN), false = niet, null = nog aan het verbinden. */
    private val direct: () -> Boolean?,
) {
    private val zone = ZoneId.of("Europe/Amsterdam")
    private val _state = MutableStateFlow(StatsState())
    val state: StateFlow<StatsState> = _state
    private var idSite: Long? = null
    private var idFor: String = ""
    private var loop: Job? = null
    private val mutex = Mutex()

    val configured get() = repo.config.value.connection.let { it.vrmToken.isNotBlank() }

    /** Is de app in beeld? Op de achtergrond haalt de app niets op uit VRM. */
    @Volatile var visible = true
        set(v) { val back = v && !field; field = v; if (back && loop != null) scope.launch { refresh() } }

    /** Kijkt elke minuut of er iets uit VRM nodig is; nieuwe gegevens van de Cerbo worden meteen getoond. */
    fun start() {
        if (loop?.isActive == true) return
        loop = scope.launch {
            launch { ress().stats.collect { publish() } }
            launch { ress().data.collect { publish() } }
            while (isActive) {
                if (visible) refresh()
                delay(60_000)
            }
        }
    }

    fun stop() { loop?.cancel(); loop = null }

    /** Andere Cerbo ingesteld zonder in te loggen: alle opgehaalde en bewaarde statistieken weg. */
    fun forget() = scope.launch {
        mutex.withLock {
            fetched.clear(); vrmHours.clear(); vrmDays.clear(); vrmDaysFor = null
            vrmToday = null; vrmQuarters = emptyList(); vrmPlan = null; vrmMeasured = emptyMap()
            vrmPrices = Pair(emptyList(), emptyList()); vrmForecast = Pair(emptyMap(), emptyMap())
            idSite = null; idFor = ""
            prefs.edit().clear().apply()
            _state.value = StatsState()
        }
    }

    // ---- Opgehaald uit VRM ----

    /** Uren van een dag en het netto net per kwartier. */
    private class HourRange(val slots: List<EnergySlot>, val grid: Map<Long, Double>)
    /** Eén dag uit VRM; slot null = VRM heeft voor die dag niets. */
    private class VrmDay(val slot: EnergySlot?, val at: Long)

    /** Onderdelen die de app los van elkaar uit VRM haalt, met hoe lang ze geldig blijven. */
    private enum class Part(val maxAge: Long) {
        TODAY(QUARTER_HOUR), HOURS_TODAY(QUARTER_HOUR), HOURS_YESTERDAY(4 * QUARTER_HOUR),
        /** Geldigheid per dag, zie [dayMissing]. */
        DAYS(0),
        PLAN(QUARTER_HOUR), MEASURED(QUARTER_HOUR), PRICES_TODAY(QUARTER_HOUR), PRICES_TOMORROW(HOUR), FORECAST(4 * QUARTER_HOUR),
    }
    /** Wanneer een onderdeel voor het laatst is opgehaald, en op welke dag dat was. */
    private val fetched = ConcurrentHashMap<Part, Long>()
    @Volatile private var fetchedDay: LocalDate? = null

    @Volatile private var vrmToday: EnergyTotals? = null
    @Volatile private var vrmQuarters: List<QuarterEnergy> = emptyList()
    private val vrmHours = ConcurrentHashMap<StatsRange, HourRange>()
    private val vrmDays = ConcurrentHashMap<LocalDate, VrmDay>()
    private var vrmDaysFor: String? = null
    /** Vandaag en morgen. */
    @Volatile private var vrmPlan: Pair<DessPlan, DessPlan>? = null
    @Volatile private var vrmMeasured: Map<Long, Double> = emptyMap()
    @Volatile private var vrmPrices: Pair<List<PriceSlot>, List<PriceSlot>> = Pair(emptyList(), emptyList())
    /** Verwacht zonoverschot en verwachte zonopbrengst, vandaag en morgen samen. */
    @Volatile private var vrmForecast: Pair<Map<Long, Double>, Map<Long, Double>> = Pair(emptyMap(), emptyMap())
    @Volatile private var forecastWanted = 0L

    @Volatile private var demo = false

    /** Demo: verzonnen statistieken, geen VRM-verkeer. */
    fun setDemo(on: Boolean) {
        if (on == demo) return
        demo = on
        _state.value = if (on) Demo.stats(StatsRange.TODAY) else StatsState()
        if (!on) publish()
    }

    fun select(range: StatsRange) {
        if (demo) { _state.value = Demo.stats(range); return }
        _state.update { it.copy(range = range) }
        publish()
        scope.launch { refresh() }
    }

    /** Het laadvoorstel rekent met de zonverwachting: haal die op als hij ouder is dan een uur. */
    fun wantForecast() {
        if (demo) return
        forecastWanted = System.currentTimeMillis()
        scope.launch { refresh() }
    }

    /** Ververs-knop: ook opnieuw ophalen wat nog geldig is. Wat de Cerbo zelf levert, vraagt de app nooit aan VRM. */
    suspend fun refreshAll() = refresh(force = true)

    // ---- Wat is er nodig? ----

    private fun dates(range: StatsRange, today: LocalDate): List<LocalDate> =
        ((if (range == StatsRange.WEEK) 6L else 29L) downTo 0L).map { today.minusDays(it) }

    /** Kwartierprijzen uit het RESS-schema; die staan er ook in als DESS stuurt. */
    private fun ressPrices(day: LocalDate): List<PriceSlot> =
        ress().data.value.days.find { it.date == day }?.quarters.orEmpty().filter { it.buy != null }.map { PriceSlot(it.start, it.buy, it.sell) }

    /** DESS stuurt, of er is geen RESS-flow. */
    private fun dessOn() = ress().data.value.status?.dess != false

    private fun coversToday(c: CerboStats, today: LocalDate, now: Long) = c.covers(today.startMs(), today.plusDays(1).startMs(), now)

    private fun dayMissing(day: LocalDate, c: CerboStats, today: LocalDate, now: Long): Boolean {
        if (if (day == today) coversToday(c, today, now) else c.coversDay(day)) return false
        val vrm = vrmDays[day] ?: return true
        // Een dag is in VRM pas na een paar uur definitief; tot die tijd na een kwartier opnieuw ophalen.
        return vrm.at < day.plusDays(1).startMs() + FINAL_AFTER && now - vrm.at >= QUARTER_HOUR
    }

    /** Onderdelen die de Cerbo niet levert en die niet meer geldig zijn. */
    private fun needed(force: Boolean): Set<Part> {
        val now = System.currentTimeMillis()
        val today = LocalDate.now(zone)
        val c = ress().stats.value
        val range = _state.value.range
        val todayOk = coversToday(c, today, now)
        val want = buildSet {
            if (!todayOk) add(Part.TODAY)
            when (range) {
                StatsRange.TODAY -> if (!todayOk) add(Part.HOURS_TODAY)
                StatsRange.YESTERDAY -> if (!c.covers(today.minusDays(1).startMs(), today.startMs(), now)) add(Part.HOURS_YESTERDAY)
                else -> if (dates(range, today).any { dayMissing(it, c, today, now) }) add(Part.DAYS)
            }
            if (dessOn()) {
                add(Part.PLAN); add(Part.FORECAST)
                if (!todayOk) add(Part.MEASURED)
            } else if (now - forecastWanted < QUARTER_HOUR) add(Part.FORECAST)
            if (ressPrices(today).isEmpty()) add(Part.PRICES_TODAY)
            // De prijzen voor morgen worden rond 13:00 bekend; tot ze er zijn hooguit elk uur vragen.
            if (ressPrices(today.plusDays(1)).isEmpty() && LocalTime.now(zone).hour >= 13) add(Part.PRICES_TOMORROW)
        }
        if (force || fetchedDay != today) return want
        return want.filterTo(HashSet()) { now - (fetched[it] ?: 0L) >= it.maxAge }
    }

    private var waited = false

    /** Is de app nog aan het verbinden, dan even wachten: thuis en via VPN levert de Cerbo het meeste zelf. */
    private suspend fun awaitCerbo() {
        fun fresh() = ress().stats.value.fresh(System.currentTimeMillis())
        if (fresh()) return
        withTimeoutOrNull(10_000) { while (direct() == null) delay(200) }
        // Een oudere flow stuurt geen statistieken: dan maar één keer wachten.
        if (direct() == true && (!waited || ress().stats.value.ts != 0L)) withTimeoutOrNull(3_000) { while (!fresh()) delay(200) }
        waited = true
    }

    private suspend fun refresh(force: Boolean = false): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (demo) return@withLock
            publish()
            if (needed(force).isEmpty()) return@withLock finish(null)
            awaitCerbo()
            val parts = needed(force)
            if (parts.isEmpty()) return@withLock finish(null)
            if (!configured) return@withLock finish(
                "Vul het VRM-token in bij Instellingen om statistieken te zien.".takeIf { parts.any { it in ESSENTIAL } },
            )
            _state.update { if (demo) it else it.copy(loading = true) }
            finish(runCatching { fetch(parts) }.exceptionOrNull()?.let { e ->
                when (e) {
                    is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException ->
                        "VRM niet bereikbaar (geen internet?). De app probeert het over een minuut opnieuw."
                    else -> "VRM-statistieken: ${e.message ?: e.javaClass.simpleName}"
                }
            })
        }
    }

    private fun finish(error: String?) {
        if (demo) return
        _state.update { it.copy(loading = false, error = error, updated = System.currentTimeMillis()) }
        publish()
    }

    private fun fetch(parts: Set<Part>) {
        val site = site()
        val today = LocalDate.now(zone)
        if (fetchedDay != today) {
            fetched.clear(); vrmHours.clear()
            vrmToday = null; vrmQuarters = emptyList(); vrmMeasured = emptyMap(); vrmPlan = null; vrmPrices = Pair(emptyList(), emptyList())
            fetchedDay = today
        }
        val midnight = today.startMs() / 1000
        val tomorrow = today.plusDays(1).startMs() / 1000
        val after = today.plusDays(2).startMs() / 1000
        val now = System.currentTimeMillis() / 1000
        /** Mislukt dit, dan een foutmelding en over een minuut opnieuw. */
        fun must(p: Part, block: () -> Unit) { if (p in parts) { block(); fetched[p] = System.currentTimeMillis() } }
        /** Mag mislukken: de rest werkt ook zonder. Pas na de normale termijn opnieuw proberen. */
        fun may(p: Part, block: () -> Unit) { if (p in parts) { runCatching(block); fetched[p] = System.currentTimeMillis() } }

        must(Part.TODAY) {
            vrmToday = totals(site, midnight, now)
            runCatching { quarterEnergy(site, midnight, now) }.onSuccess { vrmQuarters = it }
        }
        must(Part.HOURS_TODAY) { vrmHours[StatsRange.TODAY] = HourRange(slots(site, midnight, minOf(tomorrow, now + 3600), "hours"), emptyMap()) }
        must(Part.HOURS_YESTERDAY) {
            val from = today.minusDays(1).startMs() / 1000
            vrmHours[StatsRange.YESTERDAY] = HourRange(slots(site, from, midnight, "hours"), gridQuarters(site, from, midnight))
        }
        must(Part.DAYS) { fetchDays(site, today, now) }
        publish()
        may(Part.PLAN) {
            val old = vrmPlan
            vrmPlan = Pair(
                runCatching { dess(site, midnight, tomorrow) }
                    .getOrElse { old?.first ?: DessPlan(emptyList(), "DESS-planning niet beschikbaar: ${it.message}") },
                runCatching { dess(site, tomorrow, after) }.getOrElse { old?.second ?: DessPlan(emptyList()) },
            )
        }
        may(Part.MEASURED) {
            vrmMeasured = series(stats(site, "type=custom&attributeCodes%5B%5D=bs&interval=15mins&start=$midnight&end=$now").optJSONObject("records"), "bs")
        }
        may(Part.PRICES_TODAY) { vrmPrices = vrmPrices.copy(first = prices(site, midnight, tomorrow)) }
        may(Part.PRICES_TOMORROW) { vrmPrices = vrmPrices.copy(second = prices(site, tomorrow, after)) }
        may(Part.FORECAST) {
            val days = listOf(midnight to tomorrow, tomorrow to after).mapNotNull { (a, b) -> runCatching { forecast(site, a, b) }.getOrNull() }
            if (days.isNotEmpty()) vrmForecast = Pair(
                days.map { it.first }.reduce { a, b -> a + b }, days.map { it.second }.reduce { a, b -> a + b },
            )
        }
    }

    /** Alleen de ontbrekende dagen, in één keer van de eerste tot en met de laatste. */
    private fun fetchDays(site: Long, today: LocalDate, now: Long) {
        val c = ress().stats.value
        val missing = dates(_state.value.range, today).filter { dayMissing(it, c, today, now * 1000) }
        if (missing.isEmpty()) return
        val end = missing.last().plusDays(1).startMs() / 1000
        val byDay = slots(site, missing.first().startMs() / 1000, minOf(end, now + 3600), "days")
            .associateBy { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }
        missing.forEach { d -> vrmDays[d] = VrmDay(byDay[d]?.copy(start = d.startMs()), now * 1000) }
        saveDays(today)
    }

    // ---- Bewaarde dagen uit VRM (per installatie) ----

    private fun loadDays() {
        val portal = repo.config.value.connection.portalId.trim()
        if (vrmDaysFor == portal) return
        vrmDaysFor = portal; vrmDays.clear()
        runCatching {
            val o = JSONObject(prefs.getString(DAYS_KEY, null) ?: return)
            if (o.optString("portal") != portal) return
            val days = o.getJSONObject("dagen")
            days.keys().forEach { k ->
                val d = LocalDate.parse(k); val a = days.getJSONArray(k)
                fun v(i: Int) = (a.opt(i) as? Number)?.toDouble()
                fun e(i: Int) = v(i) ?: 0.0
                val slot = if (a.length() < 10) null else EnergySlot(d.startMs(), e(1), e(2), v(3), v(4), v(5), e(6), e(7), e(8), e(9))
                vrmDays[d] = VrmDay(slot, a.getLong(0))
            }
        }
    }

    private fun saveDays(today: LocalDate) {
        vrmDays.keys.removeAll { it.isBefore(today.minusDays(40)) }
        val days = JSONObject()
        vrmDays.forEach { (d, v) ->
            val a = JSONArray().put(v.at)
            v.slot?.run { listOf(consumption, solar, ev, soc, gridNet, batteryIn, batteryOut, gridIn, gridOut) }?.forEach { a.put(it ?: JSONObject.NULL) }
            days.put(d.toString(), a)
        }
        prefs.edit().putString(DAYS_KEY, JSONObject().put("portal", vrmDaysFor).put("dagen", days).toString()).apply()
    }

    // ---- Samenvoegen: de Cerbo als die de periode zelf heeft gemeten, anders VRM, anders wat de Cerbo wel heeft ----

    private class View(val slots: List<EnergySlot>, val grid: Map<Long, Double> = emptyMap(), val source: String, val endSoc: Double? = null)

    private fun hourView(range: StatsRange, from: Long, to: Long, c: CerboStats, now: Long): View? {
        if (!c.covers(from, to, now) && fetchedDay == LocalDate.now(zone)) vrmHours[range]?.let { return View(it.slots, it.grid, VRM) }
        val own = c.between(from, to).ifEmpty { return null }
        return View(
            own.groupBy { (it.start - from) / HOUR }.map { (h, q) -> q.sum(from + h * HOUR).toSlot() },
            own.associate { it.start to it.gridIn - it.gridOut }, CERBO, own.filter { it.soc != null }.maxByOrNull { it.start }?.soc,
        )
    }

    private fun dayView(range: StatsRange, today: LocalDate, c: CerboStats, now: Long, failed: Boolean): View? {
        val sources = sortedSetOf<String>()
        var open = false
        val slots = dates(range, today).mapNotNull { d ->
            val own = if (d == today) c.between(d.startMs(), d.plusDays(1).startMs()).ifEmpty { null }?.sum(d.startMs()) else c.days[d]
            val complete = if (d == today) coversToday(c, today, now) else c.coversDay(d)
            val vrm = vrmDays[d]
            if (!complete && vrm?.slot != null) { sources += VRM; return@mapNotNull vrm.slot }
            if (!complete && vrm == null) open = true
            own?.let { sources += CERBO; it.toSlot() }
        }
        // Nog dagen op te halen: tonen zodra die er zijn, of met wat er wel is als VRM niet lukt.
        if (open && (!failed || slots.isEmpty())) return null
        return View(slots, source = sources.joinToString(" en "))
    }

    @Synchronized private fun publish() {
        if (demo) return
        loadDays()
        val now = System.currentTimeMillis()
        val today = LocalDate.now(zone)
        val c = ress().stats.value
        val from = today.startMs(); val to = today.plusDays(1).startMs()
        val vrmValid = fetchedDay == today
        val own = c.between(from, to)
        val useCerbo = own.isNotEmpty() && (coversToday(c, today, now) || !vrmValid || vrmToday == null)
        val dess = dessOn()
        fun plan(day: LocalDate, base: DessPlan?, vrmPrices: List<PriceSlot>, measured: Map<Long, Double>): DessPlan? {
            val prices = ressPrices(day).ifEmpty { if (vrmValid) vrmPrices else emptyList() }
            // Bij DESS wachten op de planning; bij RESS gaat het alleen om de prijzen.
            if (base == null && (dess || prices.isEmpty())) return null
            val span = day.startMs() until day.plusDays(1).startMs()
            return (base ?: DessPlan(emptyList())).copy(
                prices = prices, measured = measured,
                solar = vrmForecast.first.filterKeys { it in span }, sunForecast = vrmForecast.second.filterKeys { it in span },
            )
        }
        val base = vrmPlan.takeIf { dess && vrmValid }
        val measured = if (useCerbo) own.mapNotNull { q -> q.soc?.let { q.start to it } }.toMap() else vrmMeasured
        val dessToday = plan(today, base?.first, vrmPrices.first, measured)
        val dessTomorrow = plan(today.plusDays(1), base?.second, vrmPrices.second, emptyMap())
        _state.update { s ->
            if (demo) return
            val yesterday = s.range == StatsRange.YESTERDAY
            val rangeFrom = if (yesterday) today.minusDays(1).startMs() else if (s.range == StatsRange.TODAY) from else dates(s.range, today).first().startMs()
            val rangeTo = if (yesterday) from else to
            val view = if (yesterday || s.range == StatsRange.TODAY) hourView(s.range, rangeFrom, rangeTo, c, now)
                else dayView(s.range, today, c, now, s.error != null)
            s.copy(
                today = if (useCerbo) own.sum(from).toTotals() else vrmToday.takeIf { vrmValid },
                quarters = if (useCerbo) own.map { it.toQuarter() } else if (vrmValid) vrmQuarters else emptyList(),
                slots = view?.slots.orEmpty(), rangeStart = rangeFrom, rangeEnd = rangeTo, loadedRange = view?.let { s.range },
                gridQuartersYesterday = if (yesterday) view?.grid.orEmpty() else emptyMap(), endSoc = view?.endSoc.takeIf { yesterday },
                source = view?.source.orEmpty(), dess = dessToday, dessTomorrow = dessTomorrow,
            )
        }
    }

    /** Netto net per kwartier (kWh, + afname, - teruglevering). */
    private fun gridQuarters(site: Long, from: Long, to: Long): Map<Long, Double> = runCatching {
        val r = stats(site, "type=kwh&interval=15mins&start=$from&end=$to").optJSONObject("records")
        val k = listOf("Gc", "Gb", "Pg", "Bg").associateWith { series(r, it) }
        k.values.flatMap { it.keys }.toSortedSet().associateWith { t ->
            fun g(c: String) = k[c]?.get(t) ?: 0.0
            g("Gc") + g("Gb") - g("Pg") - g("Bg")
        }
    }.getOrDefault(emptyMap())

    private companion object {
        const val HOUR = 3_600_000L
        const val QUARTER_HOUR = HOUR / 4
        const val FINAL_AFTER = 6 * HOUR
        const val DAYS_KEY = "vrm_dagen"
        const val CERBO = "Cerbo"
        const val VRM = "VRM"
        /** Zonder deze onderdelen blijft een scherm leeg; alleen dan om het VRM-token vragen. */
        val ESSENTIAL = setOf(Part.TODAY, Part.HOURS_TODAY, Part.HOURS_YESTERDAY, Part.DAYS, Part.PLAN)
    }

    private fun quarterEnergy(site: Long, from: Long, to: Long): List<QuarterEnergy> {
        val r = stats(site, "type=kwh&interval=15mins&start=$from&end=$to").optJSONObject("records")
        val k = listOf("Gc", "Gb", "Pg", "Bg", "Pc", "Pb").associateWith { series(r, it) }
        val ev = runCatching {
            series(stats(site, "type=live_feed_kwh&interval=15mins&start=$from&end=$to").optJSONObject("records"), "evE")
        }.getOrDefault(emptyMap())
        val times = (k.values.flatMap { it.keys } + ev.keys).toSortedSet()
        return times.map { t ->
            fun g(c: String) = k[c]?.get(t) ?: 0.0
            QuarterEnergy(t, g("Gc") + g("Gb"), g("Pg") + g("Bg"), ev[t] ?: 0.0, g("Pc") + g("Pb") + g("Pg"), g("Gb"), g("Bg"))
        }
    }

    // ---- API ----

    private fun get(path: String): JSONObject {
        val token = repo.config.value.connection.vrmToken.trim()
        val c = URL("https://vrmapi.victronenergy.com/v2$path").openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 20_000
        c.setRequestProperty("X-Authorization", "Token $token")
        c.setRequestProperty("Accept", "application/json")
        try {
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
            if (code == 401 || code == 403) throw IllegalStateException("token geweigerd ($code)")
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return JSONObject(body)
        } finally {
            c.disconnect()
        }
    }

    private fun site(): Long {
        val portal = repo.config.value.connection.portalId.trim()
        idSite?.let { if (idFor == portal) return it }
        val user = get("/users/me").getJSONObject("user").getLong("id")
        val list = get("/users/$user/installations").getJSONArray("records")
        var found: Long? = null
        for (i in 0 until list.length()) {
            val r = list.getJSONObject(i)
            if (portal.isBlank() || r.optString("identifier").equals(portal, ignoreCase = true)) { found = r.getLong("idSite"); break }
        }
        if (found == null && list.length() == 1) found = list.getJSONObject(0).getLong("idSite")
        val id = found ?: throw IllegalStateException("installatie met Portal ID $portal niet gevonden")
        idSite = id; idFor = portal
        return id
    }

    private fun stats(site: Long, query: String): JSONObject = get("/installations/$site/stats?$query")

    /** Reeks [tijd, waarde] als map van tijd (ms) naar waarde. */
    private fun series(records: JSONObject?, key: String): Map<Long, Double> {
        val arr = records?.opt(key) as? JSONArray ?: return emptyMap()
        val out = HashMap<Long, Double>()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONArray(i) ?: continue
            if (p.length() < 2) continue
            out[p.getLong(0)] = p.optDouble(1, 0.0)
        }
        return out
    }

    private fun evKey(o: JSONObject?): String? =
        o?.keys()?.asSequence()?.firstOrNull { it.contains("ev", ignoreCase = true) && o.opt(it) !is Boolean }

    private fun totals(site: Long, from: Long, to: Long): EnergyTotals {
        val t = stats(site, "type=kwh&interval=days&start=$from&end=$to").optJSONObject("totals") ?: JSONObject()
        val evE = runCatching {
            (stats(site, "type=live_feed_kwh&interval=days&start=$from&end=$to").optJSONObject("totals")?.opt("evE") as? Number)?.toDouble()
        }.getOrNull()
        fun v(k: String): Double = (t.opt(k) as? Number)?.toDouble() ?: 0.0
        fun has(vararg k: String) = k.any { t.opt(it) is Number }
        return EnergyTotals(
            fromGrid = if (has("Gc", "Gb")) v("Gc") + v("Gb") else null,
            toGrid = if (has("Pg", "Bg")) v("Pg") + v("Bg") else null,
            consumption = if (has("Gc", "Pc", "Bc")) v("Gc") + v("Pc") + v("Bc") else null,
            solar = if (has("Pc", "Pb", "Pg")) v("Pc") + v("Pb") + v("Pg") else null,
            batteryIn = if (has("Gb", "Pb")) v("Gb") + v("Pb") else null,
            batteryOut = if (has("Bc", "Bg")) v("Bc") + v("Bg") else null,
            ev = evE ?: evKey(t)?.let { v(it) },
        )
    }

    private fun slots(site: Long, from: Long, to: Long, interval: String): List<EnergySlot> {
        val r = stats(site, "type=kwh&interval=$interval&start=$from&end=$to").optJSONObject("records")
        val k = listOf("Gc", "Pc", "Bc", "Pb", "Pg", "Gb", "Bg").associateWith { series(r, it) }
        // Laadpaal: VRM levert dit sinds de nieuwe verbruikscategorieën als evE in type=live_feed_kwh.
        val ev = runCatching {
            series(stats(site, "type=live_feed_kwh&interval=$interval&start=$from&end=$to").optJSONObject("records"), "evE")
        }.getOrDefault(emptyMap()).takeIf { it.isNotEmpty() } ?: evKey(r)?.let { series(r, it) }
        val soc = runCatching {
            val c = stats(site, "type=custom&attributeCodes%5B%5D=bs&interval=$interval&start=$from&end=$to").optJSONObject("records")
            series(c, "bs")
        }.getOrDefault(emptyMap())
        val times = (k.values.flatMap { it.keys } + soc.keys + (ev?.keys ?: emptySet())).toSortedSet()
        return times.map { t ->
            fun g(c: String) = k[c]?.get(t) ?: 0.0
            val e = ev?.get(t)
            EnergySlot(
                start = t,
                // Verbruik zonder laadpaal (VRM: Basisbelasting), zodat de laadsessie niet dubbel telt.
                consumption = (g("Gc") + g("Pc") + g("Bc") - (e ?: 0.0)).coerceAtLeast(0.0),
                solar = g("Pc") + g("Pb") + g("Pg"),
                ev = e,
                soc = soc[t],
                batteryIn = g("Gb") + g("Pb"),
                batteryOut = g("Bc") + g("Bg"),
                gridIn = g("Gc") + g("Gb"),
                gridOut = g("Pg") + g("Bg"),
                gridNet = if (listOf("Gc", "Gb", "Pg", "Bg").any { k[it]?.containsKey(t) == true }) g("Gc") + g("Gb") - g("Pg") - g("Bg") else null,
            )
        }
    }

    /** Prijzen per kwartier (type=dynamic_ess_prices): deGb = inkoop, deGs = verkoop, in €/kWh. */
    private fun prices(site: Long, from: Long, to: Long): List<PriceSlot> {
        val r = stats(site, "type=dynamic_ess_prices&interval=15mins&start=$from&end=$to").optJSONObject("records") ?: return emptyList()
        val buy = series(r, "deGb"); val sell = series(r, "deGs")
        return (buy.keys + sell.keys).toSortedSet().map { PriceSlot(it, buy[it], sell[it]) }
    }

    /** Zonoverschot (zon min verbruik) en zonopbrengst volgens VRM (type=forecast, per uur in Wh), verdeeld over de kwartieren in kWh. */
    private fun forecast(site: Long, from: Long, to: Long): Pair<Map<Long, Double>, Map<Long, Double>> {
        val r = stats(site, "type=forecast&interval=hours&start=$from&end=$to").optJSONObject("records")
        val sun = series(r, "solar_yield_forecast")
        val use = series(r, "vrm_consumption_fc")
        fun perQuarter(wh: (Long, Double) -> Double) = HashMap<Long, Double>().apply {
            sun.forEach { (t, v) -> for (i in 0 until 4) put(t + i * QUARTER_HOUR, (wh(t, v) / 4000).coerceAtLeast(0.0)) }
        }
        return Pair(perQuarter { t, v -> v - (use[t] ?: 0.0) }, perQuarter { _, v -> v })
    }

    /** DESS-planning per kwartier (type=dynamic_ess). Voorspellingen zijn gemiddeld vermogen (W), omgerekend naar kWh per kwartier. */
    private fun dess(site: Long, from: Long, to: Long): DessPlan {
        val r = stats(site, "type=dynamic_ess&interval=15mins&start=$from&end=$to").optJSONObject("records")
            ?: return DessPlan(emptyList(), "Geen DESS-planning gevonden.")
        val keys = r.keys().asSequence().filter { r.opt(it) is JSONArray }.toList()
        fun pick(vararg names: String) = names.firstOrNull { it in keys }
        val chargeKey = pick("vrm_grid_to_battery_fc", "vrm_from_grid_to_battery_fc", "vrm_to_battery_fc", "vrm_battery_charge_fc")
        val dischargeKey = pick("vrm_battery_to_grid_fc", "vrm_to_grid_fc")
        val socKey = pick("vrm_soc_plan") ?: keys.firstOrNull { it.contains("soc", ignoreCase = true) }
        val charge = chargeKey?.let { series(r, it) } ?: emptyMap()
        val discharge = dischargeKey?.let { series(r, it) } ?: emptyMap()
        val soc = socKey?.let { series(r, it) } ?: emptyMap()
        val times = (charge.keys + discharge.keys + soc.keys).toSortedSet()
        val note = if (chargeKey == null || dischargeKey == null)
            "Niet alle DESS-velden gevonden. Beschikbaar: ${keys.joinToString(", ")}" else null
        return DessPlan(
            times.map { t ->
                DessSlot(t, ((charge[t] ?: 0.0) / 4000).coerceAtLeast(0.0), ((discharge[t] ?: 0.0) / 4000).coerceAtLeast(0.0), soc[t])
            },
            note,
        )
    }
}
