package com.victronapp.ui

import com.victronapp.victron.BackupPlace
import com.victronapp.victron.Backup
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.data.ConfigTransfer
import com.victronapp.victron.RessLink
import com.victronapp.victron.RessTransfer
import com.victronapp.ui.theme.VC
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Pincode van de beheerder voor opdrachten die de Cerbo controleert. Die staat na het inloggen in het geheugen; alleen na een vingerafdruk of
 * een afgekeurde pincode vraagt de app erom ([ask]).
 */
class AdminGate(private val app: VictronApp) {
    var ask by mutableStateOf(app.sessions.adminPin() == null && !app.repo.isDemo)
        private set
    var pin by mutableStateOf("")
    val label: String? get() = if (ask) "Jouw pincode (Beheerder)" else null
    val name: String? get() = app.sessions.elevatedBy?.first ?: app.sessions.session.value?.account?.name

    fun reset() { pin = ""; ask = app.sessions.adminPin() == null && !app.repo.isDemo }

    /** Naam en pincode; een ingevulde pincode blijft bewaard tot vergrendelen of afmelden. De Cerbo controleert hem. */
    fun by(): Pair<String, String>? {
        if (app.repo.isDemo) return "Demo" to ""
        if (ask) {
            val n = name ?: return null
            if (pin.length !in 4..8) return null
            if (app.sessions.elevatedBy != null) app.sessions.updateElevated(n, pin) else app.sessions.cerboPin = pin
            pin = ""; ask = false
        }
        return app.sessions.adminPin()
    }

    /** Een afgekeurde pincode nooit nog eens vanzelf sturen: na 5 keer fout blokkeert RESS het account. */
    fun rejected() { if (app.sessions.elevatedBy == null) app.sessions.cerboPin = null; pin = ""; ask = true }
}

private val backupTime = java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm")
internal fun backupDate(ms: Long?, name: String): String = ms?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).format(backupTime) } ?: name
internal fun mbText(v: Double?): String = when {
    v == null -> "-"
    v >= 1000 -> String.format(java.util.Locale("nl", "NL"), "%.1f GB", v / 1000)
    v >= 10 -> "${Math.round(v)} MB"
    else -> String.format(java.util.Locale("nl", "NL"), "%.1f MB", v)
}

/** Instellingen → Backup: maken, bewaren en terugzetten, met hetzelfde bestand als het dashboard van RESS. De Cerbo versleutelt het met de pincode van de beheerder. */
@Composable
fun BackupSection(app: VictronApp) = SectionCard("Backup") { BackupBlock(app) }

/** Op de telefoon, als keuze naast de plekken van de Cerbo. */
private const val PHONE = "telefoon"

@Composable
private fun BackupBlock(app: VictronApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val transfer = app.ress.transfer
    val data by app.ress.data.collectAsState()
    val gate = remember { AdminGate(app) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf<Step?>(null) }

    // Backups op de Cerbo, een stick of een kaart (vanaf RESS build 73)
    val stores = data.status?.knowsBackups == true
    val blocked = data.status?.backupBlocked == true
    var places by remember { mutableStateOf<List<BackupPlace>?>(null) }
    var target by remember { mutableStateOf(PHONE) }
    var item by remember { mutableStateOf<Pair<BackupPlace, Backup>?>(null) }

    var export by remember { mutableStateOf<RessTransfer.Export?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    var made by remember { mutableStateOf<Pair<BackupPlace, Backup>?>(null) }
    var file by remember { mutableStateOf<JSONObject?>(null) }
    var opened by remember { mutableStateOf<RessTransfer.Opened?>(null) }
    var withAccount by remember { mutableStateOf(true) }

    /** Pincode van het bestand. */
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun close() { step = null; export = null; saved = null; made = null; file = null; item = null; opened = null; pin = ""; error = null }

    fun failed(f: RessTransfer.Failure) {
        error = f.text; pin = ""
        when (f.why) {
            RessTransfer.Why.ADMIN_PIN -> gate.rejected()
            RessTransfer.Why.FILE_PIN -> step = Step.FILE_PIN
            RessTransfer.Why.OTHER -> {}
        }
        if (step == Step.SURE) step = Step.CHECK
        if (step == null) message = (f.text ?: "Onjuiste pincode") to false
    }

    fun <T> go(call: suspend (Pair<String, String>) -> RessTransfer.Result<T>, done: (T) -> Unit) {
        val by = gate.by() ?: return
        busy = true; error = null
        scope.launch {
            when (val r = call(by)) { is RessTransfer.Result.Ok -> done(r.value); is RessTransfer.Result.No -> failed(r.failure) }
            busy = false
        }
    }

    fun load() = go({ transfer.places(it) }) { places = it; if (step == Step.UNLOCK) close() }
    val live = app.ress.link(System.currentTimeMillis()) == RessLink.LIVE
    LaunchedEffect(stores, blocked, live) { if (stores && !blocked && live && places == null && !busy && step == null && !gate.ask) load() }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val e = export
        if (uri == null || e == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(e.bytes) } ?: throw java.io.IOException("kan het bestand niet schrijven")
                }
            }.onSuccess { saved = made?.let { "De backup staat op ${it.first.where} en op de telefoon: ${e.name}" } ?: "Opgeslagen op de telefoon: ${e.name}"; made = null; step = Step.SAVED }.onFailure { error = "Opslaan mislukt: ${it.message}" }
        }
    }

    fun doMake() {
        if (target == PHONE) go({ transfer.export(it, app.repo.config.value) }) { export = it; save.launch(it.name) }
        else go({ transfer.make(it, target, app.repo.config.value) }) { l ->
            places = l
            val p = l.firstOrNull { it.id == target }
            // De nieuwste is de backup die net gemaakt is: die kan ook naar de telefoon
            made = p?.backups?.maxByOrNull { it.madeAt ?: 0 }?.let { p to it }
            saved = "De backup staat op ${p?.where ?: "de Cerbo"}."; step = Step.SAVED
        }
    }

    fun doOpen(filePin: String?) {
        val f = file; val i = item
        go({ by -> if (f != null) transfer.open(by, f, filePin) else transfer.openStored(by, i!!.first.id, i.second.name, filePin) }) {
            opened = it; withAccount = it.account != null; pin = ""; step = Step.CHECK
        }
    }

    fun startOpen() { step = Step.OPEN; if (!gate.ask) doOpen(null) }

    fun doApply() {
        val o = opened ?: return
        val cerboId = com.victronapp.data.ConfigRepository.CERBO
        go({ by -> app.ownPin(app.repo.config.value.accounts.map { it.id.removePrefix(cerboId) }) { transfer.apply(by, o, withAccount).also { r ->
            // De pincode van de beheerder uit het bestand geldt nu ook voor wie zo heet
            val name = (r as? RessTransfer.Result.Ok)?.value?.account
            val at = (r as? RessTransfer.Result.Ok)?.value?.at
            if (name != null && o.typedPin != null && name.equals(by.first, ignoreCase = true)) {
                if (app.sessions.elevatedBy != null) app.sessions.updateElevated(name, o.typedPin)
                else { app.sessions.session.value?.account?.let { app.repo.setPin(it, o.typedPin, at) }; app.sessions.cerboPin = o.typedPin; app.sessions.refreshAccount() }
            } else if (name != null) app.repo.config.value.accounts.find { it.name.equals(name, ignoreCase = true) && name.equals(by.first, ignoreCase = true) }
                ?.let { app.repo.replaceAccount(it.copy(pinAt = at)); app.sessions.refreshAccount() }
        } } }) { r ->
            val own = o.app?.let { ConfigTransfer.changes(app.repo.config.value, it).size } ?: 0
            if (own > 0) { app.repo.update { ConfigTransfer.merge(it, o.app!!) }; app.connection.reconnect() }
            val n = r.count + own
            val text = "Teruggezet: $n ${if (n == 1) "instelling" else "instellingen"} gewijzigd."
            message = text to true
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            close()
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val f = transfer.read(runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull())
        if (f == null) message = "Dit is geen backup van RESS." to false else { file = f; startOpen() }
    }
    /** Een bestand van de telefoon op de Cerbo zetten, zonder het terug te zetten. */
    val add = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val f = transfer.read(runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull())
        if (f == null) message = "Dit is geen backup van RESS." to false
        else go({ transfer.add(it, f) }) { places = it; message = "De backup staat op de Cerbo." to true }
    }

    // Op een nieuwe telefoon al vóór het inloggen gekozen: nu verder, zodra RESS antwoordt
    LaunchedEffect(app.pendingImport) {
        val f = app.pendingImport ?: return@LaunchedEffect
        withTimeoutOrNull(10_000) { while (app.ress.link(System.currentTimeMillis()) != RessLink.LIVE) delay(250) }
        app.pendingImport = null
        file = f; gate.reset(); startOpen()
    }

    fun start(demo: Boolean = false, action: () -> Unit) {
        message = if (app.repo.isDemo && !demo) "Niet beschikbaar in Demo" to false else null
        if (!app.repo.isDemo || demo) { close(); gate.reset(); action() }
    }

    Text("Alle instellingen in één bestand, versleuteld met de pincode van de beheerder. Het is hetzelfde bestand als van het dashboard.", style = ts(13.sp, 18.sp))
    ModuleLine(app)
    message?.let { (t, ok) -> Text(t, style = ts(12.sp, 16.sp, FontWeight.SemiBold, if (ok) VC.Green else VC.Sun), modifier = Modifier.padding(top = 4.dp)) }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { start(demo = true) { target = if (stores && !blocked) BackupPlace.CERBO else PHONE; step = Step.MAKE } }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Backup maken") }
        // Een .json-bestand heeft niet op elke telefoon hetzelfde type: alles tonen en de inhoud controleren
        OutlinedButton(onClick = { start { open.launch(arrayOf("*/*")) } }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Importeren") }
    }
    Text("Importeren: een backup van deze telefoon terugzetten.", style = ts(11.sp, 15.sp, color = VC.Muted), modifier = Modifier.padding(top = 4.dp))
    if (stores) {
        val list = places
        when {
            blocked -> Text("De toegangsmodule op de Cerbo is te oud voor backups op de Cerbo, een USB-stick of een SD-kaart. Werk hem eerst bij.", style = ts(13.sp, 18.sp, color = VC.Sun), modifier = Modifier.padding(top = 8.dp))
            list == null -> if (busy && step == null) Text("Backups ophalen…", style = ts(13.sp, 18.sp, color = VC.Muted), modifier = Modifier.padding(top = 10.dp))
                else TextButton({ start { if (gate.ask) step = Step.UNLOCK else load() } }, enabled = live && !busy) { Text("Backups op de Cerbo, USB en SD-kaart tonen") }
            else -> {
                list.forEach { p -> PlaceList(p, !busy) { b -> start(demo = true) { item = p to b; step = Step.ITEM } } }
                TextButton({ start { add.launch(arrayOf("*/*")) } }, enabled = !busy) { Text("Backup van de telefoon op de Cerbo zetten") }
            }
        }
    }

    when (step) {
        Step.MAKE -> TransferDialog(
            "Backup maken", busy, "De Cerbo maakt de backup…", error, gate.label, gate.pin, { gate.pin = it; error = null }, if (target == PHONE) "Opslaan op de telefoon" else "Maken op ${places?.firstOrNull { it.id == target }?.where ?: "de Cerbo"}", onGo = { doMake() }, onDismiss = { close() },
        ) {
            val list = places
            Text("Waar komt de backup?", style = ts(14.sp, 19.sp, FontWeight.SemiBold))
            Column {
                @Composable fun Place(id: String, label: String, sub: String, can: Boolean = true) =
                    Row(Modifier.fillMaxWidth().clickable(enabled = can && !busy) { target = id; error = null }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(target == id, null, enabled = can, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp))
                        Column { Text(label, style = ts(14.sp, 18.sp, color = if (can) VC.Text else VC.Muted)); Text(sub, style = ts(11.sp, 15.sp, color = VC.Muted)) }
                    }
                if (stores && !blocked) {
                    if (list == null) Place(BackupPlace.CERBO, "Cerbo", "op de Cerbo zelf, hooguit ${BackupPlace.MAX} backups")
                    else list.forEach { Place(it.id, it.label, it.room, it.writable) }
                }
                Place(PHONE, "Deze telefoon", "je kiest zelf de map")
                if (stores && !blocked && list == null) TextButton({ load() }, enabled = live && !busy && (!gate.ask || gate.pin.length in 4..8)) { Text("Ook USB-stick en SD-kaart tonen") }
                if (!stores) Text("Kiezen voor de Cerbo, een USB-stick of een SD-kaart kan vanaf RESS build 73.", style = ts(11.sp, 15.sp, color = VC.Muted))
                else if (blocked) Text("De toegangsmodule op de Cerbo is te oud voor een backup op de Cerbo zelf, een USB-stick of een SD-kaart.", style = ts(11.sp, 15.sp, color = VC.Sun))
            }
            Text("De backup wordt versleuteld met ${app.sessions.elevatedBy?.first?.let { "de pincode van $it" } ?: "jouw pincode"}. Onthoud die: bij terugzetten met een andere pincode vraagt RESS erom.", style = ts(13.sp, 18.sp))
            Text("Dit gaat mee", style = ts(14.sp, 19.sp, FontWeight.SemiBold))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Check(true, "RESS: alle instellingen, VRM-token, API-keys, Authenticator-codes en je eigen account")
                Check(true, "App: VPN, VRM, app-opties, tegels en widget (het dashboard slaat dit over)")
                Check(false, "Statistieken, andere accounts en een lopende laadsessie")
            }
            Text("Deel een backup niet: er staan sleutels in.", style = ts(13.sp, 18.sp, color = VC.Sun))
        }
        Step.SAVED -> TransferDialog("Backup maken", busy, "Backup ophalen…", error, gate.label, gate.pin, { gate.pin = it; error = null }, null, {}, onDismiss = { close() }) {
            Text(saved.orEmpty(), style = ts(14.sp, 19.sp, FontWeight.SemiBold, VC.Green))
            made?.let { (p, b) ->
                Text(b.name, style = ts(11.sp, 15.sp, color = VC.Muted))
                OutlinedButton({ go({ transfer.fetch(it, p.id, b.name) }) { export = it; save.launch(it.name) } }, enabled = !busy && (!gate.ask || gate.pin.length in 4..8), modifier = Modifier.fillMaxWidth()) { Text("Ook opslaan op de telefoon") }
            }
        }
        Step.UNLOCK -> TransferDialog(
            "Backups bekijken", busy, "Backups ophalen…", error, gate.label, gate.pin, { gate.pin = it; error = null }, "Tonen", onGo = { load() }, onDismiss = { close() },
        ) { Text("RESS vraagt hiervoor je pincode.", style = ts(14.sp, 19.sp)) }
        Step.ITEM -> item?.let { (p, b) ->
            TransferDialog("Backup van ${backupDate(b.madeAt, b.name)}", busy, "Bezig…", error, gate.label, gate.pin, { gate.pin = it; error = null }, null, {}, onDismiss = { close() }) {
                Text("Staat op ${p.where}." + listOfNotNull(b.build.ifBlank { null }, b.by?.let { "door $it" }).joinToString(", ").let { if (it.isEmpty()) "" else "\n" + it.replaceFirstChar { c -> c.uppercase() } + "." }, style = ts(13.sp, 18.sp))
                Text(b.name, style = ts(11.sp, 15.sp, color = VC.Muted))
                val can = !busy && (!gate.ask || gate.pin.length in 4..8)
                fun act(text: String, enabled: Boolean = true, demo: Boolean = true, run: () -> Unit): @Composable () -> Unit = {
                    OutlinedButton({ if (app.repo.isDemo && !demo) error = "Niet beschikbaar in Demo" else run() }, enabled = can && enabled, modifier = Modifier.fillMaxWidth()) { Text(text) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    act("Terugzetten", demo = false) { step = Step.OPEN; doOpen(null) }()
                    act("Opslaan op de telefoon", demo = false) { go({ transfer.fetch(it, p.id, b.name) }) { export = it; save.launch(it.name) } }()
                    // RESS kopieert van of naar de Cerbo
                    places.orEmpty().filter { it.id != p.id && (p.id == BackupPlace.CERBO || it.id == BackupPlace.CERBO) }.forEach { t ->
                        act(if (t.writable) "Kopiëren naar ${t.where}" else "${t.label}: niet te beschrijven", enabled = t.writable) {
                            go({ transfer.copy(it, p.id, t.id, b.name) }) { places = it; message = "De backup staat nu ook op ${t.where}." to true; close() }
                        }()
                    }
                    TextButton({ gate.by(); step = Step.WIPE }, enabled = can && p.writable, modifier = Modifier.fillMaxWidth()) { Text("Wissen", color = if (can && p.writable) VC.Red else VC.Muted) }
                }
            }
        }
        Step.WIPE -> item?.let { (p, b) ->
            TransferDialog("Backup wissen?", busy, "Wissen…", error, gate.label, gate.pin, { gate.pin = it; error = null }, "Wissen", onGo = {
                go({ transfer.wipe(it, p.id, b.name) }) { places = it; message = "De backup is gewist." to true; close() }
            }, onDismiss = { close() }) { Text("De backup van ${backupDate(b.madeAt, b.name)} op ${p.where} wordt gewist. Dit kan niet ongedaan worden gemaakt.", style = ts(14.sp, 19.sp)) }
        }
        Step.OPEN -> TransferDialog(
            "Backup terugzetten", busy, "Backup openen…", error, gate.label, gate.pin, { gate.pin = it; error = null }, "Openen", onGo = { doOpen(null) }, onDismiss = { close() },
        ) { if (gate.ask) Text("RESS vraagt hiervoor je pincode.", style = ts(14.sp, 19.sp)) }
        Step.FILE_PIN -> TransferDialog(
            "Backup terugzetten", busy, "Backup openen…", error, "Pincode van de backup", pin, { pin = it; error = null }, "Openen", onGo = { doOpen(pin) }, onDismiss = { close() },
        ) { Text("Deze backup is met een andere pincode gemaakt. Vul de pincode in waarmee hij is gemaakt.", style = ts(14.sp, 19.sp)) }
        Step.CHECK -> opened?.let { o ->
            val own = remember(o) { o.app?.let { ConfigTransfer.changes(app.repo.config.value, it) }.orEmpty() }
            TransferDialog(
                "Backup terugzetten", busy, "Overnemen…", error, gate.label, gate.pin, { gate.pin = it; error = null },
                "Overnemen".takeIf { o.ress.isNotEmpty() || own.isNotEmpty() || withAccount && o.accountRows?.isEmpty() != true }, onGo = { gate.by(); error = null; step = Step.SURE }, onDismiss = { close() },
            ) { FileContent(o, own, gate.name, withAccount) { withAccount = it } }
        }
        Step.SURE -> opened?.let { o ->
            val own = remember(o) { o.app?.let { ConfigTransfer.changes(app.repo.config.value, it).size } ?: 0 }
            SureDialog(o.ress.size + own, o.account?.takeIf { withAccount && o.accountRows?.isEmpty() != true }, busy, onGo = { doApply() }, onDismiss = { step = Step.CHECK })
        }
        null -> {}
    }
}

internal val BackupPlace.where: String get() = when (kind) { "usb" -> "de USB-stick"; "sd" -> "de SD-kaart"; else -> "de Cerbo" }
private val BackupPlace.room: String get() = if (!writable) reason ?: "niet te beschrijven" else if (id == BackupPlace.CERBO) "${backups.size} van ${BackupPlace.MAX}" else "${mbText(freeMb)} vrij"

/** De backups op één plek; tik op een backup voor terugzetten, kopiëren, opslaan of wissen. */
@Composable
private fun PlaceList(p: BackupPlace, enabled: Boolean, onPick: (Backup) -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Text(p.label, Modifier.weight(1f), style = ts(14.sp, 18.sp, FontWeight.SemiBold))
        Text(p.room, style = ts(12.sp, 18.sp, color = if (p.writable) VC.Muted else VC.Sun))
    }
    if (p.backups.isEmpty()) Text("Nog geen backups.", style = ts(12.sp, 16.sp, color = VC.Muted))
    p.backups.forEach { b ->
        Row(
            Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(RoundedCornerShape(10.dp)).background(VC.Bg).clickable(enabled = enabled) { onPick(b) }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(backupDate(b.madeAt, b.name), style = ts(14.sp, 18.sp, FontWeight.SemiBold))
                Text(listOfNotNull(b.build.substringBefore(" · ").ifBlank { null }, b.by?.let { "door $it" }).joinToString(" · "), style = ts(11.sp, 15.sp, color = VC.Muted))
            }
            Text("›", style = ts(18.sp, 20.sp, color = VC.Muted))
        }
    }
}

private enum class Step { MAKE, SAVED, UNLOCK, ITEM, WIPE, OPEN, FILE_PIN, CHECK, SURE }

/** Laatste vraag voor het overnemen, zoals op het dashboard. [count]: aantal wijzigingen, [account]: de beheerder die meekomt. */
@Composable
internal fun SureDialog(count: Int, account: String?, busy: Boolean, onGo: () -> Unit, onDismiss: () -> Unit) = TransferDialog(
    "Ben je zeker?", busy, "Overnemen…", null, null, "", {}, "Doorgaan", onGo, onDismiss,
) {
    val what = listOfNotNull(
        when (count) { 0 -> null; 1 -> "1 instelling"; else -> "$count instellingen" },
        account?.let { "het account van $it" },
    ).joinToString(" en ")
    Text("Dit neemt $what over uit de backup. De waarden van nu worden overschreven.", style = ts(14.sp, 19.sp))
    Text("Er verandert pas iets als je op Doorgaan tikt.", style = ts(13.sp, 18.sp, color = VC.Muted))
}

/** Venster voor backups, met een pincodeveld als [pinLabel] er is. [go] = null: alleen Sluiten. */
@Composable
internal fun TransferDialog(
    title: String, busy: Boolean, busyText: String, error: String?, pinLabel: String?, pin: String, onPin: (String) -> Unit,
    go: String?, onGo: () -> Unit, onDismiss: () -> Unit, cancel: String = "Annuleren", content: @Composable ColumnScope.() -> Unit,
) = AlertDialog(
    onDismissRequest = { if (!busy) onDismiss() },
    title = { Text(title) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
            if (pinLabel != null) PinField(pin, onPin, label = pinLabel)
            error?.let { Text(it, style = ts(13.sp, 18.sp, color = VC.Red)) }
            if (busy) Text(busyText, style = ts(13.sp, 18.sp, color = VC.Muted))
        }
    },
    confirmButton = {
        if (go == null) TextButton(onDismiss) { Text("Sluiten") }
        else TextButton(onGo, enabled = !busy && (pinLabel == null || pin.length in 4..8)) { Text(go) }
    },
    dismissButton = if (go == null) null else ({ TextButton(onDismiss, enabled = !busy) { Text(cancel) } }),
)

/** Wat er in het bestand staat en wat er wijzigt, zoals op het dashboard. [emptyCerbo]: er is nog geen beheerder, dus het account komt altijd mee. */
@Composable
internal fun FileContent(
    o: RessTransfer.Opened, own: List<ConfigTransfer.Change>, me: String?, withAccount: Boolean, emptyCerbo: Boolean = false, onAccount: (Boolean) -> Unit,
) {
    Text(
        if (o.typedPin != null) "De backup is geopend met de ingevulde pincode." else "Jouw pincode past op deze backup. Hij is vanzelf geopend.",
        style = ts(14.sp, 19.sp, color = VC.Green),
    )
    val made = o.madeAt?.let {
        runCatching {
            java.time.Instant.parse(it).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"))
        }.getOrNull()
    }
    Text(
        listOfNotNull(made?.let { "Gemaakt op $it" }, o.account?.let { "door $it (Beheerder)" }).joinToString(" ") + if (o.build.isBlank()) "" else "\n${o.build}",
        style = ts(12.sp, 17.sp, color = VC.Muted),
    )
    Text(
        if (o.app != null) "Ook de instellingen van de app zitten erin." else if (o.hasApp) "De instellingen van de app in deze backup zijn niet te lezen en blijven zoals ze nu zijn."
        else "Er zitten geen instellingen van de app in, want hij is niet met de app gemaakt. De app blijft zoals hij nu is.",
        style = ts(12.sp, 17.sp, color = VC.Muted),
    )
    val account = o.accountRows.orEmpty().takeIf { withAccount }.orEmpty()
    val none = o.ress.isEmpty() && own.isEmpty()
    if (none && account.isEmpty()) Text("Geen verschillen: alle instellingen zijn al gelijk.", style = ts(14.sp, 19.sp))
    listOf("Dit wijzigt in RESS" to o.ress, "Dit wijzigt bij het account en Toegang" to account, "Dit wijzigt in de app" to own).forEach { (title, rows) ->
        if (rows.isNotEmpty()) {
            Text(title, style = ts(14.sp, 19.sp, FontWeight.SemiBold))
            ChangeRow("Instelling", "Nu", "Wordt", header = true)
            rows.forEach { ChangeRow(it.label, it.now, it.new) }
        }
    }
    if (emptyCerbo) { if (o.account != null) Text("${o.account} wordt de Beheerder van deze Cerbo, met de pincode uit de backup.", style = ts(13.sp, 18.sp)) }
    else if (o.account != null && o.accountRows?.isEmpty() != true) Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(withAccount, onAccount)
        Text("Ook het account van de Beheerder en de Authenticator-codes overnemen", style = ts(13.sp, 18.sp))
    }
    // Opende je eigen pincode het bestand en is het je eigen account, dan verandert er aan dat account niets
    if (!emptyCerbo && o.accountExists && withAccount && o.accountRows?.isEmpty() != true && (o.typedPin != null || !o.account.equals(me, ignoreCase = true))) Text(
        "${o.account} bestaat al op de Cerbo. Dat account krijgt de pincode uit de backup en wordt Beheerder.", style = ts(13.sp, 18.sp, color = VC.Sun),
    )
    if (!none || withAccount && o.accountRows?.isEmpty() != true) Text("Er verandert nog niets. Na Overnemen vraagt de app of je zeker bent.", style = ts(13.sp, 18.sp, color = VC.Muted))
}

@Composable
private fun ChangeRow(label: String, now: String, new: String, header: Boolean = false) = Row(
    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    val muted = ts(12.sp, 16.sp, color = VC.Muted)
    Text(label, Modifier.weight(1f), style = if (header) muted else ts(12.sp, 16.sp))
    Text(now, Modifier.weight(1.05f), style = muted)
    Text(new, Modifier.weight(1.05f), style = if (header) muted else ts(12.sp, 16.sp, FontWeight.SemiBold, VC.Green))
}

@Composable
private fun Check(ok: Boolean, text: String) {
    Row {
        Text(if (ok) "✓" else "✕", style = ts(12.sp, 17.sp, FontWeight.Bold, if (ok) VC.Green else VC.Red), modifier = Modifier.width(16.dp))
        Text(text, style = ts(12.sp, 17.sp))
    }
}
