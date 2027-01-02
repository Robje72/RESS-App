package com.victronapp.victron

import com.victronapp.data.AppConfig
import com.victronapp.data.ConnectionConfig
import com.victronapp.data.TileSetting
import com.victronapp.data.WidgetConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * De verzonnen dag van de demo, per kwartier: planning, prijzen, zon, verbruik en accu. Alle pagina's rekenen hiermee en met de klok van
 * nu, zodat ze op elk moment van de dag hetzelfde laten zien.
 */
internal object DemoDay {
    const val Q = 900_000L
    /** Inhoud van de accu in kWh. */
    const val CAP = 28.9
    val zone: ZoneId = ZoneId.of("Europe/Amsterdam")

    fun today(now: Long): LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    fun start(day: LocalDate): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()
    fun quarter(now: Long): Int = ((now - start(today(now))) / Q).toInt().coerceIn(0, 95)

    fun mode(q: Int) = when (q) { in 8 until 20 -> "laden"; in 77 until 83 -> "ontladen"; else -> "wacht" }

    fun buy(q: Int): Double {
        val h = q / 4.0
        return 0.24 + 0.06 * cos((h - 19) / 24 * 2 * PI) - 0.10 * exp(-((h - 3.5) / 1.6).pow(2)) + 0.05 * exp(-((h - 19.5) / 1.2).pow(2))
    }
    fun sell(q: Int) = max(buy(q) - 0.02, 0.03)

    /** Vermogens in W. */
    fun sun(q: Int): Double { val h = q / 4.0; return if (h in 8.5..16.5) 1_800 * sin((h - 8.5) / 8 * PI) else 0.0 }
    fun home(q: Int): Double { val h = q / 4.0; return 300 + 180 * abs(sin(h * 1.3)) + (if (h in 17.0..21.0) 350 else 0) }
    /** Positief = laden. In de wachtstand levert de accu wat het huis tekort komt en neemt hij de zon op die over is. */
    fun battery(q: Int, mode: String = mode(q)): Double = when (mode) { "laden" -> 5_800.0; "ontladen" -> -7_500.0; else -> sun(q) - home(q) }
    fun grid(q: Int, mode: String = mode(q)): Double = home(q) + battery(q, mode) - sun(q)

    private const val SOC0 = 48.8
    /** Stand van de accu aan het einde van elk kwartier; morgen begint waar vandaag eindigt en verloopt gelijk. */
    private val socs = DoubleArray(96).also { a -> var s = SOC0; for (q in 0 until 96) { s = (s + battery(q) / 4_000 / CAP * 100).coerceIn(12.0, 100.0); a[q] = s } }
    fun soc(q: Int): Double = if (q < 0) SOC0 else socs[q]
    fun socNow(now: Long): Double { val q = quarter(now); val f = (now % Q).toDouble() / Q; return soc(q - 1) + (soc(q) - soc(q - 1)) * f }

    fun hm(q: Int) = "%02d:%02d".format(q / 4 % 24, q % 4 * 15)
}

/** Verzonnen installatie voor de demo. Er wordt niets verbonden, bewaard of verstuurd; de knoppen werken alleen binnen de demo zelf. */
object Demo {
    /** Wat in de demo is ingesteld; elke demo begint opnieuw. */
    internal data class State(
        val manual: String? = null, val manualUntil: Long = 0, val dess: Boolean = false, val sunBonus: Boolean = true,
        val amps: Int = 16, val evMode: Int = 0, val chargingSince: Long? = null, val session: Double = 0.0,
        val settings: Map<String, Any?> = emptyMap(), val inverterMode: Int = 3,
    ) {
        fun manualAt(now: Long) = manual?.takeIf { now < manualUntil }
    }

    private val _state = MutableStateFlow(State())
    internal val state: StateFlow<State> = _state

    /** Backups, SD-kaart en logboek van de demo. */
    internal var backups = BackupDemo(System::currentTimeMillis)
        private set

    fun reset() { _state.value = State(); backups = BackupDemo(System::currentTimeMillis) }

    /** Bediening van de laadpaal en de omvormers. */
    fun write(path: String, value: Any, now: Long = System.currentTimeMillis()) {
        val v = (value as? Number)?.toInt() ?: return
        _state.update { s ->
            when (path.substringAfterLast('/')) {
                "StartStop" -> if (v == 1) s.copy(chargingSince = s.chargingSince ?: now, session = if (s.chargingSince == null) 0.0 else s.session)
                    else s.copy(chargingSince = null, session = energy(s, now))
                "SetCurrent" -> s.copy(amps = v, session = energy(s, now), chargingSince = s.chargingSince?.let { now })
                "Mode" -> if (path.startsWith("evcharger")) s.copy(evMode = v) else s.copy(inverterMode = v)
                else -> s
            }
        }
    }

    private fun power(s: State) = if (s.chargingSince != null) s.amps * 690.0 else 0.0
    private fun energy(s: State, now: Long) = s.session + (s.chargingSince?.let { (now - it) / 3_600_000.0 * power(s) / 1000 } ?: 0.0)

    /** Opdracht aan RESS. */
    fun command(o: JSONObject, now: Long = System.currentTimeMillis()) = _state.update { s ->
        when (o.optString("cmd")) {
            "handmatig" -> s.copy(manual = o.optString("stand"), manualUntil = now + (s.settings["standaardDuur"] as? Number ?: 60).toLong() * 60_000)
            "tijd" -> s.copy(manualUntil = max(now, s.manualUntil + o.optLong("min") * 60_000))
            "stop" -> s.copy(manual = null)
            "zonnebonus" -> s.copy(sunBonus = o.optBoolean("aan"))
            "dess" -> s.copy(dess = o.optBoolean("aan"), manual = null)
            "instellingen" -> o.optJSONObject("waarden")?.let { w -> s.copy(settings = s.settings + w.keys().asSequence().associateWith { k -> w.opt(k) }) } ?: s
            "rendement" -> {
                val old = RessDemo.efficiency(s)
                val new = JSONObject(old.toString())
                if (o.has("pct")) new.put("pct", o.getInt("pct"))
                if (o.has("auto")) new.put("auto", o.getBoolean("auto"))
                s.copy(settings = s.settings + ("zonRendement" to new))
            }
            "volladen" -> s.copy(settings = s.settings + ("volLaden" to RessDemo.weekly(o.optBoolean("aan"), if (o.has("dag")) o.getInt("dag") else null, o.optInt("maxDagen", 14), now)))
            "formules" -> when (o.optString("actie")) {
                "opslaan" -> s.copy(settings = s.settings + ("formulesVanaf" to RessDemo.nextFormulas(o)))
                "wis" -> s.copy(settings = s.settings + ("formulesVanaf" to RessDemo.nextFormulas(null)))
                else -> s
            }
            "herstel" -> s.copy(settings = s.settings + ("herstel" to RessDemo.repair(o.optString("actie"), o, now)))
            else -> s
        }
    }

    /** De waarden van de Cerbo op dit moment. */
    fun values(now: Long = System.currentTimeMillis()): Map<String, Any?> = buildMap {
        val s = _state.value
        val q = DemoDay.quarter(now)
        val mode = s.manualAt(now) ?: DemoDay.mode(q)
        val soc = Math.round(DemoDay.socNow(now) * 10) / 10.0
        val battery = DemoDay.battery(q, mode)
        val ev = power(s)
        // Net (netmeter op instance 30) en verbruik/zon per fase
        val volt = listOf(231.0, 229.0, 230.0)
        listOf("L1", "L2", "L3").forEachIndexed { i, l ->
            val f = listOf(0.36, 0.31, 0.33)[i]
            val grid = Math.round((DemoDay.grid(q, mode) - 50) * f + ev / 3).toDouble()
            put("system/0/Ac/Grid/$l/Power", grid)
            put("grid/30/Ac/$l/Power", grid)
            put("grid/30/Ac/$l/Voltage", volt[i])
            put("grid/30/Ac/$l/Current", grid / volt[i])
            put("grid/30/Ac/$l/Frequency", 49.98)
            put("system/0/Ac/Consumption/$l/Power", Math.round(DemoDay.home(q) * f + ev / 3).toDouble())
            put("system/0/Ac/PvOnGrid/$l/Power", Math.round(DemoDay.sun(q) / 3).toDouble())
        }
        // Accu
        val dcVolt = 51.2 + soc * 0.02 + battery / 5_000
        val dcAmp = battery / dcVolt
        put("system/0/Dc/Battery/Soc", soc)
        put("system/0/Dc/Battery/Power", Math.round(battery).toDouble())
        put("system/0/Dc/Battery/Voltage", dcVolt)
        put("system/0/Dc/Battery/Current", dcAmp)
        put("system/0/Dc/Battery/Temperature", 18.4)
        // Omvormers (VE.Bus)
        put("vebus/276/State", 252)
        put("vebus/276/Mode", s.inverterMode)
        put("vebus/276/Dc/0/Power", Math.round(battery).toDouble())
        put("vebus/276/Dc/0/Voltage", dcVolt)
        put("vebus/276/Dc/0/Current", dcAmp)
        put("vebus/276/Ac/Out/P", Math.round(DemoDay.home(q)).toDouble())
        // Laadpaal
        put("evcharger/40/Status", if (s.chargingSince != null) 2 else 1)
        put("evcharger/40/Mode", s.evMode)
        put("evcharger/40/StartStop", if (s.chargingSince != null) 1 else 0)
        put("evcharger/40/Ac/Power", ev)
        put("evcharger/40/Ac/Energy/Forward", 1427.99 + energy(s, now))
        put("evcharger/40/Session/Energy", energy(s, now))
        put("evcharger/40/Session/Time", (s.chargingSince?.let { now - it } ?: 0L) / 1000.0)
        put("evcharger/40/SetCurrent", s.amps.toDouble())
        put("evcharger/40/MaxCurrent", 16.0)
        // JK BMS. Zonder spanning per cel: niet elke accu geeft die door, dus de tabel met cellen staat niet in de demo.
        mapOf<String, Any>(
            "CustomName" to "JK BMS", "ProductName" to "SerialBattery(Jkbms)", "FirmwareVersion" to "2.0", "Mgmt/Connection" to "Demo",
            "Soc" to soc, "Dc/0/Voltage" to dcVolt, "Dc/0/Current" to dcAmp, "Dc/0/Power" to battery, "InstalledCapacity" to 560.0, "Capacity" to 5.6 * soc,
            "Voltages/Diff" to 0.012, "Balancing" to 1, "Io/AllowToCharge" to 1, "Io/AllowToDischarge" to 1, "Io/AllowToBalance" to 1,
            "Info/ChargeMode" to "Bulk", "Info/MaxChargeVoltage" to 55.2, "Info/MaxChargeCurrent" to 150.0, "Info/MaxDischargeCurrent" to 200.0,
            "System/MOSTemperature" to 24.1, "System/Temperature1" to 18.2, "System/Temperature2" to 18.6,
            "System/MinCellTemperature" to 18.2, "System/MaxCellTemperature" to 18.6, "Soh" to 100.0,
            "System/NrOfCellsPerBattery" to 16, "System/MinVoltageCellId" to "C6", "System/MaxVoltageCellId" to "C12",
            "System/MinCellVoltage" to Math.round(dcVolt / 16 * 1000 - 6) / 1000.0, "System/MaxCellVoltage" to Math.round(dcVolt / 16 * 1000 + 6) / 1000.0,
            "History/ChargeCycles" to 142, "History/ChargedEnergy" to 2135.0, "History/DischargedEnergy" to 1987.0,
            "History/MinimumCellVoltage" to 2.986, "History/MaximumCellVoltage" to 3.551,
            "Alarms/LowVoltage" to 0, "Alarms/HighVoltage" to 0, "Alarms/LowSoc" to 0, "Alarms/CellImbalance" to 0,
            "Alarms/HighTemperature" to 0, "Alarms/LowChargeTemperature" to 0,
        ).forEach { (k, v) -> put("battery/2/$k", v) }
    }

    /** Verzonnen instellingen die je in de demo kunt bekijken en aanpassen (niet opgeslagen). Van de eigen instellingen gaat niets mee. */
    fun config(base: AppConfig) = AppConfig(
        options = base.options, tiles = TileSetting.DEFAULT, widget = WidgetConfig(),
        accounts = listOf(
            com.victronapp.data.Account("demo-a", "Beheerder", com.victronapp.data.Role.ADMIN, "-", "-"),
            com.victronapp.data.Account("demo-u", "Sanne", com.victronapp.data.Role.USER, "-", "-"),
            com.victronapp.data.Account("demo-g", "Oppas", com.victronapp.data.Role.GUEST, "-", "-"),
            com.victronapp.data.Account("demo-t", "Tim", com.victronapp.data.Role.USER, "-", "-", active = false),
        ),
        connection = ConnectionConfig(
            localHost = "192.168.10.20", localPort = 1883, localTls = false,
            localUser = "", localPassword = "demo-wachtwoord",
            portalId = "c0ffee123456", vrmEnabled = true,
            vrmEmail = "demo@voorbeeld.nl", vrmToken = "demo-token-0000000000",
        ),
    )

    fun stats(range: StatsRange, now: Long = System.currentTimeMillis()): StatsState {
        val today = DemoDay.today(now)
        val midnight = DemoDay.start(today)
        val hour = 3_600_000L
        val nowQ = DemoDay.quarter(now)
        /** Uren uit de kwartieren van de demo-dag; [until] = eerste kwartier dat nog niet voorbij is. */
        fun hours(start: Long, until: Int) = (0 until 24).filter { it * 4 < until }.map { h ->
            val qs = (h * 4 until minOf(h * 4 + 4, until))
            fun sum(f: (Int) -> Double) = qs.sumOf(f) / 4_000
            val gi = sum { max(0.0, DemoDay.grid(it)) }; val go = sum { max(0.0, -DemoDay.grid(it)) }
            EnergySlot(start + h * hour, sum(DemoDay::home), sum(DemoDay::sun), 0.0, DemoDay.soc(qs.last), gridNet = gi - go,
                batteryIn = sum { max(0.0, DemoDay.battery(it)) }, batteryOut = sum { max(0.0, -DemoDay.battery(it)) }, gridIn = gi, gridOut = go)
        }
        val (from, to, slots) = when (range) {
            StatsRange.TODAY -> Triple(midnight, midnight + 24 * hour, hours(midnight, nowQ + 1))
            StatsRange.YESTERDAY -> Triple(midnight - 24 * hour, midnight, hours(midnight - 24 * hour, 96))
            StatsRange.WEEK, StatsRange.MONTH -> {
                val days = if (range == StatsRange.WEEK) 7 else 30
                val start = midnight - (days - 1) * 24 * hour
                Triple(start, midnight + 24 * hour, (0 until days).map { d ->
                    val use = 10.0 + (d % 5) * 0.9; val sun = 5.5 + (d * 7 % 11) * 0.6; val ev = if (d % 3 == 0) 12.0 else 0.0
                    val bi = 18.0 + (d % 4) * 0.6; val bo = 17.0 + (d % 3) * 0.7
                    val out = 9.5 + (d % 4) * 0.5
                    EnergySlot(start + d * 24 * hour, use + ev, sun, ev, 44.0 + (d * 5 % 13), gridNet = use + ev + bi - bo - sun, batteryIn = bi, batteryOut = bo, gridIn = use + ev + bi - bo - sun + out, gridOut = out)
                })
            }
        }
        val dess = (0 until 96).map { q ->
            DessSlot(midnight + q * DemoDay.Q, charge = if (DemoDay.mode(q) == "laden") 1.45 else 0.0, discharge = if (DemoDay.mode(q) == "ontladen") 1.88 else 0.0, soc = DemoDay.soc(q))
        }
        val prices = (0 until 96).map { PriceSlot(midnight + it * DemoDay.Q, DemoDay.buy(it), DemoDay.sell(it)) }
        val sun = (0 until 96).associate { (midnight + it * DemoDay.Q) to DemoDay.sun(it) / 4_000 }
        val sofar = hours(midnight, nowQ + 1)
        return StatsState(
            today = EnergyTotals(sofar.sumOf { it.gridIn }, sofar.sumOf { it.gridOut }, sofar.sumOf { it.consumption }, sofar.sumOf { it.solar }, sofar.sumOf { it.batteryIn }, sofar.sumOf { it.batteryOut }, 0.0),
            range = range, loadedRange = range, slots = slots, rangeStart = from, rangeEnd = to,
            dess = DessPlan(dess, null, prices, sunForecast = sun),
            dessTomorrow = DessPlan(
                dess.map { it.copy(start = it.start + 24 * hour) }, null, prices.map { it.copy(start = it.start + 24 * hour) },
                sunForecast = sun.mapKeys { it.key + 24 * hour },
            ),
            loading = false, error = null, updated = now,
            quarters = (0..nowQ).map { q ->
                val g = DemoDay.grid(q) / 4_000; val m = DemoDay.mode(q)
                QuarterEnergy(midnight + q * DemoDay.Q, max(0.0, g), max(0.0, -g), 0.0, DemoDay.sun(q) / 4_000,
                    gridToBattery = if (m == "laden") DemoDay.battery(q) / 4_000 else 0.0, batteryToGrid = if (m == "ontladen") max(0.0, -g) else 0.0)
            },
        )
    }
}

/** Berichten van RESS voor de demo. */
internal object RessDemo {
    private fun nl(v: Double, d: Int) = String.format(java.util.Locale("nl", "NL"), "%.${d}f", v)

    private val nlDate = java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale("nl", "NL"))

    fun weekly(on: Boolean, day: Int?, max: Int, now: Long): JSONObject {
        val today = DemoDay.today(now)
        val last = today.minusDays(4)
        val next = (1L..7L).map { today.plusDays(it) }.first { it.dayOfWeek.value % 7 == (day ?: 0) }
        return JSONObject().put("aan", on).put("dag", day ?: JSONObject.NULL).put("maxDagen", max)
            .put("regels", JSONArray(listOf("Laatst echt vol: ${last.format(nlDate)} om 04:45, celverschil 12 mV.",
                if (on) "Nu verwacht: ${next.format(nlDate)}, vol rond 05:00, ongeveer € 0,40 extra." else "Staat uit.")))
    }

    fun nextFormulas(o: JSONObject?): JSONObject {
        fun at10ct(f: String): Double? = runCatching {
            // Alleen de vormen die de app zelf voorstelt; iets anders geeft in de demo geen controle
            val m = Regex("""(\()?p\*([\d.]+)\+([\d.]+)\)?(?:\*([\d.]+))?(?:\+([\d.]+))?""").matchEntire(f.replace(" ", ""))!!.groupValues
            (0.1 * m[2].toDouble() + m[3].toDouble()) * (m[4].toDoubleOrNull() ?: 1.0) + (m[5].toDoubleOrNull() ?: 0.0)
        }.getOrNull()
        val from = o?.optString("vanaf").orEmpty()
        val values = listOf("inkoop", "verkoop", "verkoopZon").associateWith { o?.optString(it).orEmpty() }
        val check = values.values.map { at10ct(it) }
        val text = runCatching { LocalDate.parse(from).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale("nl", "NL"))) }.getOrNull()
        return JSONObject().put("vanaf", from.ifBlank { null } ?: JSONObject.NULL).put("actief", false)
            .also { r -> values.forEach { (k, v) -> r.put(k, v.ifBlank { null } ?: JSONObject.NULL) } }
            .put("bij10ct", if (check.all { it != null } && text != null) JSONArray(check) else JSONObject.NULL)
            .put("regels", JSONArray(listOf(if (text == null) "Niets ingevuld: de formules hierboven blijven gelden." else "Tot en met de dag ervoor gelden de formules hierboven. Vanaf $text gelden deze.")))
    }

    fun repair(action: String, o: JSONObject?, now: Long): JSONObject {
        val today = DemoDay.today(now)
        val r = JSONObject().put("stand", if (action == "bekijk") "klaar" else "rust").put("vandaag", today.toString())
            .put("van", o?.optString("van")?.ifBlank { null } ?: today.minusDays(28).toString()).put("tot", o?.optString("tot")?.ifBlank { null } ?: today.toString())
        if (action == "bekijk") r.put("uitkomst", JSONObject().put("niets", false).put("regels", JSONArray(listOf("2688 kwartieren op 28 dagen krijgen een andere prijs.", "Verkoopprijs: gemiddeld − € 0,01085 per kWh.",
            "Betaald aan het net: + € 0,00. Ontvangen van het net: − € 2,91.", "De kWh blijven gelijk. Van het oude komt er eerst een kopie."))))
        if (action == "herstel") r.put("gelukt", "2688 kwartieren zijn opnieuw berekend. Van het oude is een kopie bewaard.")
        return r
    }

    fun efficiency(s: Demo.State): JSONObject = s.settings["zonRendement"] as? JSONObject ?: JSONObject().put("pct", 84).put("auto", true).put("berekend", 83).put("dagen", 14)

    fun topics(now: Long = System.currentTimeMillis()): Map<String, String> {
        val s = Demo.state.value
        val today = DemoDay.today(now)
        val nowQ = DemoDay.quarter(now)
        val socNow = Math.round(DemoDay.socNow(now) * 10) / 10.0
        val manual = s.manualAt(now)
        val mode = manual ?: DemoDay.mode(nowQ)

        fun day(date: LocalDate): JSONObject {
            val start = DemoDay.start(date); val past = date == today
            val quarters = JSONArray()
            for (q in 0 until 96) {
                val m = DemoDay.mode(q); val over = max(0.0, DemoDay.sun(q) - DemoDay.home(q)) / 4_000
                quarters.put(JSONObject().put("t", start + q * DemoDay.Q).put("modus", m).put("inkoop", DemoDay.buy(q)).put("verkoop", DemoDay.sell(q))
                    .put("soc", when (m) { "laden" -> 100; "ontladen" -> 35; else -> 10 })
                    .put(if (past && q <= nowQ) "gemeten" else "prognose", if (past && q == nowQ) socNow else DemoDay.soc(q))
                    .put("kwh", if (m == "wacht") 0.0 else abs(DemoDay.battery(q)) / 4_000)
                    .put("zon", DemoDay.sun(q) / 4_000).put("zonAccu", if (m == "ontladen") JSONObject.NULL else over)
                    // De auto laadt in de nacht naar morgen
                    .put("autoLaden", if (!past && q in 2 until 14) JSONObject().put("kwh", 2.7).put("gepland", true) else JSONObject.NULL))
            }
            val cycle = JSONObject().put("nr", 1).put("marge", DemoDay.sell(78) - DemoDay.buy(14) - 0.03)
                .put("laden", JSONObject().put("van", "02:00").put("tot", "05:00").put("doel", 100))
                .put("wacht", JSONObject().put("van", "05:00").put("tot", "19:15").put("min", 10))
                .put("ontladen", JSONObject().put("van", "19:15").put("tot", "20:45").put("kwartieren", 6))
                .put("dal", DemoDay.buy(14)).put("piek", DemoDay.sell(78))
            return JSONObject().put("datum", date.toString()).put("gegenereerd", now - now % 3_600_000).put("kwartieren", quarters).put("cycli", JSONArray().put(cycle))
        }
        val later = DemoDay.start(today.plusDays(2))
        val schema = JSONObject().put("dagen", JSONArray().put(day(today)).put(day(today.plusDays(1))))
            .put("voorlopig", JSONArray()
                .put(JSONObject().put("van", later + 9 * DemoDay.Q).put("tot", later + 20 * DemoDay.Q).put("modus", "laden").put("soc", 97)))

        val chargeNext = nowQ < 8 || nowQ >= 83
        val block = when (DemoDay.mode(nowQ)) { "laden" -> "Laden 02:00–05:00"; "ontladen" -> "Ontladen 19:15–20:45"; else -> "Wachtstand " + if (chargeNext) "20:45–02:00" else "05:00–19:15" }
        val sun = DemoDay.sun(nowQ); val home = DemoDay.home(nowQ)
        val sunLeft = (nowQ until 96).sumOf { DemoDay.sun(it) } / 4_000
        val charging = s.chargingSince != null
        val status = JSONObject().put("heartbeat", now).put("build", 82).put("verbruikNu", JSONObject().put("pct", 118).put("gemetenKwh", 2.6).put("normaalKwh", 2.2).put("uren", 4)).put("laadvermogen", JSONObject().put("dag", 6200).put("nacht", JSONObject.NULL)).put("nodeRed", JSONObject().put("gestart", now - 3 * 86_400_000L).put("herstart", false)).put("versie", JSONObject().put("nummer", "1.0.0").put("pre", true).put("tekst", "Pre-release 1.0.0")).put("dess", s.dess).put("aan", true)
            .put("modus", if (manual != null) "handmatig" else mode)
            .put("modusTekst", if (manual != null) "Handmatig ${if (manual == "wacht") "wachten" else manual}" else block).put("soc", socNow).put("kwhGemeten", DemoDay.CAP)
            .put("setpoint", when (mode) { "laden" -> 6000; "ontladen" -> -7500; else -> -50 }).put("minSoc", if (mode == "ontladen") 35 else 10)
            .put("zonuren", "08:30–16:30").put("zonnebonus", s.sunBonus)
            .put("volgende", if (chargeNext || DemoDay.mode(nowQ) == "ontladen") JSONObject().put("titel", "Laden vanaf 02:00").put("tekst", "12 kwartieren, tot 05:00 · doel 100%")
                else JSONObject().put("titel", "Ontladen vanaf 19:15").put("tekst", "6 kwartieren, tot 20:45 · marge € " + nl(DemoDay.sell(78) - DemoDay.buy(14) - 0.03, 3)))
            .put("apparaten", JSONArray()
                .put(JSONObject().put("id", "accu1").put("naam", "Thuisaccu").put("stand", when (mode) { "laden" -> "laadt"; "ontladen" -> "ontlaadt"; else -> "rust" })
                    .put("tekst", when (mode) { "laden" -> "Laadt 5.800 W"; "ontladen" -> "Ontlaadt 7.500 W"; else -> "Wachtstand" }).put("sub", if (manual != null) "handmatig" else "tot " + block.substringAfter('–')))
                .put(JSONObject().put("id", "laadpaal1").put("naam", "Laadpaal").put("stand", if (charging) "laadt" else "rust").put("tekst", if (charging) "Laadt ${s.amps} A" else "Aangesloten").put("sub", if (charging) "handmatig gestart" else "laadt nu niet"))
                .put(JSONObject().put("id", "zon1").put("naam", "Zonopbrengst").put("stand", if (sun > 0) "levert" else "rust")
                    .put("tekst", if (sun > 0) "Levert ${nl(sun, 0)} W" else "Geen zon")
                    .put("sub", if (sun > home) "${nl(home, 0)} W naar het huis, ${nl(sun - home, 0)} W naar de thuisaccu" else if (sun > 0) "alles naar het huis" else if (sunLeft > 0) "vandaag nog ${nl(sunLeft, 1)} kWh verwacht" else "morgen weer vanaf 08:30")))
            .put("standaardDuur", s.settings["standaardDuur"] ?: 60).put("waarschuwingen", 0).put("waarschuwingTekst", "")
            .put("installatie", JSONObject().put("nodig", false)).put("sdKaart", Demo.backups.cardJson())
        // Hetzelfde veld als bij Tarieven en formules, zodat een ander maximum meteen te zien is
        ((if ("zonMaxKwh" in s.settings) s.settings["zonMaxKwh"] else 7500) as? Number)?.let { m ->
            val used = minOf(5210.0, m.toDouble()); val full = m.toDouble() <= 5210
            status.put("zonnebonusMax", JSONObject().put("max", m).put("gebruikt", used).put("bereikt", if (full) DemoDay.start(today) else JSONObject.NULL).put("zonderDagen", 0)
                .put("tekst", "Dit jaar gebruikt: %,d van %,d kWh.".format(java.util.Locale("nl", "NL"), Math.round(used), Math.round(m.toDouble())) + if (full) " Maximum bereikt: tot 1 januari geldt de gewone formule." else ""))
        }
        manual?.let { status.put("handmatig", JSONObject().put("stand", it).put("tot", s.manualUntil)) }

        val analyse = JSONObject().put("regels", JSONArray()
            .put(JSONObject().put("label", "SoC-uitlezing").put("waarde", "OK · ${nl(socNow, 1)}%").put("niveau", "ok"))
            .put(JSONObject().put("label", "Capaciteit").put("waarde", "28,9 kWh gemeten (32 ingesteld)").put("niveau", "ok"))
            .put(JSONObject().put("label", "Laatste laadblok").put("waarde", "99% i.p.v. 100% (-1%)").put("niveau", "ok"))
            .put(JSONObject().put("label", "Prijzen vandaag").put("waarde", "OK (96/96)").put("niveau", "ok"))
            .put(JSONObject().put("label", "Prijzen morgen").put("waarde", "OK (96/96)").put("niveau", "ok")))
        val notices = JSONObject().put("items", JSONArray()
            .put(JSONObject().put("tekst", "Nieuwe planning gemaakt met de prijzen van morgen").put("tijd", now - 3 * 3_600_000).put("niveau", "info"))
            .put(JSONObject().put("tekst", "Prijzen morgen nog niet bekend, nieuwe poging om 13:15").put("tijd", now - 4 * 3_600_000).put("niveau", "warn"))
            .put(JSONObject().put("tekst", "Laadblok 02:00–05:00: accu op 99%").put("tijd", DemoDay.start(today) - 19 * 3_600_000).put("niveau", "info")))
        val f = Formulas.build(today, 21.0, Formulas.TAX_2026, 0.02, 0.02, 1.1)
        val settings = JSONObject().put("omvormer", "multi").put("dessMinSoc", 10).put("ladenMinSoc", 10).put("ontladenMinSoc", 35)
            .put("wachtMinSoc", 10).put("dagStart", "06:00").put("nachtStart", "21:00").put("ladenDag", 7500).put("ontladenDag", -7500)
            .put("ladenNacht", 6000).put("ontladenNacht", -6000).put("wachtSetpoint", -50).put("aansluitlimietNet", 17.25)
            .put("nachtverbruikKw", 0.52).put("huisMarge", 10).put("altijdHuisBewaren", false).put("cvlBulk", 57.0).put("tijdzone", "Europe/Amsterdam")
            .put("slijtage", 0.03).put("minCyclus", 0.05).put("wisselVoordeel", 0.02)
            .put("btw", 21).put("energiebelasting", f.tax).put("inkoopOpslag", 0.02).put("terugOpslag", 0.02).put("zonFactor", 1.1).put("zonMaxKwh", 7500)
            .put("formuleInkoop", f.buy).put("formuleVerkoop", f.sell).put("formuleVerkoopZon", f.sellSun)
            .put("nachtverbruikAuto", true).put("nachtverbruikGemetenKw", 0.49).put("naladenVanaf", 98).put("naladenAuto", true).put("naladenAdviesMin", 45).put("autoDoorladenMax", 60)
            .put("volLaden", weekly(true, 0, 14, now)).put("formulesVanaf", nextFormulas(null)).put("herstel", repair("", null, now))
            .put("adres", "Voorbeeldstraat 1, Utrecht").put("lat", 52.0907).put("lon", 5.1214).put("vrmSite", "123456").put("vrmToken", "abcd")
            .put("maxSoc", 100).put("naladenMax", 60).put("capaciteit", 32).put("rendement", 90).put("maxWachtSetpoint", 2000)
            .put("veiligSetpoint", -50).put("veiligMinSoc", 10).put("neutraalSetpoint", -50).put("minDuur", 15).put("maxDuur", 240).put("stap", 15)
            .put("prijsUrl", "https://api.energyzero.nl/v1/energyprices?fromDate={datum}").put("gxMaxLaad", 7500).put("gxMaxOmvormer", 7500).put("gxMaxTerug", 7500)
            .put("zonRendement", efficiency(s))
            .put("omvormers", SetupDemo.inverters()).put("ingangsstroom", SetupDemo.input(s.settings)).put("verbruikLaatsteUren", true)
        s.settings.forEach { (k, v) -> settings.put(k, v ?: JSONObject.NULL) }
        settings.remove("demoGrens"); val layout = SetupDemo.layout(s.settings)
        fun set(k: String) = (settings.opt(k) as? Number)?.toDouble() ?: 0.0
        settings.put("opstelling", layout).put("laadpaalMaxKw", Math.round(minOf(minOf(set("aansluitlimietNet"), layout.getDouble("netKw")) - set("ladenNacht") / 1000 - set("nachtverbruikKw"), layout.optDouble("laadpaalA", 999.0) * 0.69) * 100) / 100.0)
        return mapOf(
            RessStore.STATUS to status.toString(), RessStore.SCHEMA to schema.toString(), RessStore.ANALYSE to analyse.toString(),
            RessStore.NOTICES to notices.toString(), RessStore.SETTINGS to settings.toString(),
        )
    }
}
