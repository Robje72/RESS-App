package com.victronapp.victron

import com.victronapp.VictronApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Prognose naast de accu, zoals in de RESS-flow (Dashboard 4.0, build 51):
 * - wachten:  wanneer de Min SoC bereikt wordt bij het huidige verbruik
 * - ontladen: wanneer de Min SoC bij ontladen bereikt wordt
 * - laden:    wanneer de doel-SoC van het laadblok (of de Max SoC bij laden) bereikt wordt
 * Gemiddeld accuvermogen van de laatste 5 minuten. Na het openen van de app staat er na 5 seconden een eerste schatting
 * (verfijnd na 1 minuut), na een standwissel na 1 minuut. Daarna eens per 5 minuten, of meteen bij verversen. Alleen als RESS stuurt (niet bij DESS).
 */
class AccuForecast(private val app: VictronApp, scope: CoroutineScope) {
    data class Forecast(val text: String? = null, val updated: Long = 0)

    private val _state = MutableStateFlow(Forecast())
    val state: StateFlow<Forecast> = _state

    private val zone = ZoneId.of("Europe/Amsterdam")
    private val samples = ArrayDeque<Pair<Long, Double>>()
    private var kind: String? = null
    private var kindStart = 0L
    private var lastCalc = 0L
    /** Voorlopige schatting kort na het openen van de app; na 1 minuut opnieuw rekenen. */
    private var early = false
    private var opened = true

    init {
        scope.launch { app.connection.values.collect { onValues(it) } }
    }

    /** Demo open of dicht: opnieuw beginnen. */
    fun reset() = synchronized(this) { kind = null; opened = true; lastCalc = 0; early = false; samples.clear(); _state.value = Forecast() }

    /** Verversen (omlaag trekken): meteen opnieuw rekenen. */
    fun refreshNow() = synchronized(this) { compute(System.currentTimeMillis()) }

    private fun onValues(values: Map<String, Any?>) = synchronized(this) {
        val now = System.currentTimeMillis()
        val k = currentKind()
        if (k != kind) {
            opened = kind == null
            kind = k; kindStart = now; lastCalc = 0; early = false; samples.clear(); _state.value = Forecast()
        }
        VictronState(values).batteryPower?.let { samples.addLast(now to it) }
        while (samples.isNotEmpty() && now - samples.first().first > 5 * 60_000L) samples.removeFirst()
        val measured = samples.firstOrNull()?.let { now - it.first } ?: return
        when {
            lastCalc == 0L && opened && measured >= FIRST_MS -> { compute(now); early = true }
            (lastCalc == 0L || early) && now - kindStart >= SETTLE_MS && measured >= SETTLE_MS -> compute(now)
            lastCalc > 0 && now - lastCalc >= REPEAT_MS -> compute(now)
        }
    }

    private fun currentKind(): String? {
        val s = app.ress.data.value.status ?: return null
        if (s.off != null || s.dess || s.mode.isBlank() || s.modeText.contains("nalad", ignoreCase = true)) return null
        val m = s.mode.lowercase().let { if (it == "handmatig") s.manual?.stand.orEmpty().lowercase() else it }
        return when {
            m.startsWith("laden") -> "laden"
            m == "ontladen" -> "ontladen"
            else -> "wacht"
        }
    }

    private fun num(v: Any?): Double? = (v as? Number)?.toDouble() ?: (v as? String)?.replace(',', '.')?.toDoubleOrNull()

    private fun compute(now: Long) {
        lastCalc = now; early = false
        val k = kind ?: run { _state.value = Forecast(); return }
        val data = app.ress.data.value
        val s = data.status ?: run { _state.value = Forecast(); return }
        val soc = s.soc ?: VictronState(app.connection.values.value).soc ?: run { _state.value = Forecast(); return }
        val capSet = num(data.settings["capaciteit"]) ?: 32.0
        if (capSet <= 0) { _state.value = Forecast(); return }
        val cap = s.kwhMeasured ?: capSet
        var target = s.minSoc ?: run { _state.value = Forecast(); return }
        if (k == "laden") {
            target = (num(data.settings["maxSoc"]) ?: 100.0).coerceIn(20.0, 100.0)
            if (s.mode.lowercase() != "handmatig") {
                val today = LocalDate.now(zone)
                val t = LocalTime.now(zone)
                fun lt(x: String) = runCatching { LocalTime.parse(x) }.getOrNull()
                data.days.find { it.date == today }?.cycles?.mapNotNull { it.charge }?.firstOrNull { b ->
                    val from = lt(b.from); val to = lt(b.to)
                    from != null && to != null && !t.isBefore(from) && (t.isBefore(to) || to == LocalTime.MIDNIGHT)
                }?.value?.takeIf { it > 0 }?.let { target = minOf(target, it) }
            }
        }
        val avg = if (samples.isEmpty()) 0.0 else samples.sumOf { it.second } / samples.size
        val rest = if (k == "laden") cap * (target - soc) / 100 else cap * (soc - target) / 100
        val rightWay = if (k == "laden") avg > 50 else avg < -50
        if (!rightWay || rest <= 0) { _state.value = Forecast(null, now); return }
        val at = Instant.ofEpochMilli(now + (rest / (kotlin.math.abs(avg) / 1000) * 3_600_000).toLong()).atZone(zone)
        val p = Math.round(target).toString()
        val whenText = at.format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"))
        val text = when (k) {
            "laden" -> "Met dit laadvermogen wordt $p% bereikt om ongeveer $whenText uur"
            "ontladen" -> "Met dit ontlaadvermogen wordt Min SoC $p% bereikt om ongeveer $whenText uur"
            else -> "Met dit verbruik wordt Min SoC $p% bereikt om ongeveer $whenText uur"
        }
        _state.value = Forecast(text, now)
    }

    private companion object {
        const val FIRST_MS = 5_000L
        const val SETTLE_MS = 60_000L
        const val REPEAT_MS = 5 * 60_000L
    }
}
