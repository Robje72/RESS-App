package com.victronapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.victronapp.VictronApp
import com.victronapp.data.DashTile
import com.victronapp.data.TileSetting
import com.victronapp.ui.theme.VC

private val RowHeight = 48.dp

/** Instellingen → Dashboard-tegels: aan/uit, vol of half breed, volgorde slepen aan ≡. */
@Composable
fun TilesSection(app: VictronApp) {
    val saved = app.repo.config.collectAsState().value.tiles
    val items = remember { mutableStateListOf(*saved.toTypedArray()) }
    var dragging by remember { mutableStateOf<DashTile?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    // Buiten het slepen volgt de lijst de opgeslagen instellingen
    androidx.compose.runtime.LaunchedEffect(saved) {
        if (dragging == null && items.toList() != saved) { items.clear(); items.addAll(saved) }
    }
    val rowPx = with(LocalDensity.current) { RowHeight.toPx() }

    fun save() = app.repo.update { it.copy(tiles = items.toList()) }
    fun change(tile: DashTile, f: (TileSetting) -> TileSetting) {
        val i = items.indexOfFirst { it.tile == tile }
        if (i >= 0) { items[i] = f(items[i]); save() }
    }

    SectionCard("Dashboard-tegels") {
        Text(
            "Zet tegels aan of uit, kies vol of half breed, en sleep aan ≡ om de volgorde te wijzigen. Twee halve tegels na elkaar komen naast elkaar te staan.",
            style = ts(12.sp, 16.sp, color = VC.Muted),
        )
        Spacer(Modifier.height(6.dp))
        Column {
            items.forEach { item ->
                key(item.tile) {
                    val isDragged = dragging == item.tile
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(RowHeight)
                            .zIndex(if (isDragged) 1f else 0f)
                            .graphicsLayer { translationY = if (isDragged) offset else 0f }
                            .background(if (isDragged) VC.Chip else VC.Card, RoundedCornerShape(8.dp))
                            .alpha(if (item.on || isDragged) 1f else 0.45f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Default.DragHandle, contentDescription = "Verslepen", tint = VC.Muted,
                            modifier = Modifier.size(28.dp).pointerInput(item.tile) {
                                detectDragGestures(
                                    onDragStart = { dragging = item.tile; offset = 0f },
                                    onDragEnd = { dragging = null; offset = 0f; save() },
                                    onDragCancel = { dragging = null; offset = 0f; save() },
                                ) { change, amount ->
                                    change.consume()
                                    offset += amount.y
                                    var i = items.indexOfFirst { it.tile == item.tile }
                                    while (offset > rowPx / 2 && i < items.lastIndex) {
                                        items.add(i + 1, items.removeAt(i)); i++; offset -= rowPx
                                    }
                                    while (offset < -rowPx / 2 && i > 0) {
                                        items.add(i - 1, items.removeAt(i)); i--; offset += rowPx
                                    }
                                }
                            },
                        )
                        Text(item.tile.label, style = ts(14.sp, 18.sp), modifier = Modifier.weight(1f))
                        SizeToggle(item.half) { half -> change(item.tile) { it.copy(half = half) } }
                        Switch(checked = item.on, onCheckedChange = { on -> change(item.tile) { it.copy(on = on) } })
                    }
                }
            }
        }
        ColumnAlignEnd {
            Text(
                "Standaard herstellen",
                style = ts(12.sp, 16.sp, color = VC.Blue),
                modifier = Modifier.padding(top = 6.dp).clickable { items.clear(); items.addAll(TileSetting.DEFAULT); save() },
            )
        }
    }
}

@Composable
private fun ColumnAlignEnd(content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { content() }

@Composable
private fun SizeToggle(half: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.border(1.dp, VC.Border, RoundedCornerShape(8.dp)).padding(1.dp)) {
        listOf(false to "Vol", true to "Half").forEach { (h, label) ->
            val sel = h == half
            Text(
                label,
                style = ts(11.sp, 14.sp, if (sel) FontWeight.SemiBold else FontWeight.Normal, if (sel) VC.Text else VC.Muted),
                modifier = Modifier
                    .background(if (sel) VC.Chip else VC.Card, RoundedCornerShape(6.dp))
                    .clickable { onChange(h) }
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .width(26.dp),
            )
        }
    }
}
