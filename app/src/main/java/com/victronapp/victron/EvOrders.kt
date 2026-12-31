package com.victronapp.victron

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Terugmelding na een klik op de laadpaal. [error] null = nog bezig. */
data class EvOrder(val error: String?)

/**
 * Bediening van de laadpaal die laat zien dat een klik is aangekomen: bezig tot de Cerbo de nieuwe waarde terugmeldt, anders na
 * [WAIT_MS] waarom er niets gebeurde. Een nieuwe klik gaat voor op de melding van de vorige.
 */
class EvOrders(private val scope: CoroutineScope, private val values: StateFlow<Map<String, Any?>>, private val write: suspend (String, Any) -> Unit) {
    private val _state = MutableStateFlow<EvOrder?>(null)
    val state: StateFlow<EvOrder?> = _state
    private var job: Job? = null
    /** Versturen gaat altijd door, ook als er intussen een nieuwe klik is; alleen de laatste klik bepaalt de melding. */
    private var last = 0

    @Synchronized
    fun send(path: String, value: Any) {
        val nr = ++last
        job?.cancel()
        _state.value = EvOrder(null)
        val sent = scope.launch {
            val e = try { write(path, value); null } catch (e: CancellationException) { throw e } catch (e: Throwable) { e.message ?: e.javaClass.simpleName }
            if (e != null) fail(nr, "Mislukt: $e")
        }
        job = scope.launch {
            val start = System.currentTimeMillis()
            sent.join()
            if (_state.value?.error != null) return@launch
            val ok = withTimeoutOrNull(WAIT_MS) { values.first { same(it[path], value) } } != null
            if (!ok) return@launch fail(nr, "De laadpaal heeft dit niet bevestigd. Kijk of het gelukt is en probeer het anders opnieuw.")
            delay((SHOW_MS - (System.currentTimeMillis() - start)).coerceAtLeast(0))
            finish(nr, null)
        }
    }

    private fun fail(nr: Int, text: String) {
        finish(nr, EvOrder(text))
        scope.launch { delay(ERROR_MS); finish(nr, null) }
    }

    @Synchronized
    private fun finish(nr: Int, s: EvOrder?) { if (nr == last) _state.value = s }

    companion object {
        const val WAIT_MS = 8_000L
        /** Kort genoeg om niet te storen, lang genoeg om te zien. */
        const val SHOW_MS = 700L
        const val ERROR_MS = 8_000L

        fun same(a: Any?, b: Any): Boolean {
            val x = (a as? Number)?.toDouble() ?: a?.toString()?.toDoubleOrNull()
            val y = (b as? Number)?.toDouble() ?: b.toString().toDoubleOrNull()
            return if (x != null && y != null) Math.abs(x - y) < 0.01 else a == b
        }
    }
}
