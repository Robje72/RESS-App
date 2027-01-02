package com.victronapp.ui

import com.victronapp.victron.Money
import androidx.compose.runtime.CompositionLocalProvider
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.EnergyForecast
import com.victronapp.victron.EnergySlot
import com.victronapp.victron.ForecastHour
import com.victronapp.victron.StatsRange
import com.victronapp.victron.StatsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

private val zone = ZoneId.of("Europe/Amsterdam")
private val nlLocale = Locale("nl", "NL")

/**
 * Eén tijdvak in een grafiek: staven naast elkaar plus een lijnwaarde (0-100).
 * [forecast]: per staaf het verwachte deel, gearceerd bovenop het gemeten deel.
 */
data class ChartSlot(val bars: List<Pair<Color, Double>>, val line: Double?, val forecast: List<Double> = emptyList())

/** Lijn (0-100) op vrije plaatsen (in tijdvakken vanaf links): gemeten doorgetrokken, verwacht gestreept. */
data class ChartLine(val solid: List<Pair<Float, Double>>, val dashed: List<Pair<Float, Double>>)

/** De knoppen bovenaan. [range] = de periode in [com.victronapp.victron.VrmStats]; Morgen heeft geen metingen, History haalt ze per dag op. */
private enum class StatsTab(val label: String, val range: StatsRange?) {
    YESTERDAY("Gisteren", StatsRange.YESTERDAY), TODAY("Vandaag", StatsRange.TODAY), TOMORROW("Morgen", null),
    WEEK("Week", StatsRange.WEEK), MONTH("Maand", StatsRange.MONTH), HISTORY("History", null),
}

private const val HOUR = PlanWindow.HOUR

/** Eén tijdvak met het gemeten en het verwachte deel van elke soort energie, in de volgorde van de legenda. */
private fun chartSlot(e: EnergySlot?, f: ForecastHour?): ChartSlot {
    val parts = listOf(
        Triple(VC.Purple, e?.consumption ?: 0.0, f?.consumption ?: 0.0),
        Triple(VC.Yellow, e?.ev ?: 0.0, f?.ev ?: 0.0),
        Triple(VC.Sun, e?.solar ?: 0.0, f?.solar ?: 0.0),
        Triple(VC.Red, e?.batteryIn ?: 0.0, f?.batteryIn ?: 0.0),
        Triple(VC.Green, e?.batteryOut ?: 0.0, f?.batteryOut ?: 0.0),
    ).filter { it.second + it.third > 0.005 }
    return ChartSlot(parts.map { it.first to it.second }, e?.soc, if (f == null) emptyList() else parts.map { it.third })
}

/** [active]: de app staat stil op deze pagina. De pager bewaart een verlaten pagina soms, dus leegmaken gaat daarmee en niet alleen bij het opruimen. */
@Composable
fun StatsScreen(app: VictronApp, active: Boolean = true) {
    val st by app.stats.state.collectAsState()
    val forecastLive by app.ress.forecast.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { app.stats.start() }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }

    // RESS uit of nog niet ingesteld: de metingen lopen door, maar de verwachting van RESS geldt niet. Morgen is dan grijs, met de reden.
    val off = rememberRessOff(app)
    val forecast = forecastLive?.let { if (off != null) it.copy(hours = emptyList(), socNow = null, notes = emptyList()) else it }
    val gaps = rememberPriceGaps(app)
    val closed = if (off != null) "${off.title}. Zonder RESS is er geen verwachting voor morgen."
        else forecastLive?.tomorrowClosed(now)?.let { gaps?.tomorrow?.text ?: it }
    // Morgen valt terug op Vandaag als de verwachting vervalt, bijvoorbeeld na middernacht.
    var tomorrowChosen by remember { mutableStateOf(false) }
    val tomorrow = tomorrowChosen && forecast != null && closed == null
    var history by remember { mutableStateOf(false) }
    val parts = remember { StatsParts() }
    val money by app.ress.money.collectAsState()
    var why by remember { mutableStateOf(false) }
    LaunchedEffect(why) { if (why) { delay(6_000L + 40 * (closed?.length ?: 0)); why = false } }
    // 12u: begin van het venster, null = 24u. Vervalt bij een andere periode en bij het verlaten van het scherm.
    var zoom by remember { mutableStateOf<Long?>(null) }
    // Altijd op Vandaag beginnen: bij het verlaten van Statistieken gaat de keuze terug.
    fun reset() {
        tomorrowChosen = false; history = false; zoom = null
        if (app.stats.state.value.range != StatsRange.TODAY) app.stats.select(StatsRange.TODAY)
    }
    LaunchedEffect(active) { if (!active) reset() }
    DisposableEffect(Unit) { onDispose { reset() } }

    // Morgen en History alleen als RESS ze ondersteunt: beide komen met dezelfde RESS-build.
    val tabs = StatsTab.entries.filter { (it != StatsTab.TOMORROW && it != StatsTab.HISTORY) || forecast != null }
    val tab = if (history && forecast != null) StatsTab.HISTORY else if (tomorrow) StatsTab.TOMORROW else tabs.first { it.range == st.range }
    fun open(t: StatsTab) {
        why = false; zoom = null
        tomorrowChosen = t == StatsTab.TOMORROW
        history = t == StatsTab.HISTORY
        val range = t.range ?: StatsRange.TODAY
        if (range != st.range) app.stats.select(range)
    }
    // Een veeg gaat eerst langs de knoppen; een grijze Morgen slaat hij over
    val swipe = tabs.filter { it != StatsTab.TOMORROW || closed == null }
    val drag = remember { mutableFloatStateOf(0f) }
    // De knoppen blijven staan; alleen de onderdelen eronder schuiven
    Column(
        Modifier.fillMaxSize().swipeSteps(drag, { swipe.getOrNull(swipe.indexOf(tab) + it) != null }) { open(swipe[swipe.indexOf(tab) + it]) }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PeriodPills(
            tabs.map { it.label }, tabs.indexOf(tab),
            dimmed = tabs.indexOf(StatsTab.TOMORROW).takeIf { it >= 0 && closed != null },
            note = closed?.takeIf { why }, onNoteClose = { why = false },
        ) { i ->
            val t = tabs[i]
            if (t == StatsTab.TOMORROW && closed != null) why = !why
            else open(t)
        }
        if (tab == StatsTab.HISTORY) Box(Modifier.weight(1f).graphicsLayer { translationX = drag.floatValue }) { HistoryView(app.ress.history, EnergyForecast.dayOf(now)) }
        else {
            val scroll = rememberScrollState()
            LaunchedEffect(tab) { scroll.scrollTo(0) }
            LaunchedEffect(parts.tapped) {
                val t = parts.tapped ?: return@LaunchedEffect
                delay(320)
                parts.at[t]?.let { scroll.animateScrollTo(it.toInt()) }
                parts.tapped = null
            }
            val view = moneyView(app, tab, st, money, forecast, now)
            CompositionLocalProvider(LocalStatsParts provides parts) {
                Column(Modifier.weight(1f).fillMaxWidth().graphicsLayer { translationX = drag.floatValue }.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    view?.let { MoneyBar(it) }
                    if (tomorrow && forecast != null) TomorrowCharts(forecast, now)
                    else MeasuredCharts(st, forecast?.today(now).orEmpty(), forecast, now, zoom) { zoom = it }
                    view?.let { ShareBar(it) }
                    if (tomorrow && forecast != null) Footer(
                        listOf("Bron: RESS op de Cerbo.", expectation("Gearceerde balken en gestippelde lijnen zijn")) + receivedAt(forecast, now) +
                            listOfNotNull(gaps?.sun?.text?.takeIf { !forecast.hasSun }) + forecast.notes,
                    )
                    else MeasuredFooter(st, forecast, now, zoom)
                }
            }
        }
    }
}

/**
 * Zijwaarts vegen binnen een pagina: [can] zegt of er in die richting (-1 = terug, 1 = verder) nog een weergave is, [go] opent die.
 * Is die er niet, dan blijft het gebaar onaangeroerd en wisselt de pager van de app van pagina. [drag]: hoeveel de inhoud meeschuift.
 */
@Composable
private fun Modifier.swipeSteps(drag: MutableFloatState, can: (Int) -> Boolean, go: (Int) -> Unit): Modifier {
    val possible by rememberUpdatedState(can)
    val open by rememberUpdatedState(go)
    val scope = rememberCoroutineScope()
    return pointerInput(Unit) {
        val far = 56.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var total = 0f
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { c, over ->
                if (possible(if (over < 0) 1 else -1)) { c.consume(); total = over }
            } ?: return@awaitEachGesture
            val done = horizontalDrag(start.id) { c ->
                total += c.positionChange().x; c.consume()
                drag.floatValue = if (possible(if (total < 0) 1 else -1)) total * 0.4f else 0f
            }
            val step = if (total < 0) 1 else -1
            if (done && abs(total) >= far && possible(step)) { open(step); drag.floatValue = -drag.floatValue }
            scope.launch { animate(drag.floatValue, 0f, animationSpec = tween(160)) { v, _ -> drag.floatValue = v } }
        }
    }
}

private fun expectation(start: String) = "$start een verwachting: zon uit de zonvoorspelling, verbruik gemiddeld over de laatste 7 dagen, accu volgens de planning."

/** Onderin: eerst de bron, dan de uitleg. */
@Composable
private fun Footer(lines: List<String>) = Text(lines.joinToString(" "), style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(4.dp))

@Composable
private fun MeasuredFooter(st: StatsState, forecast: EnergyForecast?, now: Long, zoom: Long?) {
    val today = st.range == StatsRange.TODAY
    val loaded = st.loadedRange == st.range
    val ahead = if (today && loaded) forecast?.takeIf { it.today(now).isNotEmpty() } else null
    Footer(
        when {
            st.error != null -> listOf(st.error)
            !loaded -> listOf("De gegevens worden opgehaald.")
            else -> listOfNotNull(
                st.source.takeIf { it.isNotBlank() }?.let { "Bron: $it." },
                ahead?.let { expectation("Gearceerde balken en gestippelde lijnen, vanaf Nu, zijn") },
                "Na Nu is er nog geen verwachting. Die stuurt RESS (vanaf build 68) zodra je thuis of via VPN verbonden bent.".takeIf { today && zoom != null && ahead == null },
            ) + ahead?.let { receivedAt(it, now) + it.notes }.orEmpty()
        },
    )
}

/** Bedragen bij de gekozen periode; null = RESS stuurt ze niet (t/m build 72). */
private fun moneyView(app: VictronApp, tab: StatsTab, st: StatsState, money: Money?, f: EnergyForecast?, now: Long): MoneyView? {
    val tomorrow = tab == StatsTab.TOMORROW
    val demo = app.repo.isDemo
    if (money == null && !demo) return null
    if (!tomorrow && (st.loadedRange != st.range || st.slots.isEmpty())) return null
    val span = when (tab) { StatsTab.TODAY -> "tot nu toe"; StatsTab.WEEK -> "afgelopen 7 dagen"; StatsTab.MONTH -> "afgelopen 30 dagen"; StatsTab.TOMORROW -> "verwachting"; else -> "" }
    val hours = f?.tomorrow(now).orEmpty(); val s = st.slots
    fun k(a: (EnergySlot) -> Double, b: (ForecastHour) -> Double) = if (tomorrow) hours.sumOf(b) else s.sumOf(a)
    val kwh = buildMap {
        put(Money.IN, k({ it.gridIn }, { it.gridIn })); put(Money.OUT, k({ it.gridOut }, { it.gridOut }))
        put(Money.USE, k({ it.consumption }, { it.consumption }))
        if (if (tomorrow) hours.any { it.ev != null } else s.any { it.ev != null }) put(Money.EV, k({ it.ev ?: 0.0 }, { it.ev ?: 0.0 }))
        put(Money.CHARGE, k({ it.batteryIn }, { it.batteryIn })); put(Money.DISCHARGE, k({ it.batteryOut }, { it.batteryOut })); put(Money.SUN, k({ it.solar }, { it.solar }))
    }
    if (demo) return MoneyView(Money.demo(tomorrow, kwh), "", kwh, tomorrow, span)
    val period = money!!.periods[when (tab) { StatsTab.YESTERDAY -> "gisteren"; StatsTab.TODAY -> "vandaag"; StatsTab.TOMORROW -> "morgen"; StatsTab.WEEK -> "week"; else -> "maand" }]
    val reason = when {
        !money.ok -> money.text.ifBlank { "Er zijn nu geen bedragen." }
        money.stale(now) -> "Er zijn geen recente bedragen. Die stuurt RESS als je thuis of via VPN verbonden bent."
        period?.ok != true -> period?.text?.ifBlank { null } ?: "Voor deze periode zijn er nu geen bedragen."
        else -> ""
    }
    return MoneyView(period.takeIf { reason.isEmpty() }, reason, kwh, tomorrow, span)
}

/** Morgen: de hele dag als verwachting. */
@Composable
private fun TomorrowCharts(f: EnergyForecast, now: Long) {
    val hours = f.tomorrow(now)
    val day = EnergyForecast.dayOf(now).plusDays(1)
    val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
    val n = ((day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - start) / HOUR).toInt()
    val byHour = hours.associateBy { ((it.start - start) / HOUR).toInt() }
    // De accu begint op de stand aan het einde van vandaag.
    val before = f.hours.lastOrNull { it.start < start }?.soc ?: f.socNow
    val line = listOfNotNull(before?.let { 0f to it }) + byHour.entries.sortedBy { it.key }.mapNotNull { (i, h) -> h.soc?.let { i + 1f to it } }
    val date = day.format(DateTimeFormatter.ofPattern("d MMM", nlLocale))
    val labels = hourLabels(start, n, 3)
    fun sum(k: (ForecastHour) -> Double) = String.format(nlLocale, "%.1f", hours.sumOf(k))
    /** Onbekend is een streepje, geen 0,0. */
    fun kwh(known: Boolean, k: (ForecastHour) -> Double) = if (known) sum(k) + " kWh" else "–"
    val legend = energyLegend(
        kwh(f.hasUse) { it.consumption }, kwh(f.hasSun) { it.solar }, kwh(!f.planning) { it.batteryIn }, kwh(!f.planning) { it.batteryOut },
        if (hours.any { it.ev != null }) kwh(true) { it.ev ?: 0.0 } else null, hours.lastOrNull { it.soc != null }?.soc?.let { "eind ${pct(it)}" },
    )
    StatsPart("energie", "Energie per uur", VC.Purple, kwh(f.hasUse) { it.consumption }, "verbruik", kwh(f.hasSun) { it.solar }, "zon") {
    ChartCard(
        "Verwachting per uur · $date", big = false, yUnit = "kWh", (0 until n).map { chartSlot(null, byHour[it]) }, labels, null,
        legend = emptyList(), lineLabel = "", note = null, modifier = Modifier.height(ENERGY), fill = true,
        valueLegend = legend, expected = true, line = ChartLine(emptyList(), line),
    )
    f.carTomorrow?.let { CarNote(it) }
    }
    val into = "Afname ${sum { it.gridIn }} kWh"; val out = "Teruglevering ${sum { it.gridOut }} kWh"
    StatsPart("net", "Net per uur", VC.Red, sum { it.gridIn } + " kWh", "afname", sum { it.gridOut } + " kWh", "teruglevering") {
        ChartFrame(
            "Net per uur · $date", false, listOf(Triple(VC.Red, into, true), Triple(VC.Green, out, true)), null,
            modifier = Modifier.height(CHART),
        ) {
            GridLineChart((0 until n).map { byHour[it]?.gridNet }, labels, null, Modifier.fillMaxWidth().weight(1f), dashFrom = 0)
        }
    }
}

/** Zin over het geplande laden van de auto. */
@Composable
private fun CarNote(text: String) = Text(text, style = ts(12.sp, 16.sp, color = VC.Yellow))

/** Hoogte van een grafiek binnen een onderdeel. */
private val CHART = 300.dp
/** Energie per uur of per dag: de legenda heeft een regel meer. */
private val ENERGY = 320.dp

/** Legenda met waarden, in twee kolommen en in dezelfde volgorde als het dashboard. [ev] null = geen laadpaal; [soc] null = alleen de naam. */
private fun energyLegend(use: String, sun: String, charge: String, discharge: String, ev: String?, soc: String?) = listOfNotNull(
    Triple(VC.Purple, "Verbruik $use", false), Triple(VC.Red, "Accu laden $charge", false), Triple(VC.Green, "Accu ontladen $discharge", false),
    ev?.let { Triple(VC.Yellow, "Laadpaal $it", false) }, Triple(VC.Sun, "Zon $sun", false), Triple(VC.Blue, listOfNotNull("Accu (SoC)", soc).joinToString(" "), true),
)

private fun pct(v: Double) = String.format(nlLocale, "%.0f%%", v)

/** Bij een oudere verwachting (onderweg via VRM komt er geen nieuwe): wanneer die is ontvangen. */
private fun receivedAt(f: EnergyForecast, now: Long): List<String> = if (!f.stale(now)) emptyList()
else listOf("Laatst ontvangen verwachting, van " + Instant.ofEpochMilli(f.ts).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm")) + ".")

/** Uren onder de grafiek per uur, bij elk veelvoud van [step]. */
private fun hourLabels(start: Long, n: Int, step: Int): Map<Int, String> = (0 until n).mapNotNull { i ->
    val h = Instant.ofEpochMilli(start + i * HOUR).atZone(zone).hour
    if (h % step == 0) i to "%02d".format(h) else null
}.toMap()

/** Gisteren, Vandaag, Week en Maand. Vandaag loopt vanaf nu door als verwachting ([ahead]) en heeft de schuif 12u/24u. */
@Composable
private fun MeasuredCharts(st: StatsState, ahead: List<ForecastHour>, forecast: EnergyForecast?, now: Long, zoom: Long?, onZoom: (Long?) -> Unit) {
    val today = st.range == StatsRange.TODAY
    val hourly = today || st.range == StatsRange.YESTERDAY
    val slotMs = if (hourly) HOUR else 86_400_000L
    // Dagen van 23 of 25 uur (zomer- en wintertijd) toch in het goede vak
    val dst = if (hourly) 0L else slotMs / 2
    val dayN = if (st.rangeEnd > st.rangeStart) ((st.rangeEnd - st.rangeStart + slotMs / 2) / slotMs).toInt().coerceIn(1, 31) else 24
    val win = zoom?.takeIf { today && PlanWindow.valid(it, now, st.rangeStart) }
    val start = win ?: st.rangeStart
    val n = if (win != null) 12 else dayN
    val end = start + n * slotMs
    val fc = if (today && st.loadedRange == st.range) ahead.filter { it.start in start until end } else emptyList()

    // Energie per uur of per dag
    val measured = st.slots.associateBy { Math.floorDiv(it.start - start + dst, slotMs).toInt() }
    val expected = fc.associateBy { Math.floorDiv(it.start - start, slotMs).toInt() }
    val slots = (0 until n).map { chartSlot(measured[it], expected[it]) }
    val startDate = Instant.ofEpochMilli(st.rangeStart.takeIf { it > 0 } ?: now).atZone(zone)
    val labels: Map<Int, String> = if (hourly) hourLabels(start, n, if (win != null) 2 else 3)
    else if (n <= 7) (0 until n).associateWith { startDate.plusDays(it.toLong()).format(DateTimeFormatter.ofPattern("EEE", nlLocale)) }
    else (0 until n step 5).associateWith { startDate.plusDays(it.toLong()).dayOfMonth.toString() }
    val nowPos = ((now - start) / slotMs.toFloat()).takeIf { today && it in 0f..n.toFloat() }
    // De accustand: gemeten het gemiddelde per uur, verwacht vanaf de stand van nu naar de stand aan het einde van elk uur.
    val line = if (fc.isEmpty() || nowPos == null) null else {
        val done = (0 until n).filter { it + 1 <= nowPos }.mapNotNull { i -> measured[i]?.soc?.let { i + 0.5f to it } }
        val here = listOfNotNull((forecast?.takeIf { !it.stale(now) }?.socNow ?: measured[nowPos.toInt()]?.soc)?.let { nowPos to it })
        ChartLine(done + here, here + expected.entries.sortedBy { it.key }.mapNotNull { (i, h) -> h.soc?.let { i + 1f to it } })
    }
    // Het venster van 12 uur kan na 18:00 doorlopen in morgen.
    val midnight = st.rangeEnd.takeIf { win != null && it in (start + 1) until end }
    val nextDay = midnight?.let { Instant.ofEpochMilli(it).atZone(zone).format(DateTimeFormatter.ofPattern("d MMM", nlLocale)) }
    val date = startDate.format(DateTimeFormatter.ofPattern("d MMM", nlLocale))
    val title = if (hourly) "Energie per uur · $date" else "Energie per dag · " + st.range.label.lowercase()
    val loaded = st.loadedRange == st.range
    val empty = fc.isEmpty() && st.slots.none { it.consumption > 0.005 || it.solar > 0.005 || (it.ev ?: 0.0) > 0.005 || it.soc != null }
    fun kwh(v: Double) = String.format(nlLocale, "%.1f", v) + " kWh"
    StatsPart("energie", if (hourly) "Energie per uur" else "Energie per dag", VC.Purple, kwh(st.slots.sumOf { it.consumption }), "verbruik", kwh(st.slots.sumOf { it.solar }), "zon") {
    when {
        !loaded && st.error == null -> LoadingCard(title, Modifier.height(ENERGY))
        loaded && empty -> MessageCard(
            title,
            if (today) "Nog geen gegevens voor vandaag.\nDe eerste metingen verschijnen meestal binnen een uur."
            else "Nog geen gegevens voor deze periode.",
            Modifier.height(CHART),
        )
        else -> ChartCard(title, big = false, yUnit = "kWh", slots, labels, null, legend = emptyList(), lineLabel = "",
            // Totaal van de hele periode, ook bij 12u; gelijk aan de kop. Vandaag gemeten tot nu.
            valueLegend = energyLegend(
                kwh(st.slots.sumOf { it.consumption }), kwh(st.slots.sumOf { it.solar }), kwh(st.slots.sumOf { it.batteryIn }), kwh(st.slots.sumOf { it.batteryOut }),
                if (st.slots.any { it.ev != null } || fc.any { it.ev != null }) kwh(st.slots.sumOf { it.ev ?: 0.0 }) else null,
                st.slots.mapNotNull { it.soc }.let { soc ->
                    if (today) (forecast?.takeIf { !it.stale(now) }?.socNow ?: soc.lastOrNull())?.let { pct(it) }
                    else if (hourly) (st.endSoc ?: soc.lastOrNull())?.let { "eind ${pct(it)}" }
                    else soc.takeIf { it.isNotEmpty() }?.let { "gem. ${pct(it.average())}" }
                },
            ),
            note = if (hourly) null else "Energie: totaal per dag · Accu (SoC): daggemiddelde", noteBox = true,
            nowLine = nowPos, modifier = Modifier.height(ENERGY), fill = true,
            line = line,
            dayLine = midnight?.let { ((it - start) / slotMs).toInt() to nextDay.orEmpty() },
            action = if (!today) null else ({
                MiniSlide("12u" to "24u", second = win == null) { full ->
                    onZoom(if (full) null else PlanWindow.start12Hours(now, st.rangeStart))
                }
            }))
    }
    if (fc.isNotEmpty()) forecast?.carToday?.let { CarNote(it) }
    }

    // Net: de werkelijk afgenomen (rood) of teruggeleverde (groen) energie, na nu gestreept de verwachting.
    // Vandaag en Gisteren per kwartier, Week en Maand per dag.
    if (loaded && !empty) {
        val qMs = PlanWindow.QUARTER
        val qMap: Map<Long, Double>? = when (st.range) {
            StatsRange.TODAY -> st.quarters.associate { it.start to it.fromGrid - it.toGrid }
            StatsRange.YESTERDAY -> st.gridQuartersYesterday
            else -> null
        }?.takeIf { it.isNotEmpty() || fc.isNotEmpty() }
        val gn = if (qMap == null) n else n * 4
        val grid = Array<Double?>(gn) { null }
        var dashFrom: Int? = null
        if (qMap != null) {
            qMap.forEach { (t, v) -> Math.floorDiv(t - start, qMs).toInt().let { if (it in 0 until gn) grid[it] = v } }
            // De verwachting per uur, verdeeld over de kwartieren die nog komen
            val nowQ = Math.floorDiv(now - start, qMs).toInt()
            fc.forEach { h ->
                val first = Math.floorDiv(h.start - start, qMs).toInt()
                val left = (first until first + 4).filter { it > nowQ && it in 0 until gn }
                val part = (minOf(HOUR, h.start + HOUR - (forecast?.ts ?: h.start)) / qMs.toDouble()).coerceAtLeast(0.25)
                left.forEach { grid[it] = h.gridNet / part }
            }
            if (fc.isNotEmpty()) dashFrom = nowQ + 1
        } else st.slots.forEach { e ->
            val i = Math.floorDiv(e.start - start + dst, slotMs).toInt()
            if (i in 0 until gn) grid[i] = e.gridNet
        }
        val gLabels = if (qMap != null) PlanWindow.labels(start, gn, if (win != null) 2 else 3, zone) else labels
        val hasGross = st.slots.any { it.gridIn > 0 || it.gridOut > 0 }
        val inSum = if (hasGross) st.slots.sumOf { it.gridIn } else st.slots.sumOf { (it.gridNet ?: 0.0).coerceAtLeast(0.0) }
        val outSum = if (hasGross) st.slots.sumOf { it.gridOut } else st.slots.sumOf { -(it.gridNet ?: 0.0).coerceAtMost(0.0) }
        StatsPart("net", if (qMap != null) "Net per kwartier" else if (hourly) "Net per uur" else "Net per dag", VC.Red, kwh(inSum), "afname", kwh(outSum), "teruglevering") {
        ChartFrame(
            (if (qMap != null) "Net per kwartier · $date" else if (hourly) "Net per uur · $date" else "Net per dag · " + st.range.label.lowercase()),
            false,
            // Totaal tot nu over de gekozen periode, naast de legenda.
            listOf(Triple(VC.Red, "Afname " + kwh(inSum), true), Triple(VC.Green, "Teruglevering " + kwh(outSum), true)),
            null,
            modifier = Modifier.height(CHART),
        ) {
            GridLineChart(
                grid.toList(), gLabels, nowPos?.let { it * gn / n }, Modifier.fillMaxWidth().weight(1f), dashFrom,
                midnight?.let { ((it - start) * gn / (end - start)).toInt() to nextDay.orEmpty() },
            )
        }
        }
    }
}

@Composable
fun ChartCard(
    title: String,
    big: Boolean,
    yUnit: String,
    slots: List<ChartSlot>,
    labels: Map<Int, String>,
    nowIdx: Int?,
    legend: List<Pair<Color, String>>,
    lineLabel: String,
    note: String?,
    nowLine: Float? = null,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    dashedLine: Boolean = false,
    noteBox: Boolean = false,
    /** Vanaf dit tijdvak is de lijn een prognose (gestreept). */
    dashFrom: Int? = null,
    forecastLabel: String? = null,
    /** Minimum-SoC als blauwe stippellijn, zelfde kleur als de accu-lijn. */
    minLine: Double? = null,
    /** Legenda: "Min SoC" toevoegen, alle lijnen strak tonen en alle items gelijk over de breedte verdelen. */
    minLegend: Boolean = false,
    /** Extra lijnen achteraan in de legenda (bijv. Zon). */
    extraLegend: List<Pair<Color, String>> = emptyList(),
    /** Middernacht binnen de grafiek: plaats (tijdvak) en datum van de nieuwe dag. */
    dayLine: Pair<Int, String>? = null,
    /** Knop of schuif rechts van de titel. */
    action: (@Composable () -> Unit)? = null,
    /** Eigen legenda in twee kolommen, in plaats van [legend] met [lineLabel]. */
    valueLegend: List<Triple<Color, String, Boolean>>? = null,
    /** Alles is een verwachting: gearceerde vakjes en een gestreepte lijn in de legenda. */
    expected: Boolean = false,
    /** Eigen lijn in plaats van de lijnwaarden in [slots]. */
    line: ChartLine? = null,
) {
    val minLabel = "Min SoC"
    val lg = valueLegend ?: legend.map { Triple(it.first, it.second, false) } + Triple(VC.Blue, lineLabel, true) +
        (forecastLabel?.let { listOf(Triple(VC.Blue, it, true)) } ?: emptyList()) +
        // Min SoC altijd in de legenda (ook bij DESS zonder Min SoC), zodat de volgorde vast is: Laden · Ontladen · Laadpaal / Accu/prognose · Min SoC · Zon
        (if (minLegend) listOf(Triple(VC.Blue, minLabel, true)) else emptyList()) +
        extraLegend.map { Triple(it.first, it.second, true) }
    ChartFrame(
        title, big, lg, note, modifier, noteBox,
        dashed = if (expected) lg.map { it.second }.toSet() else if (minLegend) emptySet() else setOfNotNull(forecastLabel, lineLabel.takeIf { dashedLine }),
        spread = minLegend, perRow = if (valueLegend != null) 2 else null, action = action,
    ) {
        BarChart(slots, yUnit, labels, nowIdx, Modifier.fillMaxWidth().let { if (fill) it.weight(1f) else it.height(176.dp) }, nowLine, dashedLine, dashFrom, minLine, dayLine, line)
    }
}

/** Even brede periodeknoppen over de hele breedte; past een tekst niet, dan wordt alleen die kleiner. */
@Composable
fun PeriodPills(
    labels: List<String>, selected: Int,
    /** Grijze knop: een tik meldt zich wel, zodat het scherm kan zeggen waarom. */
    dimmed: Int? = null,
    /** Uitleg in een pop-up onder de grijze knop. */
    note: String? = null, onNoteClose: () -> Unit = {},
    onSelect: (Int) -> Unit,
) {
    // Meer dan vier knoppen: kleinere letters en de breedte naar de lengte van de tekst, zodat alles leesbaar op één regel past.
    val many = labels.size > 4
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (many) 4.dp else 6.dp)) {
        labels.forEachIndexed { i, l ->
            val on = i == selected
            Box(
                Modifier.weight(if (many) l.length + 2.5f else 1f).height(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (on) VC.Chip else Color.Transparent)
                    .border(1.dp, if (on) VC.Chip else if (i == dimmed) VC.Border else PillBorder, RoundedCornerShape(18.dp))
                    .clickable { onSelect(i) }
                    .padding(horizontal = if (many) 2.dp else 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                FitText(l, ts(if (labels.size > 5) 12.sp else if (many) 13.sp else 14.sp, 18.sp, if (on) FontWeight.SemiBold else FontWeight.Medium, if (on) VC.Text else if (i == dimmed) DimText else VC.Muted))
                if (i == dimmed && note != null) Popup(alignment = Alignment.TopCenter, offset = with(LocalDensity.current) { IntOffset(0, 42.dp.roundToPx()) }, onDismissRequest = onNoteClose) {
                    Text(
                        note, style = ts(13.sp, 18.sp),
                        modifier = Modifier.width(240.dp).background(VC.Chip, RoundedCornerShape(12.dp))
                            .border(1.dp, PillBorder, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

private val PillBorder = Color(0xFF4A5160)
private val DimText = Color(0xFF59616E)

/** Kaart met titel, grafiek en legenda. Legenda: kleur, tekst, lijn (true) of blokje. */
@Composable
fun ChartFrame(
    title: String, big: Boolean, legend: List<Triple<Color, String, Boolean>>, note: String?,
    modifier: Modifier = Modifier, noteBox: Boolean = false, dashed: Set<String> = emptySet(),
    /** true: legenda over de hele breedte, gelijk verdeeld. */
    spread: Boolean = false,
    /** Vast aantal per regel; null = tot 4 op één regel, meer in rijen van 3. */
    perRow: Int? = null, action: (@Composable () -> Unit)? = null, chart: @Composable ColumnScope.() -> Unit,
) {
    // Binnen een uitklapbaar onderdeel geen eigen kader; de naam staat dan al in de balk
    val flat = LocalStatsParts.current != null
    Column(
        if (flat) modifier.fillMaxWidth() else modifier.fillMaxWidth()
            .background(VC.Card, RoundedCornerShape(18.dp))
            .border(1.dp, VC.Border, RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(if (action == null) 19.dp else 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (flat) title.substringAfter("· ") else title, Modifier.weight(1f), style = if (big) ts(16.sp, 19.sp, FontWeight.SemiBold) else ts(12.sp, 19.sp, color = VC.Muted),
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            action?.invoke()
        }
        Spacer(Modifier.height(8.dp))
        chart()
        Spacer(Modifier.height(8.dp))
        if (spread || perRow != null) {
            // Gelijk verdeeld: tot 4 items op één regel, meer in rijen van 3 met uitgelijnde kolommen.
            val per = perRow ?: if (legend.size <= 4) legend.size.coerceAtLeast(1) else 3
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                legend.chunked(per).forEach { row ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        row.forEachIndexed { i, (c, t, line) -> Box(Modifier.weight(if (perRow == 2 && i == 0) 1.12f else 1f)) { LegendItem(c, t, line, t in dashed) } }
                        repeat(per - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        } else Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            legend.forEach { (c, t, line) -> LegendItem(c, t, line, t in dashed) }
        }
        note?.let {
            if (noteBox) Text(
                it, style = ts(11.sp, 15.sp, color = VC.Text.copy(alpha = 0.85f)),
                modifier = Modifier.padding(top = 6.dp).background(VC.Chip, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
            ) else Text(it, style = ts(11.sp, color = VC.Muted), modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
fun LegendItem(color: Color, text: String, line: Boolean, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (dashed && !line) Canvas(Modifier.size(12.dp).clip(RoundedCornerShape(2.dp))) { drawHatch(color, Offset.Zero, size) }
        else if (dashed) Row(Modifier.width(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            repeat(2) { Box(Modifier.size(width = 5.dp, height = 3.dp).background(color, RoundedCornerShape(1.dp))) }
        } else Box(Modifier.size(width = 12.dp, height = if (line) 3.dp else 12.dp).background(color, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(6.dp))
        Text(text, style = ts(12.sp), maxLines = 1)
    }
}

/** Arcering voor een verwachting: een lichte vulling met schuine strepen. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHatch(color: Color, at: Offset, area: Size) {
    if (area.width <= 0f || area.height <= 0f) return
    drawRect(color.copy(alpha = 0.25f), at, area)
    val step = 4.dp.toPx()
    clipRect(at.x, at.y, at.x + area.width, at.y + area.height) {
        // Strepen op vaste plaatsen in het hele vlak, zodat ze in naast elkaar staande staven doorlopen
        var c = kotlin.math.floor((at.x + at.y) / step) * step
        while (c < at.x + area.width + at.y + area.height + step) {
            drawLine(color, Offset(c - at.y, at.y), Offset(c - at.y - area.height, at.y + area.height), 1.5.dp.toPx())
            c += step
        }
    }
}

/** Staafgrafiek: per tijdvak staven naast elkaar, SoC-lijn op de rechteras (0-100%). */
@Composable
fun BarChart(
    slots: List<ChartSlot>, yUnit: String, labels: Map<Int, String>, nowIdx: Int?, modifier: Modifier, nowLine: Float? = null,
    dashedLine: Boolean = false, dashFrom: Int? = null, minLine: Double? = null, dayLine: Pair<Int, String>? = null,
    ownLine: ChartLine? = null,
) {
    val maxVal = slots.flatMap { s -> s.bars.mapIndexed { i, b -> b.second + (s.forecast.getOrNull(i) ?: 0.0) } }.maxOrNull() ?: 0.0
    val (yMax, step) = niceScale(maxVal)
    Canvas(modifier) {
        val left = 28.dp.toPx(); val right = size.width - 30.dp.toPx()
        val top = 22.dp.toPx(); val bottom = size.height - 24.dp.toPx()
        val h = bottom - top
        val paint = Paint().apply { isAntiAlias = true; textSize = 10.sp.toPx(); color = VC.Muted.toArgb() }
        val nowPaint = Paint(paint).apply { color = VC.Text.toArgb(); textAlign = Paint.Align.CENTER }
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            paint.textAlign = Paint.Align.LEFT
            nc.drawText(yUnit, 2.dp.toPx(), 9.dp.toPx(), paint)
            paint.textAlign = Paint.Align.RIGHT
            nc.drawText("%", size.width - 2.dp.toPx(), 9.dp.toPx(), paint)
            var v = 0.0
            while (v <= yMax + 1e-9) {
                val y = bottom - (v / yMax * h).toFloat()
                drawLine(VC.Border, Offset(left, y), Offset(right, y), 1.dp.toPx())
                paint.textAlign = Paint.Align.RIGHT
                nc.drawText(fmtTick(v, step), left - 6.dp.toPx(), y + 4.dp.toPx(), paint)
                v += step
            }
            paint.textAlign = Paint.Align.LEFT
            listOf(0 to bottom, 50 to top + h / 2, 100 to top).forEach { (p, y) -> nc.drawText("$p", right + 6.dp.toPx(), y + 4.dp.toPx(), paint) }
        }
        val n = slots.size.coerceAtLeast(1)
        val slotW = (right - left) / n
        nowIdx?.let { i ->
            drawRect(VC.BattFrame.copy(alpha = 0.5f), Offset(left + i * slotW, top), Size(slotW, h))
            drawIntoCanvas { it.nativeCanvas.drawText("Nu", left + i * slotW + slotW / 2, top + 10.dp.toPx(), nowPaint) }
        }
        val gap = if (n > 48) 0.6f else 1.dp.toPx()
        slots.forEachIndexed { i, s ->
            if (s.bars.isEmpty()) return@forEachIndexed
            val inner = slotW - 2 * gap
            val w = inner / s.bars.size
            s.bars.forEachIndexed { j, (color, value) ->
                val bh = (value / yMax * h).toFloat().coerceAtMost(h)
                val x = left + i * slotW + gap + j * w
                drawRoundRect(color, Offset(x, bottom - bh), Size((w - if (s.bars.size > 1) 0.4f else 0f).coerceAtLeast(0.5f), bh), CornerRadius(1.dp.toPx()))
                s.forecast.getOrNull(j)?.takeIf { it > 0 }?.let { f ->
                    val fh = (f / yMax * h).toFloat().coerceAtMost(h - bh)
                    drawHatch(color, Offset(x, bottom - bh - fh), Size((w - if (s.bars.size > 1) 0.4f else 0f).coerceAtLeast(0.5f), fh))
                }
            }
        }
        minLine?.let { m ->
            val y = bottom - (m.coerceIn(0.0, 100.0) / 100 * h).toFloat()
            drawLine(VC.Blue, Offset(left, y), Offset(right, y), 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
            val mp = Paint(paint).apply { color = VC.Blue.toArgb(); textSize = 9.sp.toPx(); textAlign = Paint.Align.LEFT }
            drawIntoCanvas { it.nativeCanvas.drawText("min ${m.toInt()}%", left + 3.dp.toPx(), y - 3.dp.toPx(), mp) }
        }
        val idxPts = slots.mapIndexedNotNull { i, s -> s.line?.let { i to Offset(left + i * slotW + slotW / 2, bottom - (it.coerceIn(0.0, 100.0) / 100 * h).toFloat()) } }
        val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
        fun line(p: List<Offset>, dashed: Boolean) {
            if (p.size < 2) return
            val path = Path().apply { moveTo(p[0].x, p[0].y); p.drop(1).forEach { lineTo(it.x, it.y) } }
            // Accu-lijn (SoC) blauw in alle grafieken.
            drawPath(path, VC.Blue, style = Stroke(2.dp.toPx(), pathEffect = if (dashed) dash else null))
        }
        if (ownLine != null) {
            fun at(p: List<Pair<Float, Double>>) = p.map { (i, v) -> Offset(left + i * slotW, bottom - (v.coerceIn(0.0, 100.0) / 100 * h).toFloat()) }
            line(at(ownLine.solid), false)
            line(at(ownLine.dashed), true)
        } else if (dashFrom == null || dashedLine) line(idxPts.map { it.second }, dashedLine)
        else {
            val solid = idxPts.filter { it.first < dashFrom }.map { it.second }
            val rest = idxPts.filter { it.first >= dashFrom }.map { it.second }
            line(solid, false)
            line(listOfNotNull(solid.lastOrNull()) + rest, true)
        }
        dayLine?.let { (i, t) -> drawDayLine(left + i * slotW, top, bottom, t) }
        nowLine?.let { drawNowLine(left + it * slotW, top, bottom) }
        drawIntoCanvas { c ->
            paint.textAlign = Paint.Align.CENTER
            labels.forEach { (i, t) -> c.nativeCanvas.drawText(t, left + i * slotW + slotW / 2, bottom + 16.dp.toPx(), paint) }
        }
    }
}

/**
 * Lijn rond 0: boven 0 (afname) rood, onder 0 (teruglevering) groen; bij het kruisen van 0 wisselt de kleur.
 * [nowLine]: plaats van nu in tijdvakken. Vanaf tijdvak [dashFrom] is het een verwachting (gestreept).
 */
@Composable
fun GridLineChart(values: List<Double?>, labels: Map<Int, String>, nowLine: Float?, modifier: Modifier, dashFrom: Int? = null, dayLine: Pair<Int, String>? = null) {
    val maxPos = values.filterNotNull().maxOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val maxNeg = -(values.filterNotNull().minOrNull()?.coerceAtMost(0.0) ?: 0.0)
    val step = maxOf(niceScale(maxPos).second, if (maxNeg > 0) niceScale(maxNeg).second else 0.0)
    val yTop = (ceil(maxPos / step) * step).coerceAtLeast(step)
    val yBot = if (maxNeg > 0) ceil(maxNeg / step) * step else 0.0
    Canvas(modifier) {
        val left = 28.dp.toPx(); val right = size.width - 30.dp.toPx()
        val top = 22.dp.toPx(); val bottom = size.height - 24.dp.toPx()
        val h = bottom - top
        fun y(v: Double) = bottom - ((v + yBot) / (yTop + yBot) * h).toFloat()
        val paint = Paint().apply { isAntiAlias = true; textSize = 10.sp.toPx(); color = VC.Muted.toArgb() }
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            paint.textAlign = Paint.Align.LEFT
            nc.drawText("kWh", 2.dp.toPx(), 9.dp.toPx(), paint)
            var v = 0.0 - yBot
            while (v <= yTop + 1e-9) {
                val yy = y(v)
                drawLine(if (kotlin.math.abs(v) < 1e-9) VC.Muted else VC.Border, Offset(left, yy), Offset(right, yy), 1.dp.toPx())
                paint.textAlign = Paint.Align.RIGHT
                nc.drawText(fmtTick(v, step), left - 6.dp.toPx(), yy + 4.dp.toPx(), paint)
                v += step
            }
        }
        val n = values.size.coerceAtLeast(1)
        val slotW = (right - left) / n
        val stroke = 2.dp.toPx()
        var prev: Pair<Float, Double>? = null
        values.forEachIndexed { i, v ->
            if (v == null) { prev = null; return@forEachIndexed }
            val x = left + i * slotW + slotW / 2
            // Streepjes op een vaste afstand over de hele breedte, ook als een kwartier smaller is dan een streepje
            val dash = if (dashFrom != null && i >= dashFrom) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), x - slotW) else null
            prev?.let { (px, pv) ->
                if ((pv >= 0) == (v >= 0) || pv == 0.0 || v == 0.0) {
                    val c = if (pv + v >= 0) VC.Red else VC.Green
                    drawLine(c, Offset(px, y(pv)), Offset(x, y(v)), stroke, pathEffect = dash)
                } else {
                    val xz = px + (x - px) * (pv / (pv - v)).toFloat()
                    drawLine(if (pv > 0) VC.Red else VC.Green, Offset(px, y(pv)), Offset(xz, y(0.0)), stroke, pathEffect = dash)
                    drawLine(if (v > 0) VC.Red else VC.Green, Offset(xz, y(0.0)), Offset(x, y(v)), stroke, pathEffect = dash)
                }
            }
            prev = x to v
        }
        dayLine?.let { (i, d) -> drawDayLine(left + i * slotW, top, bottom, d) }
        nowLine?.let { drawNowLine(left + it * slotW, top, bottom) }
        drawIntoCanvas { c ->
            paint.textAlign = Paint.Align.CENTER
            labels.forEach { (i, t) -> c.nativeCanvas.drawText(t, left + i * slotW + slotW / 2, bottom + 16.dp.toPx(), paint) }
        }
    }
}

/**
 * Hoogte (y van de bovenkant) voor een label van [h] hoog tussen [top] en [bottom] dat geen lijn raakt: het liefst bovenin, dan onderin,
 * anders de vrije plek die het dichtst bij de onderkant ligt. Is er geen vrije plek, dan bovenin.
 */
internal fun freeLabelY(top: Float, bottom: Float, h: Float, margin: Float, lines: List<ClosedFloatingPointRange<Float>>): Float {
    fun free(y: Float) = lines.none { it.start < y + h + margin && it.endInclusive > y - margin }
    val low = bottom - h - margin
    if (free(top)) return top
    var y = low
    while (y > top) { if (free(y)) return y; y -= h / 4 }
    return top
}

/** Streepje bij middernacht met de datum van de nieuwe dag ernaast. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDayLine(x: Float, top: Float, bottom: Float, text: String) {
    drawLine(
        Color(0xFF6B7280), Offset(x, top), Offset(x, bottom), 1.dp.toPx(),
        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
    )
    val p = Paint().apply { isAntiAlias = true; textSize = 9.sp.toPx(); color = VC.Muted.toArgb() }
    // Rechts van het streepje; past dat niet, dan links
    val w = p.measureText(text); val right = size.width - 30.dp.toPx()
    drawIntoCanvas { it.nativeCanvas.drawText(text, if (x + 4.dp.toPx() + w <= right) x + 4.dp.toPx() else x - 4.dp.toPx() - w, top + 9.dp.toPx(), p) }
}

/** Kleine schuif met twee standen; een tik zet hem op de andere stand. */
@Composable
fun MiniSlide(options: Pair<String, String>, second: Boolean, onChange: (Boolean) -> Unit) {
    val x by androidx.compose.animation.core.animateDpAsState(if (second) 36.dp else 0.dp, label = "schuif")
    Box(
        Modifier.width(76.dp).height(24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(VC.Bg)
            .border(1.dp, PillBorder, RoundedCornerShape(12.dp))
            .clickable(role = androidx.compose.ui.semantics.Role.Switch) { onChange(!second) }
            .padding(2.dp),
    ) {
        Box(Modifier.padding(start = x).width(36.dp).height(20.dp).background(VC.Blue, RoundedCornerShape(10.dp)))
        Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(options.first to !second, options.second to second).forEach { (t, on) ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(t, style = ts(11.sp, 13.sp, if (on) FontWeight.Bold else FontWeight.Medium, if (on) VC.Bg else VC.Muted), maxLines = 1)
                }
            }
        }
    }
}

/** Verticale Nu-lijn met een label erboven, zoals in VRM. [extra] = teksten naast "Nu" in hun eigen kleur; het label blijft dan binnen het vlak.
 * [linesAt] geeft de hoogtes (y, van boven naar beneden) van de grafieklijnen tussen twee x-waarden: het label staat bovenin, maar onderin als daar een lijn loopt. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNowLine(
    x: Float, top: Float, bottom: Float, extra: List<Pair<String, Color>> = emptyList(),
    linesAt: ((Float, Float) -> List<ClosedFloatingPointRange<Float>>)? = null,
) {
    drawLine(Color(0xFF8A93A3), Offset(x, top), Offset(x, bottom), 1.5.dp.toPx())
    val p = Paint().apply { isAntiAlias = true; textSize = 10.sp.toPx(); textAlign = Paint.Align.LEFT; isFakeBoldText = true }
    val parts = listOf("Nu" to VC.Text) + extra
    val gap = 4.dp.toPx()
    val textW = parts.map { p.measureText(it.first) }.sum() + gap * (parts.size - 1)
    val w = maxOf(24.dp.toPx(), textW + 10.dp.toPx()); val h = 15.dp.toPx()
    val x0 = if (extra.isEmpty()) x - w / 2 else (x - w / 2).coerceIn(0f, maxOf(0f, size.width - w))
    val y0 = linesAt?.let { freeLabelY(top - 1.dp.toPx(), bottom, h, 3.dp.toPx(), it(x0, x0 + w)) } ?: (top - 1.dp.toPx())
    drawRoundRect(VC.Border, Offset(x0, y0), Size(w, h), CornerRadius(3.dp.toPx()))
    drawRoundRect(Color(0xFF4A5160), Offset(x0, y0), Size(w, h), CornerRadius(3.dp.toPx()), style = Stroke(1.dp.toPx()))
    drawIntoCanvas { c ->
        var tx = x0 + (w - textW) / 2
        parts.forEach { (t, color) ->
            p.color = color.toArgb()
            c.nativeCanvas.drawText(t, tx, y0 + 11.dp.toPx(), p)
            tx += p.measureText(t) + gap
        }
    }
}

private fun niceScale(max: Double): Pair<Double, Double> = when {
    max <= 0.0 -> 1.0 to 0.25
    max <= 1.0 -> 1.0 to 0.25
    max <= 2.0 -> 2.0 to 0.5
    max <= 5.0 -> ceil(max) to 1.0
    max <= 10.0 -> (ceil(max / 2) * 2) to 2.0
    else -> { val s = ceil(max / 5 / 5) * 5; (s * 5) to s }
}

private fun fmtTick(v: Double, step: Double) =
    if (step < 1) String.format(nlLocale, "%.2f", v).trimEnd('0').trimEnd(',') else String.format(nlLocale, "%.0f", v)
