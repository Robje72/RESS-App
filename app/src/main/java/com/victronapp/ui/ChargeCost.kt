package com.victronapp.ui

import com.victronapp.timer.EvTimer
import com.victronapp.victron.RessDay
import com.victronapp.victron.StatsState
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.TreeMap

/** Inkoopprijzen (€/kWh) per kwartier, van vandaag en morgen (van de Cerbo, anders uit VRM). */
class PriceTable(st: StatsState) {
    private val prices = TreeMap<Long, Double>().apply {
        listOfNotNull(st.dess, st.dessTomorrow).forEach { d -> d.prices.forEach { p -> p.buy?.let { put(p.start, it) } } }
    }
    val isEmpty get() = prices.isEmpty()

    /** Prijs van het kwartier waarin [t] valt (ook als VRM per uur levert). */
    fun at(t: Long): Double? = prices.floorEntry(t)?.takeIf { t - it.key < 3_600_000L }?.value

    /** goedkoop (0), gemiddeld (1) of duur (2), ten opzichte van alle bekende prijzen vanaf [from]: zo zie je of verschuiven loont. */
    fun bands(from: Long): (Double) -> Int {
        val known = prices.tailMap(prices.floorKey(from) ?: from, true).values
        val min = known.minOrNull() ?: 0.0
        val range = (known.maxOrNull() ?: 0.0) - min
        return { p -> if (range < 0.005 || p <= min + range / 3) 0 else if (p <= min + 2 * range / 3) 1 else 2 }
    }
}

/** Eén kwartier van een laadsessie. [kwh] is de verwachte energie in dit (deel van het) kwartier. */
data class QuarterCost(val start: Long, val end: Long, val price: Double?, val kwh: Double) {
    val cost get() = price?.let { it * kwh }
}

data class CostPlan(
    val quarters: List<QuarterCost>, val evQ: Double,
    /** Handmatig laden met minder dan ingesteld: paren van gehaald en ingesteld vermogen in W, in volgorde van tijd. */
    val reached: List<Pair<Double, Double>> = emptyList(),
) {
    val from get() = quarters.firstOrNull()?.start ?: 0
    val to get() = quarters.lastOrNull()?.end ?: 0
    val complete get() = quarters.isNotEmpty() && quarters.all { it.price != null }
    val kwh get() = quarters.sumOf { it.kwh }
    val cost get() = quarters.sumOf { it.cost ?: 0.0 }
    val avg get() = if (kwh > 0) cost / kwh else 0.0
    val min get() = quarters.mapNotNull { it.price }.minOrNull() ?: 0.0
    val max get() = quarters.mapNotNull { it.price }.maxOrNull() ?: 0.0
}

/** kWh per kwartier bij [amps] op 3 fasen (230 V), zelfde formule als timerKwh. */
fun kwhPerQuarter(amps: Double) = amps * 230 * 3 / 1000.0 / 4

fun costPlan(table: PriceTable, from: Long, to: Long, amps: Double): CostPlan {
    val q = EvTimer.QUARTER_MS
    val evQ = kwhPerQuarter(amps)
    val out = mutableListOf<QuarterCost>()
    if (to > from) {
        var s = from / q * q
        while (s < to) {
            val a = maxOf(s, from); val b = minOf(s + q, to)
            out += QuarterCost(a, b, table.at(s), evQ * (b - a) / q)
            s += q
        }
    }
    return CostPlan(out, evQ)
}

/**
 * Handmatig laden of ontladen vanuit RESS: per kwartier de energie met het vermogen uit de RESS-instellingen (dag of nacht), of met wat de
 * accu bij laden echt haalt als dat minder is ([reached]), en de
 * inkoopprijs (laden) of verkoopprijs (ontladen) van de RESS-dagen. Leeg bij een andere stand of zolang de instellingen onbekend zijn.
 */
fun manualPlan(days: List<RessDay>, settings: Map<String, Any?>, stand: String, from: Long, to: Long, reached: com.victronapp.victron.ReachedPower = com.victronapp.victron.ReachedPower()): CostPlan {
    val charge = stand == "laden"
    val none = CostPlan(emptyList(), 0.0)
    if (!charge && stand != "ontladen") return none
    fun watt(key: String) = (settings[key] as? Number)?.toDouble()?.let { kotlin.math.abs(it) } ?: settings[key]?.toString()?.toDoubleOrNull()?.let { kotlin.math.abs(it) }
    val dayW = watt(if (charge) "ladenDag" else "ontladenDag") ?: return none
    val nightW = watt(if (charge) "ladenNacht" else "ontladenNacht") ?: return none
    fun min(key: String, def: Int) = settings[key]?.toString()?.split(":")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size >= 2 }?.let { it[0] * 60 + it[1] } ?: def
    val dayFrom = min("dagStart", 6 * 60); val nightFrom = min("nachtStart", 21 * 60)
    val prices = days.flatMap { it.quarters }.associate { it.start to (if (charge) it.buy else it.sell) }
    val q = EvTimer.QUARTER_MS
    val out = mutableListOf<QuarterCost>()
    val lower = LinkedHashSet<Pair<Double, Double>>()
    var s = from / q * q
    while (s < to) {
        val a = maxOf(s, from); val b = minOf(s + q, to)
        val t = Instant.ofEpochMilli(s).atZone(ZoneId.of("Europe/Amsterdam")).let { it.hour * 60 + it.minute }
        val day = if (dayFrom <= nightFrom) t in dayFrom until nightFrom else t >= dayFrom || t < nightFrom
        val set = if (day) dayW else nightW
        val w = if (charge) reached.charge(day, set) else set
        if (w < set) lower += w to set
        out += QuarterCost(a, b, prices[s], w / 4000.0 * (b - a) / q)
        s += q
    }
    return CostPlan(out, out.maxOfOrNull { it.kwh * q / (it.end - it.start) } ?: 0.0, lower.toList())
}

/** Waarom de schatting lager is dan het ingestelde vermogen; null = er wordt met het ingestelde vermogen gerekend. */
fun CostPlan.reachedText(): String? = if (reached.isEmpty()) null
    else "Gerekend met ${reached.joinToString(" en ") { num(it.first / 1000, 1) }} kW: zoveel haalde de accu de laatste 7 dagen. Ingesteld is ${reached.joinToString(" en ") { num(it.second / 1000, 1) }} kW."

/** "1,50 kWh per kwartier", of met twee waarden als het vermogen onderweg verandert (dag en nacht). */
fun CostPlan.perQuarterText(): String {
    val rates = quarters.filter { it.end > it.start }.map { num(it.kwh * EvTimer.QUARTER_MS / (it.end - it.start), 2) }.distinct()
    return (if (rates.size <= 1) rates.firstOrNull() ?: num(evQ, 2) else rates.joinToString(" / ")) + " kWh per kwartier"
}

private val nl = Locale("nl", "NL")
fun eur(v: Double, decimals: Int = 2) = "€" + String.format(nl, "%.${decimals}f", v)
fun num(v: Double, decimals: Int) = String.format(nl, "%.${decimals}f", v)
