package com.victronapp.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.PriceSlot
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dZone = ZoneId.of("Europe/Amsterdam")
private val dNl = Locale("nl", "NL")

@Composable
fun DessScreen(app: VictronApp, isAdmin: Boolean) {
    val st by app.stats.state.collectAsState()
    LaunchedEffect(Unit) { app.stats.start() }
    // De Nu-lijn schuift mee: elke 30 seconden opnieuw tekenen.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    var day by rememberSaveable { mutableIntStateOf(0) }

    val date0 = LocalDate.now(dZone).plusDays(day.toLong())
    val dayStart = date0.atStartOfDay(dZone).toInstant().toEpochMilli()
    val tomorrow = day == 1
    // Schuif 12u/24u, voor beide grafieken. Alleen onthouden zolang dit scherm open is: een ander scherm of vergrendelen = weer 24 uur.
    var zoom by remember { mutableStateOf<Long?>(null) }
    val win12 = zoom?.takeIf { !tomorrow && PlanWindow.valid(it, now, dayStart) }
    LaunchedEffect(win12, zoom) { if (win12 == null) zoom = null }
    val start = win12 ?: dayStart
    val n = if (win12 != null) PlanWindow.SLOTS_12 else PlanWindow.SLOTS_24
    // Loopt de 12 uur door in morgen, dan daar een streepje en ook de gegevens van morgen
    val midnight = date0.plusDays(1).atStartOfDay(dZone).toInstant().toEpochMilli()
    val intoTomorrow = win12 != null && midnight < start + PlanWindow.HALF_DAY
    val dayLine = if (intoTomorrow) ((midnight - start) / PlanWindow.QUARTER).toInt() to date0.plusDays(1).format(DateTimeFormatter.ofPattern("d MMM", dNl)) else null
    val nowQ = if (tomorrow) null else ((now - start) / 900_000.0).toFloat().takeIf { it in 0f..n.toFloat() }
    val date = date0.format(DateTimeFormatter.ofPattern("d MMM", dNl))
    val labels = if (win12 != null) PlanWindow.labels(start, n, 2, dZone) else (0 until 96 step 12).associateWith { "%02d".format(it / 4) }
    // RESS actief: dezelfde opbouw, maar met de planning en prijzen uit RESS (Node-RED op de Cerbo).
    val ressData by app.ress.data.collectAsState()
    val off = rememberRessOff(app)
    val ressOn = off == null && ressData.status?.dess == false
    val ressDay = if (ressOn) ressData.days.find { it.date == date0 && it.quarters.isNotEmpty() } else null
    val ressNext = if (ressOn && intoTomorrow) ressData.days.find { it.date == date0.plusDays(1) } else null
    val dess = (if (ressOn) ressDay?.toPlan() else if (tomorrow) st.dessTomorrow else st.dess)
        ?.plusDay(if (!intoTomorrow) null else if (ressOn) ressNext?.toPlan() else st.dessTomorrow)
    val bands = ressBands(listOfNotNull(ressDay, ressNext), start, n)
    val source = if (ressOn) "RESS op de Cerbo" else "VRM DESS-planning"
    // Getimede laadpaalsessie: oranje kwartieren met een schatting bij de ingestelde stroom (3 fasen).
    val timer by app.activeTimer.timer.collectAsState()
    val values by app.connection.values.collectAsState()
    val amps = com.victronapp.victron.VictronState(values).evSetCurrent ?: 16.0
    val tw = timer.window(now)?.let { (a, b) ->
        val qa = ((a - start) / 900_000.0).toFloat().coerceIn(0f, n.toFloat())
        val qb = ((b - start) / 900_000.0).toFloat().coerceIn(0f, n.toFloat())
        if (qb > qa) qa..qb else null
    }
    val planTitle = "Laadplanning en accu-prognose · $date"
    val priceTitle = "Energieprijzen · $date"

    // Geen scrollen: de twee grafieken delen de vrije hoogte.
    FillColumn(
        Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PeriodPills(listOf("Vandaag", "Morgen"), day) { day = it }
        // RESS uit en Dynamic ESS ook: dan is er geen planning
        val noPlan = off?.takeIf { (it.dess ?: ressData.status?.dess) != true }
        when {
            noPlan != null -> {
                RessOffCard(noPlan, isAdmin, listOf("Er is nu geen planning voor de accu."), ressReceived(app))
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            }
            ressOn && dess == null -> {
                val msg = ressData.days.find { it.date == date0 }?.message
                    ?: if (tomorrow) "Nog geen RESS-planning voor morgen." else "Nog geen RESS-planning ontvangen.\nDe app leest die thuis via wifi of via VPN van de Cerbo."
                MessageCard(planTitle, msg, Modifier.weight(1f))
                MessageCard(priceTitle, msg, Modifier.weight(1f))
                FooterText("Bron: RESS op de Cerbo.")
            }
            dess == null && st.error == null -> {
                LoadingCard(planTitle, Modifier.weight(1f))
                LoadingCard(priceTitle, Modifier.weight(1f))
                FooterText("Zolang VRM de gegevens nog ophaalt. Mislukt het, dan blijft de laatst bekende planning staan.")
            }
            tomorrow && dess?.hasData != true -> {
                val msg = "Nog geen gegevens voor morgen.\nVRM publiceert de prijzen meestal na 13:00."
                MessageCard(planTitle, msg, Modifier.weight(1f))
                MessageCard(priceTitle, msg, Modifier.weight(1f))
                FooterText("Bron: VRM DESS-planning.")
            }
            else -> {
                val q = Array(n) { ChartSlot(emptyList(), null) }
                // Voorbij kwartieren: gemeten waarden (vol). Vanaf nu: de planning/verwachting (lichter).
                // Nog geen werkelijke kwartieren (bijv. Demo of VRM nog bezig): de hele dag de planning.
                val nowI = if (tomorrow || st.quarters.isEmpty()) 0 else (nowQ?.toInt() ?: n).coerceAtMost(n)
                val actual = if (tomorrow) emptyMap() else st.quarters.associateBy { it.start }
                fun plan(c: Color) = c.copy(alpha = 0.45f)
                dess?.slots?.forEach { d ->
                    val i = Math.floorDiv(d.start - start, PlanWindow.QUARTER).toInt()
                    if (i in nowI until n) q[i] = ChartSlot(
                        buildList {
                            if (d.charge > 0.0005) add(plan(VC.Red) to d.charge)
                            if (d.discharge > 0.0005) add(plan(VC.Green) to d.discharge)
                        },
                        d.soc,
                    ) else if (i in 0 until n) q[i] = ChartSlot(emptyList(), d.soc)
                }
                for (i in 0 until nowI) {
                    val a = actual[start + i * 900_000L] ?: continue
                    q[i] = q[i].copy(bars = buildList {
                        if (a.gridToBattery > 0.0005) add(VC.Red to a.gridToBattery)
                        if (a.batteryToGrid > 0.0005) add(VC.Green to a.batteryToGrid)
                    })
                }
                // Zon als oranje balken: voorbij kwartieren de werkelijke opbrengst (vol), vanaf nu de verwachting (licht).
                // Een oudere RESS-flow zonder het veld zon levert geen verwachting; dan blijven alleen de volle balken over.
                for (i in 0 until n) {
                    val t = start + i * 900_000L
                    val kwh = if (i < nowI) actual[t]?.solar else dess?.sunForecast?.get(t)
                    if (kwh != null && kwh > 0.0005) q[i] = q[i].copy(bars = q[i].bars + ((if (i < nowI) VC.Sun else plan(VC.Sun)) to kwh))
                }
                // Laadpaal: voorbij kwartieren de werkelijk geladen kWh (vol geel), vanaf nu de timer-schatting (licht geel).
                for (i in 0 until nowI) {
                    val kwh = actual[start + i * 900_000L]?.ev ?: continue
                    if (kwh > 0.0005) q[i] = q[i].copy(bars = q[i].bars + (VC.Yellow to kwh))
                }
                tw?.let { r ->
                    for (i in maxOf(r.start.toInt(), nowI) until kotlin.math.ceil(r.endInclusive).toInt().coerceAtMost(n)) {
                        val part = (minOf(i + 1f, r.endInclusive) - maxOf(i.toFloat(), r.start)).coerceIn(0f, 1f)
                        if (part > 0f) q[i] = q[i].copy(bars = q[i].bars + (plan(VC.Yellow) to timerKwh((900_000 * part).toLong(), amps)))
                    }
                }
                // DESS vandaag: gemeten SoC tot nu, daarna de DESS-prognose gestreept.
                var dashFrom: Int? = null
                if (!ressOn && !tomorrow && dess != null && dess.measured.isNotEmpty() && nowQ != null) {
                    val socI = nowQ.toInt()
                    for (i in 0 until n) q[i] = q[i].copy(line = if (i < socI) null else q[i].line)
                    dess.measured.forEach { (t, v) ->
                        val i = Math.floorDiv(t - start, PlanWindow.QUARTER).toInt()
                        if (i in 0 until socI) q[i] = q[i].copy(line = v)
                    }
                    dashFrom = socI
                }
                // RESS: gemeten SoC tot nu (doorgetrokken), daarna de prognose (gestreept). Oudere flow zonder die velden: geen lijn.
                val ressSoc = (ressDay?.quarters.orEmpty() + ressNext?.quarters.orEmpty()).takeIf { qs -> qs.any { it.measured != null || it.forecast != null } }
                ressSoc?.forEach { r ->
                    val i = Math.floorDiv(r.start - start, PlanWindow.QUARTER).toInt()
                    if (i in 0 until n) {
                        q[i] = q[i].copy(line = r.measured ?: r.forecast)
                        if (!tomorrow && r.measured == null && r.forecast != null && dashFrom == null) dashFrom = i
                    }
                }
                ChartCard(
                    planTitle, false, "kWh/kwartier", q.toList(), labels, null,
                    listOf(VC.Red to "Laden", VC.Green to "Ontladen") + listOf(VC.Yellow to (if (tw != null) "Laadpaal (timer)" else "Laadpaal")),
                    "Accu/prognose",
                    note = dess?.note, nowLine = nowQ, modifier = Modifier.weight(1f), fill = true, dashedLine = tomorrow,
                    dashFrom = dashFrom, forecastLabel = null,
                    minLine = ressData.status?.minSoc, minLegend = true, extraLegend = listOf(VC.Sun to "Zon"),
                    dayLine = dayLine,
                    // Bij morgen is er geen "Nu", dus ook geen 12 uur rond nu
                    action = if (tomorrow) null else ({
                        MiniSlide("12u" to "24u", second = win12 == null) { full ->
                            now = System.currentTimeMillis()
                            zoom = if (full) null else PlanWindow.start12(now, dayStart)
                        }
                    }),
                )
                ChartFrame(
                    priceTitle, false,
                    listOf(Triple(VC.Red, "Inkoopprijs", true), Triple(VC.Green, "Verkoopprijs", true)) + (if (tw != null) listOf(Triple(VC.Yellow.copy(alpha = 0.35f), "Timer", false)) else emptyList()),
                    note = if (dess != null && dess.prices.isEmpty()) "Geen prijzen gevonden." else null,
                    modifier = Modifier.weight(1f),
                ) {
                    PriceChart(
                        dess?.prices ?: emptyList(), start, nowQ, labels, Modifier.fillMaxWidth().weight(1f), allForecast = tomorrow, highlight = tw, bands = bands,
                        slots = n, dayLine = dayLine,
                    )
                }
                FooterText(
                    if (ressOn) (if (tomorrow) "Bron: $source. Prognose voor morgen." else "Bron: $source. Gestippeld is verwachting.")
                    else st.error ?: when {
                        st.loading -> "Bezig met laden…"
                        tomorrow -> "Bron: $source. Prognose voor morgen."
                        else -> "Bron: $source. Gestippeld is verwachting."
                    }
                )
            }
        }
    }
}

@Composable
private fun FooterText(text: String) = Text(text, style = ts(12.sp, color = VC.Muted), modifier = Modifier.padding(horizontal = 4.dp))

/** Kaart met alleen een melding in het midden. */
@Composable
fun MessageCard(title: String, message: String, modifier: Modifier, big: Boolean = false) {
    Column(
        modifier.fillMaxWidth()
            .background(VC.Card, RoundedCornerShape(18.dp))
            .border(1.dp, VC.Border, RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Text(title, style = if (big) ts(16.sp, 19.sp, FontWeight.SemiBold) else ts(12.sp, 19.sp, color = VC.Muted), maxLines = 1)
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Text(message, style = ts(13.sp, 18.sp, color = VC.Muted), textAlign = TextAlign.Center)
        }
    }
}

/** Lege kaart met draaiend rondje terwijl de DESS-gegevens nog worden opgehaald. */
@Composable
fun LoadingCard(title: String, modifier: Modifier = Modifier, big: Boolean = false) {
    Column(
        modifier.fillMaxWidth()
            .background(VC.Card, RoundedCornerShape(18.dp))
            .border(1.dp, VC.Border, RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Text(title, style = if (big) ts(16.sp, 19.sp, FontWeight.SemiBold) else ts(12.sp, 19.sp, color = VC.Muted), maxLines = 1)
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier.fillMaxWidth().weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            CircularProgressIndicator(Modifier.size(28.dp), color = VC.Blue, trackColor = VC.Chip, strokeWidth = 3.dp)
            Text("Informatie aan het ophalen…", style = ts(13.sp, color = VC.Muted))
        }
    }
}

/** Tarief van het lopende kwartier naast "Nu": één bedrag als inkoop en verkoop gelijk zijn, anders inkoop (rood) en verkoop (groen). */
internal fun nowPrices(buy: Double?, sell: Double?): List<Pair<String, Color>> {
    fun eur(v: Double) = (if (v <= -0.005) "-€" else "€") + String.format(dNl, "%.2f", kotlin.math.abs(v))
    val b = buy?.let(::eur); val s = sell?.let(::eur)
    return if (b != null && b == s) listOf(b to VC.Text) else listOfNotNull(b?.let { it to VC.Red }, s?.let { it to VC.Green })
}

/** Trapgrafiek van inkoop- en verkoopprijs per kwartier vanaf [start]; voorbij = doorgetrokken, verwachting = gestippeld. */
@Composable
fun PriceChart(
    prices: List<PriceSlot>, start: Long, nowQ: Float?, labels: Map<Int, String>, modifier: Modifier, allForecast: Boolean = false,
    highlight: ClosedFloatingPointRange<Float>? = null, bands: List<Pair<ClosedFloatingPointRange<Float>, Color>> = emptyList(),
    slots: Int = PlanWindow.SLOTS_24, dayLine: Pair<Int, String>? = null,
) {
    val buy = arrayOfNulls<Double>(slots); val sell = arrayOfNulls<Double>(slots)
    prices.forEach { p ->
        val i = Math.floorDiv(p.start - start, PlanWindow.QUARTER).toInt()
        if (i in 0 until slots) { buy[i] = p.buy; sell[i] = p.sell }
    }
    val all = (buy.toList() + sell.toList()).filterNotNull()
    val maxV = (all.maxOrNull() ?: 0.4).coerceAtLeast(0.1)
    val minV = (all.minOrNull() ?: 0.0).coerceAtMost(0.0)
    val step = if (maxV - minV <= 0.5) 0.1 else 0.2
    val yMax = kotlin.math.ceil(maxV / step) * step
    val yMin = kotlin.math.floor(minV / step) * step
    Canvas(modifier) {
        val left = 28.dp.toPx(); val right = size.width - 30.dp.toPx()
        val top = 22.dp.toPx(); val bottom = size.height - 24.dp.toPx()
        val h = bottom - top
        fun y(v: Double) = bottom - ((v - yMin) / (yMax - yMin) * h).toFloat()
        val paint = Paint().apply { isAntiAlias = true; textSize = 10.sp.toPx(); color = VC.Muted.toArgb() }
        drawIntoCanvas { c ->
            c.nativeCanvas.drawText("Prijs (€/kWh)", 2.dp.toPx(), 9.dp.toPx(), paint)
            paint.textAlign = Paint.Align.RIGHT
            var v = yMin
            while (v <= yMax + 1e-9) {
                drawLine(VC.Border, Offset(left, y(v)), Offset(right, y(v)), 1.dp.toPx())
                c.nativeCanvas.drawText(String.format(dNl, "%.1f", v), left - 6.dp.toPx(), y(v) + 4.dp.toPx(), paint)
                v += step
            }
        }
        val slotW = (right - left) / slots
        val split = if (allForecast) 0 else (nowQ?.toInt() ?: slots).coerceAtMost(slots)
        bands.forEach { (r, c) ->
            drawRect(c, Offset(left + r.start * slotW, top), androidx.compose.ui.geometry.Size((r.endInclusive - r.start) * slotW, bottom - top))
        }
        highlight?.let { r ->
            drawRect(VC.Yellow.copy(alpha = 0.18f), Offset(left + r.start * slotW, top), androidx.compose.ui.geometry.Size((r.endInclusive - r.start) * slotW, bottom - top))
        }
        fun drawSteps(vals: Array<Double?>, color: Color) {
            for ((from, to, dashed) in listOf(Triple(0, split, false), Triple(split, slots, true))) {
                val path = Path(); var open = false
                for (i in from until to) {
                    val v = vals[i]
                    if (v == null) { open = false; continue }
                    val x0 = left + i * slotW; val yy = y(v)
                    if (!open) { path.moveTo(x0, yy); open = true } else path.lineTo(x0, yy)
                    path.lineTo(x0 + slotW, yy)
                }
                drawPath(path, color, style = Stroke(1.8.dp.toPx(), pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null))
            }
        }
        drawSteps(buy, VC.Red)
        drawSteps(sell, VC.Green)
        dayLine?.let { (i, t) -> drawDayLine(left + i * slotW, top, bottom, t) }
        nowQ?.let {
            drawNowLine(left + it * slotW, top, bottom, nowPrices(buy.getOrNull(it.toInt()), sell.getOrNull(it.toInt()))) { x0, x1 ->
                val from = ((x0 - left) / slotW).toInt().coerceIn(0, slots - 1); val to = ((x1 - left) / slotW).toInt().coerceIn(0, slots - 1)
                listOf(buy, sell).mapNotNull { vals ->
                    val ys = (from..to).mapNotNull { i -> vals[i]?.let(::y) }
                    if (ys.isEmpty()) null else ys.min()..ys.max()
                }
            }
        }
        drawIntoCanvas { c ->
            paint.textAlign = Paint.Align.CENTER
            labels.forEach { (i, t) -> c.nativeCanvas.drawText(t, left + i * slotW + slotW / 2, bottom + 16.dp.toPx(), paint) }
        }
    }
}

/** RESS-dag als planning in de vorm van DESS: laden en ontladen per kwartier, prijzen en een regel per cyclus. */
private fun com.victronapp.victron.RessDay.toPlan(): com.victronapp.victron.DessPlan {
    val slots = quarters.map {
        com.victronapp.victron.DessSlot(
            it.start,
            charge = if (it.mode == "laden") it.kwh else 0.0,
            discharge = if (it.mode == "ontladen") it.kwh else 0.0,
            soc = it.measured ?: it.forecast,
        )
    }
    // Alleen ontladen noemen als er energie voor is; anders is het reserve (zie de pop-up met blokken in RESS).
    fun discharges(b: com.victronapp.victron.RessBlock) = realDischarge.any {
        val t = java.time.Instant.ofEpochMilli(it).atZone(dZone).format(DateTimeFormatter.ofPattern("HH:mm"))
        t >= b.from && (t < b.to || b.to == "00:00")
    }
    val note = cycles.map { c ->
        listOfNotNull(
            c.charge?.let { "Laden ${it.from}–${it.to}" + (it.value?.let { v -> " → ${v.toInt()}%" } ?: "") },
            c.discharge?.takeIf(::discharges)?.let { "Ontladen ${it.from}–${it.to}" },
        ).joinToString(" · ")
    }.filter { it.isNotEmpty() }.joinToString("\n").ifBlank { message }
    return com.victronapp.victron.DessPlan(
        slots, note, quarters.map { PriceSlot(it.start, it.buy, it.sell) },
        sunForecast = quarters.mapNotNull { q -> q.solar?.let { q.start to it } }.toMap(),
    )
}

/** De planning van vandaag, aangevuld met die van morgen als het venster daarin doorloopt. De tekst blijft die van vandaag. */
private fun com.victronapp.victron.DessPlan.plusDay(o: com.victronapp.victron.DessPlan?) = if (o == null) this else copy(
    slots = slots + o.slots, prices = prices + o.prices, solar = solar + o.solar, measured = measured + o.measured, sunForecast = sunForecast + o.sunForecast,
)

/** Laad- en ontlaadblokken als licht vlak in de prijsgrafiek; ontlaadblokken zonder energie (reserve) niet. */
private fun ressBands(days: List<com.victronapp.victron.RessDay>, start: Long, n: Int): List<Pair<ClosedFloatingPointRange<Float>, Color>> {
    val out = mutableListOf<Pair<ClosedFloatingPointRange<Float>, Color>>()
    var startQ = -1; var mode = ""
    val modes = HashMap<Int, String>()
    days.forEach { d ->
        d.quarters.forEach { q ->
            if (q.mode == "laden" || q.start in d.realDischarge) modes[Math.floorDiv(q.start - start, PlanWindow.QUARTER).toInt()] = q.mode
        }
    }
    for (i in 0..n) {
        val m = if (i < n) modes[i] ?: "" else ""
        if (m != mode) {
            if (mode.isNotEmpty() && startQ >= 0) out += (startQ.toFloat()..i.toFloat()) to (if (mode == "laden") VC.Red.copy(alpha = 0.12f) else VC.Green.copy(alpha = 0.12f))
            mode = m; startQ = i
        }
    }
    return out
}
