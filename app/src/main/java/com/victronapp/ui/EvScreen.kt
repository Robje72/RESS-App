package com.victronapp.ui

import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.victronapp.ui.theme.VC
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.victronapp.VictronApp
import com.victronapp.victron.VictronCommands
import com.victronapp.victron.VictronState

@Composable
fun EvScreen(app: VictronApp, isAdmin: Boolean, confirmCritical: Boolean, send: (Pair<String, Any>) -> Unit) = Box(Modifier.fillMaxSize()) {
    EvPage(app, isAdmin, confirmCritical, send)
    EvOrderPill(app, Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 12.dp))
}

/** Elke klik is meteen te zien: bezig, en bij een fout waarom er niets gebeurde. Staat onderaan vast, ook als de pagina verschoven is. */
@Composable
private fun EvOrderPill(app: VictronApp, modifier: Modifier) {
    val order by app.evOrders.state.collectAsState()
    val smartBusy by app.ress.smart.busy.collectAsState()
    val smartPending by app.ress.smart.pending.collectAsState()
    val timer = app.activeTimer
    val sent by timer.cerbo.sent.collectAsState()
    val cerbo by timer.cerbo.state.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    // Wacht de timer op de bevestiging van de Cerbo, dan hooguit even: daarna staat de uitkomst in de kaart zelf
    LaunchedEffect(sent, cerbo) { now = System.currentTimeMillis(); if (sent > 0 && now - sent < TIMER_MS) { delay(TIMER_MS - (now - sent)); now = System.currentTimeMillis() } }
    val timerBusy = timer.onCerbo && timer.cerbo.ack(now) == com.victronapp.timer.CerboAck.PENDING && now - sent < TIMER_MS
    val error = order?.error
    if (error == null && order == null && smartBusy == null && smartPending.isEmpty() && !timerBusy) return
    Row(
        modifier.background(if (error != null) VC.RedDim else VC.Chip, RoundedCornerShape(18.dp))
            .border(1.dp, if (error != null) VC.Red else VC.Blue, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (error == null) androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), color = VC.Blue, strokeWidth = 2.dp)
        Text(error ?: "Bezig met uitvoeren…", style = ts(14.sp, 18.sp, FontWeight.SemiBold))
    }
}

private const val TIMER_MS = 6_000L

@Composable
private fun EvPage(app: VictronApp, isAdmin: Boolean, confirmCritical: Boolean, send: (Pair<String, Any>) -> Unit) {
    val values by app.connection.values.collectAsState()
    val s = VictronState(values)
    val ev = s.ev

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val guest = LocalControlLock.current?.guest == true
        rememberRessOff(app)?.let { off ->
            RessOffCard(off, isAdmin, listOf("Laden start nu niet: niet met de knop, niet met een timer en niet met Slim laden." + if (guest) "" else " Een lopende laadsessie kun je wel stoppen."), ressReceived(app), who = false)
        }
        if (ev == null) {
            SectionCard("Laadpaal") {
                Text("Geen laadpaal gevonden. Controleer de verbinding, en of de laadpaal in de apparatenlijst van de Cerbo staat.")
            }
            return@Column
        }
        val timer by app.activeTimer.timer.collectAsState()
        val cerbo by app.activeTimer.cerbo.state.collectAsState()
        var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { nowMs = System.currentTimeMillis(); delay(20_000) } }
        GuestNote()
        // Slim laden (RESS): alleen als RESS het stuurt
        val smartData by app.ress.smart.data.collectAsState()
        val smart = app.ress.smart.current(smartData, nowMs)
        val plan = smart?.plan
        val live = app.ress.link(nowMs) == com.victronapp.victron.RessLink.LIVE
        val gridGone = smart?.gridGone
        if (live && gridGone == null) plan?.question?.let { ControlLock { SmartQuestionCard(app.ress.smart, it, true) } }
        // Status: compact raster van 3 bij 2, modus boven de kolom Vermogen
        EvCard {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val col = (maxWidth - 20.dp) / 3
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Status", style = ts(16.sp, 20.sp, FontWeight.SemiBold), modifier = Modifier.width(col))
                    Spacer(Modifier.width(10.dp))
                    // Timer actief en laadpaal op Handmatig: de app toont Gepland
                    val timerOn = timer.enabled && !timer.finished
                    val mode = if (s.evMode == 0 && timerOn) "Gepland" else VictronState.evModeText(s.evMode)
                    Text(mode, style = ts(14.sp, 18.sp, FontWeight.Bold, VC.Muted))
                }
            }
            Spacer(Modifier.height(8.dp))
            val cells = listOf(
                "Status" to VictronState.evStatusText(s.evStatus),
                "Vermogen" to watts(s.evPower),
                "Stroom" to fmt(s.evSetCurrent, "A", 0),
                "Sessie" to fmt(s.evEnergy, "kWh", 2),
                "Laadtijd" to (s.evChargingTime?.let { "%d:%02d u".format((it / 3600).toInt(), ((it % 3600) / 60).toInt()) } ?: "-"),
                "Timer" to if (smart?.running == true) (if ((smart.extendUntil ?: 0) > nowMs) "laadt door" else "slim laden") else if (smart?.on == true) "-" else timerStatus(timer, nowMs, smart?.extendUntil ?: cerbo?.extendUntil),
            )
            cells.chunked(3).forEachIndexed { r, row ->
                if (r > 0) Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (l, v) ->
                        Column(Modifier.weight(1f)) {
                            Text(l, style = ts(11.sp, 14.sp, color = VC.Muted), maxLines = 1)
                            FitText(v, ts(15.sp, 19.sp, FontWeight.SemiBold, when { l == "Timer" -> VC.Sun; l == "Status" && s.evStatus == 2 -> VC.Green; else -> VC.Text }))
                        }
                    }
                }
            }
        }

        // Waarom de laadpaal doet wat hij doet, bij elke stand. Oudere RESS stuurt dit niet: dan alleen als Slim laden te vroeg stopte.
        val stopped by app.ress.smart.stopped.collectAsState()
        smart?.reasons?.forEach { SmartNote(it.text, it.color?.let { c -> Color(c) } ?: VC.Sun) }
        if (smart != null && smart.reasons == null) stopped?.let { SmartNote(it, VC.Red) }

        // Geen net op de omvormers (vanaf RESS build 82)
        val smartBusy by app.ress.smart.busy.collectAsState()
        gridGone?.let { GridGoneCard(app.ress.smart, it, live, smartBusy != null) }

        // Bediening en timer in één kaart
        TimerCard(app, s, ev, confirmCritical, send)
        if (smart != null && plan != null) {
            if (smart.on) {
                ControlLock { SmartInputCard(app.ress.smart, smart, plan, live, smart = true) }
                SmartPlanCard(app.ress.smart, smart, plan, live, live, nowMs)
            } else if (plan.cars.isNotEmpty() && app.activeTimer.onCerbo && timer.planMode == 1 && (!timer.enabled || timer.finished)) {
                // Na een wijziging rekent RESS de laadduur uit; daarna schuift de stoptijd mee
                var edited by remember { mutableLongStateOf(0L) }
                LaunchedEffect(plan.goalDuration) { plan.goalDuration?.let { if (System.currentTimeMillis() - edited < 10_000) app.activeTimer.followGoal(it) } }
                ControlLock { SmartInputCard(app.ress.smart, smart, plan, live, smart = false) { edited = System.currentTimeMillis() } }
            }
        }
        if (app.repo.isDemo) androidx.compose.material3.TextButton({ app.ress.smart.run("demoNet") }, Modifier.fillMaxWidth()) { Text(if (gridGone == null) "Demo: stroomuitval nadoen" else "Demo: net weer aan") }
    }

}

/** Kaart in dezelfde stijl als de rest van de app. */
@Composable
private fun EvCard(vertical: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(VC.Card, RoundedCornerShape(18.dp))
            .border(1.dp, VC.Border, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = vertical),
        content = content,
    )
}

/** Laadstroom als invulveld met pijltjes (1 A per stap, 6 A tot max). Verstuurt na een korte pauze of bij Gereed. */
@Composable
private fun CurrentField(actual: Int?, max: Int, modifier: Modifier, send: (Int) -> Unit) {
    var value by remember { mutableIntStateOf(actual ?: 16) }
    var text by remember { mutableStateOf((actual ?: 16).toString()) }
    var pending by remember { mutableStateOf<Int?>(null) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(actual) { if (actual != null && pending == null && !focused) { value = actual; text = actual.toString() } }
    LaunchedEffect(pending) {
        val p = pending ?: return@LaunchedEffect
        delay(700)
        send(p); pending = null
    }
    fun set(v: Int) { val c = v.coerceIn(6, max); value = c; text = c.toString(); pending = c }
    fun commit() { set(text.toIntOrNull() ?: value); focus.clearFocus() }

    Column(modifier) {
        Text("Laadstroom", style = ts(13.sp, 16.sp, color = VC.Muted))
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().height(42.dp).border(1.dp, if (focused) VC.Text else Color(0xFF4A5160), RoundedCornerShape(10.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = text,
                    onValueChange = { n -> if (n.length <= 2 && n.all { it.isDigit() }) text = n },
                    singleLine = true,
                    textStyle = ts(19.sp, 22.sp, FontWeight.Bold),
                    cursorBrush = SolidColor(VC.Text),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commit() }),
                    modifier = Modifier.width(30.dp).onFocusChanged {
                        if (focused && !it.isFocused) set(text.toIntOrNull() ?: value)
                        focused = it.isFocused
                    },
                )
                Text("A", style = ts(13.sp, 16.sp, color = VC.Muted))
            }
            Column(Modifier.width(36.dp).fillMaxHeight().border(1.dp, Color(0xFF4A5160), RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))) {
                Box(Modifier.weight(1f).fillMaxWidth().clickable { set(value + 1) }, contentAlignment = Alignment.Center) {
                    Text("▲", style = ts(11.sp, 12.sp, color = VC.Text))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF4A5160)))
                Box(Modifier.weight(1f).fillMaxWidth().clickable { set(value - 1) }, contentAlignment = Alignment.Center) {
                    Text("▼", style = ts(11.sp, 12.sp, color = VC.Text))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("6 – $max A", style = ts(11.sp, 14.sp, color = VC.Muted))
    }
}
