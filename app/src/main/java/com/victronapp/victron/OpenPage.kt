package com.victronapp.victron

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Meldt RESS welke pagina in de app open staat. RESS stuurt de berichten van die pagina dan op het tempo dat op het dashboard is
 * ingesteld (Instellingen > 8. Dataverbruik); de tijden zelf zijn alleen daar te wijzigen. Oudere RESS-versies negeren de melding.
 * Alleen thuis of via VPN ([direct]).
 */
class OpenPage(
    scope: CoroutineScope,
    private val device: String,
    direct: Flow<Boolean>,
    private val settleMs: Long = SETTLE_MS,
    private val repeatMs: Long = REPEAT_MS,
    private val publish: suspend (String) -> Unit,
) {
    /** Pagina op het scherm, met de namen van RESS; null = geen, of een pagina zonder gegevens van RESS. */
    val page = MutableStateFlow<String?>(null)
    /** De app is in beeld. */
    val visible = MutableStateFlow(false)
    private var reported = false

    init {
        scope.launch {
            combine(page, visible, direct) { p, v, d -> Triple(p.takeIf { v }, v, d) }.distinctUntilChanged().collectLatest { (p, v, d) ->
                if (!d) { reported = false; return@collectLatest }
                // Tijdens vegen wisselt de pagina kort; naar de achtergrond meteen melden, want Android kan de app stilzetten
                if (v) delay(settleMs)
                if (p == null) { if (reported && send(null)) reported = false; return@collectLatest }
                while (true) { if (send(p)) reported = true; delay(repeatMs) }
            }
        }
    }

    private suspend fun send(p: String?): Boolean = try {
        publish(JSONObject().put("v", 1).put("toestel", device).put("pagina", p ?: JSONObject.NULL).put("ts", System.currentTimeMillis()).toString())
        true
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { false }

    companion object {
        const val TOPIC = "robosoft/ress/app/open"
        private const val SETTLE_MS = 400L
        private const val REPEAT_MS = 60_000L
    }
}
