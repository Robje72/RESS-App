package com.victronapp.victron

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Node-RED op de Cerbo (vanaf RESS build 82). [started] null: net gestart, nog niet bekend. [closing]: het sluit zo af. */
data class NodeRed(val started: Long?, val closing: Boolean)

/** Node-RED herstarten (robosoft/ress/installatie, actie herstart). Loopt door als het venster dicht gaat. */
class RestartStore(private val ress: RessStore, private val scope: CoroutineScope) {
    sealed interface Step {
        /** Vraagt RESS wat er nu loopt, of geeft de opdracht. */
        data object Asking : Step
        data class Confirm(val running: List<String>) : Step
        /** Node-RED herstart; [slow]: het duurt langer dan normaal. */
        data class Busy(val slow: Boolean) : Step
        data object Done : Step
        /** [admin]: naam of pincode van de beheerder klopt niet. */
        data class Failed(val text: String, val admin: Boolean = false) : Step
    }

    private val _step = MutableStateFlow<Step?>(null)
    /** null = er loopt niets. */
    val step: StateFlow<Step?> = _step
    private var job: Job? = null
    private var confirmed = false

    /** Zolang Node-RED herstart, stuurt de app geen opdrachten. */
    val busy: Boolean get() = _step.value is Step.Busy

    /** Venster dicht. Is de opdracht al onderweg, dan loopt het door en komt het venster met de uitkomst terug. */
    fun clear() { if (!busy && !confirmed) { job?.cancel(); _step.value = null } }

    /** Andere Cerbo, of de demo aan of uit. */
    internal fun reset() { job?.cancel(); confirmed = false; _step.value = null }

    /** Eerste stap: RESS controleert de beheerder en zegt wat er nu loopt. Er gebeurt nog niets. */
    fun ask(admin: Pair<String, String>) = run {
        if (ress.demo) { delay(300); _step.value = Step.Confirm(demoRunning()); return@run }
        val r = send(admin, false)
        val b = r.body
        _step.value = if (b?.str("code") == "bevestig") Step.Confirm(b.optJSONArray("loopt").let { a -> (0 until (a?.length() ?: 0)).mapNotNull { a!!.optString(it).ifBlank { null } } }) else failed(r)
    }

    /** Tweede stap, na het bevestigen. */
    fun go(admin: Pair<String, String>) = run {
        if (ress.demo) { _step.value = Step.Busy(false); delay(4_000); _step.value = Step.Done; return@run }
        val before = ress.data.value.status?.nodeRed?.started
        confirmed = true
        val r = send(admin, true)
        confirmed = false
        if (r.error != null) { _step.value = failed(r); return@run }
        follow(r.body?.num("start")?.toLong() ?: before, System.currentTimeMillis())
    }

    private fun run(block: suspend () -> Unit) {
        if (busy || _step.value == Step.Asking) return
        job?.cancel(); _step.value = Step.Asking
        job = scope.launch { block() }
    }

    private suspend fun send(admin: Pair<String, String>, confirmed: Boolean) = ress.order(RessTransfer.CMD, RessTransfer.REPLY, "herstart", always = true, timeoutMs = 15_000) {
        put("beheerder", JSONObject().put("naam", admin.first).put("pincode", admin.second)); if (confirmed) put("bevestigd", true)
    }

    private fun failed(r: RessReply) = Step.Failed(r.error ?: "RESS heeft de opdracht niet uitgevoerd.", r.body?.str("code") in listOf("beheerder", "pincode", "geblokkeerd"))

    /** Klaar zodra RESS een andere starttijd meldt. Blijft het hetzelfde Node-RED, dan zet RESS [NodeRed.closing] na ongeveer 2 minuten terug. */
    private suspend fun follow(before: Long?, since: Long) {
        var closing = false
        _step.value = Step.Busy(false)
        while (true) {
            delay(1_000)
            val now = System.currentTimeMillis(); val s = ress.data.value.status; val n = s?.nodeRed
            if (n?.started != null) {
                if (n.closing) closing = true
                else if (n.started != before) { _step.value = Step.Done; return }
                else if (closing || s.heartbeat - since > STILL_MS) { _step.value = Step.Failed("Node-RED is niet herstart. Zet het via VRM of op de Cerbo zelf uit en weer aan."); return }
            }
            if (now - since > SLOW_MS) _step.value = Step.Busy(true)
            if (now - since > STOP_MS) { _step.value = Step.Failed("RESS antwoordt nog niet. Kijk in VRM of op de Cerbo zelf of Node-RED aan staat."); return }
        }
    }

    private fun demoRunning() = if (ress.data.value.status?.mode == "laden") listOf("De accu laadt nu. Dat gaat door, maar RESS grijpt tijdens de herstart niet in.") else emptyList()

    companion object {
        /** RESS geeft het na 2 minuten op; iets langer wachten voorkomt een te vroege melding. */
        const val STILL_MS = 150_000L
        const val SLOW_MS = 5 * 60_000L
        const val STOP_MS = 15 * 60_000L
    }
}
