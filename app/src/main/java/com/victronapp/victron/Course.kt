package com.victronapp.victron

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max

/** GOOD: volgens planning. RED: minder dan de helft zonder bekende reden. ORANGE: meer dan 20% anders. REASON: anders, met een bekende reden. */
enum class Verdict { GOOD, RED, ORANGE, REASON }

/** Energie in kWh aan de accukant: [battery] is + bij laden en - bij ontladen. null = niet bekend. */
data class CourseValues(val mode: String?, val battery: Double?, val solar: Double?, val home: Double?, val soc: Double?)

/** [planned] null = er is geen planning bewaard (van vóór RESS build 80, of RESS was gestopt). */
data class CourseQuarter(val start: Long, val planned: CourseValues?, val actual: CourseValues, val verdict: Verdict?, val reason: String?)

/** Een totaal van de dag. [weekPercent]: verschil over de laatste 7 hele dagen. [side]: 1 of -1 als het [count] van de 7 dagen dezelfde kant op afweek. */
data class CourseTotal(val planned: Double, val actual: Double, val weekPercent: Int?, val side: Int, val count: Int) {
    /** Verschil met de planning in procenten; null = er was niets gepland. */
    val percent: Int? get() = if (planned >= 0.1) Math.round((actual / planned - 1) * 100).toInt() else null
    /** Duidelijk anders dan gepland, met dezelfde grens als op het dashboard. */
    val off: Boolean get() = abs(actual - planned).let { it >= 2 && it > 0.2 * max(planned, actual * 0.5) }
}

/** Een aaneengesloten stuk volgens planning op één regel, of een los kwartier. */
sealed interface CourseLine {
    data class Group(val quarters: List<CourseQuarter>) : CourseLine
    data class One(val quarter: CourseQuarter) : CourseLine
}

/** Een dag werkelijk naast gepland (vanaf RESS build 80); alleen voorbije kwartieren. */
data class Course(
    val date: LocalDate, val quarters: List<CourseQuarter>, /** Aantal kwartieren met een planning. */ val plannedCount: Int,
    val charge: CourseTotal, val discharge: CourseTotal, val solar: CourseTotal, val home: CourseTotal,
    /** Gemeten rendement van de zonnepanelen in procenten, nu en een jaar eerder; null = te weinig gemeten. */
    val panels: Int?, val panelsYearAgo: Int?,
) {
    fun failed(mode: String) = quarters.count { it.planned?.mode == mode && it.verdict == Verdict.RED }

    /** Regels voor de lijst: vanaf drie goede kwartieren achter elkaar samen op één regel, net als op het dashboard. */
    fun lines(filter: String): List<CourseLine> {
        val rows = quarters.filter { q ->
            when (filter) { ALL -> true; DIFFERENT -> q.verdict != null && q.verdict != Verdict.GOOD; else -> (q.planned?.mode ?: q.actual.mode) == filter }
        }
        val out = ArrayList<CourseLine>(); var i = 0
        while (i < rows.size) {
            var j = i
            while (j < rows.size && rows[j].verdict == Verdict.GOOD && (j == i || rows[j].start == rows[j - 1].start + QUARTER)) j++
            if (j - i < 3) { out += CourseLine.One(rows[i]); i++ } else { out += CourseLine.Group(rows.subList(i, j)); i = j }
        }
        return out
    }

    companion object {
        const val QUARTER = 900_000L
        const val ALL = "alles"
        const val DIFFERENT = "afw"
        /** Vanaf deze build bewaart RESS de planning. */
        const val SINCE_BUILD = 80
        val ZONE: ZoneId = ZoneId.of("Europe/Amsterdam")

        fun dayStart(d: LocalDate): Long = d.atStartOfDay(ZONE).toInstant().toEpochMilli()
        /** 92, 96 of 100: op de dag van zomer- of wintertijd is een dag korter of langer. */
        fun quartersIn(d: LocalDate): Int = ((dayStart(d.plusDays(1)) - dayStart(d)) / QUARTER).toInt()

        private fun values(o: JSONObject?): CourseValues? = o?.let { CourseValues(it.str("stand").ifBlank { null }, it.num("accu"), it.num("zon"), it.num("verbruik"), it.num("soc")) }

        /** null = onleesbaar antwoord. */
        fun parse(o: JSONObject): Course? = runCatching {
            val total = o.optJSONObject("totaal") ?: JSONObject(); val week = o.optJSONObject("week") ?: JSONObject(); val panels = o.optJSONObject("panelen")
            fun sum(k: String): CourseTotal {
                val t = total.optJSONArray(k); val w = week.optJSONObject(k)
                return CourseTotal(t?.optDouble(0, 0.0) ?: 0.0, t?.optDouble(1, 0.0) ?: 0.0, w?.num("pct")?.toInt(), w?.optInt("kant") ?: 0, w?.optInt("aantal") ?: 0)
            }
            Course(
                LocalDate.parse(o.getString("dag")),
                o.optJSONArray("kwartieren").items().map { q ->
                    CourseQuarter(
                        q.getLong("ts"), values(q.optJSONObject("gepland")), values(q.optJSONObject("gemeten")) ?: CourseValues(null, null, null, null, null),
                        when (q.str("oordeel")) { "goed" -> Verdict.GOOD; "rood" -> Verdict.RED; "oranje" -> Verdict.ORANGE; "reden" -> Verdict.REASON; else -> null },
                        q.str("reden").ifBlank { null },
                    )
                }.sortedBy { it.start },
                total.optInt("n"), sum("laden"), sum("ontladen"), sum("zon"), sum("huis"), panels?.num("nu")?.toInt(), panels?.num("jaarEerder")?.toInt(),
            )
        }.getOrNull()

        /** Voorbeelddag voor de demo, passend bij [DemoDay]. Gisteren gingen twee laadkwartieren mis. */
        fun demo(date: LocalDate, now: Long): JSONObject {
            val start = dayStart(date); val rows = JSONArray(); val sums = HashMap<String, DoubleArray>()
            val missed = if (date == DemoDay.today(now).minusDays(1)) setOf(10, 11) else emptySet()
            val n = ((now - start) / QUARTER).coerceIn(0, quartersIn(date).toLong()).toInt()
            fun add(k: String, p: Double, a: Double) { sums.getOrPut(k) { DoubleArray(2) }.let { it[0] += p; it[1] += a } }
            fun r(v: Double) = Math.round(v * 100) / 100.0
            for (i in 0 until n) {
                val q = i.coerceAtMost(95); val mode = DemoDay.mode(q); val miss = i in missed
                val wobble = 1 + 0.02 * Math.sin(i * 1.3 + date.dayOfYear)
                val battery = DemoDay.battery(q) / 4_000; val sun = DemoDay.sun(q) / 4_000; val home = DemoDay.home(q) / 4_000
                val real = if (miss) 0.0 else battery * wobble
                fun values(m: String, b: Double, s: Double, h: Double, soc: Double) = JSONObject().put("stand", m).put("accu", r(b)).put("zon", r(s)).put("verbruik", r(h)).put("soc", Math.round(soc))
                rows.put(JSONObject().put("ts", start + i * QUARTER).put("gepland", values(mode, battery, sun, home, DemoDay.soc(q)))
                    .put("gemeten", values(if (miss) "wacht" else mode, real, sun * wobble, home * wobble, DemoDay.soc(if (miss) 9 else q) - (if (missed.isNotEmpty() && i > 11) 10 else 0)))
                    .put("oordeel", if (miss) "rood" else "goed").put("reden", if (miss) "Niet geladen, geen bekende reden" else JSONObject.NULL))
                if (mode == "laden") add("laden", max(0.0, battery), max(0.0, real))
                if (mode == "ontladen") add("ontladen", max(0.0, -battery), max(0.0, -real))
                add("zon", sun, sun * wobble); add("huis", home, home * wobble)
            }
            val total = JSONObject().put("n", n)
            for (k in listOf("laden", "ontladen", "zon", "huis")) total.put(k, JSONArray((sums[k] ?: DoubleArray(2)).map { r(it) }))
            fun week(pct: Int) = JSONObject().put("pct", pct).put("kant", 0).put("aantal", 0)
            return JSONObject().put("ok", true).put("dag", date.toString()).put("totaal", total)
                .put("week", JSONObject().put("dagen", 7).put("laden", week(-2)).put("ontladen", week(0)).put("zon", week(1)).put("huis", week(1)))
                .put("panelen", JSONObject().put("nu", 84).put("jaarEerder", 85)).put("kwartieren", rows)
        }
    }
}

/** Vraagt een dag op bij RESS. Alleen thuis of via VPN, en pas als iemand hem opent. */
class CourseStore(private val ress: RessStore) {
    sealed interface Result {
        data class Day(val course: Course) : Result
        data class Failed(val message: String) : Result
    }

    /** RESS kent het verloop: alleen dan staat de knop er. */
    fun known(s: RessStatus?) = ress.demo || (s?.build ?: 0) >= Course.SINCE_BUILD

    suspend fun load(date: LocalDate): Result {
        val now = System.currentTimeMillis()
        val o = if (ress.demo) Course.demo(date, now) else ress.ask(ASK, REPLY, JSONObject().put("dag", date.toString()))
            ?: return Result.Failed("RESS geeft geen antwoord. Verloop werkt alleen thuis of via VPN.")
        if (!o.optBoolean("ok", false)) return Result.Failed(o.str("fout").ifBlank { "RESS kan deze dag niet laten zien." })
        return Course.parse(o)?.let { Result.Day(it) } ?: Result.Failed("Het antwoord van RESS is onleesbaar.")
    }

    companion object {
        const val ASK = "robosoft/ress/verloop/vraag"
        const val REPLY = "robosoft/ress/verloop"
    }
}
