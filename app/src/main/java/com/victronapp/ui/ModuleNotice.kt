package com.victronapp.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.RessData
import com.victronapp.victron.RessLink
import com.victronapp.victron.RessModule
import com.victronapp.victron.RessTransfer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** De nieuwere toegangsmodule, zolang RESS rechtstreeks bereikbaar is en opdrachten aanneemt. */
private fun newerModule(app: VictronApp, data: RessData): RessModule? {
    val now = System.currentTimeMillis()
    return data.status?.module?.takeIf { !app.repo.isDemo && app.ress.link(now) == RessLink.LIVE && app.ress.off(now) == null && app.ress.learning() == null }
}

/** Vanaf RESS build 82 kan de app Node-RED herstarten. */
private fun canRestart(data: RessData) = data.status?.nodeRed != null

/** Er staat een nieuwe toegangsmodule klaar: een beheerder krijgt vanzelf een melding en kan hem plaatsen, net als op het dashboard (RESS build 72). */
@Composable
fun ModuleUpdate(app: VictronApp, isAdmin: Boolean) {
    val data by app.ress.data.collectAsState()
    val m = newerModule(app, data)
    val scope = rememberCoroutineScope()
    val canRestart = canRestart(data)
    val blocked = data.status?.backupBlocked == true
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var askPin by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }

    fun open() { pin = ""; error = null; done = false; askPin = app.sessions.adminPin() == null; app.moduleOpen = true }
    LaunchedEffect(m?.newer, isAdmin) {
        if (m == null || !isAdmin || m.placed || app.moduleLater == m.newer || app.pendingImport != null) return@LaunchedEffect
        delay(1_500); open()
    }
    LaunchedEffect(app.moduleOpen) { if (app.moduleOpen && !busy) { pin = ""; error = null; askPin = app.sessions.adminPin() == null } }
    // Na afmelden of vergrendelen komt de melding bij de volgende aanmelding terug, zoals op het dashboard
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (app.sessions.session.value == null) { app.moduleLater = null; app.moduleOpen = false } } }
    if (!isAdmin || !app.moduleOpen) return
    // Draait de nieuwe module, dan is er niets meer te melden
    if (m == null && !busy && !done) { LaunchedEffect(Unit) { delay(1_000); app.moduleOpen = false }; return }
    val placed = done || m?.placed == true

    fun place() {
        val name = app.sessions.elevatedBy?.first ?: app.sessions.session.value?.account?.name ?: return
        val by = if (askPin) name to pin else app.sessions.adminPin() ?: return
        busy = true; error = null
        scope.launch {
            val f = app.ress.transfer.placeModule(by)
            busy = false; pin = ""
            if (f == null) done = true else { error = f.text; if (f.why == RessTransfer.Why.ADMIN_PIN) askPin = true }
        }
    }
    TransferDialog(
        "Nieuwe toegangsmodule", busy, "Module plaatsen…", error, if (askPin && !placed) "Jouw pincode (Beheerder)" else null, pin, { pin = it; error = null },
        "Installeren".takeIf { !placed }, onGo = { place() }, onDismiss = { app.moduleLater = m?.newer ?: app.moduleLater; app.moduleOpen = false }, cancel = "Later",
    ) {
        if (placed) {
            Text("De module staat klaar.", style = ts(14.sp, 19.sp, FontWeight.SemiBold, VC.Green))
            if (canRestart) {
                Text("Start Node-RED nu één keer opnieuw, dan gaat hij werken.", style = ts(14.sp, 19.sp, FontWeight.SemiBold))
                TextButton({ app.moduleOpen = false; app.restartOpen = true }) { Text("Node-RED herstarten") }
            } else {
                Text("Zet Node-RED op de GX één keer uit en weer aan.", style = ts(14.sp, 19.sp, FontWeight.SemiBold))
                Text("Op de GX: Instellingen, Integraties of Venus OS Large, Node-RED.", style = ts(14.sp, 19.sp))
            }
        } else {
            Text("Er staat een nieuwe toegangsmodule klaar: versie ${m?.newer}.", style = ts(14.sp, 19.sp, FontWeight.SemiBold))
            Text("Op deze Cerbo draait versie ${m?.version}. " + if (blocked) "Zolang de nieuwe versie niet is geplaatst, kun je geen backup maken of terugzetten." else "Backups en terugzetten werken nog gewoon.", style = ts(14.sp, 19.sp))
            Text("Bestaande bestanden krijgen eerst een back-up. Je accounts blijven staan.", style = ts(13.sp, 18.sp, color = VC.Muted))
        }
    }
}

/** Regel in Instellingen, Backup: blijft staan nadat de melding met Later is gesloten. */
@Composable
fun ModuleLine(app: VictronApp) {
    val data by app.ress.data.collectAsState()
    val m = newerModule(app, data) ?: return
    val canRestart = canRestart(data)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (m.placed) "Toegangsmodule ${m.newer} staat klaar. " + (if (canRestart) "Start Node-RED nog één keer opnieuw." else "Zet Node-RED op de GX nog een keer uit en aan.") else "Er staat een nieuwe toegangsmodule klaar: versie ${m.newer}.",
            Modifier.weight(1f), style = ts(13.sp, 18.sp, color = VC.Sun),
        )
        if (!m.placed) TextButton({ app.moduleOpen = true }) { Text("Bekijken") }
        else if (canRestart) TextButton({ app.restartOpen = true }) { Text("Herstarten") }
    }
}
