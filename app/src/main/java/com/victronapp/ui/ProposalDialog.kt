package com.victronapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.victronapp.VictronApp
import com.victronapp.timer.EvTimer
import com.victronapp.ui.theme.VC
import com.victronapp.victron.StatsState
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.TreeMap

/** Eén optie uit het laadvoorstel. */
data class ChargeOption(
    val title: String,
    val start: Long,
    val stop: Long,
    val sub: String,
    val priceLine: String,
    /** Regel in het Timer-blok na Opslaan. */
    val label: String,
)

private val nl = Locale("nl", "NL")
private fun euro(v: Double) = "€" + String.format(nl, "%.2f", v)

/**
 * Rekent voor de komende 24 uur maximaal 3 opties uit voor [durationMs] laden bij [amps] op 3 fasen:
 * goedkoopst, zon + goedkoop (als er een zonverwachting is) en zo snel mogelijk. Gelijke opties worden samengevoegd.
 */
fun chargeOptions(st: StatsState, durationMs: Long, amps: Double, now: Long): List<ChargeOption> {
    val q = EvTimer.QUARTER_MS
    val prices = TreeMap<Long, Double>()
    val solar = HashMap<Long, Double>()
    listOfNotNull(st.dess, st.dessTomorrow).forEach { d ->
        d.prices.forEach { p -> p.buy?.let { prices[p.start] = it } }
        solar.putAll(d.solar)
    }
    if (prices.isEmpty()) return emptyList()
    // Prijs van een kwartier: laatste prijs die er op of vóór begon (ook als VRM per uur levert)
    fun price(t: Long): Double? = prices.floorEntry(t)?.takeIf { t - it.key < 3_600_000L }?.value
    val n = (durationMs / q).toInt().coerceAtLeast(1)
    val evQ = amps * 230 * 3 / 1000.0 / 4  // kWh per kwartier
    val first = nextQuarter(now)
    val horizon = now + 24 * 3_600_000L

    class Win(val start: Long, val avg: Double, val cost: Double, val sunShare: Double, val gridCost: Double)
    val wins = mutableListOf<Win>()
    var s = first
    while (s + n * q <= horizon + q) {
        val ps = (0 until n).map { price(s + it * q) }
        if (ps.all { it != null }) {
            var cost = 0.0; var grid = 0.0; var sun = 0.0
            ps.forEachIndexed { i, p ->
                val fromSun = minOf(evQ, solar[s + i * q] ?: 0.0)
                cost += evQ * p!!; grid += (evQ - fromSun) * p; sun += fromSun
            }
            wins += Win(s, ps.sumOf { it!! } / n, cost, sun / (evQ * n), grid)
        }
        s += q
    }
    if (wins.isEmpty()) return emptyList()

    val out = mutableListOf<ChargeOption>()
    fun hour(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.of("Europe/Amsterdam")).hour

    val cheap = wins.minBy { it.avg }
    val night = hour(cheap.start) >= 21 || hour(cheap.start) < 7
    out += ChargeOption(
        if (night) "Goedkoopst ’s nachts" else "Goedkoopst", cheap.start, cheap.start + n * q,
        "${dayLabel(cheap.start)} · laagste inkoopprijs",
        "gem. ${euro(cheap.avg)}/kWh · ca. ${euro(cheap.cost)}",
        (if (night) "goedkoopste nachttarief" else "goedkoopste tarief") + ", gem. ${euro(cheap.avg)}/kWh · ca. ${euro(cheap.cost)}",
    )

    val sunny = wins.filter { it.sunShare >= 0.1 }.minByOrNull { it.gridCost }
    if (sunny != null) {
        val pct = (sunny.sunShare * 100).toInt()
        out += ChargeOption(
            "Zon + goedkoop overdag", sunny.start, sunny.start + n * q,
            "${dayLabel(sunny.start)} · verwacht ca. $pct% uit zon",
            "gem. ${euro(sunny.avg)}/kWh · ca. ${euro(sunny.gridCost)} van net",
            "zon + goedkoop overdag, ca. $pct% uit zon · ca. ${euro(sunny.gridCost)} van net",
        )
    }

    val asap = wins.first()
    out += ChargeOption(
        "Zo snel mogelijk", asap.start, asap.start + n * q,
        "${dayLabel(asap.start)} · direct starten",
        "gem. ${euro(asap.avg)}/kWh · ca. ${euro(asap.cost)}",
        "zo snel mogelijk, gem. ${euro(asap.avg)}/kWh · ca. ${euro(asap.cost)}",
    )
    // (Bijna) gelijke opties samenvoegen: zelfde start binnen een half uur
    return out.fold(mutableListOf()) { acc, o ->
        if (acc.none { kotlin.math.abs(it.start - o.start) <= 2 * q }) acc += o
        acc
    }
}

/** [goal]: laadduur die uit het doel van de auto volgt (Slim laden), null = de duur van de timer. */
@Composable
fun ProposalDialog(app: VictronApp, t: EvTimer, amps: Double, goal: Long?, onDismiss: () -> Unit, onSave: (Long, Long, String) -> Unit) {
    val st by app.stats.state.collectAsState()
    LaunchedEffect(Unit) { app.stats.wantForecast() }
    val q = EvTimer.QUARTER_MS
    var duration by remember { mutableLongStateOf(goal ?: t.duration.takeIf { it >= q } ?: (2 * 3_600_000L)) }
    val now = remember { System.currentTimeMillis() }
    val options = remember(st, duration, amps) { chargeOptions(st, duration, amps, now) }
    var chosen by remember { mutableStateOf(0) }
    if (chosen >= options.size) chosen = 0

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(20.dp)).border(1.dp, VC.Border, RoundedCornerShape(20.dp))
                .padding(16.dp).verticalScroll(rememberScrollState()),
        ) {
            Text("Laadvoorstel", style = ts(18.sp, 22.sp, FontWeight.SemiBold))
            Text("Komende 24 uur, op basis van kwartierprijzen en zonverwachting", style = ts(12.sp, 16.sp, color = VC.Muted))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Laadduur", style = ts(13.sp, 16.sp, color = VC.Muted), modifier = Modifier.weight(1f))
                SmallRound("−", duration > q) { duration -= q }
                Text(
                    "${dur(duration)} · ${"%.0f".format(timerKwh(duration, amps))} kWh",
                    style = ts(14.sp, 18.sp, FontWeight.Bold, VC.Sun), modifier = Modifier.padding(horizontal = 10.dp),
                )
                SmallRound("+", duration < 12 * 3_600_000L) { duration += q }
            }
            Spacer(Modifier.height(12.dp))
            if (options.isEmpty()) {
                Text(
                    if (st.dess?.prices.isNullOrEmpty()) "Nog geen kwartierprijzen. Die komen van de Cerbo (thuis of via VPN), anders uit VRM: controleer dan het VRM-token."
                    else "Te weinig tarieven bekend voor deze laadduur. Kies een kortere laadduur of probeer het na 13:00, als de prijzen voor morgen er zijn.",
                    style = ts(13.sp, 18.sp, color = VC.Muted),
                )
            }
            options.forEachIndexed { i, o ->
                val on = i == chosen
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (on) VC.Sun.copy(alpha = 0.10f) else Color.Transparent)
                        .border(1.dp, if (on) VC.Sun else VC.Border, RoundedCornerShape(14.dp))
                        .clickable { chosen = i }.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        Modifier.padding(top = 2.dp).size(18.dp).clip(RoundedCornerShape(4.dp))
                            .background(if (on) VC.Sun else Color.Transparent)
                            .border(1.dp, if (on) VC.Sun else VC.Muted, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center,
                    ) { if (on) Text("✓", style = ts(12.sp, 13.sp, FontWeight.Bold, VC.Bg)) }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row {
                            Text(o.title, style = ts(14.sp, 18.sp, FontWeight.SemiBold), modifier = Modifier.weight(1f))
                            Text(hm(o.start) + "–" + hm(o.stop), style = ts(14.sp, 18.sp, FontWeight.Bold, VC.Sun))
                        }
                        Text(o.sub, style = ts(12.sp, 16.sp, color = VC.Muted))
                        Text(o.priceLine, style = ts(12.sp, 16.sp))
                    }
                }
            }
            if (st.dessTomorrow?.prices.isNullOrEmpty() && options.isNotEmpty())
                Text("Prijzen voor morgen komen meestal na 13:00; daarvoor zijn er minder opties.", style = ts(11.sp, 15.sp, color = VC.Muted))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, VC.Border, RoundedCornerShape(22.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) { Text("Annuleren", style = ts(14.sp, 18.sp, FontWeight.SemiBold)) }
                val can = options.isNotEmpty()
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(VC.Sun.copy(alpha = if (can) 1f else 0.35f))
                        .clickable(enabled = can) { options.getOrNull(chosen)?.let { onSave(it.start, it.stop, it.label) } },
                    contentAlignment = Alignment.Center,
                ) { Text("Opslaan", style = ts(14.sp, 18.sp, FontWeight.Bold, VC.Bg)) }
            }
        }
    }
}

@Composable
private fun SmallRound(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).border(1.dp, VC.Border.copy(alpha = if (enabled) 1f else 0.35f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = ts(17.sp, 18.sp, color = VC.Text.copy(alpha = if (enabled) 1f else 0.35f))) }
}
