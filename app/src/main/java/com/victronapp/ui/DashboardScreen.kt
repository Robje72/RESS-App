package com.victronapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.SettingsInputComponent
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import com.victronapp.victron.QuarterEnergy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.data.DashTile
import com.victronapp.ui.theme.VC
import com.victronapp.victron.ConnState
import com.victronapp.victron.EnergyTotals
import com.victronapp.victron.VictronCommands
import com.victronapp.victron.VictronState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(app: VictronApp, conn: ConnState, send: (Pair<String, Any>) -> Unit) {
    val live by app.connection.values.collectAsState()
    val values = if (live.isEmpty()) remember { app.snapshots.load() } else live
    val s = VictronState(values)
    val stats by app.stats.state.collectAsState()
    val t = stats.today ?: EnergyTotals()
    val ressData by app.ress.data.collectAsState()
    val forecast by app.accuForecast.state.collectAsState()
    val money = remember(stats.quarters, stats.dess, ressData, s.evEnergy) { Money.of(stats.quarters, stats.dess?.prices.orEmpty(), ressData, s.evEnergy) }
    val lines = tileLines()
    // Wat de planning nu doet (laden, ontladen of wacht): RESS-status, of het huidige DESS-kwartier uit VRM.
    val ressSt = ressData.status
    val nowMs = System.currentTimeMillis()
    val planMode = ressSt?.takeIf { it.off == null && !it.dess && it.mode.isNotEmpty() }?.let {
        if (it.mode.lowercase() == "handmatig") it.manual?.stand.orEmpty().lowercase() else it.mode.lowercase()
    } ?: stats.dess?.slots?.firstOrNull { nowMs >= it.start && nowMs < it.start + 900_000L }?.let {
        when { it.charge > 0.01 -> "laden"; it.discharge > 0.01 -> "ontladen"; else -> "wacht" }
    }

    DisposableEffect(Unit) {
        app.stats.start()
        onDispose { }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (conn is ConnState.Failed) {
            SectionCard("Geen verbinding") {
                Text(conn.message, color = MaterialTheme.colorScheme.error)
                if (live.isEmpty() && values.isNotEmpty()) Text("Hieronder de laatst bekende waarden.")
            }
        }
        val phases = listOf("L1", "L2", "L3").filter { s.hasPhase(it) }

        // Tegels volgens Instellingen → Dashboard-tegels; twee halve na elkaar komen naast elkaar
        val tiles = app.repo.config.collectAsState().value.tiles.filter { it.on }
        var i = 0
        while (i < tiles.size) {
            val a = tiles[i]
            val b = tiles.getOrNull(i + 1)
            if (a.half) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DashTileView(a.tile, true, s, t, phases, money, lines, planMode, forecast, Modifier.weight(1f))
                    if (b != null && b.half) DashTileView(b.tile, true, s, t, phases, money, lines, planMode, forecast, Modifier.weight(1f))
                    else Spacer(Modifier.weight(1f))
                }
                i += if (b != null && b.half) 2 else 1
            } else {
                DashTileView(a.tile, false, s, t, phases, money, lines, planMode, forecast, Modifier.fillMaxWidth())
                i += 1
            }
        }
    }
}

@Composable
private fun DashTileView(tile: DashTile, half: Boolean, s: VictronState, t: EnergyTotals, phases: List<String>, money: Money, lines: Pair<Dp, Dp>, planMode: String?, forecast: com.victronapp.victron.AccuForecast.Forecast, m: Modifier) {
    when (tile) {
        DashTile.NET -> NetTile(s, t, phases, half, money, lines, m)
        DashTile.VERBRUIK -> {
            // Saldo van vandaag: positief rood, negatief (meer teruggeleverd) groen met een minteken
            val saldo = money.balance
            val neg = saldo != null && saldo < 0
            val txt = (if (neg) "-" else "") + kwhText(t.consumption) + (saldo?.let { "/" + euro(it) } ?: "")
            SmallTile(m, Icons.Outlined.Home, VC.Grid, "Verbruik", wText(s.consumption), txt,
                phases.map { listOf(it, wText(s.consumptionPhase(it))) }, lines, todayColor = if (neg) VC.Green else VC.Red)
        }
        DashTile.ZON -> SmallTile(m, Icons.Outlined.WbSunny, VC.Sun, "Zon", wText(s.pvPower), kwhText(t.solar),
            phases.map { listOf(it, wText(s.pvPhase(it) ?: 0.0)) }.takeIf { phases.any { s.pvPhase(it) != null } } ?: emptyList(), lines, todayColor = VC.Green)
        DashTile.LAADPAAL -> StackTile(m, AppIcons.Laadpaal, Color.Unspecified, "Laadpaal", wText(s.evPower), VictronState.evTileStatus(s.evStatus),
            listOf(
                "Totaal" to kwhTotal(s.evTotalEnergy),
                "Tijd" to (s.evChargingTime?.let { "%d:%02du".format((it / 3600).toInt(), ((it % 3600) / 60).toInt()) } ?: "-"),
            ), lines,
            bottom = { LabelValue("Sessie", kwhText(s.evEnergy) + (money.session?.let { "/" + euro(it) } ?: ""), valueColor = VC.Red) })
        DashTile.ESS -> StackTile(m, AppIcons.Omvormer, Color.Unspecified, "ESS", wText(s.essPower), s.essStateText,
            listOf("Spanning" to fmtNl(s.essVoltage, 2, "V"), "Stroom" to fmtNl(s.essCurrent, 1, "A")), lines)
        DashTile.INVERTER -> StackTile(m, Icons.Default.SettingsInputComponent, VC.Blue, "Inverter", wText(s.inverterAcOut), s.essStateText,
            listOf("Modus" to VictronState.inverterModeText(s.inverterMode)), lines)
        DashTile.ACCU -> if (half) StackTile(m, Icons.Default.BatteryStd, VC.Green, "Accu", s.soc?.let { nl(it, 1) + "%" } ?: "-", accuStateText(s, planMode),
            listOf("Spanning" to fmtNl(s.batteryVoltage, 2, "V"), "Stroom" to fmtNl(s.batteryCurrent, 1, "A"), "Temp." to fmtNl(s.batteryTemp, 1, "°C")), lines, accuStatus = true)
        else AccuTile(s, t, planMode, forecast, m)
    }
}

/** Bedrag met teken: -€0,98 of €6,12. */
private fun euro(v: Double) = (if (v < 0) "-" else "") + "€" + nl(kotlin.math.abs(v), 2)

/**
 * Bedragen van vandaag: kWh per kwartier (VRM) × de kwartierprijs die toen gold.
 * Prijzen: RESS (all-in, uit de flow) als die er zijn, anders de VRM-prijzen (DESS).
 */
private class Money(val from: Double?, val to: Double?, val session: Double?) {
    /** Saldo: van het net min naar het net. */
    val balance get() = if (from == null && to == null) null else (from ?: 0.0) + (to ?: 0.0)

    companion object {
        fun of(qs: List<QuarterEnergy>, vrm: List<com.victronapp.victron.PriceSlot>, ress: com.victronapp.victron.RessData, evSession: Double?): Money {
            if (qs.isEmpty()) return Money(null, null, null)
            val buy = HashMap<Long, Double>(); val sell = HashMap<Long, Double>()
            vrm.forEach { p -> p.buy?.let { buy[p.start] = it }; p.sell?.let { sell[p.start] = it } }
            ress.days.flatMap { it.quarters }.forEach { q -> q.buy?.let { buy[q.start] = it }; q.sell?.let { sell[q.start] = it } }
            if (buy.isEmpty() && sell.isEmpty()) return Money(null, null, null)
            var f = 0.0; var fAny = false; var o = 0.0; var oAny = false
            qs.forEach { q ->
                buy[q.start]?.let { f += q.fromGrid * it; fAny = true }
                sell[q.start]?.let { o -= q.toGrid * it; oAny = true }
            }
            // Sessie: van nu terug kwartieren met laadpaal-kWh optellen tot de sessie-energie; de rest (lopend kwartier) tegen de huidige prijs
            val session = evSession?.takeIf { it > 0.0005 }?.let { total ->
                var left = total; var cost = 0.0
                val nowQ = System.currentTimeMillis() / 900_000L * 900_000L
                for (q in qs.sortedByDescending { it.start }) {
                    if (left <= 0) break
                    val k = minOf(q.ev, left)
                    if (k > 0) { cost += k * (buy[q.start] ?: buy[nowQ] ?: 0.0); left -= k }
                }
                if (left > 0) cost += left * (buy[nowQ] ?: buy.entries.maxByOrNull { it.key }?.value ?: 0.0)
                cost
            }
            return Money(if (fAny) f else null, if (oAny) o else null, session)
        }
    }
}

/** Schrijflijnen van L1 en L3 in de fasetabel (vanaf de bovenkant van de tegel), voor titel en grote waarde. */
@Composable
private fun tileLines(): Pair<Dp, Dp> {
    val tm = rememberTextMeasurer()
    val d = LocalDensity.current
    return remember(d) {
        val r = tm.measure("L1", ts(11.sp, 11.sp * 1.18f))
        with(d) {
            val fb = r.firstBaseline
            fb.toDp() to (2 * (r.size.height + 3.dp.toPx()) + fb).toDp()
        }
    }
}

/** Plaatst de inhoud zo dat de schrijflijn op [y] valt. */
private fun Modifier.baselineAt(y: Dp) = layout { m, c ->
    val p = m.measure(c.copy(minHeight = 0))
    val fb = p[FirstBaseline]
    val top = y.roundToPx() - (if (fb == AlignmentLine.Unspecified) p.height else fb)
    layout(p.width, maxOf(0, top + p.height)) { p.place(0, top) }
}

@Composable
private fun NetTile(s: VictronState, t: EnergyTotals, phases: List<String>, half: Boolean, money: Money, lines: Pair<Dp, Dp>, m: Modifier) {
    val netCols = listOf(14.dp, 30.dp, 39.dp, 42.dp, 39.dp)
    val netW = tableWidth(netCols)
    val van = kwhText(t.fromGrid) + (money.from?.let { "/" + euro(it) } ?: "")
    val naar = kwhText(t.toGrid) + (money.to?.let { "/" + euro(it) } ?: "")
    Tile(m) {
        Column(Modifier.fillMaxHeight()) {
            Row {
                // Titel op de schrijflijn van L1, waarde op die van L3
                Box(Modifier.weight(1f)) {
                    Box(Modifier.baselineAt(lines.first)) { TileHeader(AppIcons.Mast, VC.Grid, "Net") }
                    Box(Modifier.baselineAt(lines.second)) { FitText(wText(s.gridPower), BigValue) }
                }
                if (!half) {
                    Spacer(Modifier.width(8.dp))
                    PhaseTable(
                        phases.map { l ->
                            val p = s.gridPhase(l)
                            listOf(l, fmtNl(p.volt, 0, "V"), fmtNl(p.amp, 1, "A"), kwText(p.watt), fmtNl(p.hz, 1, "Hz"))
                        },
                        widths = netCols,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (half) {
                LabelValue("Van", van, valueColor = VC.Red)
                LabelValue("Naar", naar, valueColor = VC.Green)
            } else Row(Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { LabelValue("Van", van, valueColor = VC.Red) }
                Box(Modifier.width(netW)) { LabelValue("Naar", naar, valueColor = VC.Green) }
            }
        }
    }
}

/** Tegel met links waarde en status, rechts gegevens onder elkaar (Laadpaal, ESS). Met [bottom]: status onder de waarde, [bottom] onderaan. */
@Composable
private fun StackTile(m: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color,
                      label: String, value: String, status: String, stats: List<Pair<String, String>>, lines: Pair<Dp, Dp>,
                      bottom: (@Composable () -> Unit)? = null, accuStatus: Boolean = false) {
    Tile(m) {
        Box(Modifier.baselineAt(lines.first)) { TileHeader(icon, tint, label) }
        Box(Modifier.baselineAt(lines.second)) { FitText(value, BigValue) }
        if (bottom != null) {
            Box(Modifier.baselineAt(lines.second + 18.dp)) { StatusText(status) }
            Box(Modifier.align(Alignment.BottomStart)) { bottom() }
        } else Box(Modifier.align(Alignment.BottomStart)) { if (accuStatus) AccuStatusText(status) else StatusText(status) }
        if (bottom != null) {
            // Rechterkolom gelijk verdeeld: eerste regel op de schrijflijn van de titel (L1), laatste op die van de status
            val statusLine = lines.second + 18.dp
            val step = (statusLine - lines.first) / 3
            stats.flatMap { (l, v) -> listOf(l to false, v to true) }.take(4).forEachIndexed { i, (t, bold) ->
                Box(Modifier.align(Alignment.TopEnd).baselineAt(lines.first + step * i)) {
                    Text(t, style = if (bold) ts(12.sp, 15.sp, FontWeight.SemiBold) else ts(11.sp, 15.sp, color = VC.Muted), maxLines = 1, softWrap = false)
                }
            }
        } else Column(Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.End) {
            stats.forEach { (l, v) ->
                Text(l, style = ts(11.sp, 15.sp, color = VC.Muted), maxLines = 1, softWrap = false, modifier = Modifier.height(15.dp))
                Text(v, style = ts(12.sp, 15.sp, FontWeight.SemiBold), maxLines = 1, softWrap = false, modifier = Modifier.height(15.dp))
            }
        }
    }
}

@Composable
private fun AccuTile(s: VictronState, t: EnergyTotals, planMode: String?, forecast: com.victronapp.victron.AccuForecast.Forecast, m: Modifier) {
    // Met prognose: tegel 34 dp hoger (2 regels van 14 sp + 6 dp marge), zodat de tekst er onderaan bij past.
    Tile(m, height = if (forecast.text != null) TileHeight + 34.dp else TileHeight) {
        Column(Modifier.fillMaxHeight()) {
            TileHeader(Icons.Default.BatteryStd, VC.Green, "Accu")
            Spacer(Modifier.height(ValueGap))
            Text(s.soc?.let { nl(it, 1) + "%" } ?: "-", style = BigValue)
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                AccuStatusText(accuStateText(s, planMode), Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    LabelValue("Geladen", kwhText(t.batteryIn))
                    LabelValue("Ontladen", kwhText(t.batteryOut))
                }
            }
            // Prognose (RESS): wanneer Min SoC of het laaddoel bereikt wordt, helemaal onderaan in lichtgrijs.
            forecast.text?.let { f ->
                Text(f + " · bijgewerkt " + java.time.Instant.ofEpochMilli(forecast.updated).atZone(java.time.ZoneId.of("Europe/Amsterdam")).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
                    style = ts(11.sp, 14.sp, color = Color(0xFFC4CCD6)), maxLines = 2, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Column(
                Modifier.padding(top = 10.dp).height(44.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                listOf(fmtNl(s.batteryVoltage, 2, "V"), fmtNl(s.batteryCurrent, 1, "A"), fmtNl(s.batteryTemp, 1, "°C")).forEach {
                    Text(it, style = ts(13.sp, 13.sp, FontWeight.SemiBold), maxLines = 1)
                }
            }
            val dir = accuDirection(s, planMode)
            BatteryGauge(s.soc, charging = dir == 1, discharging = dir == -1)
        }
    }
}

/**
 * Richting van de accu voor animatie en statustekst: 1 laden, -1 ontladen, 0 inactief, null onbekend.
 * RESS of DESS laadt of ontlaadt (RESS ook handmatig): die richting.
 * Wachten: alleen als huisverbruik of zon meer dan 750 W in of uit de accu laat lopen.
 * Zonder planning: op het gemeten accuvermogen (5 W).
 */
private fun accuDirection(s: VictronState, planMode: String?): Int? {
    val p = s.batteryPower
    return when (planMode) {
        "laden" -> 1
        "ontladen" -> -1
        null -> p?.let { if (it >= 5) 1 else if (it <= -5) -1 else 0 }
        else -> p?.let { if (it >= 750) 1 else if (it <= -750) -1 else 0 } ?: 0
    }
}

private fun accuStateText(s: VictronState, planMode: String?) = when (accuDirection(s, planMode)) {
    1 -> "Laden"; -1 -> "Ontladen"; 0 -> "Inactief"; else -> "-"
}

/** Totaalteller zonder decimalen, bijv. 1428kWh. */
fun kwhTotal(v: Double?) = v?.let { "${Math.round(it)}kWh" } ?: "-"

/** Grote waarde in elke tegel: zelfde grootte en hoogte overal. */
private val BigValue = ts(20.sp, 24.sp, FontWeight.Bold)
private val ValueGap = 14.dp

@Composable
private fun StatusText(text: String, modifier: Modifier = Modifier) =
    Text(text, style = ts(12.sp, 15.sp, FontWeight.Bold, VC.Muted), maxLines = 1, softWrap = false, modifier = modifier)

/** Accustatus: even groot als de tegelnaam, bold; Laden rood, Ontladen groen, Inactief of - oranje. */
@Composable
private fun AccuStatusText(text: String, modifier: Modifier = Modifier) =
    Text(
        text, style = ts(16.sp, 18.sp, FontWeight.Bold, when (text) { "Laden" -> VC.Red; "Ontladen" -> VC.Green; else -> VC.Sun }),
        maxLines = 1, softWrap = false, modifier = modifier,
    )

fun fmtNl(v: Double?, digits: Int, unit: String) = v?.let { nl(it, digits) + unit } ?: "-"

@Composable
private fun SmallTile(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    label: String,
    value: String,
    total: String,
    phases: List<List<String>>,
    lines: Pair<Dp, Dp>,
    todayColor: androidx.compose.ui.graphics.Color = VC.Text,
) {
    Tile(modifier) {
        Box(Modifier.baselineAt(lines.first)) { TileHeader(icon, tint, label) }
        Box(Modifier.baselineAt(lines.second)) { FitText(value, BigValue) }
        Box(Modifier.align(Alignment.BottomStart)) { LabelValue("Totaal", total, valueColor = todayColor) }
        PhaseTable(phases, widths = listOf(14.dp, 40.dp), size = 11.sp, gap = 4.dp, rowGap = 3.dp, modifier = Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun SmallStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.End) {
        Text(label, style = ts(11.sp, 13.sp, color = VC.Muted))
        Text(value, style = ts(14.sp, 17.sp, FontWeight.SemiBold))
    }
}
