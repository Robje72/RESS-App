package com.victronapp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.BatteryUnit
import com.victronapp.victron.DeviceStore
import com.victronapp.victron.FoundInverters
import com.victronapp.victron.GridLimit
import com.victronapp.victron.Layout
import com.victronapp.victron.SetupInput
import com.victronapp.victron.SetupLists
import com.victronapp.victron.SetupProposal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/* Jouw opstelling en Snel instellen in Instellingen van RESS (vanaf RESS build 82). Alleen voor een beheerder; de Cerbo verandert pas iets na een bevestiging. */

/** Eén opdracht tegelijk, met de pincode van de beheerder. [about]: waar de uitkomst bij hoort. */
internal open class AdminOrder(app: VictronApp, private val scope: CoroutineScope) {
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

@Composable
internal fun Outcome(o: AdminOrder, id: String) {
    if (o.about == id) o.result?.let { (t, ok) -> Text(t, style = ts(13.sp, 18.sp, color = if (ok) VC.Green else VC.Red), modifier = Modifier.padding(top = 6.dp)) }
}

/** Alleen als de app de pincode nog niet kent. */
@Composable
internal fun AskPin(o: AdminOrder) { o.gate.label?.let { PinField(o.gate.pin, { p -> o.gate.pin = p }, label = it, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) } }

private val small get() = ts(12.sp, 16.sp, color = VC.Muted)

@Composable
private fun Small(text: String, modifier: Modifier = Modifier) = Text(text, style = small, modifier = modifier)

@Composable
private fun InfoBox(text: String, color: Color = VC.Blue) =
    Text(text, style = ts(13.sp, 18.sp), modifier = Modifier.fillMaxWidth().background(color.copy(alpha = 0.14f), RoundedCornerShape(10.dp)).padding(10.dp))

@Composable
private fun Line(name: String, value: String, sub: String? = null, color: Color = VC.Text, end: @Composable RowScope.() -> Unit = {}) = Column {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(name, style = ts(14.sp, 18.sp)); if (!sub.isNullOrBlank()) Small(sub) }
        Text(value, style = ts(14.sp, 18.sp, FontWeight.SemiBold, color), textAlign = TextAlign.End, modifier = Modifier.padding(start = 10.dp))
        end()
    }
    HorizontalDivider(color = VC.Border)
}

/** Keuze uit een lijst: tikken opent de lijst. */
@Composable
internal fun <T> PickField(label: String, value: T?, options: List<Pair<T, String>>, modifier: Modifier = Modifier, empty: String = "Kies…", enabled: Boolean = true, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shown = options.firstOrNull { it.first == value }?.second
    Column(modifier) {
        Small(label, Modifier.padding(bottom = 4.dp))
        Row(
            Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Color(0xFF4A5160), RoundedCornerShape(10.dp)).clickable(enabled = enabled) { open = true }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shown ?: empty, style = ts(15.sp, 19.sp, color = if (shown == null || !enabled) VC.Muted else VC.Text), maxLines = 1, modifier = Modifier.weight(1f))
            Text("▾", style = ts(13.sp, 16.sp, color = VC.Muted))
        }
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(label, style = ts(18.sp, 23.sp, FontWeight.SemiBold)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (v, t) ->
                    Text(t, style = ts(15.sp, 20.sp, if (v == value) FontWeight.Bold else FontWeight.Normal, if (v == value) VC.Blue else VC.Text), modifier = Modifier.fillMaxWidth().clickable { open = false; if (v != value) onPick(v) }.padding(vertical = 11.dp, horizontal = 4.dp))
                }
            }
        },
        confirmButton = { TextButton({ open = false }) { Text("Annuleren") } },
    )
}

/** Leeg = niet ingevuld. Een waarde die niet in de lijst staat blijft te zien. */
private fun fuses(list: List<Int>, none: String?, now: Int?): List<Pair<Int, String>> =
    (if (none == null) emptyList() else listOf(0 to none)) + (list + listOfNotNull(now?.takeIf { it > 0 })).distinct().sorted().map { it to "$it A" }

private fun places(layout: Layout?) = listOf("" to if (layout?.placeCerbo != null) "Volgens de Cerbo" else "Nog niet gekozen") + Layout.PLACES

// ---------- Jouw opstelling ----------

/** Korte omschrijving onder de naam van het blok. */
internal fun layoutSummary(settings: Map<String, Any?>): String {
    val l = Layout.of(settings)
    return listOfNotNull(l?.phaseAmps?.let { "${SetupInput.plain(it)} A per fase" }, Layout.input(settings)?.let { "ingangsstroom ${it.amps} A" }).joinToString(", ").ifBlank { "Nog niets gelezen van de Cerbo" }
}

/** Een waarde van de Cerbo die gewijzigd wordt. [kind]: "afname", "terug" of "ingang". */
private class Change(val kind: String, val name: String, val now: GridLimit, val min: Int, val max: Int) { val input get() = kind == "ingang" }

@Composable
private fun RowScope.Station(name: String, value: String, mark: Boolean = false) =
    Column(Modifier.weight(1f).border(1.dp, if (mark) VC.Sun else VC.BattFrame, RoundedCornerShape(8.dp)).padding(vertical = 7.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(name, style = ts(12.sp, 15.sp, color = VC.Muted), maxLines = 1); Text(value, style = ts(14.sp, 18.sp, FontWeight.SemiBold), maxLines = 1)
    }

@Composable
private fun Arrow() = Text("→", style = ts(14.sp, 18.sp, color = VC.Muted), modifier = Modifier.padding(horizontal = 4.dp))

/** De weg van het net naar huis en laadpaal, met de zekeringen die zijn ingevuld. */
@Composable
private fun Flow(l: Layout?, i: SetupInput) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    fun a(v: Int?) = v?.let { "$it A" } ?: "?"
    val before = l?.place == "in" || l?.place == "beide"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Station("Net", a(l?.mainFuse ?: i.mainA)); Arrow()
        if (before) { Station("Huis en auto", " "); Arrow() }
        Station("Zekering", a(i.inA)); Arrow()
        Station("Omvormers", i.count?.let { "$it ×" } ?: "?")
    }
    if (l?.place != "in") Row(verticalAlignment = Alignment.CenterVertically) { Arrow(); Station("Huis", a(i.outA)); Spacer(Modifier.width(8.dp)); Station("Laadpaal", a(i.evA)) }
}

@Composable
internal fun LayoutBlock(app: VictronApp, settings: Map<String, Any?>, live: Boolean) {
    val scope = rememberCoroutineScope()
    val order = remember { AdminOrder(app, scope) }
    val l = Layout.of(settings); val input = Layout.input(settings); val kept = SetupInput.of(settings)
    var change by remember { mutableStateOf<Change?>(null) }
    var place by remember(kept.place) { mutableStateOf(kept.place.orEmpty()) }
    var inA by remember(kept.inA) { mutableStateOf(kept.inA ?: 0) }
    var evA by remember(kept.evA) { mutableStateOf(kept.evA ?: 0) }
    var read by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var reading by remember { mutableStateOf(false) }
    val free = live && order.busy == null && !reading
    fun open(c: Change) { order.clear(); read = null; change = c }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Small("Gelezen van de Cerbo. RESS past deze waarden nooit vanzelf aan.")
        Flow(l, kept)
        Column {
            @Composable fun Set(name: String, value: String, c: Change?, sub: String? = null) = Line(name, value, sub) { if (c != null) { Spacer(Modifier.width(12.dp)); OrangeButton("Aanpassen", null, free) { open(c) } } }
            (l?.acNames ?: listOf("AC ingang 1" to "onbekend")).forEach { (n, v) -> Line(n, v) }
            Line("Verbruikers", when (l?.placeCerbo) { "uit" -> "Alleen AC uitgang"; "in" -> "Alleen AC ingang"; "beide" -> "AC ingang en uitgang"; else -> "onbekend" })
            Line("Netmeting", when (l?.meter) { "extern" -> "Externe meter"; "omvormer" -> "Omvormer/lader"; else -> "onbekend" })
            fun text(g: GridLimit?) = g?.text ?: if (l?.meter == "omvormer") "niet van toepassing" else "onbekend"
            fun limit(kind: String, name: String, g: GridLimit?, min: Int) = if (g != null && l?.fuse != null) Change(kind, name, g, min, l.fuse) else null
            Set("Grens afname, per fase", text(l?.import), limit("afname", "Grens afname", l?.import, 6))
            Set("Grens teruglevering, per fase", text(l?.export), limit("terug", "Grens teruglevering", l?.export, 1), if (l?.needsFuse == true) "Vul eerst de hoofdzekering in bij Snel instellen om deze grenzen te wijzigen." else null)
            Line("Peak shaving", when (l?.peak) { "altijd" -> "Altijd"; "minsoc" -> "Alleen boven de minimale SoC"; else -> "onbekend" })
            Set("Ingangsstroom omvormers", input?.let { "${it.amps} A" } ?: "onbekend", input?.takeIf { it.fixed == null }?.let { Change("ingang", "Ingangsstroom omvormers", GridLimit(it.amps), it.min, it.max) }, input?.fixed)
        }
        Outcome(order, CHANGE)

        Text("Zelf kiezen", style = ts(14.sp, 18.sp, FontWeight.SemiBold), modifier = Modifier.padding(top = 6.dp))
        PickField("Waar zitten huis en auto?", place, places(l)) { place = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            PickField("Zekering vóór elke omvormer (AC-in)", inA, fuses(Layout.FUSES, "Niet ingevuld", kept.inA), Modifier.weight(1f)) { inA = it }
            PickField("Zekering laadpaal", evA, fuses(Layout.FUSES, "Niet ingevuld", kept.evA), Modifier.weight(1f)) { evA = it }
        }
        Small("De zekering van de laadpaal begrenst alleen de auto. De grens van het net blijft gelijk.")
        if (l?.phaseAmps != null && l.gridKw != null) InfoBox("RESS haalt nooit meer dan ${SetupInput.plain(l.phaseAmps)} A per fase uit het net (${SetupInput.plain(l.gridKw)} kW).")
        val dirty = place != kept.place.orEmpty() || inA != (kept.inA ?: 0) || evA != (kept.evA ?: 0)
        if (dirty && change == null) AskPin(order)
        PillButton(if (order.busy == KEEP) "Bezig…" else "Opslaan", { read = null; order.run(KEEP) { by -> app.ress.setup.keep(by, place.ifBlank { null }, inA.takeIf { it > 0 }, evA.takeIf { it > 0 }) } }, enabled = free && dirty && order.can)
        if (!dirty) Outcome(order, KEEP) else if (order.result?.second == false) Outcome(order, KEEP)
        TextButton({
            reading = true; read = null; order.clear()
            scope.launch { val f = app.ress.setup.find(); reading = false; read = if (f.type != null) "Gelezen van de Cerbo." to true else f.text to false }
        }, Modifier.fillMaxWidth(), enabled = free) { Text(if (reading) "Lezen van de Cerbo…" else "Opnieuw lezen van de Cerbo") }
        read?.let { (t, ok) -> Text(t, style = ts(13.sp, 18.sp, color = if (ok) VC.Green else VC.Sun)) }
    }
    change?.let { c ->
        ChangeDialog(order, c, c.input && kept.inA != null, kept.inA, live, { change = null }) { a ->
            order.run(CHANGE, { change = null }) { by -> if (c.input) app.ress.setup.inputCurrent(by, a, c.now.amps ?: 0) else app.ress.setup.gridLimit(by, c.kind, a, c.now) }
        }
    }
}

private const val CHANGE = "wijzig"
private const val KEEP = "opstelling"

@Composable
private fun ChangeDialog(order: AdminOrder, c: Change, knowsFuse: Boolean, fuse: Int?, live: Boolean, onClose: () -> Unit, onConfirm: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val new = text.toIntOrNull()
    val good = new != null && new in c.min..c.max
    AlertDialog(
        onDismissRequest = { if (order.busy == null) onClose() },
        title = { Text("${c.name} wijzigen?", style = ts(20.sp, 25.sp, FontWeight.SemiBold)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    text, { v -> if (v.length <= 3 && v.all(Char::isDigit)) text = v }, label = { Text("Nieuwe waarde (A)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    isError = text.isNotEmpty() && !good, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text(if (!c.input && new != null && new > c.max) "Hoger dan de zekering van ${c.max} A kan niet." else "Van ${c.min} tot en met ${c.max} A" + if (c.input) "" else ", de zekering") },
                )
                Row(Modifier.fillMaxWidth().background(VC.Bg, RoundedCornerShape(12.dp)).padding(14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) { Small("Nu"); Text(c.now.text, style = ts(22.sp, 27.sp, FontWeight.Bold, VC.Muted)) }
                    Text("→", style = ts(22.sp, 27.sp, color = VC.Muted), modifier = Modifier.padding(horizontal = 24.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) { Small("Wordt"); Text(if (good) "$new A" else "-", style = ts(22.sp, 27.sp, FontWeight.Bold, VC.Sun)) }
                }
                Text(if (c.input) "Dit verandert de instelling van de omvormers op de Cerbo." else "Dit verandert de instelling van de Cerbo.", style = ts(13.sp, 18.sp))
                if (c.input && knowsFuse && good && new!! > (fuse ?: 0)) InfoBox("Dit is meer dan de zekering vóór de omvormers ($fuse A).", VC.Sun)
                AskPin(order)
                if (order.result?.second == false) Outcome(order, CHANGE)
            }
        },
        confirmButton = { TextButton({ if (good) onConfirm(new!!) }, enabled = live && good && new != c.now.amps && order.can) { Text(if (order.busy != null) "Bezig…" else "Ja, wijzigen") } },
        dismissButton = { TextButton(onClose, enabled = order.busy == null) { Text("Annuleren") } },
    )
}

// ---------- Snel instellen ----------

@Composable
private fun SetupCard(title: String, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(14.dp)).border(1.dp, VC.Border, RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
) { Text(title, style = ts(16.sp, 20.sp, FontWeight.SemiBold)); content() }

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) = OutlinedTextField(
    value, { v -> if (v.length <= 7 && v.all { it.isDigit() || it == ',' || it == '.' } && v.count { it == ',' || it == '.' } <= 1) onChange(v.replace('.', ',')) },
    label = { Text(label, maxLines = 1) }, singleLine = true, modifier = modifier, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
)

/** Omvormers, zekeringen en accu's kiezen; RESS rekent de vermogens uit. Vóór het opslaan staat er wat er verandert. */
@Composable
internal fun QuickSetupScreen(app: VictronApp, settings: Map<String, Any?>, live: Boolean, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val scope = rememberCoroutineScope()
    val store = app.ress.setup
    val order = remember { AdminOrder(app, scope) }
    val layout = Layout.of(settings)
    val kept = remember { SetupInput.of(settings) }
    var i by remember { mutableStateOf(kept) }
    var same by remember { mutableStateOf(kept.sameUnits) }
    /** De accu's komen uit de totalen: bij een ander aantal opnieuw verdelen, tot er een getal is aangepast. */
    var spread by remember { mutableStateOf(kept.units == null) }
    var lists by remember { mutableStateOf<SetupLists?>(null) }
    var found by remember { mutableStateOf<FoundInverters?>(null) }
    var finding by remember { mutableStateOf(false) }
    var proposal by remember { mutableStateOf<SetupProposal?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var counting by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    var again by remember { mutableStateOf(0) }
    fun edit(new: SetupInput) { i = new; order.clear() }
    fun find() {
        finding = true
        scope.launch {
            val f = store.find(); found = f; finding = false
            if (f.type != null) edit(i.copy(type = f.type, count = i.count ?: f.count?.takeIf { f.phases == i.phases }, maxChargeA = f.maxChargeA))
        }
    }
    LaunchedEffect(live, again) {
        if (!live || lists != null) return@LaunchedEffect
        val (l, error) = store.lists(); lists = l; problem = error
        if (l != null && kept.type.isBlank()) find()
    }
    // RESS rekent mee zodra er iets wijzigt; even wachten tot het typen klaar is
    LaunchedEffect(i, lists, live) {
        if (lists == null || !live) return@LaunchedEffect
        counting = true; delay(500)
        val (p, error) = store.propose(i)
        proposal = p; problem = error; counting = false
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("‹ Instellingen", style = ts(15.sp, 20.sp, FontWeight.SemiBold, VC.Blue), modifier = Modifier.clickable(onClick = onClose).padding(4.dp))
        Text("Snel instellen", style = ts(20.sp, 25.sp, FontWeight.Bold), modifier = Modifier.padding(horizontal = 4.dp))
        if (!live) InfoBox("Snel instellen kan thuis via wifi of via VPN, als RESS verbonden is.", VC.Sun)
        val fuseList = lists?.fuses?.ifEmpty { null } ?: Layout.FUSES
        ControlLock {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetupCard("1. Omvormers en aansluiting") {
                    if (finding) InfoBox("Omvormers zoeken op de Cerbo…") else found?.let { InfoBox(it.text + if (it.type != null) " Controleer dit en vul de rest in." else "", if (it.type != null) VC.Green else VC.Sun) }
                    PickField("Type omvormer (per stuk, tot 10 kW)", i.type.ifBlank { null }, (lists?.types ?: listOfNotNull(i.type.takeIf { it.isNotBlank() && it != OWN })).map { it to it } + (OWN to "Mijn omvormer staat er niet bij")) { edit(i.copy(type = it, maxChargeA = null)) }
                    if (i.type == OWN) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Vermogen per stuk (W)", i.ownW, Modifier.weight(1f)) { edit(i.copy(ownW = it)) }
                        NumberField("Laadstroom per stuk (A)", i.ownA, Modifier.weight(1f)) { edit(i.copy(ownA = it)) }
                    }
                    PickField("Waar zitten huis en auto?", i.place.orEmpty(), places(layout)) { edit(i.copy(place = it.ifBlank { null })) }
                    layout?.placeCerbo?.let { p -> Layout.PLACES.firstOrNull { it.first == p }?.let { Small("Op de Cerbo staat: ${it.second.lowercase()}.") } }
                    val now = i.phases?.let { f -> i.mainA?.let { a -> f to a } }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PickField("Netaansluiting", now, ((lists?.grids ?: emptyList()) + listOfNotNull(now)).distinct().map { it to "${it.first} x ${it.second} A" }, Modifier.weight(1f)) { n ->
                            val (f, a) = n; val ok = SetupInput.counts(f)
                            edit(i.copy(phases = f, mainA = a, count = i.count?.takeIf { it in ok } ?: found?.takeIf { it.phases == f }?.count?.takeIf { it in ok }))
                        }
                        PickField("Aantal omvormers", i.count, SetupInput.counts(i.phases).map { n -> n to if (i.phases == 3 && n >= 3) "$n (${n / 3} per fase)" else "$n" }, Modifier.weight(1f), enabled = i.phases != null) { edit(i.copy(count = it)) }
                    }
                    Small("Zit er tussen de meterkast en de omvormers een kleinere hoofdzekering, kies dan die.")
                    TextButton({ find() }, Modifier.fillMaxWidth(), enabled = live && !finding) { Text("Omvormers opnieuw zoeken") }
                }
                SetupCard("2. Zekeringen") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                        PickField("Vóór elke omvormer (AC-in)", i.inA, fuses(fuseList, null, i.inA), Modifier.weight(1f)) { edit(i.copy(inA = it)) }
                        PickField("Huis (AC-out)", i.outA, fuses(fuseList, null, i.outA), Modifier.weight(1f)) { edit(i.copy(outA = it)) }
                    }
                    PickField("Laadpaal", i.evA ?: 0, fuses(fuseList, "Geen laadpaal, of onbekend", i.evA)) { a -> edit(i.copy(evA = a.takeIf { it > 0 })) }
                    Small("De zekering van de laadpaal begrenst alleen de auto. De grens van het net blijft gelijk.")
                }
                SetupCard("3. Accu's") {
                    val units = i.units
                    PickField("Aantal accu's", units?.size?.takeIf { it > 0 }, (1..16).map { it to "$it" }) { n ->
                        edit((if (spread) i.copy(units = null) else i).withUnits(n)); if (n == 1) same = true
                    }
                    if (units == null) {
                        NumberField("Capaciteit van alle accu's samen (kWh)", i.kwh, Modifier.fillMaxWidth()) { edit(i.copy(kwh = it)) }
                        NumberField("Max stroom van alle accu's samen (A)", i.amps, Modifier.fillMaxWidth()) { edit(i.copy(amps = it)) }
                        Small("Dit zijn de totalen die eerder zijn ingevuld. Kies het aantal accu's, dan verdeelt RESS ze.")
                    } else if (units.isNotEmpty()) {
                        if (units.size > 1) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Geldt voor elke accu", Modifier.weight(1f), style = ts(15.sp, 19.sp))
                            Switch(same, { on -> same = on; if (on) edit(i.copy(units = List(units.size) { units[0] })) }, colors = SwitchDefaults.colors(checkedTrackColor = VC.Blue))
                        }
                        fun set(n: Int, u: BatteryUnit) { spread = false; edit(i.copy(units = units.mapIndexed { k, old -> if (same || k == n) u else old })) }
                        (if (same) units.take(1) else units).forEachIndexed { n, u ->
                            if (!same) Text("Accu ${n + 1}", style = ts(14.sp, 18.sp, FontWeight.SemiBold))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField("Capaciteit (kWh)", u.kwh, Modifier.weight(1f)) { set(n, u.copy(kwh = it)) }
                                NumberField("Max stroom (A)", u.amps, Modifier.weight(1f)) { set(n, u.copy(amps = it)) }
                            }
                        }
                        if (units.size > 1) proposal?.takeIf { it.kwh != null && it.amps != null }?.let { p ->
                            Column(Modifier.fillMaxWidth().background(VC.Bg, RoundedCornerShape(10.dp)).padding(10.dp)) {
                                Text("Totaal: ${SetupInput.plain(p.kwh!!)} kWh en ${SetupInput.plain(p.amps!!)} A", style = ts(14.sp, 18.sp, FontWeight.SemiBold))
                                if (p.explain.isNotBlank()) Small(p.explain, Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                    if (proposal?.needsCar ?: Layout.needsCar(i.place ?: layout?.placeCerbo, layout?.meter)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Er laadt 's nachts een auto (ruimte vrijhouden)", Modifier.weight(1f), style = ts(15.sp, 19.sp))
                            Switch(i.car, { edit(i.copy(car = it)) }, colors = SwitchDefaults.colors(checkedTrackColor = VC.Blue))
                        }
                        Small("De thuisaccu laadt 's nachts dan zo nodig minder hard, zodat er ruimte blijft voor de auto en het huis.")
                    }
                }
                SetupCard("4. Voorstel") {
                    val p = proposal
                    if (problem != null) {
                        Text(problem!!, style = ts(13.sp, 18.sp, color = VC.Red))
                        if (lists == null) TextButton({ again++ }, Modifier.fillMaxWidth(), enabled = live) { Text("Opnieuw proberen") }
                    } else if (p == null) Small(if (counting) "RESS rekent…" else "Vul hierboven alles in. Daarna staan hier de waarden die RESS gaat gebruiken.")
                    else {
                        Column { p.rows.forEach { Line(it.label, it.show(it.value), it.why) } }
                        p.warnings.forEach { InfoBox(it, VC.Sun) }
                        p.info.forEach { InfoBox(it) }
                    }
                    PillButton(if (order.busy != null) "Bezig…" else "Opslaan", { order.clear(); sure = true }, enabled = live && p != null && problem == null && !counting && order.busy == null)
                    if (!sure) Outcome(order, SAVE)
                    Small("Je ziet daarna eerst wat er verandert. Er wijzigt pas iets als je dat bevestigt.")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    if (sure) proposal?.let { p ->
        val rows = remember { p.changes(settings) }
        AlertDialog(
            onDismissRequest = { if (order.busy == null) sure = false },
            title = { Text("Dit verandert er", style = ts(20.sp, 25.sp, FontWeight.SemiBold)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (rows.isEmpty()) Text("De vermogens en de capaciteit blijven gelijk. Alleen je keuzes worden bewaard.", style = ts(14.sp, 19.sp))
                    else Column {
                        rows.forEach { (name, was, new) ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                                Text(name, style = ts(13.sp, 17.sp, color = VC.Muted))
                                Row { Text("$was  →  ", style = ts(15.sp, 20.sp, color = VC.Muted)); Text(new, style = ts(15.sp, 20.sp, FontWeight.Bold, VC.Sun)) }
                            }
                            HorizontalDivider(color = VC.Border)
                        }
                    }
                    Small("RESS gebruikt deze waarden meteen na het opslaan.")
                    AskPin(order)
                    if (order.result?.second == false) Outcome(order, SAVE)
                }
            },
            confirmButton = { TextButton({ order.run(SAVE, { sure = false }) { by -> store.save(by, i, p) } }, enabled = live && order.can) { Text(if (order.busy != null) "Bezig…" else "Ja, opslaan") } },
            dismissButton = { TextButton({ sure = false }, enabled = order.busy == null) { Text("Annuleren") } },
        )
    }
}

private const val OWN = "eigen"
private const val SAVE = "bewaar"
