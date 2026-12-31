package com.victronapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.BatteryHealth
import com.victronapp.victron.HealthAdopt
import com.victronapp.victron.HealthChoice
import com.victronapp.victron.HealthEntry
import com.victronapp.victron.HealthGraph
import com.victronapp.victron.HealthGraphState
import com.victronapp.victron.HealthPoint
import com.victronapp.victron.HealthSession
import com.victronapp.victron.HealthSettings
import com.victronapp.victron.HealthStep
import com.victronapp.victron.HealthTable
import com.victronapp.victron.HealthTile
import com.victronapp.victron.InverterMonth
import com.victronapp.victron.HealthTrend
import com.victronapp.victron.RessLink
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.delay

/*
 * Accugezondheid (bij JK-BMS): cijfers van de thuisaccu, de leersessie, het verloop met grafiek, historie en instellingen.
 * Zelfde inhoud als de pagina op het RESS-dashboard; RESS meet en stuurt. Bedienen kan alleen de beheerder, thuis of via VPN.
 */

private val Edge = Color(0xFF4A5160)
private val Alarm = Color(0xFFFF8A80)
private fun kindColor(k: Char) = when (k) { 'l' -> Color(0xFF2788E5); 'o' -> Color(0xFF43A047); else -> Color(0xFFFB8C00) }
private val lang = Locale("nl", "NL")
/** Nederlands getal; wat op nul afrondt krijgt geen minteken. */
private fun f(v: Double, d: Int) = String.format(lang, "%.${d}f", v).let { t -> if (t.none { it in '1'..'9' }) t.removePrefix("-") else t.replace('-', '−') }

@Composable
private fun Panel(title: String? = null, border: Color = VC.Border, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(18.dp)).border(1.dp, border, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
) {
    if (title != null) Text(title, style = ts(16.sp, 20.sp, FontWeight.SemiBold), modifier = Modifier.padding(bottom = 6.dp))
    content()
}

@Composable
private fun Small(text: String, color: Color = VC.Muted, modifier: Modifier = Modifier) = Text(text, style = ts(12.sp, 16.sp, color = color), modifier = modifier)

@Composable
private fun Btn(text: String, enabled: Boolean, color: Color, filled: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = color.copy(alpha = if (enabled) 1f else 0.35f)
    Box(
        modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).then(if (filled) Modifier.background(c) else Modifier.border(1.dp, c, RoundedCornerShape(18.dp)))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = ts(13.sp, 16.sp, FontWeight.SemiBold, if (filled) VC.Bg else c), maxLines = 1) }
}

/** Kleine keuzeknoppen op één regel. */
@Composable
private fun <T> Pills(options: List<Pair<T, String>>, selected: T, enabled: Boolean = true, onSelect: (T) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    options.forEach { (v, label) ->
        val on = v == selected
        Box(
            Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(if (on) VC.Chip else Color.Transparent)
                .border(1.dp, if (on) VC.Chip else Edge, RoundedCornerShape(15.dp)).clickable(enabled = enabled && !on) { onSelect(v) }.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) { Text(label, style = ts(12.sp, 15.sp, if (on) FontWeight.Bold else FontWeight.Normal, if (on) VC.Text else VC.Muted), maxLines = 1) }
    }
}

private enum class Look { AUTO, NEW, OLD }

/** Inhoud van de pagina; het scrollen regelt JkBmsScreen. */
@Composable
fun HealthPage(app: VictronApp, d: BatteryHealth, isAdmin: Boolean) {
    val store = app.ress.health
    val busy by store.busy.collectAsState()
    val message by store.message.collectAsState()
    val viewed by store.viewed.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(10_000); now = System.currentTimeMillis() } }
    val conn by app.connection.state.collectAsState()
    val link = remember(now, conn, d) { app.ress.link(now) }
    val can = isAdmin && link == RessLink.LIVE && busy == null
    // Een lopende of geplande leersessie gaat voor; begint of eindigt die, dan springt de pagina mee
    var look by remember(d.running, d.planned) { mutableStateOf(Look.AUTO) }
    val shown = viewed ?: d.last
    val mode = when {
        look == Look.OLD && shown != null -> Look.OLD
        d.busy -> Look.AUTO
        look == Look.NEW || shown == null -> Look.NEW
        else -> Look.OLD
    }
    var chosen by remember { mutableStateOf("snel") }
    var ask by remember { mutableStateOf<String?>(null) }
    val choice = d.choices.firstOrNull { it.id == chosen } ?: d.choices.firstOrNull()

    // Zonder pincode gaat een opdracht meteen; wil RESS hem wel, dan die van de ingelogde beheerder of eerst vragen
    var askPin by remember { mutableStateOf<((Pair<String, String>?) -> Unit)?>(null) }
    var pinRefused by remember { mutableStateOf(false) }
    fun order(action: String, onOk: () -> Unit = {}, fill: org.json.JSONObject.() -> Unit = {}) {
        fun go(by: Pair<String, String>?) = store.run(action, by, onPinRefused = { if (by != null) { pinRefused = true; app.sessions.cerboPin = null } }, onOk = onOk, fill = fill)
        if (!store.needsPin(action)) { go(null); return }
        val by = app.sessions.elevatedBy ?: app.sessions.cerboPin?.let { pin -> app.sessions.session.value?.account?.name?.let { it to pin } }
        // Een afgekeurde pincode nooit nog eens vanzelf sturen: na 5 keer fout blokkeert RESS het account
        if (by != null && !pinRefused) go(by) else askPin = { go(it) }
    }
    fun may(action: String) = can && action !in d.blocked

    LaunchedEffect(message) { if (message?.second == false) { delay(12_000); store.clearMessage() } }

    if (link != RessLink.LIVE) Panel {
        Small(if (link == RessLink.RESTORING) "Verbinding wordt hersteld…" else "Laatst ontvangen ${dayLabel(d.ts).lowercase()} om ${hm(d.ts)}. Bijgewerkte gegevens en bediening: thuis via wifi of via VPN.")
    }
    message?.let { (t, bad) ->
        Text(t, style = ts(13.sp, 18.sp), modifier = Modifier.fillMaxWidth().background((if (bad) VC.Red else VC.Green).copy(alpha = 0.13f), RoundedCornerShape(12.dp))
            .border(1.dp, (if (bad) VC.Red else VC.Green).copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(10.dp))
    }
    Tiles(d.tiles)

    when (mode) {
        Look.NEW -> Panel("Leersessie") {
            Small("Meet de capaciteit door de accu een keer helemaal vol, leeg en weer vol te maken.", modifier = Modifier.padding(bottom = 4.dp))
            if (d.explain.isNotBlank()) Small(d.explain, VC.Text, Modifier.padding(bottom = 8.dp))
            d.choices.forEach { c -> ChoiceRow(c, c.id == choice?.id) { chosen = c.id } }
            if (choice?.provisional == true) Small("* Voorlopig: de prijzen van morgen zijn nog niet bekend.", modifier = Modifier.padding(bottom = 6.dp))
            val why = choice?.let { d.blocked[if (it.id == "nu") "nu" else "plan"] }?.takeIf { it !in d.objections }
            if (why != null) Small(why, Alarm, Modifier.padding(bottom = 6.dp))
            if (d.objections.isNotEmpty()) Small(d.objections.joinToString(" · "), Alarm, Modifier.padding(bottom = 6.dp))
            if (d.reserveText.isNotBlank()) Small(d.reserveText, Alarm, Modifier.padding(bottom = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isAdmin) Btn(if (chosen == "nu") "Leersessie starten" else "Leersessie inplannen",
                    choice != null && choice.empty.isBlank() && (if (choice.id == "nu") may("nu") && d.objections.isEmpty() else may("plan")), VC.Green, filled = true) { ask = "start" }
                if (d.last != null) Btn("Annuleren", true, VC.Muted) { look = Look.AUTO }
            }
        }
        Look.AUTO -> d.current?.let { s ->
            Panel(s.title, border = VC.Sun) {
                if (s.sub.isNotBlank()) Small(s.sub, VC.Text, Modifier.padding(bottom = 8.dp))
                Steps(s)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isAdmin) Btn(if (d.running) "Leersessie stoppen" else "Planning annuleren", may("stop"), VC.Red) { ask = "stop" }
                    if (d.last != null) Btn("Vorige leersessie", true, VC.Muted) { look = Look.OLD }
                }
            }
        }
        Look.OLD -> shown?.let { s ->
            Panel(s.title) {
                Steps(s)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (d.busy) Btn("Terug naar de lopende leersessie", true, VC.Muted) { look = Look.AUTO; store.closeViewed() }
                    else Btn("Nieuwe leersessie", true, VC.Sun) { look = Look.NEW }
                }
            }
        }
    }

    // De grafiek staat niet in het vaste bericht: opvragen wat er te zien is. Bij een lopende leersessie elke minuut opnieuw.
    val (key, version) = when (mode) {
        Look.NEW -> choice?.takeIf { it.empty.isBlank() }?.let { // "Nu starten" schuift steeds op: hooguit elke 5 minuten een nieuwe grafiek
            it.id to if (it.id == "nu") it.start / 300_000 else it.start } ?: (null to 0L)
        Look.AUTO -> if (d.running) "loopt" to now / 60_000 else "gepland" to (d.current?.id ?: 0L)
        Look.OLD -> shown?.id?.takeIf { it > 0 }?.let { it.toString() to it } ?: (null to 0L)
    }
    val graphs by store.graphs.collectAsState()
    LaunchedEffect(key, version, link == RessLink.LIVE) { if (key != null && link == RessLink.LIVE) store.loadGraph(key, version) }
    if (key != null) when (val g = graphs[key]) {
        is HealthGraphState.Ready -> GraphPanel(g.graph, when {
            mode == Look.NEW || mode == Look.AUTO && !d.running -> "Verwacht verloop"
            g.graph.source == "bms" -> "Gemeten door de JK-BMS"
            else -> "Gemeten door de omvormers"
        })
        is HealthGraphState.Failed -> Panel("Verloop") {
            Small(g.reason, modifier = Modifier.padding(bottom = 8.dp))
            if (g.retry) Btn("Opnieuw proberen", link == RessLink.LIVE, VC.Sun) { store.retryGraph(key, version) }
        }
        else -> if (link == RessLink.LIVE) Panel("Verloop") { Small("De grafiek wordt opgehaald…") }
    }
    (if (mode == Look.OLD) shown?.table else if (d.running && mode == Look.AUTO) d.current?.table else null)?.let { TablePanel(it) }

    if (mode != Look.AUTO && (d.adoptEfficiency != null || d.adoptCapacity != null)) Panel("Overnemen in Instellingen") {
        ControlLock { Column {
        d.adoptEfficiency?.let { AdoptRow("Rendement laden+ontladen", it, isAdmin, may("rendement"), d.blocked["rendement"]) { order("rendement") { put("waarde", it.value ?: it.new) } } }
        d.adoptCapacity?.let { AdoptRow("Accucapaciteit", it, isAdmin, may("capaciteit"), d.blocked["capaciteit"]) { order("capaciteit") { put("waarde", it.value ?: it.new) } } }
        } }
        if (d.adoptNote.isNotBlank()) Small(d.adoptNote, VC.Sun, Modifier.padding(top = 4.dp))
    }
    if (d.inverters.isNotEmpty()) InverterPanel(d.inverters, d.inverterNote)
    HistoryPanel(d, busy == null, if (mode == Look.OLD) shown?.id else null) { e -> look = Look.OLD; store.open(e.id) }
    if (isAdmin) d.settings?.let { ControlLock { SettingsPanel(it, may("instellingen") && !d.busy, d.busy) { onOk, fill -> order("instellingen", onOk, fill) } } }

    ask?.let { a ->
        ConfirmDialog(
            if (a == "stop") (if (d.running) "Leersessie stoppen?" else "Planning annuleren?") else if (chosen == "nu") "Leersessie starten?" else "Leersessie inplannen?",
            if (a == "stop") "De gewone planning gaat dan meteen verder; de meting vervalt." else "De accu wordt helemaal leeg en vol gemaakt. " + d.reserveText,
            onDismiss = { ask = null },
        ) {
            when {
                a == "stop" -> order("stop") { d.current?.id?.takeIf { it > 0 }?.let { put("sessie", it) } }
                choice?.id == "nu" -> order("nu") { put("start", choice.start).put("eind", choice.end) }
                else -> choice?.let { c -> order("plan") { put("keuze", c.id).put("start", c.start).put("eind", c.end) } }
            }
        }
    }
    askPin?.let { go ->
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askPin = null },
            title = { Text("Pincode beheerder") },
            text = { Column { Text("RESS vraagt hiervoor je pincode (één keer per sessie)."); PinField(pin, { pin = it }, label = "Jouw pincode") } },
            confirmButton = {
                TextButton(enabled = pin.length >= 4, onClick = {
                    val name = app.sessions.elevatedBy?.first ?: app.sessions.session.value?.account?.name
                    if (app.sessions.elevatedBy != null && name != null) app.sessions.updateElevated(name, pin) else app.sessions.cerboPin = pin
                    askPin = null; pinRefused = false
                    go(name?.let { it to pin })
                }) { Text("Bevestigen") }
            },
            dismissButton = { TextButton(onClick = { askPin = null }) { Text("Annuleren") } },
        )
    }
}

@Composable
private fun Tiles(tiles: List<HealthTile>) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    tiles.chunked(2).forEach { row ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { t ->
                Column(
                    Modifier.weight(1f).fillMaxHeight().background(if (t.alert) VC.Red.copy(alpha = 0.28f) else VC.Card, RoundedCornerShape(14.dp))
                        .border(1.dp, if (t.alert) VC.Red else VC.Border, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Text(t.label, style = ts(12.sp, 15.sp, color = if (t.alert) VC.Text else VC.Muted), maxLines = 1)
                    FitText(t.value, ts(20.sp, 25.sp, FontWeight.Bold))
                    if (t.sub.isNotBlank()) Text(t.sub, style = ts(11.sp, 14.sp, color = if (t.alert) VC.Text else VC.Muted))
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(c: HealthChoice, on: Boolean, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(if (on) VC.Sun.copy(alpha = 0.10f) else Color.Transparent)
        .border(1.dp, if (on) VC.Sun else Edge, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(11.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(16.dp).border(2.dp, if (on) VC.Sun else VC.Muted, CircleShape), contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.size(8.dp).background(VC.Sun, CircleShape))
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(c.name, style = ts(14.sp, 18.sp, FontWeight.SemiBold))
            if (c.day.isNotBlank()) Small(if (c.id == "nu") c.duration else "${c.day} · ${c.duration}")
        }
        if (c.empty.isBlank()) Text(c.cost + if (c.provisional) " *" else "", style = ts(15.sp, 19.sp, FontWeight.Bold))
    }
    if (c.empty.isNotBlank()) Small(c.empty, modifier = Modifier.padding(top = 4.dp))
    else if (on) Column(Modifier.padding(top = 7.dp)) {
        listOf("Eerst vol", "Ontladen", "Weer laden").zip(c.times).forEach { (l, t) -> Line(l, t) }
        Line("Geen reserve", "${c.noReserve} (${c.noReserveHours})", Alarm)
    }
}

@Composable
private fun Line(label: String, value: String, color: Color = VC.Text) = Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
    Small(label, if (color == VC.Text) VC.Muted else color, Modifier.weight(1f))
    Text(value, style = ts(12.sp, 16.sp, FontWeight.SemiBold, color))
}

@Composable
private fun Steps(s: HealthSession) {
    s.steps.forEach { StepRow(it) }
    s.total?.let { t ->
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Small(t.label + if (t.sub.isBlank()) "" else " · " + t.sub, modifier = Modifier.weight(1f))
            Text(t.value, style = ts(16.sp, 20.sp, FontWeight.Bold))
        }
    }
}

@Composable
private fun StepRow(s: HealthStep) = Row(
    Modifier.fillMaxWidth().padding(bottom = 5.dp).height(IntrinsicSize.Min).clip(RoundedCornerShape(8.dp)).background(VC.Bg)
        .then(if (s.state == "nu") Modifier.border(1.dp, VC.Text, RoundedCornerShape(8.dp)) else Modifier),
) {
    Box(Modifier.width(5.dp).fillMaxHeight().background(kindColor(s.kind)))
    Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
        Row {
            Text((if (s.state == "ok") "✓ " else if (s.state == "nu") "● " else "") + s.name, style = ts(13.sp, 17.sp, FontWeight.SemiBold), modifier = Modifier.weight(1f))
            Text(s.time, style = ts(13.sp, 17.sp, FontWeight.Bold))
        }
        if (s.info.isNotBlank()) Small(s.info)
        if (s.noReserve.isNotBlank()) Small(s.noReserve, Alarm)
    }
}

@Composable
private fun AdoptRow(label: String, a: HealthAdopt, isAdmin: Boolean, can: Boolean, blocked: String?, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(label, style = ts(13.sp, 17.sp))
        Row { Small("nu ${a.now} → "); Text(a.new, style = ts(12.sp, 16.sp, FontWeight.Bold)) }
        if (blocked != null && !a.same && isAdmin) Small(blocked)
    }
    if (a.same) Small("gelijk") else if (isAdmin) Btn("Overnemen", can, VC.Sun, onClick = onClick)
}

@Composable
private fun TablePanel(t: HealthTable) = Panel(t.title) {
    // Eerste kolom de naam, dan geladen, ontladen en (na afloop) het rendement
    val cols = t.rows.maxOfOrNull { it.size } ?: return@Panel
    Row(Modifier.padding(bottom = 3.dp)) { listOf("", "Geladen", "Ontladen", "Rendement").take(cols).forEachIndexed { i, h -> Text(h, style = ts(11.sp, 14.sp, color = VC.Muted), textAlign = if (i == 0) TextAlign.Start else TextAlign.End, maxLines = 1, modifier = Modifier.weight(if (i == 0) 1.5f else 1f)) } }
    t.rows.forEach { r ->
        Box(Modifier.fillMaxWidth().height(1.dp).background(VC.Border))
        Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            r.forEachIndexed { i, c -> Text(c, style = ts(12.sp, 15.sp, if (i == 3) FontWeight.Bold else FontWeight.Normal), textAlign = if (i == 0) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(if (i == 0) 1.5f else 1f)) }
        }
    }
    if (t.note.isNotBlank()) Small(t.note, modifier = Modifier.padding(top = 5.dp))
}

/** Rendement van de omvormers per maand; ‹ is een maand eerder. Alleen om te bekijken. */
@Composable
private fun InverterPanel(months: List<InverterMonth>, note: String) = Panel("Rendement omvormers") {
    var chosen by remember { mutableStateOf("") }
    val i = months.indexOfFirst { it.name == chosen }.coerceAtLeast(0)
    val m = months[i]
    @Composable
    fun Step(sign: String, label: String, to: Int) = Box(
        Modifier.size(44.dp).clickable(enabled = to in months.indices, onClickLabel = label) { chosen = months[to].name }, contentAlignment = Alignment.Center,
    ) { Text(sign, style = ts(22.sp, 24.sp, color = if (to in months.indices) VC.Text else VC.Muted.copy(alpha = 0.4f))) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Step("‹", "Vorige maand", i + 1)
        Text(m.name, style = ts(14.sp, 18.sp, FontWeight.SemiBold), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        Step("›", "Volgende maand", i - 1)
    }
    fun pct(v: Double?) = v?.let { f(it, 1) + "%" } ?: "–"
    @Composable
    fun Cells(cells: List<String>, header: Boolean, strong: Boolean = false) = Row(Modifier.padding(vertical = if (header) 3.dp else 6.dp)) {
        cells.forEachIndexed { c, t ->
            Text(t, style = if (header) ts(11.sp, 14.sp, color = VC.Muted) else ts(13.sp, 16.sp, if (c == 3 || strong) FontWeight.Bold else FontWeight.Normal),
                textAlign = if (c == 0) TextAlign.Start else TextAlign.End, maxLines = 1, modifier = Modifier.weight(if (c == 0) 1.4f else 1f))
        }
    }
    Cells(listOf("", "Laden", "Ontladen", "Samen"), header = true)
    m.rows.forEachIndexed { r, x ->
        Box(Modifier.fillMaxWidth().height(1.dp).background(VC.Border))
        Cells(listOf(x.name, pct(x.charge), pct(x.discharge), pct(x.both)), header = false, strong = r == 0)
    }
    if (m.rows.any { it.both == null }) Small("– betekent: nog te weinig gemeten.", modifier = Modifier.padding(top = 5.dp))
    if (m.warning.isNotBlank()) Small(m.warning, VC.Sun, Modifier.padding(top = 5.dp))
    if (note.isNotBlank()) Small(note, modifier = Modifier.padding(top = 5.dp))
}

@Composable
private fun HistoryPanel(d: BatteryHealth, enabled: Boolean, open: Long?, onOpen: (HealthEntry) -> Unit) = Panel("Historie") {
    if (d.reminder.isNotBlank()) Small(d.reminder, modifier = Modifier.padding(bottom = 6.dp))
    if (d.entries.isEmpty()) Small("Nog geen leersessie gedaan. De eerste meting is 100% gezond.")
    else {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) { listOf("Datum", "Capaciteit", "Gezondheid", "Rendement").forEachIndexed { i, h -> Text(h, style = ts(11.sp, 14.sp, color = VC.Muted), textAlign = if (i == 0) TextAlign.Start else TextAlign.End, maxLines = 1, modifier = Modifier.weight(1f)) } }
        d.entries.forEach { e ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(VC.Border))
            Column(
                Modifier.fillMaxWidth().background(if (e.id != 0L && e.id == open) VC.Sun.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable(enabled = enabled && e.id != 0L) { onOpen(e) }.padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Row {
                    listOf(e.date, e.capacity, e.health + if (e.flagged) " !" else "", e.efficiency).forEachIndexed { i, c ->
                        Text(c, style = ts(13.sp, 16.sp, color = if (i == 2 && e.flagged) VC.Sun else VC.Text), textAlign = if (i == 0) TextAlign.Start else TextAlign.End, maxLines = 1, modifier = Modifier.weight(if (i == 0) 1.15f else 1f))
                    }
                }
                if (e.note.isNotBlank() && (e.flagged || e.id != 0L && e.id == open)) Small(e.note, modifier = Modifier.padding(top = 3.dp))
            }
        }
        if (d.entries.any { it.id != 0L }) Small("Tik op een test voor de grafiek van toen.", modifier = Modifier.padding(top = 5.dp))
    }
    if (d.trends.isNotEmpty()) {
        var name by remember { mutableStateOf("") }
        val t = d.trends.firstOrNull { it.name == name } ?: d.trends.first()
        Spacer(Modifier.height(10.dp))
        Pills(d.trends.map { it.name to it.name }, t.name) { name = it }
        TrendChart(t)
    }
}

@Composable
private fun SettingsPanel(s: HealthSettings, can: Boolean, sessionBusy: Boolean, save: (() -> Unit, org.json.JSONObject.() -> Unit) -> Unit) = Panel("Instellingen leersessie") {
    // Eigen invoer blijft staan tot opslaan; zonder invoer volgt het scherm wat RESS stuurt
    var kw by remember { mutableStateOf<String?>(null) }
    var volt by remember { mutableStateOf<String?>(null) }
    var months by remember { mutableStateOf<Int?>(null) }
    val showKw = kw ?: f(s.watt / 1000.0, 1); val showVolt = volt ?: f(s.emptyVolt, 2)
    val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val w = showKw.replace(',', '.').toDoubleOrNull()?.let { (it * 1000).toInt() }
    val v = showVolt.replace(',', '.').toDoubleOrNull()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(showKw, { kw = it.take(5) }, label = { Text("Testvermogen") }, suffix = { Text("kW") }, singleLine = true, enabled = can, keyboardOptions = number, modifier = Modifier.weight(1f))
        OutlinedTextField(showVolt, { volt = it.take(5) }, label = { Text("Leeg bij cel") }, suffix = { Text("V") }, singleLine = true, enabled = can, keyboardOptions = number, modifier = Modifier.weight(1f))
    }
    Small("Herinnering voor een nieuwe leersessie", modifier = Modifier.padding(top = 10.dp, bottom = 5.dp))
    Pills(listOf(12 to "12 maanden", 6 to "6 maanden", 0 to "geen"), months ?: s.remindMonths, can) { months = it }
    Small("Houd testvermogen en leeg bij laagste cel elke sessie gelijk, dan zijn de metingen vergelijkbaar.", modifier = Modifier.padding(top = 8.dp))
    val wrong = when {
        w == null || w < 1000 || w > s.maxWatt + 50 -> "Testvermogen: 1 tot en met ${f(s.maxWatt / 1000.0, if (s.maxWatt % 1000 == 0) 0 else 1)} kW."
        v == null || v !in 2.8..3.2 -> "Leeg bij laagste cel: 2,80 tot en met 3,20 V."
        else -> null
    }
    val dirty = kw != null || volt != null || months != null
    if (sessionBusy) Small("Wijzigen kan niet tijdens een leersessie.", modifier = Modifier.padding(top = 6.dp))
    else if (dirty && wrong != null) Small(wrong, Alarm, Modifier.padding(top = 6.dp))
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Btn("Opslaan", can && dirty && wrong == null, VC.Green, filled = true) {
            save({ kw = null; volt = null; months = null }) { put("w", w).put("leegV", v).put("herinnerMnd", months ?: s.remindMonths) }
        }
        if (dirty) Btn("Annuleren", true, VC.Muted) { kw = null; volt = null; months = null }
    }
}

// ---- grafieken ----

private enum class Zoom(val label: String) { ALL("Hele test"), DISCHARGE("Ontladen"), CHARGE("Weer laden") }

/** Schaal van een vlak: van, tot en de rasterlijnen. */
private class Scale(val lo: Double, val hi: Double, val lines: List<Double>)

private fun scale(values: List<Double>, steps: List<Double>, min: Double, max: Double): Scale {
    val lo = minOf(min, values.minOrNull() ?: min); val hi = maxOf(max, values.maxOrNull() ?: max)
    val st = steps.firstOrNull { (hi - lo) / it <= 4.2 } ?: steps.last()
    val lines = generateSequence(ceil(lo / st) * st) { it + st }.takeWhile { it <= hi + 1e-9 }.toList()
    return Scale(lo - (hi - lo) * 0.06, hi + (hi - lo) * 0.06, lines)
}

@Composable
private fun GraphPanel(g: HealthGraph, title: String) = Panel(title) {
    var zoom by remember { mutableStateOf(Zoom.ALL) }
    var tapped by remember(g.stages.first().from) { mutableStateOf<HealthPoint?>(null) }
    val all = remember(g) { g.measured + g.expected }
    if (all.isEmpty()) { Small("De metingen van deze leersessie zijn er niet meer."); return@Panel }
    Pills(Zoom.entries.map { it to it.label }, zoom) { zoom = it; tapped = null }
    val p = tapped
    Text(
        if (p == null) "Tik in de grafiek voor de waarden." + (if (g.expected.isNotEmpty() && g.measured.isNotEmpty()) " Gestippeld = verwacht." else "")
        else "${hm(p.time)} · ${f(p.kw.toDouble(), 1)} kW · ${f(p.amps.toDouble(), 0)} A · ${f(p.volt.toDouble(), 1)} V" + if (g.expected.isNotEmpty() && p.time >= g.expected.first().time) " (verwacht)" else "",
        style = ts(12.sp, 16.sp, if (p == null) FontWeight.Normal else FontWeight.SemiBold, if (p == null) VC.Muted else VC.Text), modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
    )
    val part = when (zoom) { Zoom.ALL -> null; Zoom.DISCHARGE -> g.stages.firstOrNull { it.kind == 'o' }; Zoom.CHARGE -> g.stages.last() }
    val a0 = part?.from ?: g.stages.first().from; val b0 = part?.to ?: g.stages.last().to
    val edge = maxOf(60_000L, ((b0 - a0) * (if (part == null) 0.03 else 0.06)).toLong())
    val a = a0 - edge; val b = b0 + edge
    val panes = remember(g) {
        listOf(
            Pane("Vermogen (kW)", Color(0xFF3987E5), scale(all.map { it.kw.toDouble() }, listOf(2.0, 5.0, 10.0, 20.0), -1.0, 1.0)) { it.kw },
            Pane("Stroom (A)", Color(0xFFD95926), scale(all.map { it.amps.toDouble() }, listOf(50.0, 100.0, 200.0, 400.0), -20.0, 20.0)) { it.amps },
            Pane("Spanning (V)", Color(0xFF199E70), scale(all.map { it.volt.toDouble() }, listOf(1.0, 2.0, 4.0, 8.0, 10.0), 51.0, 53.0)) { it.volt },
        )
    }
    val tm = rememberTextMeasurer()
    val points by rememberUpdatedState(all); val from by rememberUpdatedState(a); val to by rememberUpdatedState(b)
    fun pick(x: Float, w: Float, left: Float) { val t = from + ((x - left) / (w - left)).coerceIn(0f, 1f) * (to - from); tapped = points.minByOrNull { abs(it.time - t) } }
    Canvas(
        Modifier.fillMaxWidth().height(390.dp)
            .pointerInput(Unit) { detectTapGestures { pick(it.x, size.width.toFloat(), 34.dp.toPx()) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> c.consume(); pick(c.position.x, size.width.toFloat(), 34.dp.toPx()) } },
    ) { healthGraph(g, panes, a, b, p, tm) }
}

private class Pane(val title: String, val color: Color, val scale: Scale, val value: (HealthPoint) -> Float)

/** Vermogen, stroom en spanning onder elkaar met één tijdas. Rood: de tijd zonder reserve. */
private fun DrawScope.healthGraph(g: HealthGraph, panes: List<Pane>, a: Long, b: Long, tapped: HealthPoint?, tm: TextMeasurer) {
    val left = 34.dp.toPx(); val right = size.width; val top = 20.dp.toPx(); val bottom = size.height - 20.dp.toPx(); val ph = (bottom - top) / panes.size
    fun x(t: Long) = left + (t - a).toFloat() / (b - a) * (right - left)
    val axis = ts(10.sp, 12.sp, color = VC.Muted)
    clipRect(left, 0f, right, size.height) {
        g.stages.forEach { s ->
            val w = x(s.to) - x(s.from)
            drawRoundRect(kindColor(s.kind), Offset(x(s.from), 5.dp.toPx()), Size(w, 6.dp.toPx()), CornerRadius(2.dp.toPx()))
            if (s.kind != 'w') drawRect(kindColor(s.kind), Offset(x(s.from), top), Size(w, bottom - top), alpha = 0.08f)
        }
        g.noReserve?.let { (f, t) ->
            drawRect(Color(0xFFFF1744), Offset(x(f), top - 4.dp.toPx()), Size(x(t) - x(f), bottom - top + 4.dp.toPx()), alpha = 0.24f)
            listOf(f, t).forEach { drawLine(Color(0xFFFF5252), Offset(x(it), top - 4.dp.toPx()), Offset(x(it), bottom), 1.dp.toPx()) }
        }
    }
    // Tijden: hele stappen vanaf middernacht
    val hours = (b - a) / 3_600_000.0
    val step = listOf(15, 30, 60, 120, 180, 360, 720).firstOrNull { hours * 60 / it <= 6 } ?: 720
    var t = Instant.ofEpochMilli(a).atZone(tZone).toLocalDate().atStartOfDay(tZone).toInstant().toEpochMilli()
    while (t <= b) {
        if (t >= a) tm.measure(hm(t), axis).let { drawText(it, topLeft = Offset((x(t) - it.size.width / 2).coerceIn(0f, right - it.size.width), bottom + 5.dp.toPx())) }
        t += step * 60_000L
    }
    panes.forEachIndexed { i, p ->
        val y0 = top + i * ph; val s = p.scale
        fun y(v: Double) = (y0 + ph - 5.dp.toPx() - (v - s.lo) / (s.hi - s.lo) * (ph - 22.dp.toPx())).toFloat()
        s.lines.forEach { v ->
            drawLine(VC.Muted.copy(alpha = if (v == 0.0) 0.6f else 0.25f), Offset(left, y(v)), Offset(right, y(v)), 1f)
            tm.measure(f(v, 0), axis).let { drawText(it, topLeft = Offset(left - 5.dp.toPx() - it.size.width, y(v) - it.size.height / 2)) }
        }
        fun path(l: List<HealthPoint>, joined: Boolean) = Path().apply {
            var last = 0L
            l.forEach { q ->
                val px = x(q.time); val py = y(p.value(q).toDouble())
                // Een gat in de metingen niet overbruggen
                if (last == 0L || !joined && q.time - last > 600_000) moveTo(px, py) else lineTo(px, py)
                last = q.time
            }
        }
        clipRect(left, 0f, right, size.height) {
            if (g.expected.isNotEmpty()) drawPath(path(g.expected, true), p.color, 0.85f, Stroke(1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
            if (g.measured.isNotEmpty()) {
                drawPath(path(g.measured, false), p.color, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round))
                if (g.expected.isNotEmpty()) g.measured.last().let { drawCircle(p.color, 4.dp.toPx(), Offset(x(it.time), y(p.value(it).toDouble()))) }
            }
            tapped?.let { drawCircle(Color.White, 3.5.dp.toPx(), Offset(x(it.time), y(p.value(it).toDouble()))) }
        }
        drawText(tm.measure(p.title, ts(11.sp, 13.sp, FontWeight.SemiBold)), topLeft = Offset(left + 5.dp.toPx(), y0))
    }
    tapped?.let { drawLine(VC.Text.copy(alpha = 0.6f), Offset(x(it.time), top), Offset(x(it.time), bottom), 1.dp.toPx()) }
    g.noReserve?.let { (f, to) ->
        val x0 = maxOf(left, x(f)); val x1 = minOf(right, x(to))
        if (x1 > x0) {
            val l = tm.measure("Geen reserve ${hm(f)} – ${hm(to)}", ts(11.sp, 14.sp, FontWeight.Bold, Color.White))
            val w = l.size.width + 10.dp.toPx(); val cx = ((x0 + x1) / 2 - w / 2).coerceIn(left, right - w); val cy = top + ph * 1.42f
            drawRoundRect(Color(0xFFC62828), Offset(cx, cy), Size(w, l.size.height + 6.dp.toPx()), CornerRadius(4.dp.toPx()))
            drawText(l, topLeft = Offset(cx + 5.dp.toPx(), cy + 3.dp.toPx()))
        }
    }
}

@Composable
private fun TrendChart(t: HealthTrend) {
    val tm = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height(140.dp).padding(top = 8.dp)) {
        val w = t.points.map { it.second }
        var st = t.step
        var hi = ceil(w.max() / st) * st; var lo = floor(w.min() / st) * st
        while ((hi - lo) / st > 3) { st *= 2; hi = ceil(w.max() / st) * st; lo = floor(w.min() / st) * st }
        if (hi - lo < 2 * st) lo = hi - 2 * st
        if (t.max != null && hi > t.max) hi = t.max
        val left = 34.dp.toPx(); val pad = 18.dp.toPx(); val top = 18.dp.toPx(); val bottom = size.height - 22.dp.toPx()
        fun x(i: Int) = left + pad + i * (size.width - left - 2 * pad) / (t.points.size - 1)
        fun y(v: Double) = (top + (hi - v) / (hi - lo) * (bottom - top)).toFloat()
        val axis = ts(10.sp, 12.sp, color = VC.Muted)
        var v = hi
        while (v >= lo - 1e-9) {
            drawLine(VC.Border, Offset(left, y(v)), Offset(size.width, y(v)), 1f)
            tm.measure(f(v, t.digits), axis).let { drawText(it, topLeft = Offset(left - 5.dp.toPx() - it.size.width, y(v) - it.size.height / 2)) }
            v -= st
        }
        val c = Color(0xFF3987E5)
        for (i in 1 until w.size) drawLine(c, Offset(x(i - 1), y(w[i - 1])), Offset(x(i), y(w[i])), 2.dp.toPx(), StrokeCap.Round)
        w.forEachIndexed { i, p -> drawCircle(c, 4.dp.toPx(), Offset(x(i), y(p))) }
        val every = ceil(t.points.size / 5.0).toInt().coerceAtLeast(1)
        t.points.forEachIndexed { i, (l, _) -> if ((t.points.size - 1 - i) % every == 0) tm.measure(l, axis).let { drawText(it, topLeft = Offset((x(i) - it.size.width / 2).coerceAtMost(size.width - it.size.width), bottom + 8.dp.toPx())) } }
        tm.measure(f(w.last(), t.digits) + t.unit, ts(11.sp, 13.sp, FontWeight.Bold)).let { drawText(it, topLeft = Offset((x(w.size - 1) - it.size.width / 2).coerceAtMost(size.width - it.size.width), y(w.last()) - it.size.height - 6.dp.toPx())) }
    }
}
