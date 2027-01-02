package com.victronapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.CarReader
import com.victronapp.victron.DeviceStore
import com.victronapp.victron.Devices
import com.victronapp.victron.ExtDevice
import kotlinx.coroutines.CoroutineScope

/* Externe apparaten in Instellingen van RESS (vanaf RESS build 78): bekijken, koppelen, een andere naam en ontkoppelen. Alleen voor een beheerder. */

private class DeviceOrder(app: VictronApp, scope: CoroutineScope) : AdminOrder(app, scope) { val store: DeviceStore = app.ress.devices }

private val small get() = ts(12.sp, 16.sp, color = VC.Muted)

@Composable
private fun DeviceTile(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().background(VC.Bg, RoundedCornerShape(12.dp)).padding(12.dp), content = content)

@Composable
private fun StateLabel(text: String, ok: Boolean?) {
    val c = when (ok) { null -> VC.Muted; true -> VC.Green; false -> VC.Sun }
    Text(text, style = ts(12.sp, 16.sp, FontWeight.SemiBold, c), modifier = Modifier.background(c.copy(alpha = 0.16f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp))
}

@Composable
private fun Value(name: String, text: String, color: Color = VC.Text) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
    Text(name, Modifier.weight(1f), style = ts(14.sp, 18.sp, color = VC.Muted))
    Text(text, style = ts(14.sp, 18.sp, FontWeight.SemiBold, color), textAlign = TextAlign.End, modifier = Modifier.padding(start = 10.dp))
}

private fun moment(ms: Long) = "${dayLabel(ms).lowercase()} om ${hm(ms)}"

@Composable
fun DevicesBlock(app: VictronApp, d: Devices, live: Boolean, /** Vanaf RESS build 82. */ canAdd: Boolean = false) {
    val scope = rememberCoroutineScope()
    val order = remember { DeviceOrder(app, scope) }
    /** Uitgeklapt apparaat of nieuw apparaat waarvoor de pincode gevraagd wordt: één tegelijk, want er is één pincodeveld. */
    var open by remember { mutableStateOf<String?>(null) }
    fun show(id: String?) { open = id; order.clear() }
    // RESS ververst deze gegevens sneller zolang ze in beeld zijn
    DisposableEffect(Unit) {
        val page = app.ress.openPage.page; val before = page.value
        page.value = PAGE
        onDispose { page.compareAndSet(PAGE, before) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Een eigen apparaat meldt zelf wat het meet. RESS toont het alleen en stuurt er niets mee aan. Alleen een beheerder ziet dit.", style = small)
        if (!live) Text("Laatst ontvangen ${moment(d.at)}. Koppelen en wijzigen kan thuis via wifi of via VPN.", style = ts(12.sp, 16.sp, color = VC.Sun))
        d.linked.forEach { x -> key(x.id) { DeviceCard(order, x, open == x.id, live, { open = null }) { show(if (open == x.id) null else x.id) } } }
        Text(if (d.found.isEmpty()) "Apparaat koppelen" else "Nieuw gevonden", style = ts(14.sp, 18.sp, FontWeight.SemiBold), modifier = Modifier.padding(top = 4.dp))
        // De uitkomst van koppelen en ontkoppelen staat hier: het apparaat zelf is dan van plaats gewisseld
        if (open == null && order.about != READER && order.result?.second == true) Outcome(order, order.about.orEmpty())
        if (d.found.isEmpty()) Text("Geen nieuw apparaat gevonden. Sluit het aan en verbind het met de Cerbo, dan verschijnt het hier vanzelf.", style = small)
        d.found.forEach { n ->
            key(n.id) {
                DeviceTile {
                    fun link() = order.run(n.id, { open = null }) { by -> order.store.link(by, n.id) }
                    val asking = open == n.id && order.gate.ask
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(n.name, style = ts(15.sp, 20.sp, FontWeight.Bold)); Text(n.text, style = small) }
                        if (!n.tooNew && !n.waiting && !asking) ControlLock { OrangeButton(if (order.busy == n.id) "Bezig…" else "Koppelen", null, live && order.busy == null) { if (order.gate.ask) show(n.id) else link() } }
                    }
                    if (asking) {
                        AskPin(order)
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ show(null) }, Modifier.weight(1f)) { Text("Annuleren") }
                            OutlinedButton({ link() }, Modifier.weight(1f), enabled = live && order.can) { Text("Koppelen") }
                        }
                    }
                    if (order.result?.second == false) Outcome(order, n.id)
                }
            }
        }
        // Vanaf RESS build 82: een apparaat met een eigen basistopic, zoals ESPAltherma
        if (canAdd) DeviceTile {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Staat je apparaat er niet bij, of heeft het een eigen basistopic?", Modifier.weight(1f).padding(end = 10.dp), style = small)
                ControlLock { OrangeButton("Zelf toevoegen", null, live && order.busy == null) { show(ADD) } }
            }
        }
        d.reader?.let { ReaderCard(order, it, open == READER, live) { show(if (open == READER) null else READER) } }
        if (open == ADD) AddDialog(order, live) { show(null) }
        if (order.gate.ask) Text("Voor koppelen, ontkoppelen en een andere naam vraagt de app de pincode van een beheerder.", style = small)
    }
}

/** Een apparaat zelf toevoegen met zijn basistopic. */
@Composable
private fun AddDialog(order: DeviceOrder, live: Boolean, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var base by remember { mutableStateOf("") }
    val topic = base.trim()
    val wrong = topic.any { it.isWhitespace() || it == '+' || it == '#' }
    val id = ADDED
    AlertDialog(
        onDismissRequest = { if (order.busy == null) onClose() },
        title = { Text("Apparaat zelf toevoegen", style = ts(20.sp, 25.sp, FontWeight.SemiBold)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { if (it.length <= Devices.NAME_MAX) name = it }, label = { Text("Naam") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    base, { if (it.length <= Devices.BASE_MAX) base = it }, label = { Text("Basistopic") }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = wrong,
                    supportingText = if (wrong) { { Text("Een spatie, + of # kan niet in het basistopic.") } } else null,
                )
                Text("Neem het basistopic precies zo over als het in het apparaat staat, zonder het laatste deel zoals LWT of status.", style = ts(13.sp, 18.sp, color = VC.Muted))
                Text("Dit werkt voor ESPAltherma en voor apparaten die de afspraken van RESS volgen.", style = ts(13.sp, 18.sp, color = VC.Muted))
                AskPin(order)
                if (order.result?.second == false) Outcome(order, id)
            }
        },
        confirmButton = { TextButton({ order.run(id, { onClose() }) { by -> order.store.add(by, name.trim(), topic) } }, enabled = live && order.can && name.isNotBlank() && topic.isNotEmpty() && !wrong) { Text(if (order.busy == id) "Bezig…" else "Toevoegen") } },
        dismissButton = { TextButton(onClose, enabled = order.busy == null) { Text("Annuleren") } },
    )
}

/** Wifi, batterij, voeding en werktijd: altijd bovenaan. */
@Composable
private fun OwnValues(d: ExtDevice, old: Boolean) = Column(
    Modifier.padding(top = 8.dp, bottom = 2.dp).fillMaxWidth().background(VC.Card, RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    d.top.chunked(2).forEach { r ->
        Row {
            r.forEach { f ->
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(f.name, style = ts(11.sp, 14.sp, color = VC.Muted), maxLines = 1)
                    Text(f.text.orEmpty(), style = ts(14.sp, 18.sp, FontWeight.SemiBold, if (old) VC.Muted else if (f.warn) VC.Sun else VC.Text))
                }
            }
            if (r.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun DeviceCard(order: DeviceOrder, d: ExtDevice, all: Boolean, live: Boolean, gone: () -> Unit, toggle: () -> Unit) = DeviceTile {
    var sure by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(d.name, style = ts(15.sp, 20.sp, FontWeight.Bold))
            if (d.make.isNotBlank()) Text(d.make, style = ts(11.sp, 15.sp, color = VC.Muted))
        }
        StateLabel(d.state, if (live) d.ok else null)
    }
    if (d.tooNew) Text("Dit apparaat vraagt een nieuwere versie van RESS.", style = ts(13.sp, 18.sp, color = VC.Sun), modifier = Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(6.dp))
    val old = !d.fresh || !live
    if (d.top.isNotEmpty()) OwnValues(d, old)
    @Composable fun Fields(list: List<com.victronapp.victron.DeviceField>) = list.forEach { f -> Value(f.name, f.text ?: "onbekend", if (f.text == null || old) VC.Muted else if (f.warn) VC.Sun else VC.Text) }
    if (all) d.groups.forEach { (g, list) ->
        if (g.isNotBlank()) Text(g, style = ts(12.sp, 16.sp, FontWeight.SemiBold, VC.Blue), modifier = Modifier.padding(top = 6.dp))
        Fields(list)
    } else Fields(d.rest.filter { it.main })
    d.web?.let { url ->
        val context = LocalContext.current
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OrangeButton("Webpagina openen", null, true) {
                runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { android.widget.Toast.makeText(context, "Er is geen browser om de pagina te openen.", android.widget.Toast.LENGTH_LONG).show() }
            }
            Text("thuis via wifi of via VPN", style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(start = 10.dp))
        }
    }
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(d.at?.let { "Gemeten ${moment(it)}" } ?: "Nog geen meting", Modifier.weight(1f), style = ts(11.sp, 15.sp, color = VC.Muted))
        Text(if (all) "Toon minder" else "Toon alles", style = ts(13.sp, 18.sp, FontWeight.SemiBold, VC.Blue), modifier = Modifier.clickable(onClick = toggle).padding(6.dp))
    }
    if (!all) return@DeviceTile
    HorizontalDivider(color = VC.Border, modifier = Modifier.padding(vertical = 8.dp))
    var name by remember(d.name) { mutableStateOf(d.name) }
    var web by remember(d.webOwn) { mutableStateOf(d.webOwn) }
    val new = name.trim(); val page = web.trim()
    val changed = new != d.name || d.knowsWeb && page != d.webOwn
    ControlLock {
        Column {
            OutlinedTextField(name, { if (it.length <= Devices.NAME_MAX) name = it }, label = { Text("Naam") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            d.base?.let { Text("Basistopic: $it", style = small, modifier = Modifier.padding(top = 4.dp)) }
            if (d.knowsWeb) OutlinedTextField(
                web, { if (it.length <= Devices.WEB_MAX) web = it }, label = { Text("Webadres") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), supportingText = { Text("Het IP-adres van het apparaat in je eigen netwerk. Laat het leeg als het apparaat zijn adres zelf meldt.") },
            )
            AskPin(order)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ sure = true }, Modifier.weight(1f), enabled = live && order.can) { Text("Ontkoppelen", color = if (live && order.can) VC.Red else Color.Unspecified, maxLines = 1) }
                OutlinedButton({ order.run(d.id) { by -> order.store.rename(by, d.id, new, page.takeIf { d.knowsWeb }) } }, Modifier.weight(1f), enabled = live && order.can && new.isNotEmpty() && changed) { Text(if (order.busy == d.id) "Bezig…" else if (d.knowsWeb) "Opslaan" else "Naam opslaan", maxLines = 1) }
            }
        }
    }
    Outcome(order, d.id)
    if (sure) ConfirmDialog("Apparaat ontkoppelen?", "RESS toont daarna geen waarden meer van ${d.name}. Je kunt het altijd opnieuw koppelen.", onDismiss = { sure = false }) {
        order.run(d.id, gone) { by -> order.store.unlink(by, d.id) }
    }
}

/** Accustand van de auto: of de lezer werkt en hoelang een meting telt. */
@Composable
private fun ReaderCard(order: DeviceOrder, r: CarReader, all: Boolean, live: Boolean, toggle: () -> Unit) = DeviceTile {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Accustand van de auto (OBD2)", Modifier.weight(1f).padding(end = 8.dp), style = ts(15.sp, 20.sp, FontWeight.Bold))
        StateLabel(when (r.online) { null -> "nog niets ontvangen"; true -> "online"; false -> "offline" }, if (live) r.online else null)
    }
    Spacer(Modifier.height(6.dp))
    r.cars.forEach { c -> Value(c.name, c.soc?.let { "$it%" } ?: "-"); Text(c.at?.let { "gemeten ${moment(it)}" } ?: "nog geen meting", style = ts(11.sp, 15.sp, color = VC.Muted)) }
    if (r.found) Text("Er is een nieuwe dongle gemeld. Koppel hem bij Laadpaal.", style = ts(13.sp, 18.sp, color = VC.Sun), modifier = Modifier.padding(top = 4.dp))
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Een meting telt ${r.validHours} uur", Modifier.weight(1f), style = ts(11.sp, 15.sp, color = VC.Muted))
        Text(if (all) "Toon minder" else "Wijzigen", style = ts(13.sp, 18.sp, FontWeight.SemiBold, VC.Blue), modifier = Modifier.clickable(onClick = toggle).padding(6.dp))
    }
    if (!all) return@DeviceTile
    var text by remember(r.validHours) { mutableStateOf("${r.validHours}") }
    val hours = text.toIntOrNull()?.takeIf { it in Devices.HOURS }
    ControlLock {
        Column {
            OutlinedTextField(
                text, { v -> if (v.length <= 2 && v.all(Char::isDigit)) text = v }, label = { Text("Meting geldig (uur)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), supportingText = { Text("1 tot en met 48. Daarna vul je de accustand zelf in") },
            )
            AskPin(order)
            OutlinedButton({ hours?.let { h -> order.run(READER) { by -> order.store.validHours(by, h) } } }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = live && order.can && hours != null && hours != r.validHours) { Text(if (order.busy == READER) "Bezig…" else "Opslaan") }
        }
    }
    Outcome(order, READER)
}

private const val READER = "lezer"
private const val ADD = "zelf toevoegen"
private const val ADDED = "toegevoegd"
private const val PAGE = "apparaten"
