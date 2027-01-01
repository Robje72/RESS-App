package com.victronapp.victron

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Een waarschuwing van RESS (vanaf build 80). [end] null = het speelt nog. [details]: regels met uitleg; leeg bij een soort die de app niet kent. */
data class RessWarning(
    val id: String, val kind: String, val title: String, val text: String, val begin: Long, val end: Long?, val adminOnly: Boolean,
    val missed: Int, val details: List<Pair<String, String>>, /** Korte regel voor op de pagina Status. */ val short: String,
) {
    val day: LocalDate get() = Instant.ofEpochMilli(begin).atZone(Course.ZONE).toLocalDate()
    /** Gaat er daarna nog een kwartier mis, dan is de melding weer nieuw, net als op het dashboard. */
    val mark: String get() = "$id|$missed"
    val planning: Boolean get() = kind == PLANNING

    companion object { const val PLANNING = "planning" }
}

data class RessWarnings(val at: Long, /** De laatste controle. */ val checked: Long?, val on: Boolean, val items: List<RessWarning>) {
    /** RESS controleert de planning niet (meer): een oude melding zegt dan niets over nu. */
    fun stale(now: Long) = now - at > STALE_MS || on && checked != null && now - checked > STALE_MS

    fun open(now: Long, admin: Boolean) = if (!on || stale(now)) emptyList() else items.filter { it.end == null && (admin || !it.adminOnly) }

    companion object {
        const val TOPIC = "robosoft/ress/waarschuwingen"
        const val STALE_MS = 30 * 60_000L
        private val HM = DateTimeFormatter.ofPattern("HH:mm")
        private fun hm(ms: Long) = Instant.ofEpochMilli(ms).atZone(Course.ZONE).format(HM)
        private fun n(v: Double) = (Math.round(v * 100) / 100.0).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString().replace('.', ',') }

        /** null = geen of een onleesbaar bericht. */
        fun parse(text: String?): RessWarnings? = runCatching {
            val o = JSONObject(text!!)
            RessWarnings(o.getLong("ts"), o.num("controleTs")?.toLong(), o.optBoolean("aan", true), o.optJSONArray("items").items().filter { it.str("id").isNotBlank() && it.str("titel").isNotBlank() }.map { w ->
                val kind = w.str("soort"); val begin = w.optLong("begin"); val g = w.optJSONObject("gegevens").takeIf { kind == RessWarning.PLANNING }
                val kwh = g?.num("kwh"); val plan = g?.num("kwhGepland"); val until = g?.num("tot")?.toLong(); val missed = g?.optInt("gemist") ?: 0
                val reason = if (g?.num("reden") == 9.0) "Geen goede SoC van de accu" else "Geen bekende reden"
                val energy = if (kwh != null && plan != null) "${n(kwh)} van ${n(plan)} kWh" else null
                RessWarning(
                    w.str("id"), kind, w.str("titel"),
                    // De tijden en de energie staan al bij de uitleg
                    if (g == null) w.str("tekst") else w.str("tekst").substringBefore(" ${hm(begin)} tot "), begin, w.num("eind")?.toLong(), w.str("voor") == "beheerder", missed,
                    if (g == null) emptyList() else listOfNotNull(
                        until?.let { "Ging mis" to "${hm(begin)} tot ${hm(it)} ($missed ${if (missed == 1) "kwartier" else "kwartieren"})" },
                        energy?.let { "Energie" to "$it gepland" },
                        g.num("soc")?.let { s -> "Accu (SoC)" to "${Math.round(s)}%" + (g.num("socGepland")?.let { ", gepland ${Math.round(it)}%" } ?: "") },
                        "Reden" to reason,
                    ),
                    if (g == null) w.str("tekst") else listOfNotNull("Sinds ${hm(begin)}", energy, reason.replaceFirstChar { it.lowercase() }).joinToString(" · "),
                )
            })
        }.getOrNull()
    }
}
