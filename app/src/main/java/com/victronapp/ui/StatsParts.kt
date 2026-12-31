package com.victronapp.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.Money
import com.victronapp.victron.MoneyPart
import com.victronapp.victron.MoneyPeriod
import java.util.Locale
import kotlin.math.abs

private val nl = Locale("nl", "NL")

/** Welke onderdelen van Statistieken open staan; er mogen er meer tegelijk open. */
class StatsParts {
    var open by mutableStateOf(setOf("energie"))
    /** Net geopend: die balk schuift naar boven. */
    var tapped by mutableStateOf<String?>(null)
    val at = mutableStateMapOf<String, Float>()
}

/** Gevuld binnen de uitklapbare onderdelen; een grafiek heeft daar geen eigen kader. */
val LocalStatsParts = compositionLocalOf<StatsParts?> { null }

/** Uitklapbaar onderdeel met de twee hoofdgetallen in de balk, net als in History. */
@Composable
fun StatsPart(
    id: String, name: String, color: Color, v1: String, l1: String, v2: String, l2: String, c2: Color = VC.Text,
    content: @Composable ColumnScope.() -> Unit,
) {
    val parts = LocalStatsParts.current ?: return
    val isOpen = id in parts.open
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().onGloballyPositioned { parts.at[id] = it.positionInParent().y }.clip(shape).background(VC.Card).border(1.dp, VC.Border, shape)) {
        Row(
            Modifier.fillMaxWidth().background(if (isOpen) VC.Chip else VC.Card)
                .clickable { if (isOpen) parts.open -= id else { parts.open += id; parts.tapped = id } }.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(12.dp).background(color, RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1.3f)) { FitText(name, ts(13.sp, 17.sp, FontWeight.SemiBold)) }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) { FitText(v1, ts(14.sp, 18.sp, FontWeight.Bold)); Text(l1, style = ts(11.sp, 14.sp, color = VC.Muted), maxLines = 1) }
            Column(Modifier.weight(0.9f)) { FitText(v2, ts(14.sp, 18.sp, FontWeight.Bold, c2)); Text(l2, style = ts(11.sp, 14.sp, color = VC.Muted), maxLines = 1) }
            Text(if (isOpen) "▴" else "▾", style = ts(14.sp, color = VC.Muted))
        }
        AnimatedVisibility(isOpen) { Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
    }
}

fun amount(v: Double): String = (if (v < -0.004) "− " else "") + "€ " + String.format(nl, "%.2f", abs(v))
private fun num(v: Double) = String.format(nl, "%.1f", v)

private data class MoneyTile(val key: String, val label: String, val color: Color)

private val real = listOf(MoneyTile(Money.IN, "Van het net", VC.Red), MoneyTile(Money.OUT, "Naar het net", VC.Green))
private val share = listOf(
    MoneyTile(Money.USE, "Verbruik", VC.Purple), MoneyTile(Money.EV, "Laadpaal", VC.Yellow), MoneyTile(Money.CHARGE, "Accu geladen", VC.Red),
    MoneyTile(Money.DISCHARGE, "Accu ontladen", VC.Green), MoneyTile(Money.SUN, "Zon", VC.Sun),
)

/** Wat er aan bedragen te tonen is. [period] null of niet ok = alleen de kWh uit [kwh], met de reden in [reason]. */
data class MoneyView(val period: MoneyPeriod?, val reason: String, val kwh: Map<String, Double>, val expected: Boolean, val span: String) {
    private val good = period?.takeIf { it.ok }
    fun part(key: String): MoneyPart? = if (good != null) good.parts[key] else kwh[key]?.let { MoneyPart(it, null, null, "") }
    val note get() = listOf(good?.note.orEmpty(), reason).filter { it.isNotBlank() }.joinToString(" ")
    val balance get() = good?.balance
}

/** Onderdeel Bedragen: wat er echt aan het net is betaald en ontvangen. */
@Composable
fun MoneyBar(v: MoneyView) {
    val b = v.balance
    val word = when { b == null -> "geen bedrag"; v.expected -> if (b < 0) "te betalen" else "te ontvangen"; else -> if (b < 0) "betaald" else "ontvangen" }
    val color = if (b == null) VC.Muted else if (b < 0) VC.Red else VC.Green
    StatsPart("geld", "Bedragen", color, num(v.part(Money.IN)?.kwh ?: 0.0) + " / " + num(v.part(Money.OUT)?.kwh ?: 0.0), "kWh af / terug", b?.let { amount(abs(it)) } ?: "–", word, color) {
        Text((if (v.expected) "Betalen en ontvangen" else "Echt betaald en ontvangen") + if (v.span.isBlank()) "" else ", ${v.span}", style = ts(12.sp, 16.sp, color = VC.Muted))
        MoneyTiles(v, real, true)
        if (v.note.isNotBlank()) Text(v.note, style = ts(12.sp, 16.sp, color = VC.Sun))
    }
}

/** Onderdeel Verdeling: berekend per onderdeel van de installatie. */
@Composable
fun ShareBar(v: MoneyView) {
    val use = v.part(Money.USE)
    StatsPart("verdeling", "Verdeling", VC.Sun, num(use?.kwh ?: 0.0) + " kWh", "verbruik", use?.eur?.let { amount(it) } ?: "–", "kosten") {
        Text("Verdeling over je installatie. Berekend, niet optellen bij het net. Bij ontladen zijn laadkosten en slijtage niet afgetrokken.", style = ts(12.sp, 16.sp, color = VC.Muted))
        MoneyTiles(v, share.filter { v.part(it.key) != null }, false)
    }
}

@Composable
private fun MoneyTiles(v: MoneyView, tiles: List<MoneyTile>, colored: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    tiles.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { t ->
                val p = v.part(t.key)
                val shape = RoundedCornerShape(12.dp)
                // Een verwachting heeft een gestreepte rand
                val frame = if (!v.expected) Modifier.border(1.dp, VC.Border, shape) else Modifier.drawBehind {
                    drawRoundRect(VC.Muted.copy(alpha = 0.7f), cornerRadius = CornerRadius(12.dp.toPx()), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
                }
                Column(Modifier.weight(1f).fillMaxHeight().background(VC.Bg, shape).then(frame).padding(horizontal = 11.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(t.color, RoundedCornerShape(2.dp))); Spacer(Modifier.width(6.dp))
                        Text(t.label, style = ts(12.sp, 15.sp, color = VC.Muted))
                    }
                    FitText(p?.let { num(it.kwh) + " kWh" } ?: "–", ts(17.sp, 23.sp, FontWeight.Bold))
                    FitText(p?.eur?.let { amount(it) + " " + p.kind } ?: "–", ts(13.sp, 18.sp, FontWeight.SemiBold, if (colored && p?.eur != null) t.color else VC.Text))
                    Text(p?.avg?.let { "gem. " + (if (it < 0) "− " else "") + "€ " + String.format(nl, "%.3f", abs(it)) + " per kWh" } ?: "–", style = ts(11.sp, 14.sp, color = VC.Muted))
                    p?.toBattery?.takeIf { it > 0.05 }?.let { Text("+ ${num(it)} kWh naar de accu", style = ts(11.sp, 14.sp, color = VC.Sun)) }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
