package com.victronapp.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.ui.theme.VC
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

private val Outside = Color(0xFF3A404A)
private val NoPrice = Color(0xFF6A7280)

/**
 * Prijsstaven van 8 uur rond het geplande laadblok: het blok in prijskleur, de rest grijs.
 * Tik op het blok = geselecteerd. Daarna slepen per kwartier: midden = hele blok, buitenste balkje = alleen start of stop.
 * Aan de rand schuift de grafiek mee. Tik naast het blok of Start timer ([armed]) = loslaten. Zolang het blok geselecteerd is, wisselt slepen op het blok
 * niet van pagina en vergrendelt stil vasthouden op de grafiek niet (HoldGuard).
 *
 * [onDrag] geeft tijdens het slepen de voorlopige tijden, [onDone] sluit het slepen af (true = instellen, false = terug).
 */
@Composable
fun BlockBars(
    table: PriceTable, from: Long, to: Long, now: Long, enabled: Boolean, stopOnly: Boolean, armed: Boolean,
    onDrag: (Long, Long) -> Unit, onDone: (Boolean) -> Unit,
) {
    val q = BlockDrag.Q
    val haptic = LocalHapticFeedback.current
    var selected by remember { mutableStateOf(false) }
    // Tijdens het slepen: wat is vastgepakt en waar het blok stond
    var grab by remember { mutableStateOf<Grab?>(null) }
    var old by remember { mutableStateOf(0L to 0L) }
    var win by remember { mutableLongStateOf(BlockDrag.centered(from, to, now)) }
    var slots by remember { mutableIntStateOf(BlockDrag.slots(from, to)) }
    val nowQ = BlockDrag.floorQ(now)
    LaunchedEffect(BlockDrag.floorQ(from), BlockDrag.ceilQ(to), nowQ, selected, grab) {
        if (grab == null) {
            slots = BlockDrag.slots(from, to)
            win = if (selected) BlockDrag.fit(win, from, to) else BlockDrag.centered(from, to, now)
        }
    }
    LaunchedEffect(enabled) { if (!enabled) { selected = false; grab = null } }
    // Start timer bediend: selectie sluiten (daarna opnieuw te selecteren zolang het laden niet begonnen is)
    LaunchedEffect(armed) { if (armed) selected = false }
    val block by rememberUpdatedState(from to to)
    val drag by rememberUpdatedState(onDrag)
    val done by rememberUpdatedState(onDone)
    val stopMode by rememberUpdatedState(stopOnly)
    val band = remember(table, nowQ) { table.bands(nowQ) }

    BoxWithConstraints(
        Modifier.fillMaxWidth().pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val slot = size.width.toFloat() / slots
                val (f0, t0) = block
                fun x(t: Long) = (t - win).toFloat() / q * slot
                val left = x(BlockDrag.floorQ(f0)); val right = x(BlockDrag.ceilQ(t0))
                val hit = BlockDrag.grabAt(down.position.x, left, right, slot, 20.dp.toPx(), stopMode)
                if (!selected) {
                    // Nog niet geselecteerd: alleen een tik telt; swipen, scrollen en vasthouden werken gewoon
                    if (waitForUpOrCancellation() != null && hit != null) {
                        selected = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    return@awaitEachGesture
                }
                HoldGuard.skip = true
                if (hit == null) {
                    if (waitForUpOrCancellation() != null) selected = false
                    return@awaitEachGesture
                }
                down.consume()
                val win0 = win
                val nowMs = System.currentTimeMillis()
                val last = LocalDate.now(tZone).plusDays(2).atStartOfDay(tZone).toInstant().toEpochMilli()
                val lastWin = maxOf(win0, maxOf(last, BlockDrag.ceilQ(t0)) - slots * q)
                val firstWin = minOf(win0, BlockDrag.floorQ(nowMs))
                val edge = 22.dp.toPx(); val pull = 6.dp.toPx()
                var fx = down.position.x
                var shown = f0 to t0
                var nextScroll = 0L
                var commit = false
                old = f0 to t0
                grab = hit
                try {
                    while (true) {
                        // Zonder beweging elke 60 ms verder, zodat de grafiek aan de rand blijft schuiven
                        val ev = withTimeoutOrNull(60L) { awaitPointerEvent() }
                        if (ev != null) {
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) { commit = !c.isConsumed; c.consume(); break }
                            fx = c.position.x
                            c.consume()
                        }
                        val dx = fx - down.position.x
                        val t = SystemClock.uptimeMillis()
                        if (t >= nextScroll) {
                            val step = when {
                                fx < edge && dx < -pull && win > firstWin -> -q
                                fx > size.width - edge && dx > pull && win < lastWin -> q
                                else -> 0L
                            }
                            if (step != 0L) { win += step; nextScroll = t + 140 }
                        }
                        val steps = (dx / slot).roundToInt() + ((win - win0) / q).toInt()
                        val n = BlockDrag.drag(hit, f0, t0, steps, nowMs, last)
                        if (n != shown) {
                            shown = n
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            drag(n.first, n.second)
                        }
                    }
                } finally {
                    grab = null
                    done(commit && shown != (f0 to t0))
                }
            }
        },
    ) {
        val fullW = maxWidth
        Column {
            Canvas(Modifier.fillMaxWidth().padding(top = 6.dp).height(54.dp)) {
                val slot = size.width / slots
                val gap = 2.dp.toPx().coerceAtMost(slot * 0.3f)
                val r = CornerRadius(2.dp.toPx())
                val s = BlockDrag.floorQ(from); val e = BlockDrag.ceilQ(to)
                val prices = (0 until slots).map { table.at(win + it * q) }
                val min = prices.filterNotNull().minOrNull() ?: 0.0
                val range = (prices.filterNotNull().maxOrNull() ?: 0.0) - min
                prices.forEachIndexed { i, p ->
                    val t = win + i * q
                    val h = size.height * (if (p == null) 0.15f else if (range < 0.0005) 0.6f else 0.3f + 0.7f * ((p - min) / range).toFloat())
                    val color = when {
                        t < s || t >= e -> Outside
                        p == null -> NoPrice
                        else -> when (band(p)) { 0 -> VC.Green; 1 -> VC.Sun; else -> VC.Red }
                    }
                    drawRoundRect(color, Offset(i * slot + gap / 2, size.height - h), Size(slot - gap, h), r)
                }
                if (selected) {
                    fun x(t: Long) = (t - win).toFloat() / q * slot
                    val m = 6.dp.toPx(); val top = -4.dp.toPx(); val bottom = size.height + 3.dp.toPx()
                    val round = CornerRadius(5.dp.toPx())
                    clipRect(-m, -m, size.width + m, size.height + m) {
                        if (grab != null) {
                            val a = x(BlockDrag.floorQ(old.first)); val b = x(BlockDrag.ceilQ(old.second))
                            drawRoundRect(NoPrice, Offset(a, top), Size(b - a, bottom - top), round,
                                style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
                        }
                        val a = x(s); val b = x(e)
                        drawRoundRect(VC.Blue, Offset(a, top), Size(b - a, bottom - top), round, style = Stroke(2.dp.toPx()))
                        // Greepjes op het eerste en laatste balkje; geel = daarmee sleep je nu
                        val hw = 7.dp.toPx(); val hh = 26.dp.toPx(); val hy = (size.height - hh) / 2
                        listOfNotNull((a to Grab.START).takeIf { !stopOnly }, b to Grab.STOP).forEach { (hx, g) ->
                            val ring = 2.dp.toPx()
                            drawRoundRect(VC.Card, Offset(hx - hw / 2 - ring, hy - ring), Size(hw + 2 * ring, hh + 2 * ring), CornerRadius(hw))
                            drawRoundRect(if (grab == g || grab == Grab.MOVE) VC.Yellow else VC.Blue, Offset(hx - hw / 2, hy), Size(hw, hh), CornerRadius(hw / 2))
                        }
                    }
                }
            }
            // Tijdas: hele uren, zo veel als er passen
            Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(14.dp)) {
                val slotW = fullW / slots
                val every = listOf(1, 2, 3, 4, 6, 12).firstOrNull { slotW * (it * 4) >= 58.dp } ?: 24
                for (i in 0 until slots) {
                    val t = Instant.ofEpochMilli(win + i * q).atZone(tZone)
                    val x = slotW * i
                    if (t.minute == 0 && t.hour % every == 0 && x <= fullW - 30.dp)
                        Text(hm(win + i * q), style = ts(10.sp, 12.sp, color = VC.Muted), modifier = Modifier.padding(start = x))
                }
            }
        }
    }
}
