package com.victronapp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.RessLink
import com.victronapp.victron.RestartStore.Step

internal const val NODE_RED = "Node-RED"

/** Instellingen, onder Profiel: Node-RED op de Cerbo herstarten. Alleen voor een beheerder en vanaf RESS build 82. */
@Composable
fun NodeRedSection(app: VictronApp) {
    val data by app.ress.data.collectAsState()
    if (data.status?.nodeRed == null) return
    val step by app.ress.restart.step.collectAsState()
    SectionCard(NODE_RED) {
        Column {
            Text("Reageert RESS niet goed meer, herstart dan Node-RED. RESS is dan ongeveer 1 tot 2 minuten weg. Je instellingen en gegevens blijven bewaard.", style = ts(13.sp, 18.sp, color = VC.Muted))
            val live = app.ress.link(System.currentTimeMillis()) == RessLink.LIVE
            val busy = step != null
            OutlinedButton(
                { app.restartOpen = true }, Modifier.fillMaxWidth().padding(top = 10.dp).height(44.dp), enabled = live || busy,
                shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, VC.Border),
            ) {
                if (step is Step.Busy) CircularProgressIndicator(Modifier.size(18.dp), color = VC.Blue, strokeWidth = 2.dp) else Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                Text(if (step is Step.Busy) "  Node-RED herstart…" else "  Herstarten", style = ts(14.sp, weight = FontWeight.SemiBold))
            }
            Text(
                if (live || busy) "Kan niet tijdens een leersessie van de accu. Antwoordt RESS helemaal niet meer, zet Node-RED dan in VRM of op de Cerbo zelf uit en weer aan."
                else "Dit kan nu niet, want RESS antwoordt niet of je bent niet thuis of via VPN verbonden. Zet Node-RED dan in VRM of op de Cerbo zelf uit en weer aan.",
                style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** Het venster bij het herstarten. Gaat het dicht terwijl Node-RED herstart, dan komt het met de uitkomst vanzelf terug. */
@Composable
fun RestartDialog(app: VictronApp) {
    val restart = app.ress.restart
    val step by restart.step.collectAsState()
    val gate = remember { AdminGate(app) }
    LaunchedEffect(app.restartOpen) { if (app.restartOpen && restart.step.value == null) { gate.reset(); if (!gate.ask) gate.by()?.let { restart.ask(it) } } }
    LaunchedEffect(step) {
        val s = step
        if (s is Step.Done || s is Step.Failed) app.restartOpen = true
        if (s is Step.Failed && s.admin) gate.rejected()
    }
    if (!app.restartOpen) return
    val close = { app.restartOpen = false; restart.clear() }
    val s = step
    val failed = s as? Step.Failed
    // Eerst de pincode, als de app die niet meer weet of als hij niet klopt
    if (s == null && gate.ask || failed?.admin == true) {
        TransferDialog(
            "Node-RED herstarten?", false, "", failed?.text, gate.label ?: "Jouw pincode (Beheerder)", gate.pin, { gate.pin = it }, "Doorgaan",
            { gate.by()?.let { restart.ask(it) } }, close,
        ) { Text("Bevestig met de pincode van de beheerder.", style = ts(14.sp, 20.sp)) }
        return
    }
    val title = when (s) {
        null, Step.Asking, is Step.Confirm -> "Node-RED herstarten?"
        is Step.Busy -> "Node-RED herstart"
        Step.Done -> "Node-RED is herstart"
        is Step.Failed -> "Herstarten is niet gelukt"
    }
    AlertDialog(
        onDismissRequest = close,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when (s) {
                    null, Step.Asking, is Step.Busy -> CircularProgressIndicator(Modifier.size(24.dp), color = VC.Blue, strokeWidth = 3.dp)
                    Step.Done -> Icon(Icons.Default.CheckCircle, null, tint = VC.Green)
                    is Step.Failed -> Icon(Icons.Default.Info, null, tint = VC.Sun)
                    is Step.Confirm -> {}
                }
                Text(title, style = ts(18.sp, 23.sp, FontWeight.SemiBold))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (s) {
                    null, Step.Asking -> Text("Wachten op antwoord van RESS…", style = ts(14.sp, 20.sp))
                    is Step.Confirm -> {
                        if (s.running.isNotEmpty()) Column(
                            Modifier.fillMaxWidth().background(VC.OrangeDim, RoundedCornerShape(12.dp)).border(1.dp, VC.Sun, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) { s.running.forEach { Text(it, style = ts(14.sp, 20.sp, FontWeight.SemiBold)) } }
                        Text("RESS is ongeveer 1 tot 2 minuten weg. Zo lang stuurt RESS de accu en de laadpaal niet aan.", style = ts(14.sp, 20.sp))
                        Text("Staat Toegang aan, dan moet iedereen daarna opnieuw inloggen op het dashboard.", style = ts(14.sp, 20.sp, color = VC.Muted))
                    }
                    is Step.Busy -> Text(
                        if (s.slow) "Dit duurt langer dan normaal. Kijk in VRM of op de Cerbo zelf of Node-RED aan staat."
                        else "Dit duurt ongeveer 1 tot 2 minuten. De app laat het weten zodra RESS weer antwoordt.", style = ts(14.sp, 20.sp),
                    )
                    Step.Done -> Text("RESS antwoordt weer en gaat verder met de planning.", style = ts(14.sp, 20.sp))
                    is Step.Failed -> Text(s.text, style = ts(14.sp, 20.sp))
                }
            }
        },
        dismissButton = if (s is Step.Confirm) ({ TextButton(close) { Text("Annuleren") } }) else null,
        confirmButton = {
            if (s is Step.Confirm) TextButton({ gate.by()?.let { restart.go(it) } ?: close() }) { Text("Herstarten", color = androidx.compose.ui.graphics.Color(0xFFF08A84)) }
            else TextButton(close) { Text("Sluiten") }
        },
    )
}
