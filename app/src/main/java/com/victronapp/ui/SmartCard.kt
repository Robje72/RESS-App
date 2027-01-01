package com.victronapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.victronapp.ui.theme.VC
import com.victronapp.victron.CarLink
import com.victronapp.victron.CarObd
import com.victronapp.victron.SmartBar
import com.victronapp.victron.SmartCar
import com.victronapp.victron.SmartCharge
import com.victronapp.victron.SmartFigure
import com.victronapp.victron.SmartPlan
import com.victronapp.victron.SmartQuestion
import com.victronapp.victron.SmartShortage
import com.victronapp.victron.SmartStore
import java.time.Instant
import kotlin.math.roundToInt

/*
 * Slim laden op de laadpaalpagina: vraag na de vorige sessie, invoer (auto, aanvang, doel, klaar om) en de planning.
 * De knoppen Start/Stop timer en de standen staan in TimerCard. RESS rekent; hier wordt alleen getoond en doorgegeven.
 */

private val Line = Color(0xFF4A5160)
private val AutoFull = Color(0xFF42A5F5)
private val AutoTen = Color(0xFF1565C0)
private val AutoLow = Color(0xFF90A4AE)
private val AutoSun = Color(0xFFF5C542)
private val HomeCharge = Color(0xFFAB47BC)
private val HomeToCar = Color(0xFFC6D93B)
private val HomeToGrid = Color(0xFF43A047)
/** Gemeten in de auto, dezelfde kleur als op het dashboard. */
private val Measured = Color(0xFF4DB6AC)

@Composable
private fun SmartPanel(border: Color = VC.Border, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(18.dp)).border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        content = content,
    )
}

@Composable
private fun Title(text: String) = Text(text, style = ts(16.sp, 20.sp, FontWeight.SemiBold), modifier = Modifier.padding(bottom = 8.dp))

/** Na de vorige sessie: is het doel gehaald? Daarmee leert RESS het laadverlies van de auto. */
@Composable
fun SmartQuestionCard(store: SmartStore, q: SmartQuestion, canEdit: Boolean) {
    var fill by remember(q.start) { mutableStateOf(false) }
    var text by remember(q.start) { mutableStateOf("") }
    val busy by store.busy.collectAsState()
    val on = canEdit && busy == null
    fun answer(v: Any) = store.run("slimBereikt") { put("start", q.start).put("waarde", v) }
    SmartPanel(VC.Blue.copy(alpha = 0.6f)) {
        Text(q.text, style = ts(13.sp, 18.sp))
        Spacer(Modifier.height(8.dp))
        if (!fill) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OrangeButton("Ja, gehaald", null, on) { answer("ja") }
            OrangeButton("Nee, invullen", null, on) { fill = true }
            GreyLink("Overslaan", on) { answer(org.json.JSONObject.NULL) }
        } else {
            val v = text.toIntOrNull()?.takeIf { it in 0..100 }
            Text("Hoe vol was de auto toen?", style = ts(12.sp, 16.sp, color = VC.Muted))
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    text, { n -> if (n.length <= 3 && n.all(Char::isDigit)) text = n }, singleLine = true, suffix = { Text("%") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(96.dp),
                )
                OrangeButton("Opslaan", null, on && v != null) { v?.let { answer(it) } }
                GreyLink("Annuleren", true) { fill = false }
            }
        }
    }
}

@Composable
private fun GreyLink(text: String, enabled: Boolean, color: Color = VC.Muted, onClick: () -> Unit) = Box(
    Modifier.height(36.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 8.dp),
    contentAlignment = Alignment.Center,
) { Text(text, style = ts(13.sp, 16.sp, FontWeight.SemiBold, color.copy(alpha = if (enabled) 1f else 0.35f))) }

/**
 * Auto, accu bij aanvang, doel, klaar om en de keuze 10 A of 16 A.
 * [smart] false: de stand Start/stop. Dan volgt alleen de stoptijd uit aanvang en doel.
 */
@Composable
fun SmartInputCard(store: SmartStore, d: SmartCharge, s: SmartPlan, canEdit: Boolean, smart: Boolean, onEdit: () -> Unit = {}) {
    val pending by store.pending.collectAsState()
    val busy by store.busy.collectAsState()
    val on = canEdit && busy == null
    var pick by remember { mutableStateOf(false) }
    // null = dicht, anders het profiel; een lege id is een nieuwe auto
    var profile by remember { mutableStateOf<SmartCar?>(null) }
    val from = pending[SmartStore.FROM] as? Int ?: s.from
    val goal = pending[SmartStore.GOAL] as? Int ?: s.goal
    val ready = pending[SmartStore.READY] as? String ?: s.ready
    SmartPanel {
        Title(if (smart) "Slim laden" else "Auto en doel")
        if (d.running) {
            Text(s.runText.ifBlank { s.goalText.ifBlank { "Slim laden loopt" } + ", klaar om ${s.ready}" }, style = ts(15.sp, 20.sp, FontWeight.SemiBold))
            s.follow?.let { Text(it.text, style = ts(13.sp, 18.sp, color = if (it.valid) Measured else VC.Sun), modifier = Modifier.padding(top = 3.dp)) }
            Text("Vast tijdens het laden. Eerst Stop timer om te wijzigen.", style = ts(11.sp, 15.sp, color = VC.Muted))
        } else {
            val car = s.cars.firstOrNull { it.id == s.chosen }
            if (s.obd?.online == false && car?.obd?.linked == true) SmartNote("De lezer voor de accustand van de auto is niet bereikbaar.")
            if (car?.obd?.again == true) SmartNote("De lezer heeft een nieuwe sleutel. Koppel de dongle opnieuw: tik op het potlood.")
            if (car?.obd?.otherCar == true) SmartNote("De dongle zit in een andere auto dan in dit profiel. Controleer bij het potlood of de juiste dongle gekoppeld is.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Line, RoundedCornerShape(10.dp))
                        .clickable(enabled = on && s.cars.isNotEmpty()) { pick = !pick }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(car?.label ?: if (s.cars.isEmpty()) "Nog geen auto" else "Kies een auto", style = ts(14.sp, 18.sp, FontWeight.SemiBold), maxLines = 1, modifier = Modifier.weight(1f))
                    if (s.cars.isNotEmpty()) Text(if (pick) "▴" else "▾", style = ts(13.sp, 16.sp, color = VC.Muted))
                }
                RoundOrange("✎", on && car != null) { profile = car }
                RoundOrange("+", on) { profile = SmartCar("", "", 60.0, 10.0, "") }
            }
            if (pick) Column(Modifier.padding(top = 6.dp).fillMaxWidth().background(VC.Bg, RoundedCornerShape(10.dp))) {
                s.cars.forEach { c ->
                    Text(
                        c.label, style = ts(14.sp, 18.sp, if (c.id == s.chosen) FontWeight.Bold else FontWeight.Normal, if (c.id == s.chosen) VC.Sun else VC.Text),
                        modifier = Modifier.fillMaxWidth().clickable(enabled = on) {
                            pick = false
                            if (c.id != s.chosen) store.run("slimKies") { put("auto", c.id) }
                        }.padding(horizontal = 12.dp, vertical = 11.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PercentTile("Accu bij aanvang", from, 0..95, s.fromText.replace("gemeten in de auto om", "gemeten om").ifBlank { "bij elke start invullen" }, canEdit, Modifier.weight(1f), measured = s.fromCar && SmartStore.FROM !in pending,
                    minus = maxOf(0, (from ?: 40) - 5), plus = minOf(95, (from ?: 35) + 5)) { onEdit(); store.edit(SmartStore.FROM, it) }
                PercentTile("Laden tot", goal, s.goalMin..100, if (s.goalFixed) "vast vanaf 75% bij aanvang" else "minimaal ${s.goalMin}%", canEdit && !s.goalFixed, Modifier.weight(1f),
                    minus = maxOf(s.goalMin, goal - 5), plus = minOf(100, goal + 5)) { onEdit(); store.edit(SmartStore.GOAL, it) }
            }
            car?.obd?.takeIf { it.linked && it.at != null }?.let { CarDataRow(car.name, it) }
            if (smart) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().background(VC.Bg, RoundedCornerShape(12.dp)).padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Klaar om", style = ts(14.sp, 18.sp))
                        Text(s.readySub, style = ts(11.sp, 14.sp, color = VC.Muted))
                    }
                    fun shift(m: Int) { val t = java.time.LocalTime.parse(ready).plusMinutes(m.toLong()); store.edit(SmartStore.READY, "%02d:%02d".format(t.hour, t.minute)) }
                    Round("−", canEdit) { shift(-15) }
                    Text(ready, style = ts(22.sp, 26.sp, FontWeight.Bold, VC.Sun), textAlign = TextAlign.Center, modifier = Modifier.width(80.dp))
                    Round("+", canEdit) { shift(15) }
                }
            }
        }
        if (smart) {
            Spacer(Modifier.height(10.dp))
            Text("Als de thuisaccu ook laadt", style = ts(13.sp, 17.sp, color = VC.Muted))
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("10" to "10 A", "16" to "16 A, voorrang auto").forEach { (v, label) ->
                    val sel = s.choice == v
                    Box(
                        Modifier.weight(if (v == "10") 1f else 2f).height(34.dp).clip(RoundedCornerShape(17.dp))
                            .background(if (sel) VC.Sun else Color.Transparent).border(1.dp, if (sel) VC.Sun else Line, RoundedCornerShape(17.dp))
                            .clickable(enabled = on && !sel) { store.run("slimKeuze") { put("waarde", v) } },
                        contentAlignment = Alignment.Center,
                    ) { Text(label, style = ts(13.sp, 16.sp, if (sel) FontWeight.Bold else FontWeight.Normal, if (sel) VC.Bg else VC.Muted), maxLines = 1) }
                }
            }
            if (s.explain.isNotBlank()) Text(s.explain, style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(top = 7.dp))
        } else Text("De stoptijd en het laadvoorstel volgen uit de auto, de aanvang en het doel.", style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp))
    }
    profile?.let { CarDialog(store, it, s) { profile = null } }
}

@Composable
private fun PercentTile(label: String, value: Int?, range: IntRange, sub: String, enabled: Boolean, modifier: Modifier, minus: Int, plus: Int, measured: Boolean = false, onChange: (Int) -> Unit) {
    Column(modifier.background(VC.Bg, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = ts(12.sp, 15.sp, color = VC.Muted), maxLines = 1)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Round("−", enabled && (value == null || value > range.first)) { onChange(minus) }
            Text(value?.let { "$it%" } ?: "--", style = ts(20.sp, 26.sp, FontWeight.Bold, VC.Sun.copy(alpha = if (enabled) 1f else 0.6f)), textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f))
            Round("+", enabled && (value == null || value < range.last)) { onChange(plus) }
        }
        PercentSlider(value ?: range.first, range, enabled, onChange)
        Text(sub, style = ts(11.sp, 14.sp, color = if (measured) Measured else VC.Muted), maxLines = 2, textAlign = TextAlign.Center)
    }
}

/** Schuif per 1%. Alleen horizontaal slepen telt, zodat de pagina gewoon blijft scrollen. */
@Composable
private fun PercentSlider(value: Int, range: IntRange, enabled: Boolean, onChange: (Int) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val span = (range.last - range.first).coerceAtLeast(1)
    Canvas(
        Modifier.fillMaxWidth().height(30.dp).alpha(if (enabled) 1f else 0.35f)
            .pointerInput(range, enabled) {
                if (!enabled) return@pointerInput
                val r = 8.dp.toPx()
                detectTapGestures { change((range.first + ((it.x - r) / (size.width - 2 * r)).coerceIn(0f, 1f) * span).roundToInt()) }
            }
            .pointerInput(range, enabled) {
                if (!enabled) return@pointerInput
                val r = 8.dp.toPx()
                detectHorizontalDragGestures { c, _ -> c.consume(); change((range.first + ((c.position.x - r) / (size.width - 2 * r)).coerceIn(0f, 1f) * span).roundToInt()) }
            },
    ) {
        val r = 8.dp.toPx(); val h = 4.dp.toPx(); val y = size.height / 2
        val x = r + (size.width - 2 * r) * ((value - range.first).toFloat() / span).coerceIn(0f, 1f)
        drawRoundRect(VC.BattFrame, Offset(r, y - h / 2), Size(size.width - 2 * r, h), CornerRadius(h / 2))
        drawRoundRect(VC.Sun, Offset(r, y - h / 2), Size(x - r, h), CornerRadius(h / 2))
        drawCircle(VC.Sun, r, Offset(x, y))
    }
}

@Composable
private fun Round(text: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(34.dp).clip(CircleShape).border(1.dp, Line.copy(alpha = if (enabled) 1f else 0.35f), CircleShape).clickable(enabled = enabled, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Text(text, style = ts(17.sp, 18.sp, color = VC.Text.copy(alpha = if (enabled) 1f else 0.35f))) }

@Composable
private fun RoundOrange(text: String, enabled: Boolean, onClick: () -> Unit) {
    val c = VC.Sun.copy(alpha = if (enabled) 1f else 0.35f)
    Box(Modifier.size(40.dp).clip(CircleShape).border(1.dp, c, CircleShape).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, style = ts(18.sp, 20.sp, color = c))
    }
}

/** Uitkomst: balk, cijfers, voorstel voor de thuisaccu, grafiek per kwartier en laadmomenten. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartPlanCard(store: SmartStore, d: SmartCharge, s: SmartPlan, canEdit: Boolean, live: Boolean, now: Long) {
    val m = s.summary
    val bars = s.bars.filter { it.start + 900_000L > now }
    SmartPanel {
        Title("Planning")
        if (!live) Text("Laatst ontvangen ${dayLabel(d.ts).lowercase()} om ${hm(d.ts)}. Bedienen kan thuis via wifi of via VPN.", style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(bottom = 8.dp))
        if (m == null || bars.isEmpty() && !live) {
            Text(s.error.ifBlank { "Nog geen planning." }, style = ts(13.sp, 18.sp, color = if (s.error.isBlank()) VC.Muted else VC.Sun))
            return@SmartPanel
        }
        val part = (s.goal - m.barNow).coerceAtLeast(0)
        Row(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF23272E))) {
            if (m.barNow > 0) BarPart("${m.barNow}% " + if (s.session == null) "nu" else "bij start", Color(0xFF546E7A), Modifier.weight(m.barNow.toFloat()))
            if (part > 0) BarPart("+${m.barAdded} kWh", Color(0xFF1E88E5), Modifier.weight(part.toFloat()))
            val rest = 100 - m.barNow - part
            if (rest > 0) Spacer(Modifier.weight(rest.toFloat()))
        }
        Spacer(Modifier.height(10.dp))
        val ses = s.session
        val cells = if (ses != null) listOf(
            m.readyTitle to m.ready, "Geladen" to SmartFigure("${ses.measured} kWh", "van ${m.needed.value} nodig"),
            "Kosten auto" to m.cost, "Thuisaccu" to m.battery,
        ) else listOf(
            m.readyTitle to m.ready, "Kosten auto" to m.cost, "Nodig voor de auto" to m.needed,
            "Laadkwartieren" to m.quarters, "Zon in de auto" to m.sun, "Thuisaccu" to m.battery,
        )
        cells.chunked(2).forEach { row ->
            Row(Modifier.padding(bottom = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (l, f) ->
                    Column(Modifier.weight(1f)) {
                        Text(l, style = ts(11.sp, 14.sp, color = VC.Muted), maxLines = 1)
                        FitText(f.value, ts(16.sp, 20.sp, FontWeight.Bold))
                        Text(f.sub, style = ts(11.sp, 14.sp, color = VC.Muted))
                    }
                }
            }
        }
        val busy by store.busy.collectAsState()
        s.assist?.let { a ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp).background(HomeToCar.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                    .border(1.dp, HomeToCar.copy(alpha = 0.45f), RoundedCornerShape(12.dp)).padding(11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(if (a.used) "Thuisaccu ingezet voor de auto" else "Voorstel: thuisaccu inzetten voor de auto", style = ts(13.sp, 17.sp, FontWeight.Bold))
                    Text(a.text, style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(top = 2.dp))
                    if (!d.running) Text("Te kiezen na Start timer.", style = ts(11.sp, 15.sp, FontWeight.SemiBold, VC.Muted), modifier = Modifier.padding(top = 2.dp))
                }
                if (d.running) ControlLock { OrangeButton(if (a.used) "Toch niet" else "Inzetten", null, canEdit && busy == null) { store.run("slimInzet") { put("aan", !a.used) } } }
            }
        } ?: s.noAssist.takeIf { it.isNotBlank() }?.let { Text(it, style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(bottom = 8.dp)) }
        listOf(s.error, s.shortText, s.provisional).filter { it.isNotBlank() }.forEach { SmartNote(it) }
        if (bars.isNotEmpty()) {
            SmartBars(bars)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
                listOfNotNull(AutoFull to "Auto 16 A", AutoTen to "Auto 10 A", if (s.low) AutoLow to "Auto 6 A" else null, AutoSun to "Auto op zon", HomeCharge to "Thuisaccu laadt", HomeToCar to "Thuisaccu naar auto", HomeToGrid to "Thuisaccu naar net")
                    .forEach { (c, t) -> LegendItem(c, t, false) }
            }
            if (s.moments.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 10.dp)) {
                s.moments.forEach { Text(it, style = ts(12.sp, 16.sp, color = Color(0xFF64B5F6)), modifier = Modifier.border(1.dp, AutoFull, RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) }
            }
            Text("De hoogte is de inkoopprijs per kwartier, tot klaar om. Tik op een kwartier voor de prijs.", style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun BarPart(text: String, color: Color, modifier: Modifier) =
    Box(modifier.fillMaxHeight().background(color).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, style = ts(12.sp, 15.sp, FontWeight.Bold), maxLines = 1, softWrap = false)
    }

@Composable
internal fun SmartNote(text: String, color: Color = VC.Sun) = Text(
    text, style = ts(12.sp, 17.sp),
    modifier = Modifier.padding(bottom = 8.dp).fillMaxWidth().background(color.copy(alpha = 0.13f), RoundedCornerShape(12.dp))
        .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(10.dp),
)

@Composable
private fun SmartBars(bars: List<SmartBar>) {
    var tapped by remember { mutableStateOf<Long?>(null) }
    val list by rememberUpdatedState(bars)
    val sel = bars.firstOrNull { it.start == tapped }
    Text(sel?.label ?: "Prijs en laden per kwartier", style = ts(12.sp, 16.sp, if (sel != null) FontWeight.SemiBold else FontWeight.Normal, if (sel != null) VC.Text else VC.Muted))
    fun at(x: Float, w: Int) { tapped = list.getOrNull((x / w * list.size).toInt().coerceIn(0, list.size - 1))?.start }
    Canvas(
        Modifier.fillMaxWidth().height(112.dp).padding(top = 6.dp)
            .pointerInput(Unit) { detectTapGestures { at(it.x, size.width) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> c.consume(); at(c.position.x, size.width) } },
    ) {
        val strip = 5.dp.toPx(); val w = size.width / bars.size; val gap = minOf(1.5.dp.toPx(), w * 0.2f)
        val top = size.height - strip - 3.dp.toPx()
        bars.forEachIndexed { i, b ->
            val x = i * w; val h = top * b.height / 100f
            drawRoundRect(Color(b.color), Offset(x, top - h), Size(w - gap, h), CornerRadius(1.5.dp.toPx()), alpha = if (sel == null || sel.start == b.start) 1f else 0.55f)
            b.battery?.let { drawRect(Color(it), Offset(x, size.height - strip), Size(w - gap, strip)) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(18.dp)) {
        val total = maxWidth
        // Hele uren, met zoveel ruimte dat de tijden elkaar niet raken
        val step = listOf(1, 2, 4, 6, 12).first { bars.size / 4f / it <= 7f || it == 12 }
        bars.forEachIndexed { i, b ->
            val t = Instant.ofEpochMilli(b.start).atZone(tZone)
            if (t.minute == 0 && t.hour % step == 0) {
                val x = (total * (i.toFloat() / bars.size) - 20.dp).coerceIn(0.dp, total - 40.dp)
                Text(hm(b.start), style = ts(11.sp, 14.sp, color = VC.Muted), textAlign = TextAlign.Center, modifier = Modifier.offset(x = x, y = 3.dp).width(40.dp))
            }
        }
    }
}

@Composable
private fun SmartDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Dialog(onDismissRequest = onDismiss) {
    Column(
        Modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(20.dp)).border(1.dp, VC.Border, RoundedCornerShape(20.dp))
            .padding(18.dp).verticalScroll(rememberScrollState()),
    ) {
        Text(title, style = ts(18.sp, 23.sp, FontWeight.SemiBold))
        Spacer(Modifier.height(8.dp))
        content()
    }
}

/** Te weinig tijd: 16 A of later klaar past alleen de invoer aan, Toch starten begint meteen. */
@Composable
fun SmartShortageDialog(store: SmartStore, p: SmartShortage, onDismiss: () -> Unit) = SmartDialog(p.title, onDismiss) {
    Text(p.text, style = ts(13.sp, 18.sp, color = VC.Muted))
    Spacer(Modifier.height(12.dp))
    p.options.forEach { o ->
        Choice(o.title, o.sub, o.value) {
            onDismiss()
            if (o.kind == "16") store.run("slimKeuze") { put("waarde", "16") }
            else o.ready?.let { r -> store.run("slimKlaar") { put("waarde", r) } }
        }
    }
    Choice("Toch starten", "met de instellingen van nu", "${p.anywayPct}%") { onDismiss(); store.run("start") { put("tochTot", p.anywayPct) } }
    if (p.options.isNotEmpty()) Text("Een andere stroom of eindtijd past de invoer aan en start nog niet.", style = ts(11.sp, 15.sp, color = VC.Muted))
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) { GreyLink("Annuleren", true, VC.Blue, onDismiss) }
}

@Composable
private fun Choice(title: String, sub: String, value: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Line, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 10.dp)) {
        Text(title, style = ts(14.sp, 18.sp, FontWeight.Bold))
        Text(sub, style = ts(11.sp, 15.sp, color = VC.Muted))
    }
    Text(value, style = ts(18.sp, 22.sp, FontWeight.Bold, VC.Sun))
}

/** Autoprofiel: nieuw of wijzigen. Blijft open tot RESS het heeft aangenomen. */
@Composable
private fun CarDialog(store: SmartStore, car: SmartCar, plan: SmartPlan, onDismiss: () -> Unit) {
    fun show(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString().replace('.', ',')
    var name by remember { mutableStateOf(car.name) }
    var cap by remember { mutableStateOf(show(car.capacity)) }
    var loss by remember { mutableStateOf(show(car.loss)) }
    var error by remember { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf(false) }
    val busy by store.busy.collectAsState()
    val new = car.id.isEmpty()
    val cars = plan.cars
    fun save() {
        val n = name.trim(); val c = cap.replace(',', '.').toDoubleOrNull(); val l = loss.replace(',', '.').toDoubleOrNull()
        error = when {
            n.isEmpty() -> "Vul een naam in."
            cars.any { it.id != car.id && it.name.equals(n, ignoreCase = true) } -> "Er is al een auto met deze naam."
            c == null || c !in 5.0..250.0 -> "Capaciteit: 5 tot 250 kWh."
            l == null || l !in 0.0..30.0 -> "Verlies: 0 tot 30%."
            else -> null
        }
        if (error != null) return
        store.run("slimAuto", { e -> if (e == null) onDismiss() else { error = e; store.clearError() } }) {
            // Het profiel heet in de opdracht "auto": "id" is het nummer van de opdracht. Zonder auto maakt RESS een nieuw profiel
            if (!new) put("auto", car.id)
            put("naam", n).put("cap", c).put("verlies", l)
        }
    }
    SmartDialog(if (new) "Nieuwe auto" else "Naam en gegevens", onDismiss) {
        val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        OutlinedTextField(name, { if (it.length <= 40) name = it }, label = { Text("Naam") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(cap, { cap = it.take(6) }, label = { Text("Bruikbare capaciteit (kWh)") }, singleLine = true, keyboardOptions = number, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        OutlinedTextField(loss, { loss = it.take(5) }, label = { Text("Verwacht verlies (%)") }, singleLine = true, keyboardOptions = number, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Text("Het verlies leert zich na elke sessie bij. Zelf wijzigen begint de leercurve opnieuw.", style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp))
        val now = cars.firstOrNull { it.id == car.id }; val link = now?.obd
        if (link != null && plan.obd != null) DongleBlock(store, now, link, plan.obd, busy) { error = it }
        error?.let { Text(it, style = ts(13.sp, 17.sp, FontWeight.SemiBold, VC.Red), modifier = Modifier.padding(top = 8.dp)) }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!new) GreyLink("Verwijderen", busy == null, VC.Red) { remove = true }
            Spacer(Modifier.weight(1f))
            GreyLink(if (new || plan.obd == null) "Annuleren" else "Sluiten", true, VC.Blue, onDismiss)
            GreyLink(if (busy == "slimAuto") "Bezig…" else "Opslaan", busy == null, VC.Blue) { save() }
        }
    }
    if (remove) ConfirmDialog("Auto verwijderen?", "Het profiel van ${car.name} met het geleerde laadverlies wordt gewist, ook op het RESS-dashboard.", onDismiss = { remove = false }) {
        store.run("slimAutoWeg", { e -> if (e == null) onDismiss() else { error = e; store.clearError() } }) { put("auto", car.id) }
    }
}

private fun km(v: Double) = String.format(java.util.Locale("nl", "NL"), "%,d km", Math.round(v))
private fun readAt(ms: Long) = "${dayLabel(ms).lowercase()} om ${hm(ms)}"

/** Laatste meting uit de auto; tikken toont alle gelezen waarden. */
@Composable
private fun CarDataRow(name: String, c: CarLink) {
    var open by remember { mutableStateOf(false) }
    val at = c.at ?: return
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(VC.Bg).clickable { open = true }.padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Gegevens uit de auto", style = ts(14.sp, 18.sp))
            Text(listOfNotNull(c.soc?.let { "$it%" }, c.km?.let { km(it) }, "gemeten ${readAt(at)}").joinToString(" · "), style = ts(11.sp, 14.sp, color = VC.Muted))
        }
        Text("›", style = ts(20.sp, 22.sp, color = VC.Muted))
    }
    if (open) SmartDialog("Gegevens uit de auto", { open = false }) {
        Text("$name · gelezen ${readAt(c.valuesAt ?: at)}", style = ts(12.sp, 16.sp, color = VC.Muted))
        c.values.forEach { (group, rows) ->
            Text(group, style = ts(12.sp, 16.sp, FontWeight.SemiBold, VC.Blue), modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
            rows.forEach { (l, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(l, Modifier.weight(1f), style = ts(14.sp, 18.sp, color = VC.Muted))
                    Text(v, style = ts(14.sp, 18.sp, FontWeight.SemiBold), textAlign = TextAlign.End, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
        Text("Een waarde die je auto niet doorgeeft, staat er niet bij.", style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 10.dp))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) { GreyLink("Sluiten", true, VC.Blue) { open = false } }
    }
}

/** Dongle koppelen, type auto en wat RESS met de meting doet. Elke keuze geldt meteen, los van Opslaan. */
@Composable
private fun DongleBlock(store: SmartStore, car: SmartCar, link: CarLink, obd: CarObd, busy: String?, onError: (String?) -> Unit) {
    val free = busy == null
    var types by remember { mutableStateOf(false) }
    /** Dongle die in een andere auto zit dan in dit profiel: eerst vragen. */
    var other by remember { mutableStateOf<String?>(null) }
    var away by remember { mutableStateOf(false) }
    fun order(action: String, fill: org.json.JSONObject.() -> Unit) { onError(null); store.run(action, { e -> if (e != null) { onError(e); store.clearError() } }) { put("auto", car.id); fill() } }
    fun couple(dongle: String, anyway: Boolean) {
        onError(null)
        store.runCode("dongleKoppel", { e, code -> if (e != null) { store.clearError(); if (code == "vin" && !anyway) other = dongle else onError(e) } }) { put("auto", car.id).put("dongle", dongle); if (anyway) put("toch", true) }
    }
    Text("Accustand uit de auto (OBD2)", style = ts(14.sp, 18.sp, FontWeight.SemiBold), modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
    if (link.again) Text("De lezer heeft een nieuwe sleutel. Koppel de dongle opnieuw.", style = ts(12.sp, 16.sp, color = VC.Sun), modifier = Modifier.padding(bottom = 6.dp))
    if (link.linked) DongleRow("Dongle gekoppeld", link.at?.let { "laatste meting ${readAt(it)}" } ?: "nog geen meting", "Ontkoppelen", free) { away = true }
    else {
        if (obd.found.isEmpty()) Text("Nog geen nieuwe dongle gemeld. Steek hem in de auto en zet de auto aan.", style = ts(12.sp, 16.sp, color = VC.Muted))
        obd.found.forEach { d -> DongleRow("Nieuwe dongle", listOfNotNull(d.soc?.let { "$it%" }, d.km?.let { km(it) }, readAt(d.at)).joinToString(" · "), "Koppelen", free) { couple(d.id, false) } }
    }
    if (obd.types.isNotEmpty()) {
        Row(
            Modifier.padding(top = 8.dp).fillMaxWidth().height(44.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Line, RoundedCornerShape(10.dp)).clickable(enabled = free) { types = !types }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Type auto", style = ts(13.sp, 17.sp, color = VC.Muted), modifier = Modifier.padding(end = 10.dp))
            Text(obd.types.firstOrNull { it.first == link.type }?.second ?: "niet gekozen", Modifier.weight(1f), style = ts(14.sp, 18.sp, FontWeight.SemiBold), maxLines = 1)
            Text(if (types) "▴" else "▾", style = ts(13.sp, 16.sp, color = VC.Muted))
        }
        if (types) Column(Modifier.padding(top = 4.dp).fillMaxWidth().background(VC.Bg, RoundedCornerShape(10.dp))) {
            (listOf(null to "Niet gekozen") + obd.types).forEach { (id, name) ->
                Text(name, style = ts(14.sp, 18.sp, if (id == link.type) FontWeight.Bold else FontWeight.Normal, if (id == link.type) VC.Sun else VC.Text),
                    modifier = Modifier.fillMaxWidth().clickable(enabled = free) { types = false; if (id != link.type) order("autoType") { put("type", id ?: org.json.JSONObject.NULL) } }.padding(horizontal = 12.dp, vertical = 11.dp))
            }
        }
    }
    DongleSwitch("Accustand volgen tijdens het laden", "RESS stopt dan op het gemeten percentage", link.follow, free) { order("autoVolgen") { put("volgen", it) } }
    DongleSwitch("Laadverlies bijstellen met de meting", "zonder meting vraagt RESS het na het laden", link.learn, free) { order("autoVolgen") { put("leren", it) } }
    other?.let { d ->
        ConfirmDialog("Andere auto?", "Deze dongle zit in een andere auto dan in het profiel van ${car.name}. Toch koppelen?", onDismiss = { other = null }) { couple(d, true) }
    }
    if (away) ConfirmDialog("Dongle ontkoppelen?", "De metingen van ${car.name} worden gewist. Je vult Accu bij aanvang dan weer zelf in.", onDismiss = { away = false }) { order("dongleLos") {} }
}

@Composable
private fun DongleRow(title: String, sub: String, knob: String, enabled: Boolean, onClick: () -> Unit) = Row(
    Modifier.padding(bottom = 4.dp).fillMaxWidth().background(VC.Bg, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 8.dp)) { Text(title, style = ts(14.sp, 18.sp)); Text(sub, style = ts(11.sp, 14.sp, color = VC.Muted)) }
    OrangeButton(knob, null, enabled, onClick)
}

@Composable
private fun DongleSwitch(title: String, sub: String, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 8.dp)) { Text(title, style = ts(14.sp, 18.sp)); Text(sub, style = ts(11.sp, 15.sp, color = VC.Muted)) }
    androidx.compose.material3.Switch(on, onChange, enabled = enabled, colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = VC.Blue))
}
