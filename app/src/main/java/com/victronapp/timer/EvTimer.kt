package com.victronapp.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.victronapp.VictronApp
import com.victronapp.victron.ConnectionManager
import com.victronapp.victron.VictronCommands
import com.victronapp.victron.VictronMqtt
import com.victronapp.victron.VictronState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Laadpaaltimer. De telefoon voert start en stop zelf uit (via een wekker van Android);
 * lukt dat niet, dan wordt het elke 5 minuten opnieuw geprobeerd tot het lukt.
 */
data class EvTimer(
    val enabled: Boolean = false,
    val stopOnly: Boolean = false,
    val plannedStart: Long = 0,
    val plannedStop: Long = 0,
    val keepDuration: Boolean = true,
    val actualStart: Long? = null,
    val startAttempts: Int = 0,
    val actualStop: Long? = null,
    val stopAttempts: Int = 0,
    val nextRetry: Long? = null,
    val lastError: String? = null,
    /** Start kwam niet meer op tijd (vóór de stoptijd): niets gestart. */
    val startSkipped: Boolean = false,
    /** Op de starttijd was de auto niet aangesloten: elke 5 minuten opnieuw kijken. */
    val waitingForCar: Boolean = false,
    /** Gekozen laadvoorstel, als regel in het Timer-blok; vervalt bij handmatig wijzigen van de tijden. */
    val proposal: String? = null,
    /** Gekozen stand: 0 Uit, 1 Start/stop, 2 Stop. enabled = timer geactiveerd met "Start timer". Leeg = oude planning. */
    val mode: Int? = null,
) {
    /** Stand voor de knoppen; oude planningen zonder mode: aan = Start/stop of Stop. */
    val planMode get() = mode ?: if (enabled) (if (stopOnly) 2 else 1) else 0

    val duration get() = (plannedStop - plannedStart).coerceAtLeast(0)
    val startDone get() = stopOnly || actualStart != null
    val finished get() = actualStop != null || startSkipped

    /** Stoptijd, met "laadduur aanhouden" schuift die mee met een latere start. */
    val effectiveStop: Long
        get() {
            val st = actualStart
            return if (!stopOnly && keepDuration && st != null && st > plannedStart) st + duration else plannedStop
        }

    /** Is er al iets uitgevoerd of geprobeerd? Dan toont de app de voortgang i.p.v. de instelknoppen. */
    val inProgress get() = enabled && !finished && (actualStart != null || startAttempts > 0 || stopAttempts > 0 || waitingForCar || (stopOnly && System.currentTimeMillis() >= plannedStart))

    /** Venster dat in DESS oranje wordt getoond (van, tot) in ms. */
    fun window(now: Long): Pair<Long, Long>? {
        if (!enabled || startSkipped) return null
        val from = actualStart ?: if (stopOnly) maxOf(now, plannedStart) else maxOf(plannedStart, if (startAttempts > 0 || waitingForCar) now else plannedStart)
        val to = actualStop ?: effectiveStop
        return if (to > from) from to to else null
    }

    fun toJson(): String = JSONObject().apply {
        put("enabled", enabled); put("stopOnly", stopOnly); put("plannedStart", plannedStart); put("plannedStop", plannedStop)
        put("keepDuration", keepDuration); actualStart?.let { put("actualStart", it) }; put("startAttempts", startAttempts)
        actualStop?.let { put("actualStop", it) }; put("stopAttempts", stopAttempts); nextRetry?.let { put("nextRetry", it) }
        lastError?.let { put("lastError", it) }; put("startSkipped", startSkipped); put("waitingForCar", waitingForCar)
        proposal?.let { put("proposal", it) }; mode?.let { put("mode", it) }
    }.toString()

    companion object {
        fun fromJson(s: String?): EvTimer {
            if (s.isNullOrBlank()) return EvTimer()
            return runCatching {
                val o = JSONObject(s)
                // null-velden van de Cerbo-flow (bijv. "nextRetry": null) zijn gewoon leeg
                fun lng(k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k) else null
                fun str(k: String) = if (o.has(k) && !o.isNull(k)) o.optString(k).ifBlank { null } else null
                EvTimer(
                    enabled = o.optBoolean("enabled"), stopOnly = o.optBoolean("stopOnly"),
                    plannedStart = o.optLong("plannedStart"), plannedStop = o.optLong("plannedStop"),
                    keepDuration = o.optBoolean("keepDuration", true), actualStart = lng("actualStart"),
                    startAttempts = o.optInt("startAttempts"), actualStop = lng("actualStop"), stopAttempts = o.optInt("stopAttempts"),
                    nextRetry = lng("nextRetry"), lastError = str("lastError"),
                    startSkipped = o.optBoolean("startSkipped"), waitingForCar = o.optBoolean("waitingForCar"),
                    proposal = str("proposal"), mode = if (o.has("mode") && !o.isNull("mode")) o.optInt("mode") else null,
                )
            }.getOrDefault(EvTimer())
        }

        const val RETRY_MS = 5 * 60_000L
        const val QUARTER_MS = 15 * 60_000L

        fun nextQuarter(now: Long): Long = (now / QUARTER_MS + 1) * QUARTER_MS
    }
}

class EvTimerStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("evtimer", Context.MODE_PRIVATE)
    private val _timer = MutableStateFlow(EvTimer.fromJson(prefs.getString("timer", null)))
    val timer: StateFlow<EvTimer> = _timer

    @Synchronized
    fun update(f: (EvTimer) -> EvTimer) {
        val next = f(_timer.value)
        _timer.value = next
        prefs.edit().putString("timer", next.toJson()).commit()
        TimerScheduler.schedule(context, next)
    }

    /** Opnieuw inlezen (de wekker kan in een ander proces-moment schrijven). */
    fun reload() { _timer.value = EvTimer.fromJson(prefs.getString("timer", null)) }
}

object TimerScheduler {
    private const val REQ = 4711

    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context, REQ, Intent(context, TimerReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Volgende moment waarop de timer iets moet doen, of null. */
    fun nextAt(t: EvTimer): Long? = when {
        !t.enabled || t.finished -> null
        t.nextRetry != null -> t.nextRetry
        !t.startDone -> t.plannedStart
        else -> t.effectiveStop
    }

    fun schedule(context: Context, t: EvTimer) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = intent(context)
        am.cancel(pi)
        // Timer op de Cerbo: de telefoon doet niets zelf.
        if ((context.applicationContext as? VictronApp)?.repo?.own?.connection?.cerboTimer == true) return
        val at = nextAt(t) ?: return
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
}

/** Wordt door de wekker gestart, ook als de app dicht is. */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as VictronApp
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED || intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            TimerScheduler.schedule(context, app.timer.timer.value)
            return
        }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { withTimeoutOrNull(50_000) { TimerRunner.fire(app) } }
            finally { pending.finish() }
        }
    }
}

object TimerRunner {
    const val NO_CAR = "auto niet aangesloten"
    /** RESS staat uit of is nog niet ingesteld: een timer die nog niet begonnen is, gaat niet meer af. Een sessie die al loopt stopt gewoon op tijd. */
    fun cancelled(t: EvTimer, off: com.victronapp.victron.RessOff): EvTimer = if (!t.enabled || t.startDone || t.finished) t
        else t.copy(startSkipped = true, waitingForCar = false, nextRetry = null, lastError = off.timer)

    suspend fun fire(app: VictronApp) {
        app.timer.reload()
        val t = app.timer.timer.value
        if (!t.enabled || t.finished || app.repo.own.connection.cerboTimer) return
        val now = System.currentTimeMillis()
        val margin = 30_000L
        when {
            !t.startDone && now >= t.plannedStart - margin -> {
                // Zonder "laadduur aanhouden" heeft starten na de stoptijd geen zin meer.
                if (!t.keepDuration && now >= t.plannedStop) {
                    val why = if (t.waitingForCar) "De auto was niet aangesloten vóór de stoptijd." else "Starten lukte niet vóór de stoptijd."
                    app.timer.update { it.copy(startSkipped = true, nextRetry = null, lastError = why) }
                    return
                }
                var off: com.victronapp.victron.RessOff? = null
                val err = send(app, start = true) { off = it }
                app.timer.update {
                    val o = off
                    if (o != null) cancelled(it, o)
                    else when (err) {
                        null -> it.copy(actualStart = now, startAttempts = it.startAttempts + 1, nextRetry = null, lastError = null, waitingForCar = false)
                        // Auto niet aangesloten: niet starten, maar uitstellen en elke 5 minuten opnieuw kijken.
                        NO_CAR -> it.copy(waitingForCar = true, nextRetry = now + EvTimer.RETRY_MS, lastError = null)
                        else -> it.copy(startAttempts = it.startAttempts + 1, nextRetry = now + EvTimer.RETRY_MS, lastError = err, waitingForCar = false)
                    }
                }
            }
            t.startDone && now >= t.effectiveStop - margin -> {
                val err = send(app, start = false)
                app.timer.update {
                    if (err == null) it.copy(actualStop = now, stopAttempts = it.stopAttempts + 1, nextRetry = null, lastError = null)
                    else it.copy(stopAttempts = it.stopAttempts + 1, nextRetry = now + EvTimer.RETRY_MS, lastError = err)
                }
            }
            else -> TimerScheduler.schedule(app, t)
        }
    }

    /** Korte eigen verbinding: bij starten eerst modus Handmatig, dan start/stop. Geeft null bij succes. [onOff]: starten mag niet, want RESS stuurt nu niet. */
    private suspend fun send(app: VictronApp, start: Boolean, onOff: (com.victronapp.victron.RessOff) -> Unit = {}): String? {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val mqtt = VictronMqtt(scope)
        val cfg = app.repo.own.connection
        try {
            var lastError: Throwable? = null
            for (target in ConnectionManager.targets(cfg)) {
                try { mqtt.connect(target, cfg.portalId); lastError = null; break }
                catch (e: Throwable) { lastError = e; runCatching { mqtt.disconnect() } }
            }
            if (!mqtt.isConnected()) return "geen verbinding" + (lastError?.message?.let { " ($it)" } ?: "")
            var state = VictronState(mqtt.values.value)
            repeat(20) { if (state.ev != null) return@repeat; delay(250); state = VictronState(mqtt.values.value) }
            val ev = state.ev ?: return "laadpaal niet gevonden"
            val off = app.ress.off(status = mqtt.extra.value[com.victronapp.victron.RessStore.STATUS])
            if (start && off != null) { onOff(off); return off.title }
            // Slim laden (RESS) bedient de laadpaal: nooit twee tegelijk
            val smart = mqtt.extra.value[com.victronapp.victron.SmartStore.TOPIC]?.let { com.victronapp.victron.SmartCharge.parse(it) } ?: app.ress.smart.current()
            if (off == null && smart?.on == true) return "Slim laden staat aan"
            // Leersessie van de accu loopt: niet beginnen met laden. De timer probeert het elke 5 minuten opnieuw.
            if (start && app.ress.learning(status = mqtt.extra.value[com.victronapp.victron.RessStore.STATUS]) != null) return "leersessie van de accu loopt"
            if (start) {
                repeat(12) { if (state.evStatus != null) return@repeat; delay(250); state = VictronState(mqtt.values.value) }
                if (state.evStatus == 0) return NO_CAR  // 0 = niet aangesloten
            }
            if (start && state.evMode != 0) { mqtt.write(VictronCommands.evMode(ev, 0).first, 0); delay(800) }
            val (path, value) = VictronCommands.evStartStop(ev, start)
            mqtt.write(path, value)
            delay(1500)
            app.snapshots.save(mqtt.values.value, force = true)
            return null
        } catch (e: Throwable) {
            return e.message ?: e.javaClass.simpleName
        } finally {
            runCatching { mqtt.disconnect() }
            scope.cancel()
        }
    }
}
