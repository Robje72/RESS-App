package com.victronapp.victron

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Statistieken die de RESS-flow zelf meet op de Cerbo (tabblad 3.0), gepubliceerd door tabblad 6.0:
 *   robosoft/ress/statistieken/kwartieren  gisteren en vandaag, elke minuut, met het lopende kwartier
 *   robosoft/ress/statistieken/dagen       de laatste 30 dagen t/m gisteren, elk kwartier
 * Verdeling zoals VRM: G = net, P = zon, B = accu; c = verbruik, b = naar de accu, g = naar het net. Zie docs/ress-mqtt.md.
 */

/** Gemeten energie in kWh over een kwartier of een dag. [ev] en [soc] zijn null als er niets gemeten is. */
data class CerboRecord(
    val start: Long,
    val gc: Double, val gb: Double, val pc: Double, val pb: Double, val pg: Double, val bc: Double, val bg: Double,
    val ev: Double?, val soc: Double?,
    /** Kwartieren die de Cerbo zelf heeft gemeten; uit VRM aangevulde kwartieren (zonder laadpaal en SoC) tellen niet mee. */
    val own: Int,
) {
    val gridIn get() = gc + gb
    val gridOut get() = pg + bg
    val solar get() = pc + pb + pg

    fun toSlot() = EnergySlot(
        start = start,
        // Zonder laadpaal, net als bij VRM: anders telt een laadsessie dubbel.
        consumption = (gc + pc + bc - (ev ?: 0.0)).coerceAtLeast(0.0),
        solar = solar, ev = ev, soc = soc, gridNet = gridIn - gridOut,
        batteryIn = gb + pb, batteryOut = bc + bg, gridIn = gridIn, gridOut = gridOut,
    )

    fun toQuarter() = QuarterEnergy(start, gridIn, gridOut, ev ?: 0.0, solar, gridToBattery = gb, batteryToGrid = bg)
}

/** Wat er de laatste keer uit VRM is opgehaald (vanaf RESS build 82). [days] is vaak minder dan [chosen]: dagen met volledige eigen metingen slaat RESS over. */
data class VrmFetch(val at: Long, val days: Int, val chosen: Int, val from: LocalDate?, val to: LocalDate?)

data class CerboStats(
    /** Laatste publicatie (epoch-ms); 0 = nooit ontvangen. */
    val ts: Long = 0,
    /** In de RESS-instellingen (7. Gegevens) is VRM als bron gekozen: dan gebruikt de app ook VRM. */
    val vrmChosen: Boolean = false,
    val quarters: List<CerboRecord> = emptyList(),
    val days: Map<LocalDate, CerboRecord> = emptyMap(),
    /** null = nog niet bekend. */
    val vrmFetch: VrmFetch? = null,
) {
    fun fresh(now: Long) = kotlin.math.abs(now - ts) < FRESH_MS

    /**
     * Heeft de Cerbo de periode [from]..[to] zelf gemeten? Hooguit [GAP] kwartieren mogen ontbreken (herstart van de Cerbo).
     * Loopt de periode nog, dan moeten de gegevens ook recent zijn.
     */
    fun covers(from: Long, to: Long, now: Long): Boolean {
        if (vrmChosen || ts == 0L || (if (now < to) !fresh(now) else ts < to)) return false
        // Hooguit het kwartier van de publicatie zelf loopt nog en telt niet mee.
        val expected = ((minOf(to, ts) - from) / QUARTER).toInt()
        if (expected <= 0) return now < to
        return expected - quarters.count { it.start in from until to && it.own > 0 } <= minOf(GAP, expected / 4)
    }

    /** Heeft de Cerbo deze afgesloten dag zelf gemeten? */
    fun coversDay(day: LocalDate): Boolean {
        val length = ((day.plusDays(1).startMs() - day.startMs()) / QUARTER).toInt()
        return !vrmChosen && (days[day]?.own ?: 0) >= length - GAP
    }

    fun between(from: Long, to: Long) = quarters.filter { it.start in from until to }

    companion object {
        const val QUARTERS = "robosoft/ress/statistieken/kwartieren"
        const val DAYS = "robosoft/ress/statistieken/dagen"
        const val QUARTER = 900_000L
        private const val GAP = 4
        private const val FRESH_MS = 10 * 60_000L
        private val zone = ZoneId.of("Europe/Amsterdam")

        fun LocalDate.startMs() = atStartOfDay(zone).toInstant().toEpochMilli()

        private fun JSONArray.num(i: Int): Double? = (opt(i) as? Number)?.toDouble()

        /** Zeven energiewaarden in Wh vanaf [at], daarna laadpaal en SoC. */
        private fun record(a: JSONArray, at: Int, own: Int): CerboRecord {
            fun e(i: Int) = (a.num(at + i) ?: 0.0) / 1000
            return CerboRecord(a.getLong(0), e(0), e(1), e(2), e(3), e(4), e(5), e(6), a.num(at + 7)?.div(1000), a.num(at + 8), own)
        }

        private fun rows(a: JSONArray?): List<JSONArray> = a?.let { (0 until it.length()).mapNotNull(it::optJSONArray) }.orEmpty()

        /** null = onleesbaar bericht. */
        fun parse(quarters: String?, days: String?): CerboStats? = runCatching {
            val q = JSONObject(quarters ?: return null)
            val d = days?.let { JSONObject(it) }
            CerboStats(
                ts = q.getLong("ts"),
                vrmChosen = q.optString("bron") == "vrm",
                quarters = rows(q.optJSONArray("kwartieren")).map { record(it, 1, if (it.num(9) != null) 1 else 0) },
                days = rows(d?.optJSONArray("dagen")).associate { Instant.ofEpochMilli(it.getLong(0)).atZone(zone).toLocalDate() to record(it, 3, it.getInt(2)) },
                vrmFetch = d?.optJSONObject("vrmLaatst")?.let { v ->
                    fun day(k: String) = runCatching { LocalDate.parse(v.optString(k)) }.getOrNull()
                    v.optLong("ts").takeIf { it > 0 }?.let { VrmFetch(it, v.optInt("dagen"), v.optInt("gekozen"), day("van"), day("tot")) }
                },
            )
        }.getOrNull()
    }
}

/** Kwartieren samengevoegd tot één tijdvak dat begint op [start]; SoC is het gemiddelde, net als bij VRM. */
fun List<CerboRecord>.sum(start: Long): CerboRecord {
    val soc = mapNotNull { it.soc }
    return CerboRecord(
        start, sumOf { it.gc }, sumOf { it.gb }, sumOf { it.pc }, sumOf { it.pb }, sumOf { it.pg }, sumOf { it.bc }, sumOf { it.bg },
        mapNotNull { it.ev }.takeIf { it.isNotEmpty() }?.sum(), soc.takeIf { it.isNotEmpty() }?.average(), sumOf { it.own },
    )
}

fun CerboRecord.toTotals() = EnergyTotals(
    fromGrid = gridIn, toGrid = gridOut, consumption = gc + pc + bc, solar = solar,
    batteryIn = gb + pb, batteryOut = bc + bg, ev = ev,
)
