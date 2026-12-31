package com.victronapp.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.victronapp.victron.ChargeCurve
import android.graphics.Paint
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.HistoryDay
import com.victronapp.victron.HistoryQuarter
import com.victronapp.victron.HistorySession
import com.victronapp.victron.HistoryStore
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

private val hZone = ZoneId.of("Europe/Amsterdam")
private val hNl = Locale("nl", "NL")
private val PriceBlue = Color(0xFF64B5F6)
private val PillLine = Color(0xFF4A5160)

private fun hNum(v: Double, d: Int = 1) = String.format(hNl, "%.${d}f", if (abs(v) < 0.5 * Math.pow(10.0, -d.toDouble())) 0.0 else v)
private fun hKwh(v: Double) = hNum(v) + " kWh"
private fun hClock(quarter: Int) = "%02d:%02d".format(quarter / 4, quarter % 4 * 15)

/** Bedragen alleen als er prijzen bewaard zijn. */
private class Euros(private val priced: Boolean) {
    fun eur(v: Double) = if (!priced) "–" else hNum(abs(v), 2).let { (if (v < 0 && it != "0,00") "−" else "") + "€ " + it }
    fun price(v: Double?) = if (!priced || v == null) "–" else (if (v < 0) "−" else "") + "€ " + hNum(abs(v), 3)
}

private fun avg(total: Double, amount: Double) = if (amount > 0.01) total / amount else null

/** History in Statistieken: één dag terugkijken, met de kosten en opbrengst per onderdeel. */
@Composable
fun HistoryView(store: HistoryStore, today: LocalDate) {
    var date by remember(today) { mutableStateOf(today.minusDays(1)) }
    var day by remember { mutableStateOf<HistoryDay?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var calendarOpen by remember { mutableStateOf(false) }
    // Alles begint dicht; steeds één onderdeel open
    var open by remember { mutableStateOf<String?>(null) }
    // Een aangetikte balk schuift naar boven, net als bij Instellingen (na het inklappen van de vorige). Niet bij het openen van de pagina.
    var tapped by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val positions = remember { mutableStateMapOf<String, Float>() }
    var end by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(tapped) {
        val t = tapped ?: return@LaunchedEffect
        delay(320)
        // Klapt de vorige balk op een trage telefoon nog in, dan verschuift het doel: dan nog een keer
        var goal = -1
        repeat(4) {
            val y = positions[t]?.toInt() ?: return@LaunchedEffect
            if (y == goal) return@LaunchedEffect
            goal = y
            scroll.animateScrollTo(y)
            delay(80)
        }
    }
    LaunchedEffect(date, attempt) {
        error = null
        if (day?.date != date) day = store.cached(date)
        when (val r = store.load(date, today)) {
            is HistoryStore.Result.Day -> day = r.day
            is HistoryStore.Result.Failed -> error = r.message
        }
    }
    val known = remember(day, today) { (store.calendar.keys + today).sorted() }
    val before = known.lastOrNull { it < date }; val after = known.firstOrNull { it > date }

    val d = day?.takeIf { it.date == date }
    val shown = d != null && d.quarters.isNotEmpty()
    // Datum en pijlen blijven staan; alleen wat eronder staat schuift
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RoundKey("‹", before != null) { before?.let { date = it } }
            Box(
                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, PillLine, RoundedCornerShape(18.dp))
                    .clickable { calendarOpen = !calendarOpen },
                contentAlignment = Alignment.Center,
            ) {
                val name = when (date) { today -> "vandaag, "; today.minusDays(1) -> "gisteren, "; else -> "" }
                Text(name + date.format(DateTimeFormatter.ofPattern("EEE d MMMM", hNl)).replace(".", "") + (if (calendarOpen) " ▴" else " ▾"), style = ts(14.sp, 18.sp, FontWeight.SemiBold), maxLines = 1)
            }
            RoundKey("›", after != null) { after?.let { date = it } }
        }
        if (calendarOpen) Calendar(store.calendar, date, today) { date = it; calendarOpen = false }
        when {
            d == null -> {
                Note(error ?: "De dag wordt opgehaald…")
                if (error != null) TextKey("Opnieuw proberen") { attempt++ }
            }
            !shown -> Note("Geen metingen voor deze dag.")
            else -> error?.let { Note("$it Je ziet de laatst opgehaalde gegevens.") }
        }
        // Zonder gegevens houdt de lege ruimte de plek vast: bij de volgende dag staat hetzelfde onderdeel weer in beeld
        val place = remember(date) { scroll.value }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll, enabled = shown), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (d != null && shown) DayBody(store, d, open, { id, y -> positions[id] = y }) { open = if (open == it) null else it; tapped = open }
            // Ruimte onderaan, zodat ook de onderste balk helemaal naar boven kan schuiven
            val bar = tapped?.let { positions[it] }
            val below = if (!shown) place + scroll.viewportSize.toFloat() else if (bar != null) scroll.viewportSize - (end - bar) else 0f
            Spacer(Modifier.onGloballyPositioned { if (shown) end = it.positionInParent().y }.height(with(LocalDensity.current) { maxOf(6.dp, below.toDp()) }))
        }
    }
}

@Composable
private fun RoundKey(text: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, if (enabled) PillLine else VC.Border, RoundedCornerShape(18.dp))
        .clickable(enabled = enabled, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Text(text, style = ts(20.sp, 22.sp, color = if (enabled) VC.Text else VC.Border)) }

@Composable
private fun TextKey(text: String, onClick: () -> Unit) = Text(
    text, style = ts(14.sp, 18.sp, FontWeight.SemiBold, VC.Blue), modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(8.dp),
)

@Composable
private fun Note(text: String) = Text(text, style = ts(13.sp, 18.sp, color = VC.Muted), modifier = Modifier.padding(6.dp))

@Composable
private fun Calendar(days: Map<LocalDate, Double?>, selected: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit) {
    var month by remember { mutableStateOf(YearMonth.from(selected)) }
    val first = days.keys.minOrNull()?.let { YearMonth.from(it) } ?: YearMonth.from(today)
    HCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundKey("‹", month > first) { month = month.minusMonths(1) }
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", hNl)), style = ts(15.sp, 20.sp, FontWeight.SemiBold), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            RoundKey("›", month < YearMonth.from(today)) { month = month.plusMonths(1) }
        }
        Spacer(Modifier.height(8.dp))
        Row { listOf("ma", "di", "wo", "do", "vr", "za", "zo").forEach { Text(it, style = ts(11.sp, color = VC.Muted), textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) } }
        val lead = month.atDay(1).dayOfWeek.value - 1
        val cells = (0 until lead).map { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        cells.chunked(7).forEach { week ->
            Row {
                week.forEach { d ->
                    val has = d != null && (d in days || d == today)
                    Column(
                        Modifier.weight(1f).height(42.dp).padding(1.dp).clip(RoundedCornerShape(9.dp))
                            .then(if (d == selected) Modifier.background(VC.Chip).border(1.dp, VC.Blue, RoundedCornerShape(9.dp)) else Modifier)
                            .clickable(enabled = has) { d?.let(onPick) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        if (d != null) {
                            Text("${d.dayOfMonth}", style = ts(13.sp, 16.sp, color = if (has) VC.Text else VC.BattFrame))
                            val v = days[d]
                            if (v != null) FitText((if (abs(v) < 0.005) "" else if (v > 0) "+" else "−") + hNum(abs(v), 2), ts(10.sp, 13.sp, color = if (v > 0) VC.Green else VC.Muted))
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text("Bedrag per dag in euro: groen is ontvangen, − is betaald. Grijze dagen hebben geen gegevens.", style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun HCard(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(18.dp)).border(1.dp, VC.Border, RoundedCornerShape(18.dp)).padding(12.dp), content = content,
)

private data class Tile(val label: String, val value: String, val sub: String, val color: Color = VC.Text)

/** Blokken met een bedrag, in rijen van [perRow]. */
@Composable
private fun Tiles(tiles: List<Tile>, perRow: Int, background: Color, big: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tiles.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { t ->
                    val shape = RoundedCornerShape(if (big) 16.dp else 12.dp)
                    Column(Modifier.weight(1f).fillMaxHeight().background(background, shape).border(1.dp, VC.Border, shape).padding(horizontal = if (big) 12.dp else 9.dp, vertical = 8.dp)) {
                        Text(t.label, style = ts(11.sp, 14.sp, color = VC.Muted))
                        FitText(t.value, ts(if (big) 20.sp else 15.sp, if (big) 25.sp else 20.sp, FontWeight.Bold, t.color))
                        if (t.sub.isNotBlank()) Text(t.sub, style = ts(11.sp, 14.sp, color = VC.Muted))
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayBody(store: HistoryStore, d: HistoryDay, open: String?, place: (String, Float) -> Unit, toggle: (String) -> Unit) {
    val m = Euros(d.priced)
    val result = d.received - d.paid
    Tiles(
        listOf(
            Tile("Betaald aan het net", m.eur(d.paid), hKwh(d.sum { it.gridIn }) + " afname"),
            Tile("Ontvangen van het net", m.eur(d.received), hKwh(d.sum { it.gridOut }) + " teruglevering"),
            Tile(if (result < 0) "Dag kostte" else "Dag leverde op", m.eur(abs(result)), if (d.date == d.today) "tot nu toe" else "ontvangen min betaald",
                if (!d.priced) VC.Text else if (result < 0) VC.Red else VC.Green),
            Tile("Voordeel door zon en accu", m.eur(d.saved), "t.o.v. alles uit het net"),
        ), 2, VC.Card, big = true,
    )
    if (!d.priced) Note("Voor deze dag zijn geen prijzen bewaard, dus alleen kWh.")
    fun part(v: Double) = if (!d.priced) VC.Text else if (v < -0.005) VC.Red else VC.Green

    Part("accu", "Thuisaccu", VC.Blue, "${hNum(d.charged)} / ${hNum(d.discharged)}", "kWh in / uit", m.eur(d.batteryResult), "resultaat", part(d.batteryResult), open, place, toggle) { BatteryPart(d, m) }
    val ev = d.sum { it.ev }; val evCost = d.sum { it.evCost }
    Part("auto", "Auto", VC.Yellow, hKwh(ev), "geladen", if (ev > 0.05) m.eur(evCost) else "–", if (ev > 0.05) "kosten" else "niet geladen", VC.Text, open, place, toggle) { CarPart(store, d, m, ev, evCost) }
    val home = d.sum { it.home }
    Part("huis", "Huisverbruik", VC.Purple, hKwh(home), "verbruikt", m.eur(d.sum { it.homeCost }), "kosten", VC.Text, open, place, toggle) { HomePart(d, m) }
    val sun = d.sum { it.sun }
    Part("zon", "Zon", VC.Sun, hKwh(sun), "opgewekt", m.eur(d.sunValue), "opbrengst", part(d.sunValue), open, place, toggle) { SunPart(d, m, sun) }
    Part("net", "Net", VC.Red, "${hNum(d.sum { it.gridIn })} / ${hNum(d.sum { it.gridOut })}", "kWh af / terug", m.eur(abs(result)), if (result < 0) "betaald" else "ontvangen", part(result), open, place, toggle) { GridPart(d, m) }
    val priced = d.quarters.filter { it.priced }
    if (priced.isNotEmpty()) {
        val low = priced.minBy { it.buy }; val high = priced.maxBy { it.sell }
        Part("prijs", "Stroomprijzen", PriceBlue, m.price(priced.map { it.buy }.average()), "gem. inkoop", m.price(high.sell - low.buy), "dal tot piek", VC.Text, open, place, toggle) { PricePart(d, m, priced, low, high) }
    }
    val t = d.temperature
    Part("meet", "Accugegevens", VC.Teal, t?.let { "${hNum(it.first, 0)}–${hNum(it.second, 0)} °C" } ?: "–", "temperatuur", "${d.notices.size}", if (d.notices.size == 1) "melding" else "meldingen", VC.Text, open, place, toggle) { DataPart(d) }
    Text(
        "Per kwartier gemeten op de Cerbo. Huis en auto delen net, zon en accu naar verhouding van hun verbruik. Zon is gratis, energie uit de accu kost wat het laden ervan kostte. Vaste leverings- en netkosten tellen niet mee.",
        style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(4.dp),
    )
}

/** Uitklapbaar onderdeel met de twee hoofdgetallen in de balk. */
@Composable
private fun Part(
    id: String, name: String, color: Color, v1: String, l1: String, v2: String, l2: String, c2: Color,
    open: String?, place: (String, Float) -> Unit, toggle: (String) -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    val isOpen = open == id
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().onGloballyPositioned { place(id, it.positionInParent().y) }.clip(shape).background(VC.Card).border(1.dp, VC.Border, shape)) {
        Row(
            Modifier.fillMaxWidth().background(if (isOpen) VC.Chip else VC.Card).clickable { toggle(id) }.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(12.dp).background(color, RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1.15f)) { FitText(name, ts(13.sp, 17.sp, FontWeight.SemiBold)) }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) { FitText(v1, ts(14.sp, 18.sp, FontWeight.Bold)); Text(l1, style = ts(11.sp, 14.sp, color = VC.Muted), maxLines = 1) }
            Column(Modifier.weight(0.85f)) { FitText(v2, ts(14.sp, 18.sp, FontWeight.Bold, c2)); Text(l2, style = ts(11.sp, 14.sp, color = VC.Muted), maxLines = 1) }
            Text(if (isOpen) "▴" else "▾", style = ts(14.sp, color = VC.Muted))
        }
        AnimatedVisibility(isOpen) { Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
    }
}

@Composable
private fun Head(text: String) = Text(text, style = ts(12.sp, 16.sp, color = VC.Muted))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legends(items: List<Pair<Color, String>>) = FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    items.forEach { LegendItem(it.first, it.second, false) }
}

private data class SessionRow(val color: Color, val title: String, val right: String, val line: String)

/** Sessies onder elkaar: soort en tijd met het bedrag, daaronder SoC, energie en herkomst. */
@Composable
private fun Sessions(rows: List<SessionRow>) = Column {
    rows.forEach { r ->
        HorizontalDivider(color = VC.Border)
        Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
            Row {
                Text(r.title, style = ts(13.sp, 17.sp, FontWeight.SemiBold, r.color), modifier = Modifier.weight(1f))
                Text(r.right, style = ts(13.sp, 17.sp, FontWeight.SemiBold))
            }
            Text(r.line, style = ts(12.sp, 16.sp, color = VC.Muted))
        }
    }
}

private fun HistoryDay.time(s: HistorySession): String {
    val end = s.last >= length - 1
    val t = hClock(s.first) + "–" + (if (end) "00:00" else hClock(s.last + 1))
    return when { s.first == 0 -> "$t (begon gisteren)"; end && date != today -> "$t (loopt door)"; else -> t }
}

@Composable
private fun ColumnScope.BatteryPart(d: HistoryDay, m: Euros) {
    Tiles(
        listOf(
            Tile("Laden kostte", m.eur(d.chargeCost), "gem. " + m.price(avg(d.chargeCost, d.charged))),
            Tile("Ontladen gaf", m.eur(d.dischargeValue), "gem. " + m.price(avg(d.dischargeValue, d.discharged))),
            Tile("Inkoop daarvan", m.eur(d.dischargeCost), "gem. " + m.price(avg(d.dischargeCost, d.discharged))),
            Tile("Slijtage", m.eur(d.wear), m.price(d.wearPerKwh) + " per kWh"),
            Tile("Resultaat", m.eur(d.batteryResult), hNum(d.discharged / d.capacity) + " cycli"),
        ), 3, VC.Bg,
    )
    Head("Laden en ontladen · kWh per uur")
    HourBars(d, listOf(Series(VC.Red) { it.gridToBattery }, Series(VC.Sun) { it.sunToBattery }, Series(VC.Green, true) { it.discharged }))
    Legends(listOf(VC.Red to "Laden uit net", VC.Sun to "Laden uit zon", VC.Green to "Ontladen"))
    Head("Laadtoestand · %")
    QuarterLines(d.length, d.quarters, listOf(LineSeries(VC.Blue, atEnd = true) { it.soc }), Triple(0.0, 100.0, 50.0))
    val charge = d.sessions(HistoryDay.ACTIVE_KWH) { it.charged }; val discharge = d.sessions(HistoryDay.ACTIVE_KWH) { it.discharged }
    val rows = (charge.map { it to true } + discharge.map { it to false }).sortedBy { it.first.first }.map { (s, load) ->
        val e = s.quarters.sumOf { if (load) it.charged else it.discharged }
        val money = if (load) -s.quarters.sumOf { it.gridToBattery * it.buy } else s.quarters.sumOf { it.batteryToGrid * it.sell + it.batteryToUse * it.buy }
        val from = d.quarters.lastOrNull { it.i < s.first && it.soc != null }?.soc
            ?: s.quarters.first().let { q -> q.soc?.minus((q.charged - q.discharged) / d.capacity * 100) }
        val to = s.quarters.lastOrNull { it.soc != null }?.soc
        val split = if (load) listOf("uit net" to s.quarters.sumOf { it.gridToBattery }, "uit zon" to s.quarters.sumOf { it.sunToBattery })
        else listOf("naar net" to s.quarters.sumOf { it.batteryToGrid }, "naar huis" to s.quarters.sumOf { it.batteryToUse * (1 - it.evShare) }, "naar auto" to s.quarters.sumOf { it.batteryToUse * it.evShare })
        SessionRow(
            if (load) VC.Red else VC.Green, (if (load) "Laden " else "Ontladen ") + d.time(s), m.eur(money),
            listOfNotNull(
                if (from != null && to != null) "${hNum(from, 0)} → ${hNum(to, 0)}%" else null, hKwh(e),
                split.filter { it.second > 0.05 }.joinToString(", ") { it.first + " " + hNum(it.second) }.takeIf { it.isNotBlank() },
                avg(abs(money), e)?.let { m.price(it) + " per kWh" }.takeIf { d.priced },
            ).joinToString(" · "),
        )
    }
    val restIn = d.charged - charge.sumOf { s -> s.quarters.sumOf { it.charged } }
    val restOut = d.discharged - discharge.sumOf { s -> s.quarters.sumOf { it.discharged } }
    Sessions(rows + if (restIn > 0.05 || restOut > 0.05) listOf(SessionRow(VC.Muted, "Klein vermogen", "", "${hNum(restIn)} in, ${hNum(restOut)} uit · onder 750 W of 0,5 kWh")) else emptyList())
    Text(
        "Resultaat is wat het ontladen opleverde, min de inkoopprijs van die energie en min slijtage. Wat nog in de accu zit, telt pas mee als het eruit gaat.",
        style = ts(11.sp, 15.sp, color = VC.Muted),
    )
}

@Composable
private fun ColumnScope.CarPart(store: HistoryStore, d: HistoryDay, m: Euros, ev: Double, cost: Double) {
    if (ev < 0.05) { Text("De auto is deze dag niet geladen.", style = ts(13.sp, 18.sp, color = VC.Muted)); return }
    val net: (HistoryQuarter) -> Double = { it.gridToUse * it.evShare }
    val sun: (HistoryQuarter) -> Double = { it.sunToUse * it.evShare }
    val bat: (HistoryQuarter) -> Double = { it.batteryToUse * it.evShare }
    Tiles(
        listOf(
            Tile("Uit het net", hKwh(d.sum(net)), m.eur(d.sum { net(it) * it.buy })), Tile("Uit zon", hKwh(d.sum(sun)), "gratis"),
            Tile("Uit de thuisaccu", hKwh(d.sum(bat)), m.eur(d.sum { bat(it) * it.batteryPrice })),
            Tile("Gemiddelde prijs", m.price(avg(cost, ev)), "per kWh"),
        ), 2, VC.Bg,
    )
    Head("Waar de energie vandaan kwam · kWh per uur")
    HourBars(d, listOf(Series(VC.Sun, f = sun), Series(VC.Red, f = net), Series(VC.Green, f = bat)))
    Legends(listOf(VC.Sun to "Zon", VC.Red to "Net", VC.Green to "Thuisaccu"))
    Sessions(d.sessions(0.1) { it.ev }.map { s ->
        val e = s.quarters.sumOf { it.ev }; val k = s.quarters.sumOf { it.evCost }
        val from = d.start + s.first * HistoryDay.QUARTER; val to = d.start + (s.last + 1) * HistoryDay.QUARTER
        val car = d.cars.firstOrNull { it.start < to && (it.stop ?: Long.MAX_VALUE) > from }
        SessionRow(
            VC.Yellow, (car?.name?.ifBlank { null } ?: "Auto") + " " + d.time(s), m.eur(k),
            listOfNotNull(
                car?.let { c -> if (c.from != null && c.to != null) "${hNum(c.from, 0)} → ${hNum(c.to, 0)}%" else null }, hKwh(e),
                "hoogste " + hNum(s.quarters.maxOf { it.ev } * 4) + " kW", avg(k, e)?.let { m.price(it) + " per kWh" }.takeIf { d.priced },
            ).joinToString(" · "),
        )
    })
    ChargeCurves(store, d)
}

/** Het vermogen tijdens elke laadsessie, zoals op het dashboard; wordt pas opgehaald als Auto open staat. Vandaag elke minuut opnieuw. */
@Composable
private fun ChargeCurves(store: HistoryStore, d: HistoryDay) {
    // null = nog bezig; leeg = geen grafiek bewaard of geen antwoord
    var fine by remember(d.date) { mutableStateOf<List<ChargeCurve>?>(null) }
    LaunchedEffect(d.date) {
        while (true) {
            fine = store.curves(d.date, d.today) ?: fine.orEmpty()
            if (d.date != d.today) break
            delay(60_000)
        }
    }
    HorizontalDivider(color = VC.Border)
    Head("Laadvermogen tijdens het laden · kW")
    val list = fine?.let { f -> remember(d, f) { ChargeCurve.rough(d, f) } }
    when {
        list == null -> Text("Bezig met laden…", style = ts(12.sp, 16.sp, color = VC.Muted))
        list.isEmpty() -> Text("Een laadsessie die na middernacht doorging, staat bij de dag waarop hij begon.", style = ts(12.sp, 16.sp, color = VC.Muted))
        else -> list.forEach { CurveView(it) }
    }
}

private fun hTime(t: Long) = Instant.ofEpochMilli(t).atZone(hZone).let { "%02d:%02d".format(it.hour, it.minute) }

private val CurveGray = Color(0xFFAEB4BD)

@Composable
private fun CurveView(c: ChargeCurve) {
    val pauses = c.pauses.take(2).joinToString(", ") { (a, b) -> hTime(a) + "–" + hTime(b) }
    Tiles(
        listOfNotNull(
            Tile("Geladen", hKwh(c.kwh), ""), Tile("Hoogste vermogen", hNum(c.peak / 1000) + " kW", ""),
            Tile("Tijd", hTime(c.start) + "–" + if (c.running) "nu" else hTime(c.stop), if (pauses.isEmpty()) "" else "pauze $pauses"),
            Tile("Doorgeladen na 100%", hNum(c.afterMs / 60_000.0, 0) + " min", "om de cellen te balanceren").takeIf { c.afterMs > 60_000 },
        ), 2, VC.Bg,
    )
    var at by remember(c.start) { mutableStateOf<Long?>(null) }
    val pad = maxOf(60_000L, (c.stop - c.start) / 50)
    val t0 = c.start - pad; val t1 = c.stop + pad
    val left = with(LocalDensity.current) { 34.dp.toPx() }
    fun time(x: Float, width: Int) = t0 + ((x - left) / (width - left) * (t1 - t0)).toLong()
    Canvas(
        Modifier.fillMaxWidth().height(170.dp)
            .pointerInput(c.start) { detectTapGestures { p -> at = c.nearest(time(p.x, size.width))?.first?.takeIf { it != at } } }
            .pointerInput(c.start) { detectHorizontalDragGestures { ch, _ -> ch.consume(); at = c.nearest(time(ch.position.x, size.width))?.first } },
    ) {
        val peak = maxOf(1.0, c.peak / 1000); val step = gridStep(peak); val top = ceil(peak / step) * step
        val (l, y) = axes(0.0, top, step, hours = false)
        val x = { t: Long -> l + (t - t0).toFloat() / (t1 - t0) * (size.width - l) }
        c.after.forEach { (a, b) -> drawRect(VC.Blue.copy(alpha = 0.2f), Offset(x(a), y(top)), Size((x(b) - x(a)).coerceAtLeast(1f), y(0.0) - y(top))) }
        c.lines.forEach { line ->
            val path = Path(); line.forEachIndexed { i, (t, w) -> if (i == 0) path.moveTo(x(t), y(w / 1000)) else path.lineTo(x(t), y(w / 1000)) }
            val fill = Path().apply { addPath(path); lineTo(x(line.last().first), y(0.0)); lineTo(x(line.first().first), y(0.0)); close() }
            drawPath(fill, VC.Yellow.copy(alpha = 0.12f)); drawPath(path, VC.Yellow, style = Stroke(1.6.dp.toPx()))
        }
        if (c.current.isNotEmpty()) {
            val path = Path()
            c.current.forEachIndexed { i, (t, a) ->
                val h = y(minOf(top, a * 0.69)); val end = c.current.getOrNull(i + 1)?.first ?: c.stop
                if (i == 0) path.moveTo(x(t), h) else path.lineTo(x(t), h)
                path.lineTo(x(end), h)
            }
            drawPath(path, CurveGray, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
        }
        val p = Paint().apply { isAntiAlias = true; textSize = 10.sp.toPx(); color = VC.Muted.toArgb(); textAlign = Paint.Align.CENTER }
        val gap = listOf(5, 10, 15, 30, 60, 120, 180, 240).map { it * 60_000L }.firstOrNull { (t1 - t0) / it <= 5 } ?: 21_600_000L
        val day = Instant.ofEpochMilli(c.start).atZone(hZone).toLocalDate().atStartOfDay(hZone).toInstant().toEpochMilli()
        drawIntoCanvas { k ->
            var t = day + (t0 - day + gap - 1) / gap * gap
            while (t <= t1) { if (x(t) > l + 14.dp.toPx() && x(t) < size.width - 14.dp.toPx()) k.nativeCanvas.drawText(hTime(t), x(t), size.height - 5.dp.toPx(), p); t += gap }
        }
        at?.let { c.nearest(it) }?.let { (t, w) ->
            drawLine(CurveGray, Offset(x(t), y(top)), Offset(x(t), y(0.0)), 1.dp.toPx())
            drawCircle(VC.Yellow, 4.dp.toPx(), Offset(x(t), y(w / 1000)))
        }
    }
    Legends(listOfNotNull(
        VC.Yellow to "Gemeten vermogen", (CurveGray to "Ingesteld (gestippeld)").takeIf { c.current.isNotEmpty() }, (VC.Blue to "Doorladen na 100%").takeIf { c.afterMs > 60_000 },
    ))
    val picked = at?.let { c.nearest(it) }
    if (picked != null) Text(
        hTime(picked.first) + " · " + hNum(picked.second / 1000, 2) + " kW" + (c.amps(picked.first)?.let { " · ingesteld " + hNum(it, 0) + " A" } ?: ""),
        style = ts(13.sp, 18.sp, FontWeight.SemiBold),
    ) else Text(
        if (c.fine) "Tik op de grafiek voor het vermogen op dat moment." else "Van deze laadsessie zijn alleen gemiddelden per kwartier bewaard.",
        style = ts(11.sp, 15.sp, color = VC.Muted),
    )
}

@Composable
private fun ColumnScope.HomePart(d: HistoryDay, m: Euros) {
    val net: (HistoryQuarter) -> Double = { it.gridToUse * (1 - it.evShare) }
    val sun: (HistoryQuarter) -> Double = { it.sunToUse * (1 - it.evShare) }
    val bat: (HistoryQuarter) -> Double = { it.batteryToUse * (1 - it.evShare) }
    val top = d.quarters.maxBy { it.home }
    val night = d.quarters.filter { it.i < 24 }.sumOf { it.home }
    Tiles(
        listOf(
            Tile("Uit het net", hKwh(d.sum(net)), m.eur(d.sum { net(it) * it.buy })), Tile("Uit zon", hKwh(d.sum(sun)), "gratis"),
            Tile("Uit de accu", hKwh(d.sum(bat)), m.eur(d.sum { bat(it) * it.batteryPrice })),
            Tile("Nacht 00–06 uur", hKwh(night), hNum(night / 6 * 1000, 0) + " W gemiddeld"),
            Tile("Hoogste kwartier", hNum(top.home * 4) + " kW", "om " + hClock(top.i)),
            Tile("Vorige 7 dagen", d.homeAverage?.let { hKwh(it) } ?: "–", "gemiddeld per dag"),
        ), 3, VC.Bg,
    )
    Head("Verbruik zonder auto · kWh per uur")
    HourBars(d, listOf(Series(VC.Sun, f = sun), Series(VC.Red, f = net), Series(VC.Green, f = bat)))
    Legends(listOf(VC.Sun to "Zon", VC.Red to "Net", VC.Green to "Thuisaccu"))
}

@Composable
private fun ColumnScope.SunPart(d: HistoryDay, m: Euros, sun: Double) {
    val top = d.quarters.maxBy { it.sun }
    val f = d.sunForecast
    Tiles(
        listOf(
            Tile("Naar huis en auto", hKwh(d.sum { it.sunToUse }), m.eur(d.sum { it.sunToUse * it.buy }) + " bespaard"),
            Tile("Naar de accu", hKwh(d.sum { it.sunToBattery }), "telt bij ontladen"),
            Tile("Naar het net", hKwh(d.sum { it.sunToGrid }), m.eur(d.sum { it.sunToGrid * it.sell }) + " ontvangen"),
            Tile("Hoogste kwartier", hNum(top.sun * 4) + " kW", if (sun > 0.05) "om " + hClock(top.i) else ""),
            Tile("Voorspeld", f?.let { hKwh(it) } ?: "–", if (f != null && f > 0.05 && sun > 0.05) hNum(sun / f * 100, 0) + "% gehaald" else ""),
        ), 3, VC.Bg,
    )
    Head("Waar de zon heen ging · kWh per uur")
    HourBars(d, listOf(Series(VC.Purple) { it.sunToUse * (1 - it.evShare) }, Series(VC.Yellow) { it.sunToUse * it.evShare }, Series(VC.Blue) { it.sunToBattery }, Series(VC.Green) { it.sunToGrid }))
    Legends(listOf(VC.Purple to "Huis", VC.Yellow to "Auto", VC.Blue to "Accu", VC.Green to "Net"))
}

@Composable
private fun ColumnScope.GridPart(d: HistoryDay, m: Euros) {
    val inn = d.sum { it.gridIn }; val out = d.sum { it.gridOut }
    val top = d.quarters.maxBy { it.gridIn }; val back = d.quarters.maxBy { it.gridOut }
    Tiles(
        listOf(
            Tile("Afname", hKwh(inn), m.eur(d.paid) + " betaald"), Tile("Teruglevering", hKwh(out), m.eur(d.received) + " ontvangen"),
            Tile("Gemiddelde inkoop", m.price(avg(d.paid, inn)), "per kWh"), Tile("Gemiddelde verkoop", m.price(avg(d.received, out)), "per kWh"),
            Tile("Hoogste afname", hNum(top.gridIn * 4) + " kW", "om " + hClock(top.i)),
            Tile("Hoogste teruglevering", hNum(back.gridOut * 4) + " kW", if (out > 0.05) "om " + hClock(back.i) else ""),
        ), 2, VC.Bg,
    )
    Head("Net · kWh per uur")
    HourBars(d, listOf(Series(VC.Red) { it.gridIn }, Series(VC.Green, true) { it.gridOut }))
    Legends(listOf(VC.Red to "Afname", VC.Green to "Teruglevering"))
}

@Composable
private fun ColumnScope.PricePart(d: HistoryDay, m: Euros, priced: List<HistoryQuarter>, low: HistoryQuarter, high: HistoryQuarter) {
    Tiles(
        listOf(
            Tile("Laagste inkoop", m.price(low.buy), "om " + hClock(low.i)), Tile("Hoogste verkoop", m.price(high.sell), "om " + hClock(high.i)),
            Tile("Gemiddeld geladen voor", m.price(avg(d.chargeCost, d.charged)), "per kWh"), Tile("Gemiddeld ontladen voor", m.price(avg(d.dischargeValue, d.discharged)), "per kWh"),
        ), 2, VC.Bg,
    )
    Head("Prijs per kwartier, met wat de accu deed · € per kWh")
    QuarterLines(d.length, priced, listOf(LineSeries(VC.Blue) { it.buy }, LineSeries(VC.Green, dashed = true) { it.sell }), null) {
        if (it.charged > HistoryDay.ACTIVE_KWH) VC.Red else if (it.discharged > HistoryDay.ACTIVE_KWH) VC.Green else null
    }
    Legends(listOf(VC.Blue to "Inkoop", VC.Green to "Verkoop (gestippeld)", VC.Red.copy(alpha = 0.45f) to "Accu laadt", VC.Green.copy(alpha = 0.45f) to "Accu ontlaadt"))
    if (priced.size < d.quarters.size) Text("Prijzen bekend voor ${priced.size} van de ${d.quarters.size} kwartieren.", style = ts(11.sp, 15.sp, color = VC.Muted))
}

@Composable
private fun ColumnScope.DataPart(d: HistoryDay) {
    fun hours(f: (HistoryQuarter) -> Boolean) = hNum(d.quarters.count(f) / 4.0, 2).removeSuffix("0").removeSuffix(",0") + " u"
    val c = d.cell; val t = d.temperature
    Tiles(
        listOf(
            Tile("Laagste cel", c?.let { hNum(it.first, 3) + " V" } ?: "–", ""), Tile("Hoogste cel", c?.let { hNum(it.second, 3) + " V" } ?: "–", c?.let { "verschil " + hNum(it.second - it.first, 3) + " V" }.orEmpty()),
            Tile("Temperatuur", t?.let { "${hNum(it.first, 0)}–${hNum(it.second, 0)} °C" } ?: "–", ""),
            Tile("Tijd geladen", hours { it.charged > HistoryDay.ACTIVE_KWH }, ""), Tile("Tijd ontladen", hours { it.discharged > HistoryDay.ACTIVE_KWH }, ""),
            Tile("Tijd wachtstand", hours { it.charged <= HistoryDay.ACTIVE_KWH && it.discharged <= HistoryDay.ACTIVE_KWH }, ""),
        ), 3, VC.Bg,
    )
    if (d.notices.isEmpty()) Text("Geen meldingen op deze dag.", style = ts(12.sp, 16.sp, color = VC.Muted))
    else Column {
        d.notices.sortedByDescending { it.time }.forEach { n ->
            HorizontalDivider(color = VC.Border)
            Row(Modifier.padding(vertical = 6.dp)) {
                Text(Instant.ofEpochMilli(n.time).atZone(hZone).format(DateTimeFormatter.ofPattern("HH:mm")), style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.width(44.dp))
                Text(n.text, style = ts(12.sp, 16.sp, color = if (n.level == "err") VC.Red else VC.Text))
            }
        }
    }
    if (c == null && t == null) Text("Celspanning en temperatuur zijn voor deze dag niet bewaard.", style = ts(11.sp, 15.sp, color = VC.Muted))
}

private class Series(val color: Color, val below: Boolean = false, val f: (HistoryQuarter) -> Double)
private class LineSeries(val color: Color, val dashed: Boolean = false, val atEnd: Boolean = false, val f: (HistoryQuarter) -> Double?)

private fun gridStep(max: Double) = listOf(0.05, 0.1, 0.2, 0.25, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0).firstOrNull { max / it <= 4 } ?: 50.0

/** Assen met lijnen van [min] tot [max]; geeft de hoogte bij een waarde terug. */
private fun DrawScope.axes(min: Double, max: Double, step: Double, hours: Boolean = true): Pair<Float, (Double) -> Float> {
    val left = 34.dp.toPx(); val top = 6.dp.toPx(); val bottom = size.height - 20.dp.toPx()
    val y = { v: Double -> bottom - ((v - min) / (max - min) * (bottom - top)).toFloat() }
    val p = Paint().apply { isAntiAlias = true; textSize = 10.sp.toPx(); color = VC.Muted.toArgb() }
    val count = Math.round((max - min) / step).toInt()
    drawIntoCanvas { c ->
        p.textAlign = Paint.Align.RIGHT
        for (k in 0..count) {
            val v = min + k * step; val zero = abs(v) < 1e-9
            drawLine(if (zero) VC.Muted else VC.Border, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            val digits = if (step >= 1) 0 else if (step == 0.05 || step == 0.25) 2 else 1
            c.nativeCanvas.drawText(hNum(if (zero) 0.0 else v, digits), left - 6.dp.toPx(), y(v) + 4.dp.toPx(), p)
        }
        if (hours) for (h in 0..24 step 6) {
            p.textAlign = when (h) { 0 -> Paint.Align.LEFT; 24 -> Paint.Align.RIGHT; else -> Paint.Align.CENTER }
            c.nativeCanvas.drawText("%02d".format(h % 24), left + h / 24f * (size.width - left), size.height - 5.dp.toPx(), p)
        }
    }
    return left to y
}

/** Gestapelde staven per uur; reeksen met below gaan onder nul. */
@Composable
private fun HourBars(d: HistoryDay, series: List<Series>) {
    val hours = remember(d) { (0 until 24).map { h -> d.quarters.filter { it.i / 4 == h }.let { q -> series.map { s -> q.sumOf(s.f) } } } }
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val up = hours.maxOf { h -> h.filterIndexed { i, _ -> !series[i].below }.sum() }.coerceAtLeast(0.1)
        val down = hours.maxOf { h -> h.filterIndexed { i, _ -> series[i].below }.sum() }
        val step = gridStep(maxOf(up, down))
        val (left, y) = axes(if (down > 0.02) -ceil(down / step) * step else 0.0, ceil(up / step) * step, step)
        val w = (size.width - left) / 24
        hours.forEachIndexed { h, values ->
            var pos = 0.0; var neg = 0.0
            values.forEachIndexed { i, v ->
                if (v < 0.005) return@forEachIndexed
                val (a, b) = if (series[i].below) (-neg to -(neg + v)).also { neg += v } else (pos to pos + v).also { pos += v }
                val t = y(maxOf(a, b)); val u = y(minOf(a, b))
                drawRect(series[i].color, Offset(left + h * w + 1.dp.toPx(), t), Size(w - 2.dp.toPx(), (u - t).coerceAtLeast(1f)))
            }
        }
    }
}

/** Lijnen per kwartier; een ontbrekend kwartier onderbreekt de lijn. [block] kleurt de achtergrond van een kwartier. */
@Composable
private fun QuarterLines(length: Int, quarters: List<HistoryQuarter>, series: List<LineSeries>, fixed: Triple<Double, Double, Double>?, block: ((HistoryQuarter) -> Color?)? = null) {
    Canvas(Modifier.fillMaxWidth().height(130.dp)) {
        val all = quarters.flatMap { q -> series.mapNotNull { it.f(q) } }
        if (all.isEmpty()) return@Canvas
        val (min, max, step) = fixed ?: gridStep(maxOf(0.01, all.max())).let { s -> Triple(minOf(0.0, floor(all.min() / s) * s), ceil(maxOf(0.01, all.max()) / s) * s, s) }
        val (left, y) = axes(min, max, step)
        val w = (size.width - left) / length.coerceAtLeast(96)
        block?.let { b -> quarters.forEach { q -> b(q)?.let { drawRect(it.copy(alpha = 0.2f), Offset(left + q.i * w, y(max)), Size(w + 0.5f, y(min) - y(max))) } } }
        series.forEach { s ->
            val path = Path(); var last = -2
            quarters.forEach { q ->
                val v = s.f(q) ?: return@forEach
                val x = left + (q.i + if (s.atEnd) 1f else 0.5f) * w
                if (q.i - last > 1) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
                last = q.i
            }
            drawPath(path, s.color, style = Stroke(2.dp.toPx(), pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null))
        }
    }
}
