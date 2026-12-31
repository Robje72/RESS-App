package com.victronapp.timer

import android.content.Context
import com.victronapp.VictronApp
import com.victronapp.victron.ConnState
import com.victronapp.victron.ConnectionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Laatst bekende toestand van de timer-flow op de Cerbo. */
data class CerboTimerState(
    val timer: EvTimer,
    /** Laatste levensteken van de flow (ms). */
    val heartbeat: Long,
    /** Moment waarop de flow de planning heeft opgeslagen (ms). */
    val savedAt: Long,
    /** sentAt van de laatste planning die de flow heeft opgeslagen (bevestiging). */
    val ack: Long = 0,
    /** De auto laadt na 100% door om de cellen te balanceren, hoogstens tot dit moment (vanaf RESS build 75). */
    val extendUntil: Long? = null,
)

/** LIVE: thuis via wifi. VRM: onderweg, alleen lezen. UNREACHABLE: thuis maar flow antwoordt niet. OFFLINE: geen verbinding. RESTORING: wordt stil hersteld. */
enum class CerboLink { LIVE, VRM, UNREACHABLE, OFFLINE, RESTORING }

/** Bevestiging van de laatst verstuurde planning. */
enum class CerboAck { CONFIRMED, PENDING, FAILED }

/**
 * Timer op de Cerbo. Die hoort bij RESS (groep Laadtimer in Node-RED); eerder was het een losse flow.
 * De app stuurt de planning naar robosoft/evtimer/set; de flow publiceert (retained) robosoft/evtimer/state.
 * Alleen lokaal (wifi): de VRM-broker geeft eigen topics niet door. Onderweg toont de app de laatst bekende planning.
 */
class CerboTimer(context: Context, private val scope: CoroutineScope, private val conn: ConnectionManager) {
    private val prefs = context.getSharedPreferences("cerbotimer", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(parse(prefs.getString("state", null)))
    val state: StateFlow<CerboTimerState?> = _state

    init {
        scope.launch {
            conn.mqtt.extra.collect { m ->
                val text = m[STATE_TOPIC] ?: return@collect
                val s = parse(text) ?: return@collect
                if (s != _state.value) {
                    _state.value = s
                    prefs.edit().putString("state", text).apply()
                }
            }
        }
    }

    /** Groen: thuis en de flow leeft. Grijs: onderweg (VRM) of geen verbinding. Rood: thuis maar de flow antwoordt niet. */
    fun link(now: Long): CerboLink {
        if (conn.state.value is ConnState.Restoring) return CerboLink.RESTORING
        val connected = conn.state.value is ConnState.Connected
        if (!connected) return CerboLink.OFFLINE
        val local = conn.mqtt.isLocal
        if (!local) return CerboLink.VRM
        val hb = _state.value?.heartbeat ?: 0
        return if (now - hb <= ALIVE_MS) CerboLink.LIVE else CerboLink.UNREACHABLE
    }

    /** sentAt van de laatst verstuurde planning; 0 = niets onbevestigd. */
    private val _sent = MutableStateFlow(prefs.getLong("sent", 0))
    val sent: StateFlow<Long> = _sent

    fun ack(now: Long): CerboAck {
        val s = _sent.value
        val a = _state.value?.ack ?: 0
        return when {
            s == 0L || a >= s -> CerboAck.CONFIRMED
            now - s > ACK_MS -> CerboAck.FAILED
            else -> CerboAck.PENDING
        }
    }

    fun send(t: EvTimer, portalId: String) {
        _state.value = _state.value?.copy(timer = t) ?: CerboTimerState(t, 0, 0)
        val sentAt = System.currentTimeMillis()
        _sent.value = sentAt
        prefs.edit().putLong("sent", sentAt).apply()
        scope.launch {
            runCatching {
                val payload = JSONObject().put("portal", portalId).put("sentAt", sentAt)
                    .put("timer", JSONObject(t.toJson())).toString()
                conn.mqtt.publish(SET_TOPIC, payload)
            }
        }
    }

    companion object {
        const val SET_TOPIC = "robosoft/evtimer/set"
        const val STATE_TOPIC = "robosoft/evtimer/state"
        /** De flow publiceert elke 30 seconden; na 90 seconden stilte geldt hij als niet bereikbaar. */
        const val ALIVE_MS = 90_000L
        /** Zonder bevestiging binnen 30 seconden geldt opslaan als mislukt. */
        const val ACK_MS = 30_000L

        fun parse(text: String?): CerboTimerState? = runCatching {
            val o = JSONObject(text!!)
            CerboTimerState(EvTimer.fromJson(o.getJSONObject("timer").toString()), o.optLong("heartbeat"), o.optLong("savedAt"), o.optLong("ack"),
                o.optJSONObject("doorladen")?.optLong("tot")?.takeIf { it > 0 })
        }.getOrNull()
    }
}

/** Timer aanzetten: tijden in het verleden schuiven naar het volgende kwartier, voortgang wordt gewist. */
internal fun fresh(t: EvTimer, goal: Long? = null): EvTimer {
    val now = System.currentTimeMillis()
    var start = t.plannedStart; var stop = t.plannedStop
    // Met een autoprofiel en de accu bij aanvang (Slim laden) volgt de duur uit het doel
    val d = goal ?: (stop - start).takeIf { it >= EvTimer.QUARTER_MS } ?: (2 * 3_600_000L)
    if (t.stopOnly) {
        start = now
        if (stop <= now) stop = EvTimer.nextQuarter(now) + d - EvTimer.QUARTER_MS
    } else {
        if (start < now) start = EvTimer.nextQuarter(now)
        if (stop <= start) stop = start + d
    }
    return t.copy(
        enabled = true, plannedStart = start, plannedStop = stop, actualStart = null, startAttempts = 0,
        actualStop = null, stopAttempts = 0, nextRetry = null, lastError = null, startSkipped = false, waitingForCar = false,
    )
}

/**
 * De timer die de app toont en bedient: op de telefoon, of op de Cerbo als die optie aan staat.
 */
class ActiveTimer(private val app: VictronApp, scope: CoroutineScope) {
    val cerbo = CerboTimer(app, scope, app.connection)

    val onCerbo get() = app.repo.config.value.connection.cerboTimer && !app.repo.isDemo

    /** Timer van de demo: alleen in het geheugen, los van de timers op de telefoon en de Cerbo. null = geen demo. */
    private val demo = MutableStateFlow<EvTimer?>(null)
    fun setDemo(on: Boolean) { demo.value = if (on) EvTimer(mode = 0) else null }

    /**
     * Gekozen op deze telefoon, maar nog niet gestart. Zoals op het dashboard (vanaf RESS build 71) wordt een planning pas bij Start timer
     * opgeslagen; tot die tijd staat hij alleen in het geheugen en hij vervalt bij het verlaten van de pagina Laadpaal, zie [leave].
     */
    private val draft = MutableStateFlow<EvTimer?>(null)

    private fun saved(): EvTimer = if (onCerbo) cerbo.state.value?.timer ?: EvTimer() else app.timer.timer.value

    /** Een lopende timer gaat voor. Een opgeslagen planning die niet gestart is (van een oudere app) telt niet meer mee. */
    private fun shown(saved: EvTimer, d: EvTimer?): EvTimer = when {
        saved.enabled && !saved.finished -> saved
        d != null -> d
        saved.enabled -> saved
        else -> EvTimer(mode = 0)
    }

    val timer: StateFlow<EvTimer> = combine(app.timer.timer, cerbo.state, app.repo.config, demo, draft) { local, c, cfg, d, own ->
        d ?: shown(if (cfg.connection.cerboTimer) c?.timer ?: EvTimer() else local, own)
    }.stateIn(scope, SharingStarted.Eagerly, shown(app.timer.timer.value, null))

    /** Pagina Laadpaal verlaten: keuzes die niet gestart zijn vervallen. */
    fun leave() {
        demo.value?.let { if (!it.enabled) demo.value = EvTimer(mode = 0) }
        draft.value = null
    }

    init {
        // Gaat RESS uit, dan gaat ook een timer op de telefoon uit. De timer op de Cerbo zet RESS zelf uit.
        scope.launch {
            app.ress.data.collect { d ->
                val off = d.status?.takeIf { System.currentTimeMillis() - it.heartbeat <= com.victronapp.victron.RessStore.ALIVE_MS }?.off
                if (off != null && !app.repo.isDemo) app.timer.timer.value.let { t -> if (TimerRunner.cancelled(t, off) != t) app.timer.update { TimerRunner.cancelled(it, off) } }
            }
        }
    }

    /** Mag de gebruiker nu wijzigen? Op de Cerbo alleen als die thuis bereikbaar is. */
    fun editable(now: Long) = !onCerbo || cerbo.link(now) == CerboLink.LIVE

    fun update(f: (EvTimer) -> EvTimer) {
        if (app.repo.isDemo) { demo.value?.let { demo.value = f(it) }; return }
        val saved = saved(); val cur = shown(saved, draft.value); val next = f(cur)
        val runs = saved.enabled && !saved.finished; val starts = next.enabled && !next.finished
        // Zolang RESS uit staat of nog niet is ingesteld gaat er geen timer aan
        if (app.ress.off() != null && !runs && starts) return
        if (onCerbo && cerbo.link(System.currentTimeMillis()) != CerboLink.LIVE) return
        // Nog niet gestart: alleen onthouden. Een afgelopen timer op Uit zetten, of wissen wat er staat, gaat wel naar de opslag.
        val clears = next.planMode == 0 && (saved.enabled || next.plannedStop == 0L && saved.plannedStop > 0)
        if (!runs && !starts && !clears) {
            draft.value = next.copy(enabled = false, actualStart = null, actualStop = null, startAttempts = 0, stopAttempts = 0, startSkipped = false, waitingForCar = false, nextRetry = null, lastError = null)
            return
        }
        // Na Stop timer blijft de planning op deze pagina staan
        if (!next.enabled) draft.value = next.takeIf { it.planMode != 0 }
        if (onCerbo) cerbo.send(next, app.connection.mqtt.portalId ?: app.repo.config.value.connection.portalId) else app.timer.update { next }
        if (next.enabled) draft.value = null
    }

    /** Van Slim laden naar een andere stand, of andersom. RESS onthoudt een stand die niet gestart is niet op de Cerbo (vanaf build 71): dat doet de app zelf. */
    fun choose(mode: Int, goal: Long? = null) {
        if (mode == 0 && !app.repo.isDemo && shown(saved(), draft.value).planMode == 0) return
        update { if (mode == 0) it.copy(enabled = false, nextRetry = null, mode = 0) else fresh(it.copy(stopOnly = mode == 2), goal).copy(enabled = false, mode = mode) }
    }

    /** Start/stop, nog niet gestart: de stoptijd volgt uit de auto, de aanvang en het doel ([goal] = laadduur). */
    fun followGoal(goal: Long) {
        val t = timer.value
        if (t.planMode != 1 || t.stopOnly || t.plannedStop <= 0 || t.enabled && !t.finished) return
        val stop = maxOf(t.plannedStart, System.currentTimeMillis() / EvTimer.QUARTER_MS * EvTimer.QUARTER_MS) + goal
        if (stop != t.plannedStop) update { it.copy(plannedStop = stop, proposal = null) }
    }

    fun reload() { if (!onCerbo && !app.repo.isDemo) app.timer.reload() }

    /** Optie aan/uit: de telefoon-timer gaat uit zodat er nooit twee timers tegelijk schakelen. */
    fun setOnCerbo(on: Boolean) {
        if (app.repo.isDemo) { app.repo.update { it.copy(connection = it.connection.copy(cerboTimer = on)) }; return }
        draft.value = null
        app.timer.update { it.copy(enabled = false, nextRetry = null) }
        app.repo.update { it.copy(connection = it.connection.copy(cerboTimer = on)) }
        TimerScheduler.schedule(app, app.timer.timer.value)
    }
}
