package com.victronapp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.ui.theme.VC
import java.util.Locale

val TileHeight = 120.dp
private val NL = Locale("nl", "NL")

fun nl(v: Double, digits: Int) = String.format(NL, "%.${digits}f", v)
fun kwhText(v: Double?) = v?.let { nl(it, 1) + "kWh" } ?: "-"
/** Label met de waarde eronder, rechts uitgelijnd (Laadpaal, ESS). */
@Composable
fun StackedStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.End) {
        Text(label, style = ts(11.sp, 13.sp, color = VC.Muted), maxLines = 1, softWrap = false)
        Text(value, style = ts(12.sp, 15.sp, FontWeight.SemiBold), maxLines = 1, softWrap = false)
    }
}

/** Hele watts, meetruis onder 5 W als 0 W. */
fun wText(v: Double?) = v?.let { if (kotlin.math.abs(it) < 5) "0W" else "${it.toInt()}W" } ?: "-"
/** kW met één decimaal, meetruis als 0. Negatief = teruglevering. */
fun kwText(v: Double?) = v?.let { if (kotlin.math.abs(it) < 5) "0,0kW" else nl(it / 1000, 1) + "kW" } ?: "-"

fun ts(size: TextUnit, line: TextUnit = size * 1.2f, weight: FontWeight = FontWeight.Normal, color: Color = VC.Text) =
    TextStyle(fontSize = size, lineHeight = line, fontWeight = weight, color = color)

/** Tegel in de stijl van de mockup: donkere kaart, rand, vaste hoogte. */
@Composable
fun Tile(modifier: Modifier = Modifier, height: Dp = TileHeight, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .height(height)
            .background(VC.Card, RoundedCornerShape(18.dp))
            .border(1.dp, VC.Border, RoundedCornerShape(18.dp))
            .padding(horizontal = 8.dp, vertical = 15.dp),
        content = content,
    )
}

@Composable
fun TileHeader(icon: ImageVector, tint: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Eigen iconen zijn smaller dan breed: zelfde hoogte (18 dp), breedte naar verhouding
        val w = 18.dp * (icon.defaultWidth.value / icon.defaultHeight.value)
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.height(18.dp).width(w))
        Spacer(Modifier.width(2.dp))
        Text(label, style = ts(16.sp, 18.sp, FontWeight.Medium), maxLines = 1, softWrap = false)
    }
}

/** "Label waarde" klein, met de waarde vet. */
@Composable
fun LabelValue(label: String, value: String, size: TextUnit = 12.sp, tight: Boolean = false, valueColor: Color = VC.Text) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = VC.Muted)) { append("$label ") }
            withStyle(SpanStyle(color = valueColor, fontWeight = FontWeight.SemiBold)) { append(value) }
        },
        style = ts(size, size * 1.25f).let { if (tight) it.copy(letterSpacing = (-0.2).sp) else it },
        maxLines = 1,
        softWrap = false,
    )
}

/**
 * Kleine tabel rechtsboven: eerste kolom grijs links, overige vet rechts uitgelijnd.
 * Met vaste kolombreedtes en even brede cijfers, zodat de eenheden niet verspringen.
 */
@Composable
fun PhaseTable(
    rows: List<List<String>>,
    widths: List<Dp>,
    size: TextUnit = 11.sp,
    gap: Dp = 4.dp,
    rowGap: Dp = 3.dp,
    modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(rowGap)) {
        rows.forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                widths.forEachIndexed { c, w ->
                    // Vaste kolom; een te brede waarde loopt naar links uit, de eenheid blijft staan
                    Box(Modifier.width(w), contentAlignment = if (c == 0) Alignment.CenterStart else Alignment.CenterEnd) {
                    Text(
                        r.getOrElse(c) { "" },
                        modifier = Modifier.wrapContentWidth(if (c == 0) Alignment.Start else Alignment.End, unbounded = true),
                        style = ts(size, size * 1.18f, if (c == 0) FontWeight.Normal else FontWeight.SemiBold, if (c == 0) VC.Muted else VC.Text)
                            .copy(fontFeatureSettings = "tnum"),
                        textAlign = if (c == 0) TextAlign.Start else TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                    )
                    }
                }
            }
        }
    }
}

fun tableWidth(widths: List<Dp>, gap: Dp = 4.dp): Dp = widths.fold(0.dp) { a, b -> a + b } + gap * (widths.size - 1)

/** Tekst op één regel die kleiner wordt als hij niet past. */
@Composable
fun FitText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    var scale by androidx.compose.runtime.remember(text) { androidx.compose.runtime.mutableFloatStateOf(1f) }
    Text(
        text,
        modifier = modifier,
        style = style.copy(fontSize = style.fontSize * scale),
        maxLines = 1,
        softWrap = false,
        onTextLayout = { if (it.didOverflowWidth && scale > 0.6f) scale *= 0.92f },
    )
}

/** Accu met 20 segmenten: 0-25% rood, 25-50% oranje, 50-100% groen. */
@Composable
fun BatteryGauge(soc: Double?, charging: Boolean = false, modifier: Modifier = Modifier, discharging: Boolean = false) {
    // Laden: het volgende segment is kort leeg, vult van links naar rechts, blijft even vol en vervaagt zacht.
    // Ontladen: het bovenste segment verdwijnt van rechts naar links.
    val anim = androidx.compose.animation.core.rememberInfiniteTransition(label = "accu")
    val progress by anim.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable<Float>(
            androidx.compose.animation.core.tween<Float>(1200, easing = androidx.compose.animation.core.LinearEasing),
            androidx.compose.animation.core.RepeatMode.Restart,
        ),
        label = "segment",
    )
    Canvas(modifier.size(width = 167.dp, height = 62.dp)) {
        val frameW = 158.dp.toPx()
        val h = size.height
        val stroke = 3.dp.toPx()
        drawRoundRect(VC.BattFrame, Offset(stroke / 2, stroke / 2), Size(frameW - stroke, h - stroke), CornerRadius(12.dp.toPx()), style = Stroke(stroke))
        val capW = 6.dp.toPx(); val capH = 22.dp.toPx()
        drawRoundRect(VC.BattFrame, Offset(frameW + 3.dp.toPx(), (h - capH) / 2), Size(capW, capH), CornerRadius(2.dp.toPx()))
        val pad = stroke + 6.dp.toPx()
        val gap = 2.dp.toPx()
        val n = 20
        val segW = (frameW - 2 * pad - gap * (n - 1)) / n
        val filled = soc?.let { Math.round(it / 5.0).toInt().coerceIn(0, n) } ?: 0
        val animIdx = when {
            charging -> if (filled < n) filled else n - 1
            discharging -> (filled - 1).takeIf { it >= 0 }
            else -> null
        }
        // Ontladen: eerste 2/3 van de tijd leeglopen, daarna even leeg laten staan.
        val f = (progress / 0.67f).coerceIn(0f, 1f)
        // Laden (1,2 s): 0-0,15 leeg, 0,15-0,6 vullen naar rechts, 0,6-0,8 vol, 0,8-1 zacht vervagen naar leeg.
        val fill = ((progress - 0.15f) / 0.45f).coerceIn(0f, 1f)
        val fade = if (progress > 0.8f) ((1f - progress) / 0.2f).coerceIn(0f, 1f) else 1f
        for (i in 0 until n) {
            val on = i < filled
            val full = when { i < 5 -> VC.Red; i < 10 -> VC.Sun; else -> VC.Green }
            val dim = when { i < 5 -> VC.RedDim; i < 10 -> VC.OrangeDim; else -> VC.GreenDim }
            val x = pad + i * (segW + gap)
            val segH = h - 2 * pad
            if (i == animIdx) {
                drawRoundRect(dim, Offset(x, pad), Size(segW, segH), CornerRadius(2.dp.toPx()))
                val part = if (charging) fill else 1f - f
                val alpha = if (charging) fade else 1f
                if (part > 0f && alpha > 0f) drawRoundRect(full, Offset(x, pad), Size(segW * part, segH), CornerRadius(2.dp.toPx()), alpha = alpha)
            } else {
                drawRoundRect(if (on) full else dim, Offset(x, pad), Size(segW, segH), CornerRadius(2.dp.toPx()))
            }
        }
    }
}
