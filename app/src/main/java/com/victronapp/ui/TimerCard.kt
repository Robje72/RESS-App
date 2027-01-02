package com.victronapp.ui

import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.timer.EvTimer
import com.victronapp.timer.fresh
import com.victronapp.victron.VictronCommands
import com.victronapp.victron.VictronState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.verticalScroll
import com.victronapp.ui.theme.VC
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val tZone = ZoneId.of("Europe/Amsterdam")
private val Orange = VC.Sun
private val PillLine = Color(0xFF4A5160)

fun hm(ms: Long): String = Instant.ofEpochMilli(ms).atZone(tZone).format(DateTimeFormatter.ofPattern("HH:mm"))

internal fun dayLabel(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(tZone).toLocalDate()
    val today = LocalDate.now(tZone)
    return when (d) {
        today -> "Vandaag"
        today.plusDays(1) -> "Morgen"
        else -> d.format(DateTimeFormatter.ofPattern("d MMM", Locale("nl", "NL")))
    }
}

private fun hmDay(ms: Long) = hm(ms) + if (dayLabel(ms) == "Morgen") " morgen" else ""

internal fun dur(ms: Long): String { val m = ms / 60_000; return "%d:%02d u".format(m / 60, m % 60) }

fun nextQuarter(now: Long): Long = EvTimer.nextQuarter(now)

/** Geschatte kWh bij de ingestelde stroom op 3 fasen. */
fun timerKwh(ms: Long, amps: Double): Double = amps * 230 * 3 / 1000.0 * ms / 3_600_000.0

/** Timer-vak in het statusraster: aftellen naar start of einde. */
fun timerStatus(t: EvTimer, now: Long, extendUntil: Long? = null): String {
    fun left(ms: Long): String { val m = (ms.coerceAtLeast(0) + 59_999) / 60_000; return "%d:%02d u".format(m / 60, m % 60) }
    return when {
        !t.enabled || t.finished || t.plannedStop <= 0 -> "-"
        t.waitingForCar && !t.startDone -> "wacht op auto"
        !t.startDone -> "start " + left(t.plannedStart - now)
        extendUntil != null && extendUntil > now -> "laadt door"
        else -> "stop " + left(t.effectiveStop - now)
    }
}

/** Korte tekst voor het statusraster. */
fun timerShort(t: EvTimer): String = when {
    !t.enabled -> "Uit"
    t.startSkipped -> "niet gestart"
    t.waitingForCar && !t.startDone -> "wacht op auto"
    t.finished -> "klaar"
    !t.startDone -> "start " + hm(t.plannedStart)
    else -> "stopt " + hm(t.effectiveStop)
}

/** Planning wissen: stand Uit, geen tijden (--:--), voortgang en laadvoorstel weg. */
private const val NOT_SAVED = "Je keuzes worden pas opgeslagen bij Start timer. Start je niet, dan vervallen ze zodra je naar een andere pagina gaat."

/** Planning die op het dashboard gekozen is en daar nog op Start timer wacht. */
private fun draftText(d: com.victronapp.victron.SmartDraft): String {
    fun at(ms: Long) = "${dayLabel(ms).lowercase()} ${hm(ms)}"
    val times = if (d.mode == 1 && d.start != null) "Start/stop, ${at(d.start)} tot ${at(d.stop)}" else "Stop, ${at(d.stop)}"
    return "Op het dashboard staat een planning klaar die nog niet gestart is: $times."
}

private fun cleared(): EvTimer = EvTimer(enabled = false, stopOnly = false, plannedStart = 0, plannedStop = 0, keepDuration = true, mode = 0)

/** Start timer: planning activeren. Ligt de start in het verleden (of stand Stop), dan begint hij nu. Voortgang wordt gewist. */
private fun armed(t: EvTimer): EvTimer {
    val n = System.currentTimeMillis()
    val st = if (t.stopOnly || t.plannedStart < n) n else t.plannedStart
    val sp = if (t.plannedStop > st) t.plannedStop else st + 2 * 3_600_000L
    return t.copy(
        enabled = true, mode = t.planMode, plannedStart = st, plannedStop = sp, actualStart = null, startAttempts = 0,
        actualStop = null, stopAttempts = 0, nextRetry = null, lastError = null, startSkipped = false, waitingForCar = false,
    )
}

/** Echt bezig: er is gestart (of al gestopt). Pas dan liggen standknoppen en starttijd vast. */
private fun EvTimer.sessionStarted() = enabled && (actualStart != null || finished)

/** Is er een planning (tijden ingevuld)? */
private fun EvTimer.hasPlan() = plannedStop > 0

/**
 * Laadpaalkaart: bediening (Start · Laadstroom · Stop) bovenaan, daaronder de timer met standen,
 * tijden en kosten per kwartier. Voor een Gast staat alles er, maar is de bediening dicht ([LocalControlLock]).
 */
@Composable
fun TimerCard(
    app: VictronApp, s: VictronState, ev: Int,
    confirmCritical: Boolean, send: (Pair<String, Any>) -> Unit,
) {
    val amps = s.evSetCurrent ?: 16.0
    val active = app.activeTimer
    val t by active.timer.collectAsState()
    val cfg by app.repo.config.collectAsState()
    val cState by active.cerbo.state.collectAsState()
    val sent by active.cerbo.sent.collectAsState()
    val conn by app.connection.state.collectAsState()
    val st by app.stats.state.collectAsState()
    val demo = app.repo.isDemo
    val onCerbo = cfg.connection.cerboTimer && !demo
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { delay(5_000); now = System.currentTimeMillis(); active.reload() }
    }
    @Suppress("UNUSED_VARIABLE") val tick = conn to cState to sent  // opnieuw tekenen bij nieuwe gegevens
    val link = if (onCerbo) active.cerbo.link(now) else null
    val ack = if (onCerbo) active.cerbo.ack(now) else null
    // Slim laden: RESS bedient de laadpaal. De app schrijft dan niet zelf naar de laadpaal en niet naar de timer.
    val store = app.ress.smart
    val smartData by store.data.collectAsState()
    val ressData by app.ress.data.collectAsState()
    val smartBusy by store.busy.collectAsState()
    val smartPending by store.pending.collectAsState()
    val smartError by store.error.collectAsState()
    val ressLink = remember(ressData, now, conn) { app.ress.link(now) }
    val smart = store.current(smartData, now)
    val smartOn = smart?.on == true
    val smartEdit = smart != null && ressLink == com.victronapp.victron.RessLink.LIVE && smartBusy == null
    val goalDuration = smart?.plan?.goalDuration
    // Leersessie van de accu loopt: alle bediening is dicht. RESS staat uit: alleen stoppen en de laadstroom kan nog.
    val lock = LocalControlLock.current
    val locked = lock != null
    val canEnd = lock == null || lock.ressOff
    var shortage by remember { mutableStateOf(false) }
    val editable = !smartOn && (link == null || link == com.victronapp.timer.CerboLink.LIVE)
    val running = t.sessionStarted() && !t.finished
    // Na 100% laadt de auto door om de cellen te balanceren: dan geldt de stoptijd niet meer
    val extend = (smart?.extendUntil ?: cState?.extendUntil)?.takeIf { it > now && running }
    // Stand gekozen (planning) is iets anders dan geactiveerd (Start timer gedrukt)
    val off = t.planMode == 0
    // Gekozen, maar nog niet gestart: staat nergens opgeslagen
    val unsaved = !off && !t.enabled
    var proposalOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    var endNow by remember { mutableStateOf(false) }
    var perQuarter by remember { mutableStateOf<CostPlan?>(null) }
    // Laadblok in de grafiek wordt versleept: voorlopige start en stop, pas bij loslaten ingesteld
    var dragged by remember { mutableStateOf<Pair<Long, Long>?>(null) }

    fun upd(ending: Boolean = false, f: (EvTimer) -> EvTimer) {
        if (editable && (!locked || ending && canEnd)) active.update { old ->
            f(old).let { n ->
                val planChanged = n.plannedStart != old.plannedStart || n.stopOnly != old.stopOnly
                var r = if (planChanged || n.plannedStop != old.plannedStop) n.copy(proposal = null) else n
                // Nog niet gestart: nieuwe start of stand begint het wachten/proberen opnieuw
                if (planChanged && r.actualStart == null) r = r.copy(waitingForCar = false, startAttempts = 0, nextRetry = null, lastError = null)
                r
            }
        }
    }

    Column(
        Modifier.fillMaxWidth()
            .background(VC.Card, RoundedCornerShape(18.dp))
            .border(1.dp, Orange, RoundedCornerShape(18.dp))
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
    ) {
        // 1. Bediening: Start laden · Laadstroom · Stop laden
        val charging = s.evStatus == 2
        // Geen net op de omvormers: RESS bepaalt dan of en hoe hard de auto laadt
        val gridGone = smart?.gridGone
        // Planning (stand Start/stop of Stop): Start timer activeert. Wachten op de start: Stop timer.
        // Laadt hij volgens de planning: Stop laden; daarna kan Start timer verder laden.
        val planned = !off
        val armedOn = planned && t.enabled && !t.finished
        val timerOn = armedOn
        val chargingByPlan = armedOn && t.startDone && charging
        ControlLock(whenOff = false) { if (smart != null && smartOn) Row(verticalAlignment = Alignment.CenterVertically) {
            ChargeButton(
                "Start timer", androidx.compose.material.icons.Icons.Filled.Schedule, VC.Green, VC.Bg,
                enabled = smartEdit && smart.canStart && smartPending.isEmpty(), modifier = Modifier.weight(1f),
            ) { if (smart.plan?.shortage != null) shortage = true else store.start { shortage = true } }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(74.dp)) {
                Text("Laadstroom", style = ts(10.sp, 12.sp, color = VC.Muted))
                Text(fmt(s.evSetCurrent, "A", 0), style = ts(18.sp, 22.sp, FontWeight.Bold))
            }
            Spacer(Modifier.width(8.dp))
            ChargeButton(
                if (smart.running) "Stop timer" else "Stop laden", if (smart.running) ClockOff else androidx.compose.material.icons.Icons.Filled.FlashOff,
                VC.Red, VC.Text, enabled = smartEdit && smart.canStop, modifier = Modifier.weight(1f),
            ) { if (smart.running) store.run("stopTimer") else confirmStop = true }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            ControlLock(Modifier.weight(1f)) { ChargeButton(
                if (planned) "Start timer" else "Start laden",
                if (planned) androidx.compose.material.icons.Icons.Filled.Schedule else androidx.compose.material.icons.Icons.Filled.FlashOn,
                VC.Green, VC.Bg,
                enabled = if (planned) editable && !armedOn && t.hasPlan() else !charging && gridGone == null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (planned) {
                    val a = armed(t)
                    upd { armed(it) }
                    if (gridGone == null && a.plannedStart <= System.currentTimeMillis() + 60_000) send(VictronCommands.evStartStop(ev, true))
                } else send(VictronCommands.evStartStop(ev, true))
            } }
            Spacer(Modifier.width(8.dp))
            val max = (s.evMaxCurrent ?: 32.0).toInt().coerceAtLeast(6)
            if (gridGone == null) CompactCurrent(s.evSetCurrent?.toInt(), max) { send(VictronCommands.evCurrent(ev, it)) }
            else Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(74.dp)) {
                Text("Laadstroom", style = ts(10.sp, 12.sp, color = VC.Muted))
                Text(fmt(s.evSetCurrent, "A", 0), style = ts(18.sp, 22.sp, FontWeight.Bold))
            }
            Spacer(Modifier.width(8.dp))
            val stopTimer = armedOn && !chargingByPlan
            ChargeButton(
                if (stopTimer || (planned && !charging)) "Stop timer" else "Stop laden",
                if (stopTimer || (planned && !charging)) ClockOff else androidx.compose.material.icons.Icons.Filled.FlashOff,
                VC.Red, VC.Text, enabled = stopTimer || charging,
                modifier = Modifier.weight(1f),
            ) {
                // Stop timer: alleen deactiveren, planning blijft staan
                if (stopTimer) {
                    upd(ending = true) { it.copy(enabled = false, nextRetry = null, waitingForCar = false) }
                    if (t.actualStart != null) send(VictronCommands.evStartStop(ev, false))
                } else confirmStop = true
            }
        } }
        if (s.evMode != 0 && off && !smartOn)
            Text("Start/stop werkt in de modus Handmatig.", style = ts(11.sp, 14.sp, color = VC.Muted), modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(VC.Border))
        Spacer(Modifier.height(4.dp))

        // 2. Standen: Uit · Start/stop · Stop · Slim laden (als RESS dat kan) · prullenbak
        ControlLock { Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            val modeCan = editable && !running && !timerOn
            val a = if (running || timerOn || smart?.running == true) 0.35f else 1f
            val modes = listOf(0 to "Uit", 1 to "Start/stop", 2 to "Stop") + (if (smart != null) listOf(3 to "Slim laden") else emptyList())
            modes.forEach { (mode, label) ->
                val on = if (mode == 3) smartOn else !smartOn && t.planMode == mode
                val can = when {
                    smartOn || mode == 3 -> smartEdit && smart?.canMode?.get(mode) == true && !running && !timerOn
                    else -> modeCan
                }
                Box(
                    Modifier.weight(if (smart == null) 1f else when (mode) { 0 -> 0.8f; 1 -> 1.25f; 2 -> 0.85f; else -> 1.35f }).height(32.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (on) Orange.copy(alpha = a) else Color.Transparent)
                        .border(1.dp, (if (on) Orange else PillLine).copy(alpha = a), RoundedCornerShape(16.dp))
                        .clickable(enabled = !on) {
                            if (mode == 3) {
                                // Nooit twee timers tegelijk: die van de telefoon gaat meteen uit, die van de Cerbo als RESS Slim laden heeft aangezet.
                                if (!onCerbo) active.update { it.copy(enabled = false, nextRetry = null, mode = 0) }
                                store.run("stand", { e -> if (e == null && onCerbo) active.choose(0) }) { put("waarde", 3) }
                            } else if (smartOn) store.run("stand", { e ->
                                if (e == null) active.choose(mode, goalDuration)
                            }) { put("waarde", 0) }
                            else when (mode) {
                                0 -> upd { it.copy(enabled = false, nextRetry = null, mode = 0) }
                                1 -> upd { fresh(it.copy(stopOnly = false), goalDuration).copy(enabled = false, mode = 1) }
                                else -> upd { fresh(it.copy(stopOnly = true), goalDuration).copy(enabled = false, mode = 2) }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = ts(13.sp, 16.sp, if (on) FontWeight.Bold else FontWeight.Normal, (if (on) VC.Bg else VC.Muted).copy(alpha = if (on) 1f else a)), maxLines = 1, softWrap = false)
                }
            }
            Box(
                Modifier.width(if (smart == null) 44.dp else 36.dp).height(32.dp).clip(RoundedCornerShape(16.dp))
                    .border(1.dp, VC.Red.copy(alpha = if (editable) 0.5f else 0.2f), RoundedCornerShape(16.dp))
                    .clickable(enabled = editable) { confirmClear = true },
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.Filled.Delete, contentDescription = "Planning wissen",
                    tint = VC.Red.copy(alpha = if (editable) 1f else 0.35f), modifier = Modifier.size(18.dp),
                )
            }
        } }
        Spacer(Modifier.height(8.dp))
        smartError?.let { SmartNote(it, VC.Red) }
        smart?.draft?.let { SmartNote(draftText(it), VC.Blue) }

        // Slim laden: de invoer en de planning staan in de kaarten hieronder
        if (smart != null && smartOn) {
            SmartStatusRow(smart, ressLink, busy = smartBusy != null || smartPending.isNotEmpty())
            smart.notices.forEach { SmartNote(it.text, it.color?.let { c -> Color(c) } ?: Orange) }
            if (smart.savesAtStart && !smart.running) Text(NOT_SAVED, style = ts(12.sp, 17.sp, color = VC.Muted), modifier = Modifier.padding(top = 6.dp))
            return@Column
        }

        // 3. Cerbo-status links, Laadvoorstel rechts
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (link != null) {
                val (sub, color) = when (link) {
                    com.victronapp.timer.CerboLink.LIVE -> "Wifi" to VC.Green
                    com.victronapp.timer.CerboLink.VRM -> "VRM" to VC.Green
                    com.victronapp.timer.CerboLink.UNREACHABLE, com.victronapp.timer.CerboLink.OFFLINE -> "Onbereikbaar" to VC.Red
                    com.victronapp.timer.CerboLink.RESTORING -> "Verbinden…" to VC.Muted
                }
                val tickMark = ack == com.victronapp.timer.CerboAck.CONFIRMED && cState != null &&
                    (link == com.victronapp.timer.CerboLink.LIVE || link == com.victronapp.timer.CerboLink.VRM)
                Row(Modifier.weight(1f), verticalAlignment = Alignment.Top) {
                    Text("●", style = ts(11.sp, 12.sp, color = color))
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Text("Cerbo" + if (tickMark) " ✓" else "", style = ts(11.sp, 12.sp, FontWeight.Bold, color), maxLines = 1)
                        // Bevestigd: wanneer de Cerbo de planning heeft opgeslagen
                        val saved = cState?.savedAt?.takeIf { tickMark && it > 0 }
                        Text(if (unsaved && link == com.victronapp.timer.CerboLink.LIVE) "nog niet opgeslagen" else saved?.let { "Opgeslagen ${hm(it)}" } ?: sub, style = ts(10.sp, 12.sp, color = color), maxLines = 1)
                    }
                }
            } else Spacer(Modifier.weight(1f))
            if (timerOn && t.hasPlan()) Text("Timer loopt", style = ts(13.sp, 16.sp, FontWeight.Bold, VC.Green), modifier = Modifier.padding(end = 12.dp))
            ControlLock { OrangeButton("⚡ Laadvoorstel", null, enabled = editable && !running) { proposalOpen = true } }
        }
        Spacer(Modifier.height(8.dp))

        // 4. Tijden en kosten. Uit: grijs en niet te bedienen.
        val table = remember(st) { PriceTable(st) }
        val canDrag = editable && !locked && !off && !running && !t.finished && t.hasPlan()
        LaunchedEffect(canDrag) { if (!canDrag) dragged = null }
        // Tijdens het slepen lopen de tijden, kWh en kosten mee
        val t = dragged?.takeIf { canDrag }?.let { (a, b) -> if (t.stopOnly) t.copy(plannedStop = b) else t.copy(plannedStart = a, plannedStop = b) } ?: t
        val plan = t.hasPlan()
        val from = when {
            !plan -> 0L
            t.actualStart != null -> t.actualStart!!
            t.stopOnly -> if (t.enabled) maxOf(t.plannedStart, if (running) 0 else now) else now
            else -> t.plannedStart
        }
        val to = if (!plan) 0L else (t.actualStop ?: t.effectiveStop)
        val cost = remember(table, from, to, amps) { costPlan(table, from, to, amps) }
        Column(if (off) Modifier.alpha(0.35f) else Modifier) {
            ControlLock { TimerTimes(t, plan, editable && !off, running, dragging = dragged != null, extend, { upd(f = it) }) { endNow = true } }
            Spacer(Modifier.height(6.dp))
            // Gemeten kWh alleen als de laadpaal nu laadt: anders staat er nog de vorige sessie
            if (extend != null) Text("Laadt door, hoogstens tot ${hm(extend)}. Vraagt de auto eerder geen stroom meer, dan is hij klaar.", style = ts(12.sp, 17.sp))
            else if (running && t.actualStop == null) RunningCost(cost, now, s.evEnergy.takeIf { s.evStatus == 2 }, t)
            else PlannedCost(cost, plan, table, onPerQuarter = { perQuarter = cost }) {
                BlockBars(table, from, to, now, enabled = canDrag, stopOnly = t.stopOnly, armed = armedOn, onDrag = { a, b -> dragged = a to b }) { commit ->
                    val d = dragged
                    if (commit && d != null) upd {
                        when {
                            it.sessionStarted() -> it
                            it.stopOnly -> it.copy(plannedStop = d.second)
                            else -> it.copy(plannedStart = d.first, plannedStop = d.second)
                        }
                    }
                    dragged = null
                }
            }
            if (table.isEmpty) CostSource()
            if (!off) TimerNotices(t)
            t.proposal?.takeIf { t.enabled }?.let {
                Text("⚡ Laadvoorstel: $it", style = ts(12.sp, 16.sp, FontWeight.SemiBold, Orange), modifier = Modifier.padding(top = 8.dp))
            }
        }
        if (ack == com.victronapp.timer.CerboAck.FAILED && link == com.victronapp.timer.CerboLink.LIVE)
            Notice("De Cerbo heeft de laatste wijziging niet bevestigd. Wijzig de planning opnieuw. Blijft dit komen, controleer dan of RESS werkt.", VC.Red)
        Spacer(Modifier.height(10.dp))
        val (icon, info, infoColor) = when (link) {
            null -> Triple("📱",
                if (demo) "Demo: de knoppen werken, maar er wordt niets echt gestart of gestopt."
                else if (unsaved) NOT_SAVED
                else "Je telefoon moet aan staan en internet hebben om te starten en te stoppen. Lukt het niet, dan probeert de app het elke 5 minuten opnieuw tot het lukt.",
                null)
            com.victronapp.timer.CerboLink.LIVE, com.victronapp.timer.CerboLink.RESTORING -> Triple("🖥️",
                if (unsaved) NOT_SAVED else "De timer loopt op de Cerbo (Node-RED)." +
                    (cState?.savedAt?.takeIf { it > 0 }?.let { " Planning opgeslagen om ${hm(it)}." } ?: ""),
                null)
            com.victronapp.timer.CerboLink.VRM -> Triple("🖥️",
                "Onderweg: je ziet de planning die op de Cerbo staat, maar wijzigen kan alleen thuis via wifi of via VPN.",
                null)
            com.victronapp.timer.CerboLink.UNREACHABLE -> Triple("🖥️",
                "De laadtimer op de Cerbo antwoordt niet. Staat Node-RED aan, en is RESS geïmporteerd? De laadtimer hoort bij RESS.",
                VC.Red)
            com.victronapp.timer.CerboLink.OFFLINE -> Triple("🖥️",
                "Geen verbinding met de installatie. Je ziet de laatst bekende planning van de Cerbo.",
                VC.Red)
        }
        Row(
            Modifier.fillMaxWidth()
                .background(infoColor?.copy(alpha = 0.13f) ?: VC.Border, RoundedCornerShape(12.dp))
                .then(if (infoColor != null) Modifier.border(1.dp, infoColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp)) else Modifier)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(icon, style = ts(14.sp))
            Text(info, style = ts(12.sp, 17.sp, color = VC.Text.copy(alpha = 0.85f)))
        }
    }

    if (shortage) smart?.plan?.shortage?.takeIf { smartOn }?.let { SmartShortageDialog(store, it) { shortage = false } } ?: run { shortage = false }
    if (proposalOpen) ProposalDialog(app, t, amps, goalDuration, onDismiss = { proposalOpen = false }) { start, stop, label ->
        proposalOpen = false
        if (!locked) active.update {
            it.copy(
                enabled = false, mode = 1, stopOnly = false, plannedStart = start, plannedStop = stop, proposal = label,
                actualStart = null, startAttempts = 0, actualStop = null, stopAttempts = 0, nextRetry = null,
                lastError = null, startSkipped = false, waitingForCar = false,
            )
        }
    }
    if (confirmClear) ConfirmDialog(
        "Planning wissen?",
        "De timer gaat uit en start en stop worden leeggemaakt." + if (onCerbo) " Ook op de Cerbo." else "",
        onDismiss = { confirmClear = false },
        onConfirm = { confirmClear = false; if (!locked) active.update { cleared() } },
    )
    // Stop: bij een lopende getimede sessie ook de timersessie nu beëindigen, zodat hij niet opnieuw start.
    // Stop laden tijdens een geactiveerde timer: laden stopt en de timer gaat uit; de planning blijft, Start timer laadt verder.
    val endSession = {
        // Laadt hij zonder net uit de accu, dan moet RESS dat zelf beëindigen
        if (smartOn || smart?.gridGone?.phase != null) store.run("stop") else {
        if (t.enabled && !t.finished && t.planMode != 0) upd(ending = true) { it.copy(enabled = false, nextRetry = null, waitingForCar = false) }
        send(VictronCommands.evStartStop(ev, false))
        }
    }
    if (confirmStop) ConfirmDialog(
        "Laden stoppen", "Weet je zeker dat je het laden wilt stoppen?",
        onDismiss = { confirmStop = false },
        onConfirm = { confirmStop = false; endSession() },
    )
    if (endNow) {
        val n = System.currentTimeMillis()
        ConfirmDialog(
            "Laadsessie beëindigen?",
            "De nieuwe stoptijd ${hm(t.effectiveStop - EvTimer.QUARTER_MS)} ligt vóór nu (${hm(n)}). Wil je de getimede laadsessie nu beëindigen?",
            onDismiss = { endNow = false },
            onConfirm = { endNow = false; endSession() },
        )
    }
    perQuarter?.let { PerQuarterDialog(it, onDismiss = { perQuarter = null }) }
}

/** Verbinding met RESS links, stand van Slim laden rechts. */
@Composable
private fun SmartStatusRow(smart: com.victronapp.victron.SmartCharge, link: com.victronapp.victron.RessLink, busy: Boolean) {
    val (sub, color) = when (link) {
        com.victronapp.victron.RessLink.LIVE -> "Wifi" to VC.Green
        com.victronapp.victron.RessLink.VRM -> "VRM, alleen bekijken" to VC.Muted
        com.victronapp.victron.RessLink.UNREACHABLE, com.victronapp.victron.RessLink.OFFLINE -> "Onbereikbaar" to VC.Red
        com.victronapp.victron.RessLink.RESTORING -> "Verbinden…" to VC.Muted
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("● Cerbo", style = ts(11.sp, 14.sp, FontWeight.Bold, color))
        Text("  $sub", style = ts(11.sp, 14.sp, color = color), modifier = Modifier.weight(1f))
        val text = when {
            busy -> "Versturen…"
            smart.running -> "Slim laden loopt"
            smart.canStart -> "Klaar om te starten"
            else -> smart.plan?.error?.ifBlank { null } ?: "Vul de gegevens hieronder in"
        }
        Text(text, style = ts(12.sp, 15.sp, if (smart.running) FontWeight.Bold else FontWeight.Normal, if (smart.running && !busy) VC.Green else VC.Muted), textAlign = TextAlign.End)
    }
}

/** Start laden / Stop laden: gevuld als actief, anders grijs omlijnd. 32 dp hoog. */
@Composable
private fun ChargeButton(
    text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, fill: Color, content: Color,
    enabled: Boolean, modifier: Modifier, onClick: () -> Unit,
) {
    val fg = if (enabled) content else VC.Muted.copy(alpha = 0.6f)
    Row(
        modifier.height(32.dp).clip(RoundedCornerShape(16.dp))
            .then(if (enabled) Modifier.background(fill) else Modifier.border(1.dp, PillLine, RoundedCornerShape(16.dp)))
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, style = ts(13.sp, 16.sp, FontWeight.SemiBold, fg), maxLines = 1)
    }
}

/** Oranje omlijnde knop (Laadvoorstel, Per kwartier; ook bij RESS > Bediening), 32 dp hoog. */
@Composable
internal fun OrangeButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, enabled: Boolean, onClick: () -> Unit) {
    val c = Orange.copy(alpha = if (enabled) 1f else 0.35f)
    Row(
        Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, c, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            androidx.compose.material3.Icon(icon, contentDescription = null, tint = c, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = ts(13.sp, 16.sp, FontWeight.SemiBold, c), maxLines = 1)
    }
}

/** Laadstroom compact: label, waarde in A en ▲/▼ (1 A per stap). Verstuurt na een korte pauze. */
@Composable
private fun CompactCurrent(actual: Int?, max: Int, send: (Int) -> Unit) {
    var value by remember { androidx.compose.runtime.mutableIntStateOf(actual ?: 16) }
    var pending by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(actual) { if (actual != null && pending == null) value = actual }
    LaunchedEffect(pending) {
        val p = pending ?: return@LaunchedEffect
        delay(700)
        send(p); pending = null
    }
    fun set(v: Int) { val c = v.coerceIn(6, max); value = c; pending = c }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Laadstroom", style = ts(10.sp, 12.sp, color = VC.Muted))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$value", style = ts(20.sp, 22.sp, FontWeight.Bold))
            Text(" A", style = ts(11.sp, 13.sp, color = VC.Muted))
            Spacer(Modifier.width(6.dp))
            Column {
                Box(Modifier.size(width = 20.dp, height = 12.dp).clickable { set(value + 1) }, contentAlignment = Alignment.Center) {
                    Text("▲", style = ts(10.sp, 11.sp))
                }
                Box(Modifier.size(width = 20.dp, height = 12.dp).clickable { set(value - 1) }, contentAlignment = Alignment.Center) {
                    Text("▼", style = ts(10.sp, 11.sp))
                }
            }
        }
    }
}

/** Start- en stoptijd. Stand Stop: begintijd grijs. Geen planning: --:-- met "-". */
@Composable
private fun TimerTimes(t: EvTimer, plan: Boolean, active: Boolean, running: Boolean, dragging: Boolean, extend: Long?, upd: ((EvTimer) -> EvTimer) -> Unit, onEndNow: () -> Unit) {
    val q = EvTimer.QUARTER_MS
    val startLocked = t.stopOnly || running || !active || !plan
    val stopLocked = (t.enabled && t.finished) || !active || !plan
    val startSub = when {
        !plan -> "-"
        t.stopOnly -> "nu"
        t.actualStart != null -> "gestart"
        t.waitingForCar -> "wacht"
        t.startAttempts > 0 -> "opnieuw proberen"
        else -> dayLabel(t.plannedStart).lowercase()
    }
    val stopTime = t.actualStop ?: t.effectiveStop
    val shifting = !t.stopOnly && t.keepDuration && t.actualStart == null && (t.waitingForCar || t.startAttempts > 0)
    val stopSub = when {
        !plan -> "-"
        t.actualStop != null -> "gestopt"
        extend != null -> "laadt door"
        shifting -> "schuift mee"
        else -> dayLabel(stopTime).lowercase()
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Stepper("Start", if (t.stopOnly || !plan) null else (t.actualStart ?: t.plannedStart), startSub,
            subColor = if (t.waitingForCar && t.actualStart == null) Orange else VC.Muted,
            editable = !startLocked, dim = t.stopOnly || running, hot = dragging && !t.stopOnly, modifier = Modifier.weight(1f),
            minus = { upd { val n = nextQuarter(System.currentTimeMillis()) - q; it.copy(plannedStart = maxOf(n, it.plannedStart - q)) } },
            plus = { upd { val st = it.plannedStart + q; it.copy(plannedStart = st, plannedStop = maxOf(it.plannedStop, st + q)) } },
        )
        Box(Modifier.padding(horizontal = 7.dp).width(1.dp).height(44.dp).background(VC.Border))
        Stepper("Stop", if (plan) stopTime else null, stopSub, subColor = VC.Muted, editable = !stopLocked, dim = false, hot = dragging, modifier = Modifier.weight(1f),
            minus = {
                // Lopende sessie inkorten tot vóór nu: eerst vragen of de sessie moet stoppen
                if (running && t.actualStop == null && t.effectiveStop - EvTimer.QUARTER_MS <= System.currentTimeMillis()) onEndNow()
                else upd {
                    val nq = nextQuarter(System.currentTimeMillis())
                    val min = when {
                        it.stopOnly -> nq
                        it.startDone -> nq - (it.effectiveStop - it.plannedStop)
                        else -> it.plannedStart + q
                    }
                    it.copy(plannedStop = maxOf(min, it.plannedStop - q))
                }
            },
            plus = { upd { it.copy(plannedStop = it.plannedStop + q) } },
        )
    }
}

/** Gepland: duur, kWh en kosten, gemiddelde en min/max, Per kwartier, staafjes, legenda en tip. */
@Composable
private fun PlannedCost(cost: CostPlan, plan: Boolean, table: PriceTable, onPerQuarter: () -> Unit, bars: @Composable () -> Unit) {
    val length = cost.to - cost.from
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val money = if (cost.complete) " / ${eur(cost.cost)}" else ""
            Text("${dur(length)} · ca. ${num(cost.kwh, 0)} kWh$money", style = ts(12.sp, 16.sp, color = VC.Muted))
            if (cost.complete) Text(
                "Gem. ${eur(cost.avg, 3)} · min/max ${eur(cost.min, 3)}/${num(cost.max, 3)}",
                style = ts(12.sp, 16.sp, color = VC.Muted),
            )
        }
        OrangeButton("Per kwartier", androidx.compose.material.icons.Icons.Outlined.Timer, enabled = plan && cost.quarters.isNotEmpty() && !table.isEmpty, onClick = onPerQuarter)
    }
    if (plan && !table.isEmpty) {
        Spacer(Modifier.height(6.dp))
        bars()
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("goedkoop" to VC.Green, "gemiddeld" to Orange, "duur" to VC.Red).forEach { (l, c) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(c, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(4.dp))
                    Text(l, style = ts(11.sp, 14.sp, color = VC.Muted))
                }
            }
        }
    }
}

/** Sessie bezig: nog te laden, staafjes (geladen oranje, rest grijs, streep op nu), tot nu toe en nog te gaan. */
@Composable
private fun RunningCost(cost: CostPlan, now: Long, measured: Double?, t: EvTimer) {
    val past = cost.quarters.filter { it.start < now }
    val rest = cost.quarters.mapNotNull { qc ->
        if (qc.end <= now) null
        else { val a = maxOf(qc.start, now); qc.copy(start = a, kwh = cost.evQ * (qc.end - a) / EvTimer.QUARTER_MS) }
    }
    // Tot nu toe: gemeten kWh × gemiddelde kwartierprijs van wat al geladen is (tijdgewogen)
    val pastPrices = past.mapNotNull { qc -> qc.price?.let { it to (minOf(qc.end, now) - qc.start).toDouble() } }
    val pastAvg = pastPrices.sumOf { it.first * it.second } / pastPrices.sumOf { it.second }.coerceAtLeast(1.0)
    val doneKwh = measured ?: past.sumOf { qc -> cost.evQ * (minOf(qc.end, now) - qc.start) / EvTimer.QUARTER_MS }
    val doneCost = if (pastPrices.isEmpty()) null else doneKwh * pastAvg
    val restKwh = rest.sumOf { it.kwh }
    val restCost = if (rest.all { it.price != null }) rest.sumOf { it.cost ?: 0.0 } else null
    val left = (t.effectiveStop - now).coerceAtLeast(0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Nog te laden", style = ts(12.sp, 16.sp), modifier = Modifier.weight(1f))
        val restTxt = restCost?.let { " · ca. ${eur(it)}" } ?: ""
        Text("${dur(left)} · ca. ${num(restKwh, 1)} kWh$restTxt", style = ts(12.sp, 16.sp, FontWeight.SemiBold))
    }
    Text("Gemeten kWh × kwartierprijs voor wat al geladen is, schatting voor de rest.", style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(top = 4.dp))
    if (cost.quarters.any { it.price != null }) {
        Spacer(Modifier.height(8.dp))
        PriceBars(cost, now = now)
    }
    Spacer(Modifier.height(6.dp))
    Row {
        Text("Tot nu toe (${num(doneKwh, 1)} kWh gemeten)", style = ts(12.sp, 16.sp), modifier = Modifier.weight(1f))
        Text(doneCost?.let { eur(it) } ?: "-", style = ts(12.sp, 16.sp, FontWeight.SemiBold))
    }
    Row(Modifier.padding(top = 4.dp)) {
        Text("Nog te gaan (ca. ${num(restKwh, 1)} kWh)", style = ts(12.sp, 16.sp), modifier = Modifier.weight(1f))
        Text(restCost?.let { "ca. " + eur(it) } ?: "-", style = ts(12.sp, 16.sp, FontWeight.SemiBold))
    }
}

/** Lopende sessie: staafje per kwartier (hoogte naar prijs), met tijdas. Geladen oranje, rest grijs, streep op nu. */
@Composable
private fun PriceBars(cost: CostPlan, now: Long) {
    val qs = cost.quarters
    val gap = 3.dp
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val n = qs.size
        val fullW = maxWidth
        val barW = (fullW - gap * (n - 1)) / n
        val range = (cost.max - cost.min)
        Column {
            Box(Modifier.fillMaxWidth().height(48.dp)) {
                Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Bottom) {
                    qs.forEach { qc ->
                        val p = qc.price
                        val h = if (p == null) 0.15f else if (range < 0.0005) 0.6f else 0.35f + 0.65f * ((p - cost.min) / range).toFloat()
                        val color = when {
                            p == null -> VC.Border
                            qc.start < now -> Orange
                            else -> Color(0xFF4A5160)
                        }
                        Box(Modifier.width(barW).fillMaxHeight(h).background(color, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)))
                    }
                }
                if (now > cost.from && now < cost.to) {
                    val frac = ((now - cost.from).toFloat() / (cost.to - cost.from)).coerceIn(0f, 1f)
                    Box(Modifier.padding(start = fullW * frac).width(2.dp).fillMaxHeight().background(VC.Text))
                }
            }
            Spacer(Modifier.height(4.dp))
            // Tijdas: begintijd en hele uren links bij hun staaf, eindtijd rechts
            Box(Modifier.fillMaxWidth().height(14.dp)) {
                val minGap = 44.dp
                var lastX = (-100).dp
                val endX = fullW - 34.dp
                qs.forEachIndexed { i, qc ->
                    val isHour = java.time.Instant.ofEpochMilli(qc.start).atZone(tZone).minute == 0
                    if (i == 0 || isHour) {
                        val x = (barW + gap) * i
                        if (x - lastX >= minGap && endX - x >= minGap - 10.dp) {
                            Text(hm(qc.start), style = ts(10.sp, 12.sp, color = VC.Muted), modifier = Modifier.padding(start = x))
                            lastX = x
                        }
                    }
                }
                Text(hm(cost.to), style = ts(10.sp, 12.sp, color = VC.Muted), modifier = Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

@Composable
private fun CostSource() {
    Text(
        "Geen kwartierprijzen gevonden (DESS-tarieven uit VRM).",
        style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(top = 6.dp),
    )
}

/** Pop-up Per kwartier: tijd, prijs per kWh en bedrag per kwartier, met totaal. Laden (kosten) in rood, ontladen ([discharge], opbrengst) in groen. */
@Composable
internal fun PerQuarterDialog(cost: CostPlan, discharge: Boolean = false, priceName: String? = null, onDismiss: () -> Unit) {
    val c = if (discharge) VC.Green else VC.Red
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Sluiten") } },
        title = { Text("Per kwartier") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text("${hm(cost.from)}–${hm(cost.to)} · ${cost.perQuarterText()}" + (priceName?.let { " · $it" } ?: ""), style = ts(12.sp, 16.sp, color = VC.Muted))
                Spacer(Modifier.height(8.dp))
                cost.quarters.forEach { qc ->
                    Box(Modifier.fillMaxWidth().height(1.dp).background(VC.Border))
                    Row(Modifier.padding(vertical = 5.dp)) {
                        Text("${hm(qc.start)}–${hm(qc.end)}", style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.weight(1f))
                        Text(qc.price?.let { eur(it, 3) + "/kWh" } ?: "-", style = ts(12.sp, 16.sp, color = c), modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                        Text(qc.cost?.let { eur(it) } ?: "-", style = ts(12.sp, 16.sp, FontWeight.SemiBold, c), modifier = Modifier.weight(0.6f), textAlign = TextAlign.End)
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(VC.Muted))
                Row(Modifier.padding(top = 6.dp)) {
                    Text("${if (discharge) "Totale opbrengst" else "Totale kosten"} bij ca. ${num(cost.kwh, 1)} kWh", style = ts(13.sp, 17.sp, FontWeight.Bold), modifier = Modifier.weight(1f))
                    Text(if (cost.complete) eur(cost.cost) else "-", style = ts(13.sp, 17.sp, FontWeight.Bold, c))
                }
            }
        },
        containerColor = VC.Card,
    )
}

@Composable
private fun TimerNotices(t: EvTimer) {
    val err = t.lastError
    when {
        t.waitingForCar && t.actualStart == null && !t.finished ->
            Notice("🔌 Auto niet aangesloten. De timer start zodra de auto is aangesloten (controle elke 5 min). Stop schuift mee.", Orange)
        err != null && t.nextRetry != null -> {
            val what = if (!t.startDone) "Starten" else "Stoppen"
            val at = if (!t.startDone) t.plannedStart else t.effectiveStop
            Notice("$what om ${hm(at)} lukte niet ($err). Er wordt elke 5 minuten opnieuw geprobeerd tot het lukt.", if (t.startDone) VC.Red else Orange)
        }
        t.actualStart != null && t.startAttempts > 1 && !t.finished ->
            Notice("Starten lukte pas om ${hm(t.actualStart)}. De stoptijd is ${(t.actualStart - t.plannedStart) / 60_000} minuten opgeschoven.", Orange)
        t.startSkipped -> Notice(err ?: "Starten lukte niet vóór de stoptijd.", VC.Red)
        t.enabled && t.finished -> Text("Klaar. Kies Start/stop of Stop voor een nieuwe laadsessie.", style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun Stepper(
    label: String, time: Long?, sub: String, subColor: Color, editable: Boolean, dim: Boolean, hot: Boolean,
    modifier: Modifier, minus: () -> Unit, plus: () -> Unit,
) {
    val a = if (dim) 0.35f else 1f
    Column(modifier) {
        Text(label, style = ts(13.sp, 16.sp, color = VC.Muted.copy(alpha = a)))
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundBtn("−", editable, minus)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(time?.let { hm(it) } ?: "--:--", style = ts(19.sp, 22.sp, FontWeight.Bold, (if (hot) VC.Yellow else Orange).copy(alpha = a)))
                Text(sub, style = ts(11.sp, 13.sp, color = subColor.copy(alpha = a)), maxLines = 1)
            }
            RoundBtn("+", editable, plus)
        }
    }
}

@Composable
private fun RoundBtn(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).border(1.dp, PillLine.copy(alpha = if (enabled) 1f else 0.35f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = ts(17.sp, 18.sp, color = VC.Text.copy(alpha = if (enabled) 1f else 0.35f))) }
}

@Composable
private fun TimeRow(label: String, value: String, sub: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = ts(14.sp, 18.sp, color = VC.Muted), modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(value, style = ts(14.sp, 18.sp, FontWeight.SemiBold, Orange))
            Text(sub, style = ts(11.sp, 14.sp, color = VC.Muted), textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun Notice(text: String, color: Color) {
    Text(
        text, style = ts(12.sp, 17.sp),
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth()
            .background(color.copy(alpha = 0.13f), RoundedCornerShape(12.dp))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(10.dp),
    )
}

/** Klok met een schuine streep (Stop timer). */
private val ClockOff: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder("ClockOff", 24.dp, 24.dp, 24f, 24f).apply {
        val stroke = androidx.compose.ui.graphics.SolidColor(Color.Black)
        addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18").toNodes(),
            stroke = stroke, strokeLineWidth = 2f, fill = null)
        addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString("M12 7v5l3 2").toNodes(),
            stroke = stroke, strokeLineWidth = 2f, strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round)
        addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString("M3.5 3.5L20.5 20.5").toNodes(),
            stroke = stroke, strokeLineWidth = 2.2f, strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round)
    }.build()
}
