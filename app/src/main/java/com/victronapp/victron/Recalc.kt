package com.victronapp.victron

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** Een herberekening die loopt ([busy]) of de uitkomst ervan. [open] = false: het venster is gesloten terwijl RESS nog bezig was. */
data class Recalc(val busy: Boolean, val since: Long, val ok: Boolean = false, val title: String = "", val lines: List<String> = emptyList(), val open: Boolean = true)

/**
 * "Prijzen & blokken herberekenen": opdracht sturen en wachten op de uitkomst. RESS antwoordt pas als het klaar is, na enkele seconden tot
 * [MAX_MS]. Loopt door als het scherm dicht gaat. Een RESS tot en met build 69 antwoordt niet.
 */
class RecalcStore(private val ress: RessStore, private val scope: CoroutineScope, private val replies: Flow<Map<String, String>>) {
    private val _state = MutableStateFlow<Recalc?>(null)
    val state: StateFlow<Recalc?> = _state

    /** null = begonnen (of al bezig), anders waarom het niet kan. */
    fun start(): String? {
        if (_state.value?.busy == true) { _state.update { it?.copy(open = true) }; return null }
        val now = System.currentTimeMillis()
        if (ress.demo) {
            _state.value = Recalc(true, now)
            scope.launch { delay(1_500); finish(true, demoText()) }
            return null
        }
        var at = 0L
        val before = ress.reply()
        if (!ress.send("herbereken") { at = getLong("sentAt") }) return ress.refusal()
        if (ress.data.value.status?.reportsRecalc != true) {
            _state.value = Recalc(false, now, true, "Herberekenen is gestart", listOf("De nieuwe planning staat er zodra RESS klaar is."))
            return null
        }
        _state.value = Recalc(true, now)
        scope.launch {
            val r = withTimeoutOrNull(MAX_MS) { replies.mapNotNull { m -> m[RessStore.CMD_REPLY]?.takeIf { it != before }?.let { answer(it, at) } }.first() }
            if (r == null) finish(false, "Geen antwoord van RESS. Kijk over een paar minuten of de planning is bijgewerkt.")
            else finish(r.optBoolean("ok", false), r.optString("melding"), busy = r.optString("code") == "bezig")
        }
        return null
    }

    /** Venster dicht. Loopt het nog, dan komt het terug met de uitkomst. */
    fun close() = _state.update { s -> s?.takeIf { it.busy }?.copy(open = false) }

    private fun finish(ok: Boolean, text: String, busy: Boolean = false) {
        val now = System.currentTimeMillis()
        val time = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.of("Europe/Amsterdam")).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
        _state.value = Recalc(false, now, ok, if (ok) "Herberekend om $time" else if (busy) "RESS is al bezig" else "Herberekenen is niet gelukt", sentences(text))
    }

    companion object {
        const val MAX_MS = 100_000L
        private fun demoText(): String {
            val q = DemoDay.quarter(System.currentTimeMillis())
            return "Prijzen vandaag: 96 van 96 kwartieren. Prijzen morgen: 96 van 96 kwartieren. Eerstvolgend laden: ${if (q < 8) "" else "morgen "}02:00 – 05:00. " +
                "Eerstvolgend ontladen: ${if (q < 77) "" else "morgen "}19:15 – 20:45."
        }

        /** De uitkomst van een herberekening, ook als er het nummer van een andere opdracht in staat: gelukt met het veld "herbereken", anders met code "mislukt". */
        fun isOutcome(o: JSONObject): Boolean = !o.isNull("herbereken") || o.optString("code") == "mislukt"

        /**
         * Het antwoord als het bij deze opdracht hoort. Bij RESS build 70 staat het nummer van de laatste opdracht in het antwoord: kwam er
         * intussen een andere binnen, ook van een andere telefoon, dan is de uitkomst te herkennen met [isOutcome].
         */
        fun answer(text: String, sentAt: Long): JSONObject? = runCatching { JSONObject(text) }.getOrNull()?.takeIf {
            val at = it.optLong("sentAt")
            val recalc = it.optString("cmd") == "herbereken"
            if (recalc && at == sentAt) true else isOutcome(it) && (!recalc || at > sentAt)
        }

        /** Elke zin een eigen regel. */
        fun sentences(text: String): List<String> = text.trim().split(Regex("""(?<=[.!?]) (?=\p{Lu})""")).filter { it.isNotBlank() }
    }
}
