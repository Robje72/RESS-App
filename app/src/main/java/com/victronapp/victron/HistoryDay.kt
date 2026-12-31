package com.victronapp.victron

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Eén kwartier uit History in kWh, met de prijzen van dat moment. Zelfde rekenregels als het RESS-dashboard:
 * huis en auto delen het net, de zon en de accu naar verhouding van hun verbruik. Zon is gratis; energie uit de accu kost de
 * gemiddelde prijs van wat erin zit.
 */
data class HistoryQuarter(
    /** Volgnummer vanaf het begin van de dag. */
    val i: Int,
    val gridToUse: Double, val gridToBattery: Double, val sunToUse: Double, val sunToBattery: Double, val sunToGrid: Double,
    val batteryToUse: Double, val batteryToGrid: Double,
    val soc: Double?, val buy: Double, val sell: Double, val batteryPrice: Double, val priced: Boolean,
    /** Deel van het verbruik dat naar de auto ging (0-1). */
    val evShare: Double,
) {
    val use get() = gridToUse + sunToUse + batteryToUse
    val ev get() = use * evShare
    val home get() = use * (1 - evShare)
    val charged get() = gridToBattery + sunToBattery
    val discharged get() = batteryToUse + batteryToGrid
    val gridIn get() = gridToUse + gridToBattery
    val gridOut get() = sunToGrid + batteryToGrid
    val sun get() = sunToUse + sunToBattery + sunToGrid
    private val useCost get() = gridToUse * buy + batteryToUse * batteryPrice
    val homeCost get() = useCost * (1 - evShare)
    val evCost get() = useCost * evShare
}

/** Laadsessie van de auto uit het autoprofiel van slim laden. */
data class HistoryCar(val name: String, val start: Long, val stop: Long?, val from: Double?, val to: Double?)

data class HistoryNotice(val time: Long, val level: String, val text: String)

/** Aaneengesloten kwartieren met hetzelfde gedrag; [first] en [last] zijn volgnummers. */
data class HistorySession(val first: Int, val last: Int, val quarters: List<HistoryQuarter>)

data class HistoryDay(
    val date: LocalDate, val today: LocalDate, val start: Long,
    /** Aantal kwartieren van de dag (92 of 100 bij zomer- en wintertijd). */
    val length: Int,
    val quarters: List<HistoryQuarter>,
    val cars: List<HistoryCar>, val notices: List<HistoryNotice>,
    val cell: Pair<Double, Double>?, val temperature: Pair<Double, Double>?, val sunForecast: Double?,
    /** Huisverbruik per dag, gemiddeld over de zeven dagen ervoor. */
    val homeAverage: Double?,
    val wearPerKwh: Double, val capacity: Double,
) {
    fun sum(f: (HistoryQuarter) -> Double) = quarters.sumOf(f)

    val priced = quarters.any { it.priced }
    val paid = sum { it.gridIn * it.buy }
    val received = sum { it.gridOut * it.sell }
    val sunValue = sum { it.sunToUse * it.buy + it.sunToGrid * it.sell }
    val charged = sum { it.charged }
    val discharged = sum { it.discharged }
    val chargeCost = sum { it.gridToBattery * it.buy }
    val dischargeValue = sum { it.batteryToGrid * it.sell + it.batteryToUse * it.buy }
    val dischargeCost = sum { it.discharged * it.batteryPrice }
    val wear = discharged * wearPerKwh
    val batteryResult = dischargeValue - dischargeCost - wear
    /** Voordeel door zon en accu ten opzichte van alles uit het net. */
    val saved = sunValue + dischargeValue - dischargeCost

    /** Kwartieren met meer dan [min] kWh, met hooguit één kwartier onderbreking en samen minstens 0,5 kWh. */
    fun sessions(min: Double, f: (HistoryQuarter) -> Double): List<HistorySession> {
        val out = mutableListOf<MutableList<HistoryQuarter>>()
        quarters.filter { f(it) > min }.forEach { q ->
            if (out.lastOrNull()?.let { q.i - it.last().i <= 2 } == true) out.last() += q else out += mutableListOf(q)
        }
        return out.filter { it.sumOf(f) >= 0.5 }.map { HistorySession(it.first().i, it.last().i, it) }
    }

    companion object {
        const val QUARTER = 900_000L
        /** Vanaf 750 W telt een kwartier als laden of ontladen. */
        const val ACTIVE_KWH = 0.1875

        private fun JSONObject.num(k: String) = (opt(k) as? Number)?.toDouble()
        private fun JSONArray.num(i: Int) = (opt(i) as? Number)?.toDouble()
        private fun pair(a: JSONArray?) = a?.num(0)?.let { x -> a.num(1)?.let { x to it } }
        private fun <T> JSONArray?.items(f: (JSONArray, Int) -> T?): List<T> = this?.let { a -> (0 until a.length()).mapNotNull { f(a, it) } }.orEmpty()

        /** Kwartier: [Gc, Gb, Pc, Pb, Pg, Bc, Bg, auto, SoC, inkoop, verkoop, prijs in accu] in Wh, % en euro per kWh. */
        fun parse(o: JSONObject): HistoryDay? = runCatching {
            val rows = o.getJSONArray("q")
            var batteryPrice: Double? = null
            val quarters = (0 until rows.length()).mapNotNull { i ->
                val r = rows.optJSONArray(i) ?: return@mapNotNull null
                fun e(k: Int) = (r.num(k) ?: 0.0) / 1000
                r.num(11)?.let { batteryPrice = it }
                val buy = r.num(9); val sell = r.num(10); val priced = buy != null && sell != null
                val use = e(0) + e(2) + e(5)
                HistoryQuarter(
                    i, e(0), e(1), e(2), e(3), e(4), e(5), e(6), r.num(8),
                    if (priced) buy!! else 0.0, if (priced) sell!! else 0.0, batteryPrice ?: if (priced) buy!! else 0.0, priced,
                    if (use > 0) (e(7) / use).coerceIn(0.0, 1.0) else 0.0,
                )
            }
            val info = o.optJSONObject("info") ?: JSONObject()
            HistoryDay(
                date = LocalDate.parse(o.getString("dag")), today = LocalDate.parse(o.getString("vandaag")), start = o.getLong("van"),
                length = rows.length(), quarters = quarters,
                cars = info.optJSONArray("auto").items { a, i -> a.optJSONObject(i) }.map {
                    HistoryCar(if (it.isNull("auto")) "" else it.optString("auto"), it.optLong("start"), it.num("stop")?.toLong()?.takeIf { s -> s > 0 }, it.num("van"), it.num("tot"))
                },
                notices = info.optJSONArray("meld").items { a, i -> a.optJSONArray(i) }.map { HistoryNotice(it.optLong(0), it.optString(1), it.optString(2)) },
                cell = pair(info.optJSONArray("cel")), temperature = pair(info.optJSONArray("temp")), sunForecast = info.num("zonV"),
                homeAverage = o.num("h7"), wearPerKwh = o.num("slijtage") ?: 0.0, capacity = o.num("cap")?.takeIf { it > 0 } ?: 32.0,
            )
        }.getOrNull()

        /** Bedrag per dag (ontvangen min betaald); null = wel metingen, geen prijzen. */
        fun parseCalendar(o: JSONObject?): Map<LocalDate, Double?>? = o?.let { k ->
            k.keys().asSequence().mapNotNull { d -> runCatching { LocalDate.parse(d) }.getOrNull()?.let { it to k.num(d) } }.toMap()
        }
    }
}

/** Vraagt dagen op bij RESS en onthoudt ze zolang de app draait. Alleen thuis of via VPN. */
class HistoryStore(private val ress: RessStore) {
    sealed interface Result {
        data class Day(val day: HistoryDay) : Result
        data class Failed(val message: String) : Result
    }

    private val days = object : LinkedHashMap<LocalDate, HistoryDay>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<LocalDate, HistoryDay>?) = size > 40
    }
    /** Dagen met metingen en hun bedrag, met de dag waarop de lijst is opgehaald. */
    var calendar: Map<LocalDate, Double?> = emptyMap()
        private set
    private var calendarDay: LocalDate? = null

    fun cached(d: LocalDate) = synchronized(days) { days[d] }

    /** Een afgesloten dag verandert niet meer en komt daarna uit het geheugen; vandaag altijd opnieuw. */
    suspend fun load(date: LocalDate, today: LocalDate): Result {
        if (date != today && calendarDay == today) cached(date)?.takeIf { it.today > it.date }?.let { return Result.Day(it) }
        ress.off()?.let { return Result.Failed("${it.title}. History haalt de dagen bij RESS op en werkt weer ${it.until}.") }
        val withCalendar = calendarDay != today
        val o = if (ress.demo) demo(date, today) else ress.ask(ASK, REPLY, JSONObject().put("dag", date.toString()).put("kal", withCalendar))
            ?: return Result.Failed("RESS geeft geen antwoord. History werkt alleen thuis of via VPN.")
        if (!o.optBoolean("ok", true)) return Result.Failed(if (o.isNull("fout")) "RESS kan deze dag niet laten zien." else o.optString("fout"))
        val day = HistoryDay.parse(o) ?: return Result.Failed("Het antwoord van RESS is onleesbaar.")
        HistoryDay.parseCalendar(o.optJSONObject("kal"))?.let { calendar = it; calendarDay = today }
        synchronized(days) { days[day.date] = day }
        return Result.Day(day)
    }

    /** De laadgrafiek van de auto op [date] (vanaf RESS build 75); null = geen antwoord, of een oudere RESS. */
    suspend fun curves(date: LocalDate, today: LocalDate): List<ChargeCurve>? =
        if (ress.demo) ChargeCurve.demo(date, today) else ress.ask(ChargeCurve.ASK, ChargeCurve.REPLY, JSONObject().put("dag", date.toString()))?.takeIf { it.optBoolean("ok", false) }?.let { ChargeCurve.parse(it) }

    fun forget() { synchronized(days) { days.clear() }; calendar = emptyMap(); calendarDay = null }

    companion object {
        const val ASK = "robosoft/ress/statistieken/history/vraag"
        const val REPLY = "robosoft/ress/statistieken/history"

        /** Voorbeelddag voor de Demo. */
        fun demo(date: LocalDate, today: LocalDate): JSONObject {
            val zone = java.time.ZoneId.of("Europe/Amsterdam")
            val f = 0.8 + (date.dayOfYear % 5) * 0.1
            var soc = 22.0
            val q = JSONArray(); val car = ChargeCurve.demoCar(date, today)
            val begin = date.atStartOfDay(zone).toInstant().toEpochMilli()
            for (i in 0 until 96) {
                val h = i / 4.0
                if (date == today && i >= DemoDay.quarter(System.currentTimeMillis())) { q.put(JSONObject.NULL); continue }
                val home = 90 + 60 * Math.abs(Math.sin(h)) + (if (h in 17.0..21.0) 110 else 0)
                val sun = if (h in 8.5..16.5) 700 * f * Math.sin((h - 8.5) / 8 * Math.PI) else 0.0
                val charge = if (h >= 2 && h < 4.5) 850.0 else 0.0; val sell = if (h >= 19 && h < 20.5) 1200.0 else 0.0
                val sunUse = minOf(sun, home); val sunBat = (sun - sunUse) * 0.8; val rest = home - sunUse
                val fromBat = if (charge == 0.0 && soc > 12) rest else 0.0
                soc = (soc + (charge + sunBat - sell - fromBat) / 300).coerceIn(10.0, 100.0)
                val buy = 0.26 + 0.08 * Math.cos((h - 19.5) / 24 * 2 * Math.PI) - (if (h in 2.0..4.5) 0.08 else 0.0)
                // Past bij de laadgrafiek in ChargeCurve.demo
                val ev = if (!car || i == 13) 0.0 else when (i) { in 1..16 -> 2740.0; 17 -> 1480.0; 18 -> 250.0; else -> 0.0 }
                q.put(JSONArray(listOf(rest - fromBat + ev, charge, sunUse, sunBat, sun - sunUse - sunBat, fromBat, sell, ev, soc, buy, buy - 0.03, 0.12)))
            }
            return JSONObject().put("ok", true).put("dag", date.toString()).put("vandaag", today.toString())
                .put("van", date.atStartOfDay(zone).toInstant().toEpochMilli()).put("q", q)
                .put("kal", JSONObject().also { k -> (0..45L).forEach { k.put(today.minusDays(it).toString(), Math.round(Math.sin(it * 1.7) * 300) / 100.0) } })
                .put("info", JSONObject().put("cel", JSONArray(listOf(3.12, 3.45))).put("temp", JSONArray(listOf(18, 26))).put("zonV", 14.2).put("meld", JSONArray())
                    .also { if (car) it.put("auto", JSONArray(listOf(JSONObject().put("auto", "Gezinsauto").put("van", 35).put("tot", 100).put("start", begin + 900_000L).put("stop", begin + 287 * 60_000L)))) })
                .put("h7", 13.4).put("slijtage", 0.03).put("cap", 28.9)
        }
    }
}
