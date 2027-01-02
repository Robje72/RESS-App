package com.victronapp.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.LogDay
import com.victronapp.victron.LogLine
import com.victronapp.victron.RessLink
import com.victronapp.victron.RessTransfer
import com.victronapp.victron.SdCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * De SD-kaart in de Cerbo (vanaf RESS build 73), alleen voor de beheerder: de stand, afmelden en geschiedenis terugzetten, de melding na het
 * inloggen als er iets mis is, en het logboek dat op de kaart staat (vanaf build 74).
 */

private val sNl = Locale("nl", "NL")
private val shortDay = DateTimeFormatter.ofPattern("dd-MM-yyyy", sNl)
private fun day(s: String?) = s?.let { runCatching { LocalDate.parse(it).format(shortDay) }.getOrNull() } ?: "-"

/** Opdracht voor de SD-kaart, met de pincode van de beheerder en de uitkomst. */
private class CardOrder(private val app: VictronApp, private val scope: kotlinx.coroutines.CoroutineScope) {
    val gate = AdminGate(app)
    var busy by mutableStateOf<String?>(null)
        private set
    var result by mutableStateOf<Pair<String, Boolean>?>(null)

    fun run(action: String, done: (JSONObject) -> String?) {
        val by = gate.by() ?: return
        if (busy != null) return
        busy = action; result = null
        scope.launch {
            when (val r = app.ress.transfer.card(by, action)) {
                is RessTransfer.Result.Ok -> result = done(r.value)?.let { it to true }
                is RessTransfer.Result.No -> { if (r.failure.why == RessTransfer.Why.ADMIN_PIN) gate.rejected(); result = (r.failure.text ?: "Niet gelukt. Probeer het opnieuw.") to false }
            }
            busy = null
        }
    }
}

@Composable
fun SdCardSection(app: VictronApp) {
    val data by app.ress.data.collectAsState()
    if (data.status?.knowsBackups != true) return
    SectionCard("SD-kaart") { SdCardBlock(app, data.status?.card, data.status?.backupBlocked == true) }
}

@Composable
private fun Line(label: String, value: String, color: androidx.compose.ui.graphics.Color = VC.Text) = Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
    Text(label, style = ts(13.sp, 18.sp, color = VC.Muted), modifier = Modifier.padding(end = 10.dp))
    Text(value, Modifier.weight(1f), style = ts(13.sp, 18.sp, FontWeight.SemiBold, color), textAlign = TextAlign.End)
}

@Composable
private fun SdCardBlock(app: VictronApp, k: SdCard?, blocked: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val scope = rememberCoroutineScope()
    val order = remember { CardOrder(app, scope) }
    var sure by remember { mutableStateOf(false) }
    val muted = ts(12.sp, 17.sp, color = VC.Muted)
    if (k == null) {
        Text("Geen SD-kaart gevonden. Zit er een SD-kaart in de Cerbo, dan bewaart RESS daar elke nacht een kopie van je geschiedenis en houdt RESS een logboek bij.", style = ts(13.sp, 18.sp))
        return@Column
    }
    if (k.reason == null) Text("RESS bewaart hier elke nacht een kopie van je geschiedenis, en het logboek. Het origineel van je geschiedenis blijft op de Cerbo.", style = muted)
    Column(Modifier.fillMaxWidth().background(VC.Bg, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Line("Stand van de kaart", k.label, if (k.problem != null || k.reason != null) VC.Sun else VC.Text)
        k.pct?.let { p ->
            Box(Modifier.fillMaxWidth().padding(vertical = 5.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(VC.BattFrame)) {
                Box(Modifier.fillMaxWidth(p.coerceIn(0, 100) / 100f).fillMaxHeight().background(if (p >= 75) VC.Sun else VC.Blue))
            }
            Line("Vrij op de kaart", "${mbText(k.freeMb)} van ${mbText(k.totalMb)}")
        }
        if (k.reason == null) {
            Line("Kopie van je geschiedenis", k.copyTs?.let { backupDate(it, "") + (k.copyMb?.let { mb -> " · ${mbText(mb)}" } ?: "") } ?: "nog geen")
            k.log?.let { l -> Line("Logboek", if (l.from == null) (if (l.on) "begint vanzelf" else "nog geen") else "vanaf ${day(l.from)} · ${mbText(l.mb)}") }
        }
        if (k.ownMb != null) Line("Gebruikt door RESS", mbText(k.ownMb))
        if (k.reason == null) {
            k.oldest?.let { Line("Oudste maand op de kaart", it) }
            k.almostFull?.let { Line("Bijna vol", it, if (it == "nu al") VC.Sun else VC.Text) }
        }
    }
    if (k.text.isNotBlank() && !(k.state == "afgemeld" && !k.mayRemove && "eruit" in k.text)) Text(k.text, style = ts(13.sp, 18.sp, FontWeight.SemiBold, if (k.mayRemove) VC.Green else VC.Sun))
    if (k.reason != null) Text("Backups op de Cerbo en op de telefoon werken gewoon. De logbestanden van Victron op de kaart ook.", style = muted)
    if (blocked) { Text("De toegangsmodule op de Cerbo is te oud om de kaart te bedienen. Werk hem eerst bij.", style = ts(13.sp, 18.sp, color = VC.Sun)); ModuleLine(app); return@Column }

    val live = app.ress.link(System.currentTimeMillis()) == RessLink.LIVE
    if (!live) { Text("Bedienen kan thuis via wifi of via VPN.", style = muted); return@Column }
    order.gate.label?.let { PinField(order.gate.pin, { p -> order.gate.pin = p }, label = it) }
    val can = order.busy == null && (!order.gate.ask || order.gate.pin.length in 4..8)
    @Composable fun Knob(text: String, action: String, run: () -> Unit) =
        OutlinedButton(run, enabled = can, modifier = Modifier.fillMaxWidth()) { Text(if (order.busy == action) "Bezig…" else text) }
    if ((k.state == "gebruik" || k.reason != null) && k.present || k.state == "afgemeld" && !k.mayRemove) Knob("SD-kaart afmelden", "kaartAfmelden") { sure = true }
    if (k.state == "afgemeld") Knob("SD-kaart weer gebruiken", "kaartGebruiken") { order.run("kaartGebruiken") { "De kaart is weer in gebruik." } }
    if (k.state == "gebruik" && !k.present) Knob("Kaart niet meer gebruiken", "kaartVergeten") { order.run("kaartVergeten") { "RESS gebruikt deze kaart niet meer." } }
    if (k.state == "gebruik" && k.present && k.copyTs != null) {
        Knob("Geschiedenis terugzetten van de kaart", "geschiedenisTerug") { order.run("geschiedenisTerug") { r -> restored(r) } }
        Text("Vult alleen kwartieren en dagen aan die op de Cerbo ontbreken. Bestaande metingen blijven staan.", style = muted)
    }
    if (k.log?.from != null && k.present && k.state == "gebruik") TextButton({ app.openSection = LOGBOOK; app.goTo = "rset" }) { Text("Logboek bekijken") }
    order.result?.let { (t, ok) -> Text(t, style = ts(13.sp, 18.sp, color = if (ok) VC.Green else VC.Red)) }
    if (sure) ConfirmDialog(
        "SD-kaart afmelden?", "RESS en de Cerbo schrijven daarna niets meer op de kaart, ook geen logbestanden van Victron. Zit er ook een USB-stick in de Cerbo, dan wordt die ook uitgeworpen.",
        onDismiss = { sure = false },
    ) { order.run("kaartAfmelden") { null } }
}

private fun restored(r: JSONObject): String {
    val q = r.optInt("kwartieren"); val d = r.optInt("dagen")
    return if (q == 0 && d == 0) "Er ontbreekt niets op de Cerbo."
    else "Teruggezet: $q ${if (q == 1) "kwartier" else "kwartieren"} en $d ${if (d == 1) "dag" else "dagen"}."
}

/** Na het inloggen als beheerder: er is iets met de SD-kaart. Ook als RESS uit staat. Is het opgelost, dan sluit de melding vanzelf. */
@Composable
fun SdCardNotice(app: VictronApp, isAdmin: Boolean) {
    val data by app.ress.data.collectAsState()
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(isAdmin) { ready = false; delay(1_800); ready = true }
    // Na afmelden of vergrendelen komt de melding bij de volgende aanmelding terug
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (app.sessions.session.value == null) app.cardLater = false } }
    val k = data.status?.card
    val fresh = app.ress.link(System.currentTimeMillis()) == RessLink.LIVE
    if (!isAdmin || !ready || !fresh || k?.problem == null || k.seen || app.cardLater || app.moduleOpen || app.pendingImport != null || data.status?.backupBlocked == true) return
    val order = remember(k.problem) { CardOrder(app, scope) }
    var forget by remember(k.problem) { mutableStateOf(false) }
    val go = when { forget -> "Ja, niet meer gebruiken"; k.full -> "Begrepen"; else -> "Kaart niet meer gebruiken" }
    TransferDialog(
        "SD-kaart: ${k.label}", order.busy != null, "Bezig…", order.result?.takeIf { !it.second }?.first,
        order.gate.label.takeIf { order.gate.ask }, order.gate.pin, { order.gate.pin = it }, go,
        onGo = {
            if (k.full) order.run("kaartGezien") { app.cardLater = true; null }
            else if (!forget) forget = true
            else order.run("kaartVergeten") { app.cardLater = true; null }
        },
        onDismiss = { app.cardLater = true }, cancel = "Later",
    ) {
        if (forget) Text("RESS gebruikt deze kaart dan niet meer. Er wordt niets op de kaart gewist. Een andere kaart gaat RESS vanzelf gebruiken.", style = ts(14.sp, 19.sp))
        else {
            Text(k.text.ifBlank { "Er is iets mis met de SD-kaart in de Cerbo." }, style = ts(14.sp, 19.sp))
            Text("Meer over de kaart staat bij Instellingen, SD-kaart.", style = ts(13.sp, 18.sp, color = VC.Muted))
        }
    }
}

/** RESS → Instellingen → Logboek: per dag wat RESS plande en deed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogbookBlock(app: VictronApp, card: SdCard) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val transfer = app.ress.transfer
    val gate = remember { AdminGate(app) }
    var days by remember { mutableStateOf<List<LogDay>?>(null) }
    var at by remember { mutableIntStateOf(0) }
    var lines by remember { mutableStateOf<List<LogLine>?>(null) }
    var open by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var file by remember { mutableStateOf<ByteArray?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun no(f: RessTransfer.Failure) { if (f.why == RessTransfer.Why.ADMIN_PIN) gate.rejected(); note = (f.text ?: "Onjuiste pincode") to false }

    fun load() {
        val by = gate.by() ?: return
        busy = true; note = null
        scope.launch {
            when (val r = transfer.logDays(by)) { is RessTransfer.Result.Ok -> { val was = days?.getOrNull(at); days = r.value; at = r.value.indexOfFirst { it.day == was?.day }.coerceAtLeast(0) }; is RessTransfer.Result.No -> no(r.failure) }
            busy = false
        }
    }
    val live = app.ress.link(System.currentTimeMillis()) == RessLink.LIVE
    LaunchedEffect(live) { if (live && days == null && !gate.ask) load() }
    val day = days?.getOrNull(at)
    fun show() {
        val d = day ?: return; val by = gate.by() ?: return
        lines = null; note = null; open = true
        job = scope.launch { when (val r = transfer.logDay(by, d.day)) { is RessTransfer.Result.Ok -> lines = r.value; is RessTransfer.Result.No -> { open = false; no(r.failure) } } }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-ndjson")) { uri ->
        val b = file ?: return@rememberLauncherForActivityResult
        file = null
        if (uri != null) scope.launch {
            note = runCatching { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(b) } ?: throw java.io.IOException("kan het bestand niet schrijven") } }
                .fold({ "Opgeslagen op de telefoon." to true }, { "Opslaan mislukt: ${it.message}" to false })
        }
    }

    // Eerst de pincode; de datum en de knoppen komen daarna
    if (days == null || gate.ask) {
        if (!live) { Text("Het logboek bekijken kan thuis via wifi of via VPN.", style = ts(13.sp, 18.sp, color = VC.Muted)); return@Column }
        gate.label?.let {
            PinField(gate.pin, { p -> gate.pin = p; note = null }, label = it)
            PillButton(if (busy) "Laden…" else "Doorgaan", enabled = !busy && gate.pin.length in 4..8, onClick = { load() })
        } ?: if (busy) Text("Laden…", style = ts(13.sp, 18.sp, color = VC.Muted)) else TextButton({ load() }) { Text("Opnieuw proberen") }
        note?.let { (t, _) -> Text(t, style = ts(13.sp, 18.sp, color = VC.Red)) }
        return@Column
    }
    if (day == null) { Text("Er is nog geen logboek. RESS schrijft elk kwartier.", style = ts(13.sp, 18.sp, color = VC.Muted)); return@Column }

    val title = day.day.format(DateTimeFormatter.ofPattern("EEEE d MMMM", sNl)).replaceFirstChar { it.uppercase() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        @Composable fun Arrow(t: String, on: Boolean, go: () -> Unit) = Box(Modifier.width(44.dp).height(40.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled = on, onClick = go), contentAlignment = Alignment.Center) {
            Text(t, style = ts(24.sp, 28.sp, color = if (on) VC.Blue else VC.Muted.copy(alpha = 0.4f)))
        }
        Arrow("‹", at < days!!.size - 1) { at++; note = null }
        Text(title, Modifier.weight(1f), style = ts(15.sp, 19.sp, FontWeight.SemiBold), textAlign = TextAlign.Center)
        Arrow("›", at > 0) { at--; note = null }
    }
    val ready = !busy && live
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ show() }, Modifier.weight(1f), enabled = ready) { Text("Tonen") }
        OutlinedButton({
            gate.by()?.let { by ->
                busy = true; note = null
                scope.launch {
                    when (val r = transfer.logText(by, day.day, all = true)) {
                        is RessTransfer.Result.Ok -> { file = r.value.toByteArray(Charsets.UTF_8); save.launch("ress-logboek_${day.day}.jsonl") }
                        is RessTransfer.Result.No -> no(r.failure)
                    }
                    busy = false
                }
            }
        }, Modifier.weight(1f), enabled = ready) { Text(if (busy) "Ophalen…" else "Opslaan") }
    }
    if (!live) Text("Het logboek bekijken kan thuis via wifi of via VPN.", style = ts(13.sp, 18.sp, color = VC.Muted))
    note?.let { (t, ok) -> Text(t, style = ts(13.sp, 18.sp, color = if (ok) VC.Green else VC.Red)) }
    card.log?.from?.let { Text("Het logboek staat op de SD-kaart, vanaf ${day(it)} (${mbText(card.log.mb)}).", style = ts(12.sp, 16.sp, color = VC.Muted)) }
    if (open) LogbookDialog(title, lines) { job?.cancel(); open = false }
}

/** De regels van een dag. De keuze staat vast bovenaan, de lijst schuift eronder. [lines] null: wordt opgehaald. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogbookDialog(title: String, lines: List<LogLine>?, onClose: () -> Unit) {
    var filter by remember { mutableIntStateOf(0) }
    val list = remember(lines, filter) { lines?.filter { LogLine.shows(filter, it) } }
    val scroll = rememberLazyListState()
    LaunchedEffect(filter) { scroll.scrollToItem(0) }
    AlertDialog(
        onDismissRequest = onClose, containerColor = VC.Card, properties = DialogProperties(usePlatformDefaultWidth = false), modifier = Modifier.padding(horizontal = 14.dp).fillMaxWidth().fillMaxHeight(0.88f),
        confirmButton = { TextButton(onClose) { Text("Sluiten") } },
        title = { Column { Text("Logboek"); Text(title, style = ts(14.sp, 19.sp, color = VC.Muted)) } },
        text = {
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    LogLine.FILTERS.forEachIndexed { i, (name, _) ->
                        Box(Modifier.height(32.dp).clip(RoundedCornerShape(10.dp)).background(if (i == filter) VC.Blue else VC.Chip).clickable { filter = i }.padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                            Text(name, style = ts(12.sp, 16.sp, FontWeight.SemiBold, if (i == filter) VC.Bg else VC.Text))
                        }
                    }
                }
                when {
                    list == null -> Text("Laden…", style = ts(13.sp, 18.sp, color = VC.Muted))
                    list.isEmpty() -> Text("Hiervan is er deze dag niets.", style = ts(13.sp, 18.sp, color = VC.Muted))
                    else -> LazyColumn(Modifier.weight(1f), scroll) {
                        items(list) { l ->
                            HorizontalDivider(color = VC.Border)
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                Text(hm(l.at), style = ts(13.sp, 18.sp, color = VC.Muted), modifier = Modifier.width(48.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(l.head, style = ts(14.sp, 18.sp, FontWeight.SemiBold, if (l.kind == "fout") VC.Red else if (l.odd) VC.Sun else VC.Text))
                                    if (l.text.isNotBlank()) Text(l.text, style = ts(12.sp, 16.sp, color = VC.Muted))
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}
