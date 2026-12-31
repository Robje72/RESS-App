package com.victronapp.victron

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Verwachting voor één uur in kWh. [soc] is de accustand aan het einde van het uur. */
data class ForecastHour(
    val start: Long, val consumption: Double, val solar: Double, val batteryIn: Double, val batteryOut: Double,
    val gridIn: Double, val gridOut: Double, val soc: Double?,
    /** Naar de auto, volgens een gestarte planning (vanaf RESS build 74); null = niets gepland of niet gestuurd. */
    val ev: Double? = null,
) {
    val gridNet get() = gridIn - gridOut
}

/**
 * Verwachting die RESS berekent voor Statistieken, van het lopende uur tot het einde van morgen:
 * zon uit de zonvoorspelling, verbruik gemiddeld over de laatste 7 dagen en de accu volgens de planning.
 * Het lopende uur bevat alleen de rest vanaf [ts].
 */
data class EnergyForecast(
    val ts: Long,
    val socNow: Double?,
    val hours: List<ForecastHour>,
    /** Zijn de tarieven van morgen bekend? Zo niet, dan zegt [tomorrowText] waarom. */
    val tomorrowOk: Boolean,
    val tomorrowText: String,
    val notes: List<String>,
    /** false = geen zonvoorspelling: de zon is dan onbekend, niet nul. */
    val hasSun: Boolean = true,
    /** false = nog geen eigen metingen van het verbruik: het verbruik is dan onbekend, niet nul. */
    val hasUse: Boolean = true,
    /** Zin over het geplande laden van de auto; null = niets gepland. */
    val carToday: String? = null, val carTomorrow: String? = null,
    /** Stand van de planning voor morgen (vanaf RESS build 78): klaar, geen, maken of wacht; null = niet gestuurd of de accustand is onbekend. */
    val planTomorrow: String? = null,
) {
    /** RESS stuurt elk kwartier. Ouder dan dit (bijvoorbeeld onderweg via VRM) is het de laatst ontvangen verwachting. */
    fun stale(now: Long) = now - ts > STALE_MS

    /**
     * Verwachting van vandaag vanaf nu; leeg als het bericht van een andere dag is. Is het bericht ouder, dan zonder het lopende uur:
     * de rest daarvan klopt dan niet meer.
     */
    fun today(now: Long): List<ForecastHour> =
        if (dayOf(ts) != dayOf(now)) emptyList() else hours.filter { if (stale(now)) it.start > now else it.start + HOUR > now }

    /** RESS maakt de planning voor morgen nog: laden en ontladen zijn dan onbekend. Een oudere RESS (t/m build 77) zegt dat alleen in de meldingen. */
    val planning get() = planTomorrow?.let { it == "maken" || it == "wacht" } ?: notes.any { "planning voor morgen wordt nog gemaakt" in it }

    fun tomorrow(now: Long): List<ForecastHour> = day(dayOf(now).plusDays(1))

    private fun day(d: LocalDate) = hours.filter { dayOf(it.start) == d }

    /** Waarom de knop Morgen dicht is; null = open. */
    fun tomorrowClosed(now: Long): String? = when {
        dayOf(ts) != dayOf(now) -> "De app heeft nog geen verwachting van vandaag. Die komt binnen zodra je thuis of via VPN verbonden bent."
        !tomorrowOk -> tomorrowText.ifBlank { "De tarieven voor morgen zijn nog niet bekend." }
        tomorrow(now).isEmpty() -> "Er is nog geen verwachting voor morgen."
        else -> null
    }

    companion object {
        const val TOPIC = "robosoft/ress/statistieken/verwachting"
        const val HOUR = 3_600_000L
        private const val STALE_MS = 20 * 60_000L
        private val zone = ZoneId.of("Europe/Amsterdam")
        fun dayOf(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()

        /** null = onleesbaar bericht. */
        fun parse(text: String?): EnergyForecast? = runCatching {
            val o = JSONObject(text ?: return null)
            fun JSONObject.num(k: String) = (opt(k) as? Number)?.toDouble()
            fun <T> JSONArray?.list(f: (JSONArray, Int) -> T?): List<T> = this?.let { a -> (0 until a.length()).mapNotNull { f(a, it) } }.orEmpty()
            val m = o.optJSONObject("morgen")
            fun car(k: String) = o.optJSONObject("laadpaal")?.optJSONObject(k)?.let { if (it.isNull("tekst")) null else it.optString("tekst").ifBlank { null } }
            EnergyForecast(
                ts = o.getLong("ts"),
                socNow = o.num("socNu"),
                hours = o.optJSONArray("uren").list { a, i -> a.optJSONObject(i) }.map { h ->
                    fun k(n: String) = h.num(n) ?: 0.0
                    ForecastHour(h.getLong("t"), k("c"), k("s"), k("bi"), k("bo"), k("gi"), k("go"), h.num("soc"), h.num("ev")?.takeIf { it > 0.005 })
                }.sortedBy { it.start },
                tomorrowOk = m?.optBoolean("ok", false) ?: false,
                tomorrowText = if (m == null || m.isNull("tekst")) "" else m.optString("tekst"),
                notes = o.optJSONArray("let").list { a, i -> a.optString(i).ifBlank { null } },
                hasSun = o.optBoolean("metZon", true), hasUse = o.optBoolean("metVerbruik", true),
                carToday = car("vandaag"), carTomorrow = car("morgen"),
                planTomorrow = if (o.isNull("planMorgen")) null else o.optString("planMorgen").ifBlank { null },
            )
        }.getOrNull()

        /** Voorbeeld voor de Demo. */
        fun demo(now: Long): EnergyForecast {
            val q0 = DemoDay.quarter(now)
            val hours = listOf(0, 1).flatMap { d ->
                (0 until 24).filter { d > 0 || it * 4 + 3 >= q0 }.map { h ->
                    val qs = (h * 4 until h * 4 + 4).filter { d > 0 || it >= q0 }
                    fun sum(f: (Int) -> Double) = qs.sumOf(f) / 4_000
                    ForecastHour(DemoDay.start(dayOf(now).plusDays(d.toLong())) + h * HOUR, sum(DemoDay::home), sum(DemoDay::sun),
                        sum { maxOf(0.0, DemoDay.battery(it)) }, sum { maxOf(0.0, -DemoDay.battery(it)) },
                        sum { maxOf(0.0, DemoDay.grid(it)) }, sum { maxOf(0.0, -DemoDay.grid(it)) }, DemoDay.soc(h * 4 + 3))
                }
            }
            return EnergyForecast(now, DemoDay.socNow(now), hours, true, "", emptyList(), planTomorrow = "klaar")
        }
    }
}
