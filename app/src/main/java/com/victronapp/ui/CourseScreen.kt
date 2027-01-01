package com.victronapp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.Course
import com.victronapp.victron.CourseLine
import com.victronapp.victron.CourseQuarter
import com.victronapp.victron.CourseStore
import com.victronapp.victron.CourseTotal
import com.victronapp.victron.CourseValues
import com.victronapp.victron.RessWarning
import com.victronapp.victron.Verdict
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LinkBlue = Color(0xFF8AB4F8)
private val SoftRed = Color(0xFFF08A84)
private val dayText = DateTimeFormatter.ofPattern("EEEE dd-MM-yyyy", Locale("nl", "NL"))
private fun signed(p: Int?) = p?.let { (if (it > 0) "+" else if (it < 0) "−" else "") + kotlin.math.abs(it) + "%" } ?: "-"
private fun kwh(v: Double?, d: Int = 2) = v?.let { num(if (kotlin.math.abs(it) < 0.005) 0.0 else it, d).replace('-', '−') } ?: "-"

private fun courseColor(m: String?) = when (m) {
    "laden" -> VC.Blue; "ontladen" -> VC.Green; "wacht" -> VC.Sun; "dess" -> Color(0xFF8E24AA); "uit" -> Color(0xFF6B7280); else -> Color.Transparent
}
private fun modeShort(m: String?) = when (m) { "laden" -> "Laden"; "ontladen" -> "Ontladen"; "wacht" -> "Wacht"; "dess" -> "DESS"; "uit" -> "Uit"; else -> "-" }

@Composable
private fun CCard(modifier: Modifier = Modifier, border: Color = VC.Border, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(18.dp)).border(1.dp, border, RoundedCornerShape(18.dp)).padding(14.dp), content = content)

/** Rood uitroepteken bij een waarschuwing die nog speelt. */
@Composable
private fun Mark(size: Dp = 26.dp) = Box(Modifier.size(size).background(VC.Red, CircleShape), contentAlignment = Alignment.Center) {
    Text("!", style = ts(15.sp, 18.sp, FontWeight.Bold, Color.White))
}

/** Waarschuwingen die nog spelen en die deze gebruiker mag zien. Zonder controle door RESS zegt een oude melding niets: dan is de lijst leeg. */
@Composable
internal fun openWarnings(app: VictronApp): List<RessWarning> {
    val all by app.ress.alerts.collectAsState()
    val session by app.sessions.session.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(all) { while (true) { now = System.currentTimeMillis(); delay(30_000) } }
    return all?.open(now, session?.isAdmin == true).orEmpty()
}

/** Knop op Planning naar het verloop van de gekozen dag. */
@Composable
internal fun CourseButton(app: VictronApp, warning: Boolean, onClick: () -> Unit) {
    val data by app.ress.data.collectAsState()
    if (!app.ress.course.known(data.status)) return
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(VC.Bg).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Verloop", style = ts(15.sp, 20.sp, FontWeight.SemiBold))
            Text("Gepland naast werkelijk, per kwartier", style = ts(12.sp, 16.sp, color = VC.Muted))
        }
        if (warning) Mark(22.dp)
        Text("  ›", style = ts(20.sp, 22.sp, color = LinkBlue))
    }
}

/** Opent het verloop van de dag van de waarschuwing; die is daarmee ook gezien. */
private fun show(app: VictronApp, w: RessWarning) {
    app.ress.markAlertSeen(w.mark)
    app.courseDay = w.day
    app.goTo = "rplan"
}

/** Waarschuwing bovenaan RESS Status, zolang hij speelt. */
@Composable
internal fun WarningCards(app: VictronApp) = openWarnings(app).forEach { w ->
    CCard(Modifier.clip(RoundedCornerShape(18.dp)).clickable(enabled = w.planning) { show(app, w) }, VC.Red) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Mark()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(w.title, style = ts(15.sp, 20.sp, FontWeight.SemiBold))
                if (w.short.isNotBlank()) Text(w.short, style = ts(12.sp, 16.sp, color = VC.Muted))
            }
            if (w.planning) Text("›", style = ts(22.sp, weight = FontWeight.SemiBold, color = LinkBlue))
        }
    }
}

/** Waarschuwing over het hele scherm, één keer per telefoon. Gaat er daarna weer een kwartier mis, dan komt hij terug, net als op het dashboard. */
@Composable
fun WarningNotice(app: VictronApp) {
    val seen by app.ress.seenAlerts.collectAsState()
    val w = openWarnings(app).firstOrNull { it.mark !in seen } ?: return
    if (app.moduleOpen || app.pendingImport != null || app.restartOpen || app.courseDay != null) return
    val close = { app.ress.markAlertSeen(w.mark) }
    Dialog(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(20.dp)).border(1.dp, VC.Red, RoundedCornerShape(20.dp)).verticalScroll(rememberScrollState()).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Mark(30.dp); Spacer(Modifier.width(12.dp)); Text(w.title, style = ts(18.sp, 23.sp, FontWeight.SemiBold)) }
            if (w.text.isNotBlank()) Text(w.text, style = ts(14.sp, 20.sp), modifier = Modifier.padding(top = 10.dp))
            if (w.details.isNotEmpty()) Column(Modifier.padding(top = 10.dp).fillMaxWidth().background(VC.Bg, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                w.details.forEach { (a, b) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(a, Modifier.width(96.dp), style = ts(14.sp, 18.sp, color = VC.Muted))
                        Text(b, Modifier.weight(1f), style = ts(14.sp, 18.sp, FontWeight.SemiBold))
                    }
                }
            }
            if (w.planning) Text("RESS blijft de planning volgen. Kijk of de accu en de Cerbo goed werken.", style = ts(13.sp, 18.sp, color = VC.Muted), modifier = Modifier.padding(top = 10.dp))
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(close, Modifier.weight(1f).height(44.dp), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, VC.Border)) { Text("Gezien", style = ts(14.sp, weight = FontWeight.SemiBold)) }
                if (w.planning) Button(
                    { show(app, w) }, Modifier.weight(1.3f).height(44.dp), contentPadding = PaddingValues(horizontal = 8.dp), shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VC.Blue),
                ) { Text("Bekijk verloop", style = ts(14.sp, weight = FontWeight.SemiBold, color = Color.White)) }
            }
        }
    }
}

/** Gepland naast werkelijk van één dag. [refresh]: hoger = opnieuw ophalen. */
@Composable
internal fun CourseScreen(app: VictronApp, day: LocalDate, refresh: Int) {
    BackHandler { app.courseDay = null }
    var result by remember { mutableStateOf<Pair<LocalDate, CourseStore.Result>?>(null) }
    LaunchedEffect(day, refresh) {
        while (true) {
            val r = app.ress.course.load(day)
            // Een mislukte vernieuwing laat staan wat er al stond
            if (r is CourseStore.Result.Day || result?.let { it.first == day && it.second is CourseStore.Result.Day } != true) result = day to r
            val now = System.currentTimeMillis()
            if (day != Instant.ofEpochMilli(now).atZone(Course.ZONE).toLocalDate()) break
            // Vandaag: een minuut na elk kwartier heeft RESS het beoordeeld
            delay(Course.QUARTER - now % Course.QUARTER + 60_000)
        }
    }
    val today = LocalDate.now(Course.ZONE)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("‹ Planning", style = ts(14.sp, 18.sp, FontWeight.SemiBold, LinkBlue), maxLines = 1, softWrap = false, modifier = Modifier.width(96.dp).clip(RoundedCornerShape(8.dp)).clickable { app.courseDay = null }.padding(vertical = 8.dp, horizontal = 4.dp))
            Text("Verloop", Modifier.weight(1f), style = ts(17.sp, 22.sp, FontWeight.SemiBold), textAlign = TextAlign.Center)
            Spacer(Modifier.width(96.dp))
        }
        Row(Modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(14.dp)), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ app.courseDay = day.minusDays(1) }) { Icon(Icons.Default.ChevronLeft, "Vorige dag", Modifier.size(32.dp), VC.Text) }
            Text(day.format(dayText), Modifier.weight(1f), style = ts(15.sp, 20.sp, FontWeight.SemiBold), textAlign = TextAlign.Center)
            IconButton({ app.courseDay = day.plusDays(1) }, enabled = day < today) { Icon(Icons.Default.ChevronRight, "Volgende dag", Modifier.size(32.dp), if (day < today) VC.Text else VC.Border) }
        }
        when (val r = result?.takeIf { it.first == day }?.second) {
            null -> Box(Modifier.fillMaxWidth().padding(vertical = 60.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(30.dp), color = VC.Blue, strokeWidth = 3.dp) }
            is CourseStore.Result.Failed -> CCard { Text(r.message, style = ts(14.sp, 20.sp)) }
            is CourseStore.Result.Day -> CourseDay(r.course)
        }
    }
}

@Composable
private fun CourseDay(c: Course) {
    val badCharge = c.failed("laden"); val badDischarge = c.failed("ontladen")
    val known = c.plannedCount > 0
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Tile("Geladen", "in de laadkwartieren", c.charge, known, badCharge > 0)
        Tile("Ontladen", "in de ontlaadkwartieren", c.discharge, known, badDischarge > 0)
    }
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Tile("Zon", "van de panelen", c.solar, known); Tile("Verbruik", "huis, zonder auto", c.home, known)
    }
    CCard {
        val note = Modifier.padding(bottom = 6.dp)
        listOf("Laden" to badCharge, "Ontladen" to badDischarge).forEach { (name, n) ->
            if (n > 0) Text("$name: ${if (n == 1) "1 kwartier" else "$n kwartieren"} niet gelukt zonder bekende reden.", style = ts(13.sp, 18.sp, color = SoftRed), modifier = note)
        }
        listOf("Laden" to c.charge, "Ontladen" to c.discharge, "Zon" to c.solar, "Verbruik" to c.home).forEach { (name, t) ->
            if (t.side != 0) Text("$name: ${t.count} van de laatste 7 dagen duidelijk ${if (t.side > 0) "hoger" else "lager"} dan gepland.", style = ts(13.sp, 18.sp, color = VC.Sun), modifier = note)
        }
        Strip("Gepland", c) { it.planned?.mode }
        Strip("Werkelijk", c) { it.actual.mode }
        val start = Course.dayStart(c.date); val length = Course.quartersIn(c.date) * Course.QUARTER
        Row(Modifier.padding(start = 66.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            (0..4).forEach { Text(if (it == 4) "24:00" else hm(start + length * it / 4 / Course.QUARTER * Course.QUARTER), style = ts(11.sp, 14.sp, color = VC.Muted)) }
        }
        val extra = c.quarters.flatMap { listOf(it.planned?.mode, it.actual.mode) }.toSet()
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOfNotNull("laden" to "Laden", "ontladen" to "Ontladen", "wacht" to "Wachtstand", ("dess" to "DESS").takeIf { "dess" in extra }, ("uit" to "Uit").takeIf { "uit" in extra }).forEach { (m, t) ->
                Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(10.dp).background(courseColor(m), RoundedCornerShape(2.dp))); Text("  $t", style = ts(12.sp, 15.sp, color = VC.Muted), maxLines = 1) }
            }
        }
        if (c.plannedCount < c.quarters.size) Text(
            "De planning wordt bewaard vanaf RESS build ${Course.SINCE_BUILD}. Voor eerdere kwartieren staat alleen de meting hier.",
            style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp),
        )
    }
    if (c.panels != null) CCard {
        Text("Zonnepanelen", style = ts(16.sp, 20.sp, FontWeight.SemiBold))
        Row(Modifier.padding(top = 6.dp)) {
            listOfNotNull("Gemeten rendement nu" to c.panels, c.panelsYearAgo?.let { "Een jaar eerder" to it }).forEach { (t, v) ->
                Column(Modifier.weight(1f)) { Text(t, style = ts(12.sp, 16.sp, color = VC.Muted)); Text("$v%", style = ts(20.sp, 25.sp, FontWeight.Bold)) }
            }
        }
    }
    Quarters(c)
}

@Composable
private fun RowScope.Tile(name: String, sub: String, t: CourseTotal, known: Boolean, bad: Boolean = false) {
    val accent = if (bad) VC.Red else if (known && t.off) VC.Sun else null
    Column(Modifier.weight(1f).fillMaxHeight().background(VC.Card, RoundedCornerShape(16.dp)).border(1.dp, accent ?: VC.Border, RoundedCornerShape(16.dp)).padding(12.dp)) {
        Text(name, style = ts(14.sp, 18.sp, FontWeight.SemiBold))
        Text(sub, style = ts(11.sp, 14.sp, color = VC.Muted))
        if (!known) { Text("Geen planning bewaard", style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp)); return@Column }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
            Text(kwh(t.actual, 1), style = ts(24.sp, 28.sp, FontWeight.Bold)); Text(" van ${kwh(t.planned, 1)} kWh", style = ts(12.sp, 20.sp, color = VC.Muted), maxLines = 1)
        }
        Canvas(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(12.dp)) {
            val y = 3.dp.toPx(); val h = 6.dp.toPx(); val r = CornerRadius(h / 2); val plan = size.width / 1.2f
            drawRoundRect(VC.Border, Offset(0f, y), Size(size.width, h), r)
            if (t.planned > 0) drawRoundRect(Color(0xFF8A94A3), Offset(0f, y), Size((plan * (t.actual / t.planned).toFloat()).coerceIn(0f, size.width), h), r)
            drawRect(Color.White, Offset(plan - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
        }
        Row {
            Text(signed(t.percent), Modifier.weight(1f), style = ts(13.sp, 17.sp, FontWeight.Bold, if (bad) SoftRed else accent ?: VC.Text))
            Text("7 dagen ${signed(t.weekPercent)}", style = ts(11.sp, 17.sp, color = VC.Muted), maxLines = 1)
        }
    }
}

@Composable
private fun Strip(title: String, c: Course, mode: (CourseQuarter) -> String?) = Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.width(66.dp), style = ts(12.sp, 16.sp, color = VC.Muted))
    val start = Course.dayStart(c.date); val n = Course.quartersIn(c.date)
    Canvas(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(3.dp)).background(VC.Border)) {
        val w = size.width / n
        c.quarters.forEach { q -> courseColor(mode(q)).let { if (it != Color.Transparent) drawRect(it, Offset((q.start - start) / Course.QUARTER * w, 0f), Size(w + 0.6f, size.height)) } }
    }
}

private val columns = listOf(1.1f, 1.3f, 0.9f, 0.9f, 0.9f, 0.75f)

@Composable
private fun Cells(texts: List<String>, color: Color, size: TextUnit = 13.sp, bold: Boolean = false) = Row(Modifier.fillMaxWidth()) {
    texts.forEachIndexed { i, t ->
        Text(t, Modifier.weight(columns[i]), style = ts(size, 17.sp, if (bold) FontWeight.SemiBold else FontWeight.Normal, color), textAlign = if (i < 2) TextAlign.Start else TextAlign.End, maxLines = 1, softWrap = false)
    }
}

private fun cells(first: String, v: CourseValues) = listOf(first, modeShort(v.mode), kwh(v.battery), kwh(v.solar), kwh(v.home), v.soc?.let { "${Math.round(it)}%" } ?: "-")

@Composable
private fun QuarterRow(q: CourseQuarter) {
    val red = q.verdict == Verdict.RED; val orange = q.verdict == Verdict.ORANGE
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp).background(if (red) VC.RedDim else if (orange) VC.OrangeDim else Color.Transparent, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 5.dp)) {
        Cells(cells(hm(q.start), q.actual), VC.Text, bold = true)
        q.planned?.let { Cells(cells("gepland", it), if (red || orange) Color(0xFFD9C8B8) else VC.Muted, 12.sp) }
        val why = q.reason ?: if (q.planned == null) "Geen planning bewaard" else null
        why?.let { Text(it, style = ts(12.sp, 16.sp, color = if (red) SoftRed else if (orange) VC.Sun else VC.Muted), modifier = Modifier.padding(top = 2.dp)) }
    }
}

private val filters = listOf(Course.ALL to "Alles", "laden" to "Laden", "ontladen" to "Ontladen", "wacht" to "Wachtstand", Course.DIFFERENT to "Alleen afwijkingen")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Quarters(c: Course) = CCard {
    Text("Per kwartier", style = ts(16.sp, 20.sp, FontWeight.SemiBold))
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        filters.forEachIndexed { i, (_, t) ->
            Text(
                t, style = ts(13.sp, 17.sp, FontWeight.SemiBold, if (i == chosen) Color.White else VC.Muted),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (i == chosen) VC.Blue else VC.Bg).clickable { chosen = i }.padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
    val lines = remember(c, chosen) { c.lines(filters[chosen].first) }
    if (lines.isEmpty()) { Text(if (c.quarters.isEmpty()) "Nog geen voorbije kwartieren op deze dag." else "Geen kwartieren in deze keuze.", style = ts(13.sp, 18.sp, color = VC.Muted)); return@CCard }
    Box(Modifier.padding(horizontal = 8.dp)) { Cells(listOf("Vanaf", "Stand", "Accu", "Zon", "Verbr.", "SoC"), VC.Muted, 11.sp) }
    Text("Energie in kWh", style = ts(11.sp, 14.sp, color = VC.Muted), modifier = Modifier.padding(start = 8.dp, bottom = 2.dp))
    // Welke regels open staan, met het eerste kwartier als sleutel
    val open = remember(c.date, chosen) { mutableStateMapOf<Long, Boolean>() }
    lines.forEach { l ->
        when (l) {
            is CourseLine.One -> QuarterRow(l.quarter)
            is CourseLine.Group -> {
                val first = l.quarters.first().start; val shown = open[first] == true
                val end = l.quarters.last().start + Course.QUARTER
                HorizontalDivider(color = VC.Border)
                Text(
                    "${if (shown) "▾" else "▸"}  ${hm(first)}–${if (hm(end) == "00:00") "24:00" else hm(end)} · ${l.quarters.size} kwartieren volgens planning",
                    style = ts(13.sp, 18.sp, color = LinkBlue), modifier = Modifier.fillMaxWidth().clickable { open[first] = !shown }.padding(horizontal = 8.dp, vertical = 9.dp),
                )
                if (shown) l.quarters.forEach { QuarterRow(it) }
            }
        }
    }
}
