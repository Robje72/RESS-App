package com.victronapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.GridGone
import com.victronapp.victron.SmartStore

private val HOUSE = Color(0xFF43A047)
private val CAR = Color(0xFFFB8C00)

/** Geen net op de omvormers: waarom de auto niet laadt, en met toestemming toch laden uit de accu. */
@Composable
internal fun GridGoneCard(store: SmartStore, g: GridGone, live: Boolean, busy: Boolean) {
    val c = g.color?.let { Color(it) } ?: CAR
    var ask by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(18.dp)).border(1.dp, c, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(g.title, style = ts(16.sp, 20.sp, FontWeight.SemiBold))
        if (g.text.isNotBlank()) Text(g.text, style = ts(13.sp, 18.sp))
        val on = live && !busy && (g.phase != null || g.can)
        val text = when { g.phase != null -> "Laden stoppen"; !g.connected -> "Sluit de auto aan om te laden"; g.low -> "Nogmaals laden uit de accu"; else -> "Toch laden uit de accu" }
        ControlLock(whenOff = g.phase == null) {
            Box(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(50))
                    .then(if (g.phase != null) Modifier.background(VC.Red.copy(alpha = if (on) 1f else 0.4f)) else Modifier.border(1.5.dp, c.copy(alpha = if (on) 1f else 0.35f), RoundedCornerShape(50)))
                    .clickable(enabled = on) { if (g.phase != null) store.run("stop") else ask = true },
                contentAlignment = Alignment.Center,
            ) { Text(text, style = ts(15.sp, 19.sp, FontWeight.SemiBold, if (g.phase != null) Color.White else c.copy(alpha = if (on) 1f else 0.35f))) }
        }
    }
    // Komt het net terug of is de accu te leeg terwijl de vraag openstaat, dan vervalt hij
    if (ask && g.phase == null && g.can) GridGoneDialog(g, { ask = false }) { to -> ask = false; store.run("noodStart") { put("tot", to) } }
}

@Composable
private fun GridGoneDialog(g: GridGone, onClose: () -> Unit, onStart: (Int) -> Unit) {
    var picked by remember { mutableStateOf(g.suggest) }
    // De accu loopt intussen verder leeg: nooit hoger dan wat er nog te kiezen is
    val to = picked.coerceIn(g.bottom, maxOf(g.bottom, g.top))
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (g.low) "Nogmaals laden uit de accu?" else "Auto laden uit de accu?", style = ts(20.sp, 25.sp, FontWeight.SemiBold)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (g.low) Text(
                    "De accu is al ver leeg. Is hij helemaal leeg, dan valt de stroom in huis uit, ook van de Cerbo. Zonder net komt die misschien niet vanzelf terug.",
                    style = ts(13.sp, 18.sp), modifier = Modifier.fillMaxWidth().background(VC.Red.copy(alpha = 0.16f), RoundedCornerShape(10.dp)).border(1.dp, VC.Red, RoundedCornerShape(10.dp)).padding(10.dp),
                )
                Text("Tot hoever mag de accu leeg?", style = ts(15.sp, 20.sp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    @Composable fun Round(t: String, up: Boolean) {
                        val can = if (up) to < g.top else to > g.bottom
                        Box(Modifier.size(48.dp).clip(CircleShape).border(1.dp, VC.Muted.copy(alpha = if (can) 1f else 0.35f), CircleShape).clickable(enabled = can) { picked = g.step(to, up) }, contentAlignment = Alignment.Center) {
                            Text(t, style = ts(22.sp, 24.sp, color = VC.Text.copy(alpha = if (can) 1f else 0.35f)))
                        }
                    }
                    Round("−", false)
                    Text("$to%", style = ts(36.sp, 42.sp, FontWeight.Bold), textAlign = TextAlign.Center, modifier = Modifier.width(120.dp))
                    Round("+", true)
                }
                Text((g.soc?.let { "Nu $it%. " } ?: "") + "Laagst te kiezen: ${g.bottom}%.", style = ts(12.sp, 16.sp, color = VC.Muted), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                g.soc?.takeIf { it > to }?.let { soc ->
                    Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(VC.BattFrame)) {
                        Box(Modifier.fillMaxHeight().weight(to.toFloat()).background(HOUSE)); Box(Modifier.fillMaxHeight().weight((soc - to).toFloat()).background(CAR))
                        if (soc < 100) Spacer(Modifier.weight(100f - soc))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        @Composable fun Key(c: Color, t: String, m: Modifier = Modifier) = Row(m, verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).background(c, CircleShape)); Text(" $t", style = ts(12.sp, 16.sp, color = VC.Muted)) }
                        Key(HOUSE, "blijft voor het huis", Modifier.weight(1f)); Key(CAR, "voor auto en huis")
                    }
                }
                Column {
                    @Composable fun Line(a: String, b: String) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Text(a, Modifier.weight(1f), style = ts(14.sp, 18.sp)); Text(b, style = ts(14.sp, 18.sp, FontWeight.SemiBold), modifier = Modifier.padding(start = 10.dp)) }
                        HorizontalDivider(color = VC.Border)
                    }
                    g.carKwh(to)?.let { Line("Voor de auto, ongeveer", "$it kWh") }
                    Line("Laadstroom nu, hooguit", if (g.amps >= 6) "${g.amps} A" else "wacht op het huis")
                    g.houseLeft(to)?.let { Line("Daarna heeft het huis nog ongeveer", it) }
                }
                Text("Vraagt het huis meer, dan laadt de auto vanzelf langzamer of wacht hij even. Komt het net terug, dan laadt hij daarop door tot hij vol is.", style = ts(12.sp, 16.sp, color = VC.Muted))
            }
        },
        confirmButton = { Button({ onStart(to) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFA030), contentColor = Color.Black)) { Text("Laden tot $to%") } },
        dismissButton = { TextButton(onClose) { Text("Annuleren") } },
    )
}
