package com.victronapp.victron

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.exp
import kotlin.math.sin

/**
 * Een laadsessie van de auto. [points]: tijd en vermogen in W, null = niet gemeten. [current]: ingestelde stroom in A vanaf dat moment.
 * [phase]: "l" laden, "p" pauze, "d" doorladen na 100%. [step]: tijd tussen twee metingen in ms.
 */
class ChargeCurve(
    val start: Long, val stop: Long, val running: Boolean, val kwh: Double, val peak: Double, val step: Long,
    val points: List<Pair<Long, Double?>>, val current: List<Pair<Long, Double>>, val phase: List<Pair<Long, String>>,
) {
    /** Per 10 seconden gemeten; anders zijn het gemiddelden per kwartier. */
    val fine get() = step < HistoryDay.QUARTER
    /** Doorladen na 100%, van en tot. */
    val after = phase.mapIndexedNotNull { i, (t, f) -> if (f == "d") t to (phase.getOrNull(i + 1)?.first ?: stop) else null }
    val afterMs = after.sumOf { it.second - it.first }
    private val measured = points.filter { it.second != null }
    /** Gaten van meer dan 5 minuten. */
    val pauses = if (!fine) emptyList() else measured.zipWithNext().filter { (a, b) -> b.first - a.first > 300_000 }.map { (a, b) -> a.first to b.first }

    /** Aaneengesloten stukken: over een gat komt geen lijn. */
    val lines: List<List<Pair<Long, Double>>> = mutableListOf<MutableList<Pair<Long, Double>>>().also { out ->
        var last: Long? = null
        points.forEach { (t, w) ->
            if (w == null) { last = null; return@forEach }
            if (last.let { it == null || t - it > step * 1.5 }) out += mutableListOf<Pair<Long, Double>>()
            out.last() += t to w; last = t
        }
    }

    fun nearest(t: Long): Pair<Long, Double>? = measured.minByOrNull { kotlin.math.abs(it.first - t) }?.let { it.first to it.second!! }
    fun amps(t: Long): Double? = current.lastOrNull { it.first <= t }?.second

    companion object {
        const val ASK = "robosoft/ress/statistieken/laden/vraag"
        const val REPLY = "robosoft/ress/statistieken/laden"

        fun parse(o: JSONObject): List<ChargeCurve>? = runCatching {
            val step = (o.optDouble("stap", 10.0) * 1000).toLong()
            val a = o.getJSONArray("sessies")
            fun rows(x: JSONArray?) = (0 until (x?.length() ?: 0)).mapNotNull { x!!.optJSONArray(it) }
            (0 until a.length()).map { a.getJSONObject(it) }.map { s ->
                val parts = s.getJSONArray("stukken")
                ChargeCurve(
                    s.getLong("start"), s.getLong("stop"), s.optBoolean("loopt"), s.optDouble("kwh", 0.0), s.optDouble("piekW", 0.0), step,
                    (0 until parts.length()).flatMap { i ->
                        val p = parts.getJSONObject(i); val t = p.getLong("t"); val w = p.getJSONArray("w")
                        (0 until w.length()).map { k -> t + k * step to (w.opt(k) as? Number)?.toDouble() }
                    },
                    rows(s.optJSONArray("stroom")).mapNotNull { r -> (r.opt(1) as? Number)?.let { r.getLong(0) to it.toDouble() } },
                    rows(s.optJSONArray("fase")).map { it.getLong(0) to it.optString(1) },
                )
            }
        }.getOrNull()

        /** Sessies zonder grafiek (van vóór RESS build 75): gemiddelden per kwartier. Wat over middernacht doorgaat hoort bij de dag ervoor. */
        fun rough(d: HistoryDay, known: List<ChargeCurve>): List<ChargeCurve> = (known + d.sessions(0.1) { it.ev }.mapNotNull { s ->
            val a = d.start + s.first * HistoryDay.QUARTER; val b = d.start + (s.last + 1) * HistoryDay.QUARTER
            if (s.first == 0 || known.any { it.start < b && it.stop > a }) null
            else ChargeCurve(a, b, false, s.quarters.sumOf { it.ev }, s.quarters.maxOf { it.ev } * 4000, HistoryDay.QUARTER,
                s.quarters.map { d.start + it.i * HistoryDay.QUARTER + HistoryDay.QUARTER / 2 to it.ev * 4000 }, emptyList(), emptyList())
        }).sortedBy { it.start }

        /** Voorbeeld voor de Demo, passend bij de auto in [HistoryStore.demo]: van 00:15 tot 04:35, met een pauze en doorladen. */
        fun demo(date: LocalDate, today: LocalDate): List<ChargeCurve> {
            if (!demoCar(date, today)) return emptyList()
            val from = date.atStartOfDay(ZoneId.of("Europe/Amsterdam")).toInstant().toEpochMilli() + HistoryDay.QUARTER
            val pause = 180 * 60_000L; val resume = 195 * 60_000L; val full = 240 * 60_000L; val end = 272 * 60_000L; val step = 10_000L
            val points = (0 until end / step).map { it * step }.map { t ->
                from + t to if (t in pause until resume) null else {
                    val x = if (t >= resume) t - resume else t
                    val ripple = 60 * sin(t / 37_000.0) + 40 * sin(t / 9_100.0)
                    val top = if (t < full) 10_960.0 else 10_960 * exp(-(t - full) / 620_000.0)
                    maxOf(0.0, top * minOf(1.0, (x + step) / 50_000.0) + ripple)
                }
            }
            return listOf(ChargeCurve(from, from + end, false, points.sumOf { (it.second ?: 0.0) * step / 3.6e9 }, points.maxOf { it.second ?: 0.0 }, step, points,
                listOf(from to 16.0), listOf(from to "l", from + pause to "p", from + resume to "l", from + full to "d")))
        }

        /** In de demo laadde de auto gisteren, en verder om de drie dagen. */
        fun demoCar(date: LocalDate, today: LocalDate) = date < today && java.time.temporal.ChronoUnit.DAYS.between(date, today) % 3 == 1L
    }
}
