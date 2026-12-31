package com.victronapp.ui

import com.victronapp.victron.BackupPlace
import com.victronapp.victron.Backup
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.data.AppConfig
import com.victronapp.data.ConfigRepository
import com.victronapp.data.ConfigTransfer
import com.victronapp.data.LoginConnection
import com.victronapp.data.Role
import com.victronapp.ui.theme.VC
import com.victronapp.victron.ConnState
import com.victronapp.victron.RessLink
import com.victronapp.victron.RessTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Heeft er op deze telefoon nog nooit iemand ingelogd? Alleen dan kan importeren zonder inloggen. */
fun AppConfig.isNewPhone() = accounts.none { it.id.startsWith(ConfigRepository.CERBO) }

/** Foute pincodes bij een bestand zonder dat de Cerbo meekijkt: 5 keer fout = 15 minuten wachten, net als RESS. */
private object FilePinGuard {
    private var failures = 0
    private var until = 0L

    fun blocked(): String? = (until - SystemClock.elapsedRealtime()).takeIf { it > 0 }?.let { "Te vaak een onjuiste pincode. Wacht nog ${(it + 59_999) / 60_000} min." }
    fun good() { failures = 0 }
    fun wrong(): String {
        if (++failures >= 5) { failures = 0; until = SystemClock.elapsedRealtime() + 15 * 60_000L; return blocked()!! }
        val left = 5 - failures
        return "De pincode past niet bij deze backup. Nog $left ${if (left == 1) "poging" else "pogingen"}, daarna 15 minuten wachten."
    }
}

/** Is RESS bereikbaar en is er op de Cerbo nog geen beheerder? Dan kan niemand inloggen en mag een bestand er zonder beheerder in. */
@Composable
private fun emptyCerbo(app: VictronApp): Boolean {
    val data by app.ress.data.collectAsState()
    val live by app.cerbo.liveList.collectAsState()
    if (data.status == null || app.ress.link(System.currentTimeMillis()) != RessLink.LIVE) return false
    val setup = app.ress.off()?.setup
    return if (setup != null) setup.step == "beheerder" else live?.accounts?.none { it.active && it.role == Role.ADMIN } == true
}

private enum class FirstStep { PIN, CHECK, SURE }

/**
 * Nieuwe telefoon: op elk scherm vóór de eerste inlog een backup kunnen kiezen.
 * - Van de app: het app-deel (verbinding, VPN, VRM, opties, tegels en widget) komt er meteen in, zonder waarden in beeld.
 * - Van het dashboard: daar staat het adres van de Cerbo niet in en de Cerbo moet het lezen. Het wacht op de verbinding ([onNeedAddress]) en
 *   gaat verder zodra een beheerder inlogt.
 * Is de Cerbo nog leeg, dan kan ook een backup die al op de Cerbo, een stick of een kaart staat (vanaf RESS build 73). Dan gaan na de pincode van het bestand ook de instellingen van RESS en de beheerder erin, op elke telefoon.
 */
@Composable
fun FirstImport(app: VictronApp, modifier: Modifier = Modifier, onNeedAddress: () -> Unit = {}, onDone: () -> Unit = {}) {
    val config by app.repo.config.collectAsState()
    val empty = emptyCerbo(app)
    if (!config.isNewPhone() && !empty) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf<JSONObject?>(null) }
    /** Backup die al in de Cerbo zit: plek en naam. */
    var stored by remember { mutableStateOf<Pair<BackupPlace, Backup>?>(null) }
    var places by remember { mutableStateOf<List<BackupPlace>>(emptyList()) }
    var choose by remember { mutableStateOf(false) }
    val knows = app.ress.data.collectAsState().value.status?.let { it.knowsBackups && !it.backupBlocked } == true
    LaunchedEffect(empty, knows) { places = if (empty && knows) (app.ress.transfer.places(null) as? RessTransfer.Result.Ok)?.value.orEmpty() else emptyList() }
    var step by remember { mutableStateOf(FirstStep.PIN) }
    var opened by remember { mutableStateOf<RessTransfer.Opened?>(null) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun close() { file = null; stored = null; choose = false; opened = null; step = FirstStep.PIN; pin = ""; error = null }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val f = app.ress.transfer.read(runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull())
        when {
            f == null -> message = "Dit is geen backup van RESS."
            empty || f.has(ConfigTransfer.FIELD) -> file = f
            // Bestand van het dashboard: de Cerbo leest het, dus eerst verbinden en inloggen
            else -> { app.pendingImport = f; if (!LoginConnection.isKnown(config.connection)) onNeedAddress() }
        }
    }

    /** Lege Cerbo: die opent het bestand met de pincode ervan en laat zien wat er wijzigt. */
    fun openOnCerbo(f: JSONObject?, filePin: String) {
        file = f; busy = true; error = null
        scope.launch {
            val s = stored
            when (val r = if (f != null) app.ress.transfer.open(null, f, filePin) else if (s != null) app.ress.transfer.openStored(null, s.first.id, s.second.name, filePin) else return@launch) {
                is RessTransfer.Result.Ok -> { opened = r.value; step = FirstStep.CHECK }
                is RessTransfer.Result.No -> { step = FirstStep.PIN; error = r.failure.text ?: "De pincode past niet bij deze backup." }
            }
            pin = ""; busy = false
        }
    }

    /** Nieuwe telefoon met een bestand van de app: het app-deel op deze telefoon zetten. */
    fun openHere(f: JSONObject, filePin: String) {
        FilePinGuard.blocked()?.let { error = it; pin = ""; return }
        busy = true; error = null
        scope.launch {
            val found = withContext(Dispatchers.Default) { ConfigTransfer.open(f.optJSONObject(ConfigTransfer.FIELD), filePin) }
            busy = false; pin = ""
            if (found == null) { error = FilePinGuard.wrong(); return@launch }
            FilePinGuard.good()
            // Een verbinding die al werkt blijft staan; anders komt de hele verbinding uit het bestand
            val works = app.connection.state.value is ConnState.Connected && app.connection.mqtt.isLocal
            val old = app.repo.config.value.connection
            app.repo.update { ConfigTransfer.merge(it, found, allOfConnection = !works) }
            if (empty) { openOnCerbo(f, filePin); return@launch }
            if (!works && LoginConnection.isKnown(old) && old.localHost != found.connection.localHost) app.forgetCerbo()
            app.pendingEmpty = f to filePin
            app.connection.reconnect()
            Toast.makeText(context, "Teruggezet. Log nu in met je eigen account.", Toast.LENGTH_LONG).show()
            close(); onDone()
        }
    }

    fun applyOnCerbo() {
        val o = opened ?: return
        busy = true; error = null
        scope.launch {
            when (val r = app.ress.transfer.apply(null, o, withAccount = true)) {
                is RessTransfer.Result.Ok -> {
                    val n = r.value.count
                    // Een nieuwe telefoon krijgt ook het app-deel van een backup die in de Cerbo zat; de verbinding die nu werkt blijft
                    if (stored != null && config.isNewPhone()) o.app?.let { a -> app.repo.update { ConfigTransfer.merge(it, a) } }
                    val text = "Teruggezet: $n ${if (n == 1) "instelling" else "instellingen"} gewijzigd." + (r.value.account?.let { " Log nu in als $it." } ?: "")
                    Toast.makeText(context, text, Toast.LENGTH_LONG).show()
                    close(); onDone()
                }
                is RessTransfer.Result.No -> { step = FirstStep.CHECK; error = r.failure.text ?: "Overnemen is niet gelukt. Er is niets gewijzigd." }
            }
            busy = false
        }
    }

    // Eerder gekozen, en nu blijkt de Cerbo leeg: meteen verder. Is er wel een beheerder, dan heeft de Cerbo het bestand van de app niet nodig.
    val live by app.cerbo.liveList.collectAsState()
    LaunchedEffect(empty, live, app.pendingImport, app.pendingEmpty) {
        if (empty) {
            app.pendingEmpty?.let { (f, p) -> app.pendingEmpty = null; openOnCerbo(f, p) }
                ?: app.pendingImport?.let { f -> app.pendingImport = null; close(); file = f }
        } else if (live?.accounts?.any { it.active && it.role == Role.ADMIN } == true) app.pendingEmpty = null
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        OutlinedButton(
            onClick = { message = null; app.pendingImport = null; app.pendingEmpty = null; close(); open.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth(),
        ) { Text("Backup terugzetten") }
        val count = places.sumOf { it.backups.size }
        if (count > 0) OutlinedButton({ close(); choose = true }, modifier = Modifier.fillMaxWidth()) { Text("Backup in de Cerbo gebruiken ($count)") }
        val note = message ?: if (app.pendingImport == null) null
            else if (LoginConnection.isKnown(config.connection)) "Backup van het dashboard gekozen. Log in als beheerder, dan gaat het terugzetten verder."
            else "Backup van het dashboard gekozen. Het adres van de Cerbo staat daar niet in: vul dat eerst in. Log daarna in als beheerder, dan gaat het terugzetten verder."
        Text(
            note ?: "Gemaakt in de app of op het dashboard", textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall, color = if (note == null) MaterialTheme.colorScheme.onSurfaceVariant else VC.Text,
        )
    }
    if (choose) TransferDialog("Kies een backup", false, "", null, null, "", {}, null, {}, onDismiss = { choose = false }) {
        places.forEach { p -> p.backups.forEach { b ->
            OutlinedButton({ choose = false; stored = p to b }, modifier = Modifier.fillMaxWidth()) { Text("${backupDate(b.madeAt, b.name)} · ${p.label}") }
        } }
    }
    val f = file
    if (f == null && stored == null) return
    val o = opened
    if (o != null && step == FirstStep.CHECK) TransferDialog(
        "Backup terugzetten", busy, "Overnemen…", error, null, "", {}, "Overnemen", onGo = { error = null; step = FirstStep.SURE }, onDismiss = { close() },
    ) { FileContent(o, emptyList(), null, withAccount = true, emptyCerbo = true) {} }
    else if (o != null && step == FirstStep.SURE) SureDialog(o.ress.size, o.account, busy, onGo = { applyOnCerbo() }, onDismiss = { step = FirstStep.CHECK })
    else TransferDialog(
        "Backup terugzetten", busy, "Backup openen…", error, "Pincode van de backup", pin, { pin = it; error = null },
        "Openen", onGo = { if (f != null && f.has(ConfigTransfer.FIELD) && config.isNewPhone()) openHere(f, pin) else openOnCerbo(f, pin) }, onDismiss = { close() },
    ) {
        Text("Vul de pincode in waarmee de backup is gemaakt.", style = ts(14.sp, 19.sp))
        Text(
            if (empty) "Deze Cerbo is nog leeg. Je ziet eerst wat er wijzigt; daarna komen de instellingen van RESS en de Beheerder uit de backup erop. Zit er een SD-kaart met je geschiedenis in, dan zet je die na het inloggen terug bij Instellingen, SD-kaart."
            else "De verbinding, VPN, VRM, app-opties, tegels en widget komen dan op deze telefoon. De instellingen van RESS staan al op de Cerbo.",
            style = ts(13.sp, 18.sp, color = VC.Muted),
        )
    }
}
