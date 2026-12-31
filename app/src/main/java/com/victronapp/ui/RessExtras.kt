@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.victronapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.Formulas
import com.victronapp.victron.NextFormulas
import com.victronapp.victron.PriceRepair
import com.victronapp.victron.WeeklyFull
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val xNl = Locale("nl", "NL")
private val xZone = ZoneId.of("Europe/Amsterdam")
private val longDate = DateTimeFormatter.ofPattern("d MMMM yyyy", xNl)

/** Opdracht aan RESS met een knop en de uitkomst eronder. */
class RessOrder(private val app: VictronApp, private val scope: kotlinx.coroutines.CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    /** Tekst en of het gelukt is. */
    var result by mutableStateOf<Pair<String, Boolean>?>(null)

    fun run(cmd: String, done: String, after: () -> Unit = {}, fill: JSONObject.() -> Unit) {
        if (busy) return
        busy = true; result = null
        scope.launch {
            val error = app.ress.command(cmd, fill).error
            busy = false
            result = (error ?: done).takeIf { it.isNotBlank() }?.let { it to (error == null) }
            if (error == null) after()
        }
    }
}

@Composable
private fun rememberOrder(app: VictronApp): RessOrder { val scope = rememberCoroutineScope(); return remember(app) { RessOrder(app, scope) } }

@Composable
private fun Outcome(o: RessOrder) { o.result?.let { (t, ok) -> Text(t, style = ts(13.sp, 18.sp, color = if (ok) VC.Green else VC.Red)) } }

@Composable
private fun Small(text: String) = Text(text, style = ts(12.sp, 16.sp, color = VC.Muted))

@Composable
private fun Inset(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(VC.Bg, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content,
)

/** Datumveld met een kalender. */
@Composable
fun DateField(label: String, value: LocalDate?, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier, min: LocalDate? = null, max: LocalDate? = null, format: DateTimeFormatter = longDate) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value?.format(format).orEmpty(), {}, readOnly = true, singleLine = true, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
            trailingIcon = { Icon(Icons.Default.CalendarMonth, "Kies een datum", tint = VC.Blue) },
        )
        // Het hele veld opent de kalender
        Box(Modifier.matchParentSize().padding(top = 8.dp).clip(RoundedCornerShape(4.dp)).clickable { open = true })
    }
    if (open) {
        fun ms(d: LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = value?.let { ms(it) }, initialDisplayedMonthMillis = ms(value ?: min ?: max ?: LocalDate.now(xZone)),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = (min == null || utcTimeMillis >= ms(min)) && (max == null || utcTimeMillis <= ms(max))
                override fun isSelectableYear(year: Int) = (min == null || year >= min.year) && (max == null || year <= max.year)
            },
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({ state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }; open = false }, enabled = state.selectedDateMillis != null) { Text("Kies") }
            },
            dismissButton = { TextButton({ open = false }) { Text("Annuleren") } },
        ) { DatePicker(state, showModeToggle = false, title = null, headline = null) }
    }
}

/** Eén keer per week tot 100% laden, zodat de cellen gelijk getrokken worden (RESS build 74). */
@Composable
fun WeeklyFullBlock(app: VictronApp, w: WeeklyFull, live: Boolean) {
    val order = rememberOrder(app)
    var on by remember(w.on) { mutableStateOf(w.on) }
    var day by remember(w.day) { mutableStateOf(w.day) }
    var max by remember(w.maxDays) { mutableStateOf(w.maxDays.toString()) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Wekelijks vol laden", Modifier.weight(1f), style = ts(15.sp, 19.sp))
            Switch(on, { on = it; order.result = null }, colors = SwitchDefaults.colors(checkedTrackColor = VC.Blue))
        }
        Small("RESS laadt de accu één keer per week tot 100% en houdt hem daarna even op de laadspanning, zodat de cellen gelijk getrokken worden.")
        Small("Voorkeursdag")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("ma" to 1, "di" to 2, "wo" to 3, "do" to 4, "vr" to 5, "za" to 6, "zo" to 0).forEach { (name, nr) ->
                Box(
                    Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(10.dp)).background(if (day == nr) VC.Blue else VC.Chip).clickable { day = nr; order.result = null },
                    contentAlignment = Alignment.Center,
                ) { Text(name, style = ts(14.sp, 18.sp, FontWeight.SemiBold, if (day == nr) VC.Bg else VC.Text)) }
            }
        }
        OutlinedTextField(
            max, { v -> if (v.length <= 2 && v.all { it.isDigit() }) { max = v; order.result = null } }, label = { Text("Uiterlijk na (dagen)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = { Text("7 tot en met 14. Is de voorkeursdag duur, dan schuift RESS door tot deze termijn.") },
        )
        if (w.lines.isNotEmpty()) Inset { w.lines.forEachIndexed { i, t -> Text(t, style = ts(13.sp, 18.sp, if (w.on && i == w.lines.lastIndex) FontWeight.SemiBold else FontWeight.Normal)) } }
        PillButton(if (order.busy) "Bezig…" else "Opslaan", enabled = live && !order.busy, onClick = {
            val m = max.toIntOrNull()
            if (on && day == null) order.result = "Kies eerst een dag van de week." to false
            else if (m == null || m !in WeeklyFull.DAYS) order.result = "Vul bij Uiterlijk na 7 tot en met 14 dagen in." to false
            else if (on == w.on && day == w.day && m == w.maxDays) order.result = "Er is niets gewijzigd." to true
            else order.run("volladen", "Opgeslagen op de Cerbo.") { put("aan", on); day?.let { put("dag", it) }; put("maxDagen", m) }
        })
        Outcome(order)
    }
}

/** Formules vooraf invullen die op een datum ingaan (RESS build 75). Er wordt nooit iets ingevuld zonder dat je erop tikt. */
@Composable
fun NextFormulasBlock(app: VictronApp, f: NextFormulas, settings: Map<String, Any?>, live: Boolean) {
    val order = rememberOrder(app)
    val today = LocalDate.now(xZone)
    var from by remember(f.from) { mutableStateOf(f.from) }
    var buy by remember(f.from, f.buy) { mutableStateOf(f.buy) }
    var sell by remember(f.from, f.sell) { mutableStateOf(f.sell) }
    var sun by remember(f.from, f.sellSun) { mutableStateOf(f.sellSun) }
    var sure by remember { mutableStateOf<String?>(null) }
    var note by remember(f.from) { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Small("Veranderen je tarieven, vul dan hier de nieuwe formules vooraf in. Ze gaan pas in op de dag die je kiest. RESS en de app vullen zelf nooit iets in.")
        DateField("Geldt vanaf", from, { from = it; order.result = null; note = null }, min = today)
        TextButton(enabled = from != null, onClick = {
            fun d(k: String, def: Double) = (settings[k] as? Number)?.toDouble() ?: def
            val day = from ?: return@TextButton
            val p = Formulas.build(day, d("btw", 21.0), d("energiebelasting", Formulas.TAX_2026), d("inkoopOpslag", 0.02), d("terugOpslag", 0.02), d("zonFactor", 1.1))
            buy = p.buy; sell = p.sell; sun = p.sellSun; order.result = null; note = p.explain(day)
        }) { Text(if (from == null) "Kies eerst een datum voor een voorstel" else "Vul een voorstel in uit btw, belasting en opslagen") }
        note?.let { Small(it) }
        listOf(Triple("Formule inkoop", buy) { v: String -> buy = v }, Triple("Formule verkoop (zonder zon)", sell) { v: String -> sell = v }, Triple("Formule verkoop (met zonnebonus)", sun) { v: String -> sun = v }).forEach { (l, v, set) ->
            OutlinedTextField(v, { set(it); order.result = null }, label = { Text(l) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (f.lines.isNotEmpty()) Inset {
            f.lines.forEach { Text(it, style = ts(13.sp, 18.sp)) }
            if (f.check.isNotEmpty()) {
                Small("Controle, bij een marktprijs van € 0,10 per kWh:")
                Row(Modifier.fillMaxWidth()) {
                    listOf("Inkoop", "Verkoop", "Met zon").zip(f.check).forEach { (l, v) ->
                        Column(Modifier.weight(1f)) { Text(l, style = ts(11.sp, 14.sp, color = VC.Muted)); Text("€ " + String.format(xNl, "%.4f", v), style = ts(14.sp, 18.sp, FontWeight.Bold)) }
                    }
                }
            }
        }
        PillButton(if (order.busy) "Bezig…" else "Opslaan", enabled = live && !order.busy, onClick = {
            if (from == null) order.result = "Kies eerst de datum waarop de formules ingaan." to false
            else if (listOf(buy, sell, sun).any { it.isBlank() }) order.result = "Vul alle drie de formules in." to false
            else order.run("formules", "Opgeslagen op de Cerbo.") { put("actie", "opslaan"); put("vanaf", from.toString()); put("inkoop", buy.trim()); put("verkoop", sell.trim()); put("verkoopZon", sun.trim()) }
        })
        Outcome(order)
        if (f.from != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            if (f.active) TextButton({ sure = "overnemen" }, enabled = live && !order.busy) { Text("Overnemen") }
            TextButton({ sure = "wis" }, enabled = live && !order.busy) { Text("Wissen", color = VC.Red) }
        }
    }
    sure?.let { a ->
        ConfirmDialog(
            "Ben je zeker?", if (a == "wis") "De formules vanaf een datum worden gewist. De gewone formules blijven staan." + (if (f.active) " Die gelden dan meteen weer." else "") else "Dit worden de gewone formules, bij Tarieven en formules.",
            { sure = null },
        ) { order.run("formules", if (a == "wis") "Gewist." else "Overgenomen: dit zijn nu de gewone formules.") { put("actie", a) } }
    }
}

/** Voor welk jaar het voorstel is en wat er met de energiebelasting gebeurt. */
fun Formulas.explain(day: LocalDate): String {
    val t = "€ " + tax.toBigDecimal().stripTrailingZeros().toPlainString().replace('.', ',')
    return if (day.year >= 2027) "Voorstel voor ${day.year}, voor een particulier bij Zonneplan: je krijgt bij verkoop de kale marktprijs, zonder btw en energiebelasting. De terugleveropslag telt alleen mee bij de zonnebonus. Bij de inkoop is gerekend met $t energiebelasting per kWh. Heb je een andere leverancier, kijk dan na wat die betaalt."
    else "Voorstel voor ${day.year}: tot en met 31 december 2026 telt de energiebelasting ($t per kWh) ook mee bij de verkoop."
}

private val shortDate = DateTimeFormatter.ofPattern("dd-MM-yyyy")

/** Bedragen in Statistieken opnieuw uitrekenen (RESS build 75): eerst bekijken, dan pas wijzigen. */
@Composable
fun PriceRepairBlock(app: VictronApp, h: PriceRepair, live: Boolean) {
    val order = rememberOrder(app)
    val today = h.today ?: LocalDate.now(xZone)
    var from by remember(h.from) { mutableStateOf(h.from) }
    var until by remember(h.until) { mutableStateOf(h.until) }
    var sure by remember { mutableStateOf(false) }
    // De uitkomst van een vorige keer hoort niet in beeld; alleen wat er tijdens dit bezoek gebeurt
    var asked by remember { mutableIntStateOf(0) }
    val searching = h.state == "zoekt"; val ready = h.state == "klaar"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Small("Stonden je formules een tijd verkeerd, dan kloppen de bedragen van die dagen in Statistieken niet. RESS rekent ze opnieuw uit met de formules die nu zijn ingevuld. Zet dus eerst je formules goed. Er verandert pas iets als je op Herstellen tikt.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateField("Van", from, { from = it }, Modifier.weight(1f), max = today, format = shortDate)
            DateField("Tot en met", until, { until = it }, Modifier.weight(1f), max = today, format = shortDate)
        }
        OutlinedButton(
            onClick = {
                val a = from; val b = until
                if (a == null || b == null || a > b) order.result = "Kies een periode: Van moet vóór Tot en met liggen." to false
                else order.run("herstel", "", { asked++ }) { put("actie", "bekijk"); put("van", a.toString()); put("tot", b.toString()) }
            },
            enabled = live && !order.busy && !searching, modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(14.dp),
        ) { Text("Bekijk wat er wijzigt", style = ts(14.sp, weight = FontWeight.SemiBold)) }
        if (searching) Inset {
            Text("Prijzen ophalen: ${h.done} van ${h.total} dagen", style = ts(13.sp, 18.sp))
            LinearProgressIndicator(progress = { if (h.total > 0) h.done.toFloat() / h.total else 0f }, modifier = Modifier.fillMaxWidth(), color = VC.Blue, trackColor = VC.Chip)
        }
        if (ready && h.lines.isNotEmpty()) Inset {
            Text(if (h.nothing) "Alles klopt" else "Dit wijzigt", style = ts(13.sp, 18.sp, FontWeight.SemiBold))
            h.lines.forEach { Text(it, style = ts(13.sp, 18.sp)) }
        }
        if (searching || ready) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                { order.run("herstel", "") { put("actie", "stop") } }, enabled = live && !order.busy, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(24.dp),
            ) { Text(if (ready && h.nothing) "Sluiten" else "Annuleren") }
            if (ready && !h.nothing) PillButton("Herstellen", { sure = true }, Modifier.weight(1f).height(48.dp), enabled = live && !order.busy)
        }
        Outcome(order)
        if (h.state == "rust" && asked > 0 && order.result == null) {
            h.error?.let { Text(it, style = ts(13.sp, 18.sp, color = VC.Red)) }
            h.success?.let { Text(it, style = ts(13.sp, 18.sp, color = VC.Green)) }
        }
    }
    if (sure) ConfirmDialog("Ben je zeker?", "RESS past de prijzen van deze dagen aan en maakt eerst een kopie van het oude. De kWh blijven gelijk.", { sure = false }) {
        order.run("herstel", "", { asked++ }) { put("actie", "herstel") }
    }
}
