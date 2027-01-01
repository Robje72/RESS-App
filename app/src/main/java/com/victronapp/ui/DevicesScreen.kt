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
import kotlinx.coroutines.launch

/* Externe apparaten in Instellingen van RESS (vanaf RESS build 78): bekijken, koppelen, een andere naam en ontkoppelen. Alleen voor een beheerder. */

/** Eén opdracht tegelijk, met de pincode van de beheerder. [about]: bij welk apparaat de uitkomst hoort. */
private class DeviceOrder(app: VictronApp, private val scope: CoroutineScope) {
    val store: DeviceStore = app.ress.devices
    val gate = AdminGate(app)
    var busy by mutableStateOf<String?>(null)
        private set
    var about by mutableStateOf<String?>(null)
        private set
    var result by mutableStateOf<Pair<String, Boolean>?>(null)
        private set
    val can get() = busy == null && (!gate.ask || gate.pin.length in 4..8)

    fun clear() { about = null; result = null; gate.pin = "" }

    fun run(id: String, done: () -> Unit = {}, act: suspend (Pair<String, String>) -> DeviceStore.Result) {
        if (busy != null) return
        val by = gate.by() ?: return
        busy = id; about = id; result = null
        scope.launch {
            when (val r = act(by)) {
                is DeviceStore.Result.Ok -> { result = r.text to true; done() }
                is DeviceStore.Result.No -> { if (r.admin) gate.rejected(); result = r.text to false }
            }
            busy = null
        }
    }
}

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

@Composable
private fun Outcome(o: DeviceOrder, id: String) {
    if (o.about == id) o.result?.let { (t, ok) -> Text(t, style = ts(13.sp, 18.sp, color = if (ok) VC.Green else VC.Red), modifier = Modifier.padding(top = 6.dp)) }
}

/** Alleen als de app de pincode nog niet kent. */
@Composable
private fun AskPin(o: DeviceOrder) { o.gate.label?.let { PinField(o.gate.pin, { p -> o.gate.pin = p }, label = it, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) } }

private fun moment(ms: Long) = "${dayLabel(ms).lowercase()} om ${hm(ms)}"

@Composable
fun DevicesBlock(app: VictronApp, d: Devices, live: Boolean) {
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
                        if (!n.tooNew && !asking) ControlLock { OrangeButton(if (order.busy == n.id) "Bezig…" else "Koppelen", null, live && order.busy == null) { if (order.gate.ask) show(n.id) else link() } }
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
        d.reader?.let { ReaderCard(order, it, open == READER, live) { show(if (open == READER) null else READER) } }
        if (order.gate.ask) Text("Voor koppelen, ontkoppelen en een andere naam vraagt de app de pincode van een beheerder.", style = small)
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
    @Composable fun Fields(list: List<com.victronapp.victron.DeviceField>) = list.forEach { f -> Value(f.name, f.text ?: "onbekend", if (f.text == null || old) VC.Muted else if (f.warn) VC.Sun else VC.Text) }
    if (all) d.groups.forEach { (g, list) ->
        if (g.isNotBlank()) Text(g, style = ts(12.sp, 16.sp, FontWeight.SemiBold, VC.Blue), modifier = Modifier.padding(top = 6.dp))
        Fields(list)
    } else Fields(d.fields.filter { it.main })
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(d.at?.let { "Gemeten ${moment(it)}" } ?: "Nog geen meting", Modifier.weight(1f), style = ts(11.sp, 15.sp, color = VC.Muted))
        Text(if (all) "Toon minder" else "Toon alles", style = ts(13.sp, 18.sp, FontWeight.SemiBold, VC.Blue), modifier = Modifier.clickable(onClick = toggle).padding(6.dp))
    }
    if (!all) return@DeviceTile
    HorizontalDivider(color = VC.Border, modifier = Modifier.padding(vertical = 8.dp))
    var name by remember(d.name) { mutableStateOf(d.name) }
    val new = name.trim()
    ControlLock {
        Column {
            OutlinedTextField(name, { if (it.length <= Devices.NAME_MAX) name = it }, label = { Text("Naam") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            AskPin(order)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ sure = true }, Modifier.weight(1f), enabled = live && order.can) { Text("Ontkoppelen", color = if (live && order.can) VC.Red else Color.Unspecified, maxLines = 1) }
                OutlinedButton({ order.run(d.id) { by -> order.store.rename(by, d.id, new) } }, Modifier.weight(1f), enabled = live && order.can && new.isNotEmpty() && new != d.name) { Text(if (order.busy == d.id) "Bezig…" else "Naam opslaan", maxLines = 1) }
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
private const val PAGE = "apparaten"
