package com.victronapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Delete
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.updateAll
import com.victronapp.VictronApp
import com.victronapp.data.Account
import com.victronapp.victron.ConnectionManager
import com.victronapp.data.Role
import com.victronapp.data.WidgetAction
import com.victronapp.widget.VictronWidget
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun SettingsScreen(app: VictronApp, biometric: Biometric) {
    val session by app.sessions.session.collectAsState()
    val config by app.repo.config.collectAsState()
    val s = session ?: return
    val me = config.accounts.find { it.id == s.account.id } ?: s.account

    // Alles ingeklapt; één blok openen sluit de andere
    var open by remember { mutableStateOf(app.openSection?.takeIf { it != LOGBOOK }) }
    androidx.compose.runtime.LaunchedEffect(app.openSection) { app.openSection?.takeIf { it != LOGBOOK }?.let { open = it; app.openSection = null } }
    val scroll = rememberScrollState()
    val positions = remember { mutableMapOf<String, Float>() }
    // Een geopend blok schuift naar boven (na het inklappen van het vorige blok)
    androidx.compose.runtime.LaunchedEffect(open) {
        val t = open ?: return@LaunchedEffect
        kotlinx.coroutines.delay(320)
        positions[t]?.let { scroll.animateScrollTo(it.toInt()) }
    }
    val acc = Accordion(open, { t -> open = if (open == t) null else t }, positions, mapOf(
        "Verbinding" to "Lokaal, VRM en Portal ID",
        "Accounts" to "Gebruikers op de Cerbo",
        "App-opties" to "Vergrendelen, vingerafdruk/gezicht, bevestigen",
        "Dashboard-tegels" to "Kiezen en volgorde",
        "Widget" to "Laadpaal en Accu 2x2",
        "Backup" to "Maken, bewaren en terugzetten",
        "SD-kaart" to "Kopie, logboek en afmelden",
        "App resetten" to "Alle instellingen wissen",
        NODE_RED to "Als RESS niet goed meer reageert",
        "Profiel" to "${me.name} · ${me.role.label}",
    ))

    androidx.compose.runtime.CompositionLocalProvider(LocalAccordion provides acc) {
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (s.isAdmin) {
            ConnectionSection(app)
            AccountsSection(app)
            OptionsSection(app)
            TilesSection(app)
            WidgetSection(app)
            BackupSection(app)
            SdCardSection(app)
            ResetSection(app)
        }

        ProfileSection(app, biometric)
        if (s.isAdmin) NodeRedSection(app)

        LockAndBuild(app)
        // Extra ruimte zodat ook het onderste blok helemaal naar boven kan schuiven
        Spacer(Modifier.height(if (open != null) 560.dp else 16.dp))
    }
    }
}

/** Versienaam en buildnummer van de app, zoals "RESS-app Pre-release 1.0.0 · Build 90". De naam komt uit tools/versie.txt. */
internal const val APP_BUILD = "RESS-app ${com.victronapp.BuildConfig.VERSION_NAME} · Build ${com.victronapp.BuildConfig.VERSION_CODE}"

/**
 * De build van RESS op de Cerbo, zoals die naast de build van de app staat. Zonder verbinding met de Cerbo die van de laatste verbinding;
 * onbekend als er nog geen verbinding was of als een oudere RESS zijn build niet meldt.
 */
@Composable
internal fun ressBuild(app: VictronApp): String {
    val data by app.ress.data.collectAsState()
    app.connection.state.collectAsState().value
    val build = data.status?.build ?: return "RESS build onbekend"
    val live = app.ress.link(System.currentTimeMillis()) == com.victronapp.victron.RessLink.LIVE
    return "RESS " + (data.status?.version?.let { "$it · Build " } ?: "build ") + build + if (live) "" else " (laatste verbinding)"
}

/** Onderaan Instellingen (ESS en RESS): de handleiding, Vergrendelen, Afmelden en build/release. */
@Composable
fun LockAndBuild(app: VictronApp) {
    OutlinedButton(onClick = { app.manual = MANUAL_ALL }, modifier = Modifier.fillMaxWidth()) { Text("Handleiding") }
    OutlinedButton(onClick = { app.sessions.lock() }, modifier = Modifier.fillMaxWidth()) { Text("Vergrendelen") }
    // Afmelden (was: Wissel accounttype): terug naar het inlogscherm met alle namen
    LogoutButton(app)
    var licenses by remember { mutableStateOf(false) }
    TextButton(onClick = { licenses = true }, modifier = Modifier.fillMaxWidth()) { Text("Licenties") }
    if (licenses) LicensesDialog { licenses = false }
    Text(
        "$APP_BUILD · ${com.victronapp.BuildConfig.RELEASE_DATE}\n${ressBuild(app)}\nRoboSoftNL 2026 ©\nRESS is geen product van Victron Energy",
        style = ts(11.sp, 16.sp, color = com.victronapp.ui.theme.VC.Muted),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/**
 * Afmelden. Kort tikken meldt af. Een gebruiker zonder adminrechten kan de knop 5 seconden vasthouden: na 3 seconden loopt dezelfde ring
 * als bij vergrendelen vol, daarna vraagt de app de admin-pincode. Eerder loslaten doet niets. Met tijdelijke adminrechten: Admin afmelden.
 */
@Composable
private fun LogoutButton(app: VictronApp) {
    val s = app.sessions.session.collectAsState().value ?: return
    var askPin by remember { mutableStateOf(false) }
    if (s.isAdmin) {
        OutlinedButton(onClick = { if (s.elevated) app.sessions.dropAdmin() else app.sessions.logout() }, modifier = Modifier.fillMaxWidth()) {
            Text(if (s.demo) "Demo afsluiten" else if (s.elevated) "Admin afmelden" else "Afmelden ${s.account.role.label}")
        }
    } else {
        val hold = remember { HoldState() }
        OutlinedButton(
            onClick = { app.sessions.logout() },
            modifier = Modifier.fillMaxWidth().holdForAdmin(hold) { askPin = true },
        ) { Text("Afmelden ${s.account.role.label}") }
    }
    if (askPin) PinConfirmDialog(
        title = "Admin-pincode",
        text = "Pincode van een admin-account",
        onDismiss = { askPin = false },
        onBiometric = null,
        verify = { app.sessions.elevate(it) },
        onConfirmed = { askPin = false },
    )
}

@Composable
private fun ConnectionSection(app: VictronApp) {
    val saved = app.repo.config.collectAsState().value.connection
    var c by remember(saved) { mutableStateOf(saved) }
    var result by remember { mutableStateOf<String?>(null) }
    // Testuitslag per verbinding (Lokaal, VPN, VRM), getoond onder de kop.
    var tests by remember { mutableStateOf(mapOf<String, String>()) }
    val scope = rememberCoroutineScope()

    // Kop met rechts de testknop (en eventueel een aan/uit-switch).
    @Composable
    fun Head(label: String, checked: Boolean? = null, onChange: (Boolean) -> Unit = {}) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = {
                tests = tests + (label to "Bezig…")
                scope.launch { tests = tests + (label to app.connection.test(c, label)) }
            }) { Text("Test") }
            if (checked != null) { Spacer(Modifier.width(8.dp)); Switch(checked = checked, onCheckedChange = onChange) }
        }
        tests[label]?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }

    SectionCard("Verbinding") {
        OutlinedTextField(c.localUser, { c = c.copy(localUser = it) }, label = { Text("Gebruikersnaam (leeg indien niet nodig)") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        PasswordField(c.localPassword, { c = c.copy(localPassword = it) }, label = "Wachtwoord Cerbo")

        Spacer(Modifier.height(8.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
        Head(ConnectionManager.LOCAL)
        OutlinedTextField(c.localHost, { c = c.copy(localHost = it) }, label = { Text("IP-adres of hostnaam, bijv. 192.168.1.50") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(c.localPort.toString(), { v -> v.toIntOrNull()?.let { c = c.copy(localPort = it) } },
            label = { Text("Poort (1883, of 8883 met TLS)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        SwitchRow("TLS (beveiligd profiel)", c.localTls) {
            c = c.copy(localTls = it, localPort = if (it && c.localPort == 1883) 8883 else if (!it && c.localPort == 8883) 1883 else c.localPort)
        }

        Spacer(Modifier.height(8.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
        Head(ConnectionManager.VPN, c.vpnEnabled) { c = c.copy(vpnEnabled = it) }
        if (c.vpnEnabled) {
            OutlinedTextField(c.vpnHost, { c = c.copy(vpnHost = it) }, label = { Text("VPN IP-adres, bijv. 100.64.0.1") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(c.vpnPort.toString(), { v -> v.toIntOrNull()?.let { c = c.copy(vpnPort = it) } },
                label = { Text("Poort (1883, of 8883 met TLS)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            SwitchRow("TLS (beveiligd profiel)", c.vpnTls) {
                c = c.copy(vpnTls = it, vpnPort = if (it && c.vpnPort == 1883) 8883 else if (!it && c.vpnPort == 8883) 1883 else c.vpnPort)
            }
            Text(
                "Wordt geprobeerd als de Cerbo lokaal niet bereikbaar is. Gebruikt dezelfde gebruikersnaam en hetzelfde wachtwoord. " +
                    "Bediening van RESS en de timer werkt hier net als thuis.",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Spacer(Modifier.height(8.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
        Head(ConnectionManager.VRM, c.vrmEnabled) { c = c.copy(vrmEnabled = it) }
        OutlinedTextField(c.portalId, { c = c.copy(portalId = it.trim()) }, label = { Text("VRM Portal ID") },
            supportingText = { Text("Te vinden op de Cerbo onder Instellingen → VRM online portal. Lokaal wordt het ook automatisch gevonden.") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(c.vrmEmail, { c = c.copy(vrmEmail = it) }, label = { Text("VRM e-mailadres") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(c.vrmToken, { c = c.copy(vrmToken = it.trim()) }, label = { Text("VRM access token") },
            supportingText = { Text("Maak een token in VRM: Preferences → Integrations → Access tokens. Voor bediening is \"Full Control\" nodig.") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        Text(
            "Volgorde bij verbinden: 1. Lokaal  2. VPN (als aan)  3. VRM (als aan). " +
                "Ingelogd gaat de app onderweg vanzelf via VRM; inloggen met pincode kan alleen thuis of via VPN.",
            style = MaterialTheme.typography.bodySmall,
        )

        Spacer(Modifier.height(8.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
        Text("Laadtimer op Cerbo", style = MaterialTheme.typography.titleSmall)
        ControlLock(whenOff = false) { SwitchRow("Laadtimer laten lopen op de Cerbo", c.cerboTimer) {
            c = c.copy(cerboTimer = it)
            app.activeTimer.setOnCerbo(it)
        } }
        Text(
            "Nodig: Venus OS Large met Node-RED aan, en RESS geïmporteerd. De laadtimer hoort bij RESS; een losse laadplanner is niet meer nodig. " +
                "De Cerbo start en stopt dan zelf; je telefoon hoeft niet aan te staan. Wijzigen kan thuis via wifi of via VPN, onderweg via VRM zie je de laatst bekende planning. " +
                "Bij aan- of uitzetten gaat de lopende timer uit.",
            style = MaterialTheme.typography.bodySmall,
        )

        result?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Button(
            onClick = { app.repo.update { it.copy(connection = c) }; app.connection.reconnect(); result = "Opgeslagen" },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Opslaan en verbinden") }
    }
}

@Composable
private fun AccountsSection(app: VictronApp) {
    val cerboList by app.cerbo.list.collectAsState()
    val cerbo = cerboList?.takeIf { l -> !app.repo.isDemo && l.accounts.any { it.active && it.role == Role.ADMIN } }
    if (cerbo != null) { CerboAccountsSection(app, cerbo); return }
    if (!app.repo.isDemo) {
        SectionCard("Accounts") {
            Text("De gebruikers staan op de Cerbo (RESS-toegangsmodule). De lijst is nog niet geladen; verbind thuis of via VPN.", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    val config by app.repo.config.collectAsState()
    var users by remember { mutableStateOf(false) }
    var pinFor by remember { mutableStateOf<Account?>(null) }

    SectionCard("Accounts") {
        Button(onClick = { users = true }, modifier = Modifier.fillMaxWidth()) { Text("Gebruikers") }
        Spacer(Modifier.height(6.dp))
        config.accounts.forEach { a ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${a.name} · ${a.role.label}" + (if (!a.active) " · niet actief" else "") + if (a.defaultPin) " · standaardpincode" else "",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { pinFor = a }) { Text("Pincode") }
            }
        }
    }

    if (users) UsersDialog(app) { users = false }
    pinFor?.let { a ->
        NewPinDialog("Nieuwe pincode voor ${a.name}", check = { app.repo.pinProblem(a.id, it) }, onDismiss = { pinFor = null }) { app.repo.setPin(a, it) }
    }
}

/** Beheeropdrachten naar de Cerbo, met naam en pincode van de ingelogde beheerder; vraagt de pincode als die niet bekend is. */
private class CerboAdmin(val app: VictronApp, val scope: kotlinx.coroutines.CoroutineScope) {
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var askPin by mutableStateOf<(JSONObject.() -> Unit)?>(null)
    private var afterOk: (() -> Unit)? = null
    /** Net gemaakte tijdelijke pincode: één keer tonen, alleen in het geheugen. */
    var temp by mutableStateOf<com.victronapp.victron.TempPin?>(null)
    /** Tijd op de Cerbo bij het laatste antwoord. */
    var at: Long? = null
        private set

    /** [onOk] volgt alleen als de Cerbo de opdracht heeft uitgevoerd (ook na het vragen van de pincode). */
    fun send(onOk: (() -> Unit)? = null, build: JSONObject.() -> Unit) {
        afterOk = onOk
        // Met tijdelijke adminrechten: naam en pincode van de beheerder die ze gaf
        val by = app.sessions.elevatedBy
        val pin = by?.second ?: app.sessions.cerboPin
        if (pin == null) { askPin = build; return }
        val name = by?.first ?: app.sessions.session.value?.account?.name ?: return
        busy = true; message = null
        // Een nieuwe pincode die deze app zelf instelt, telt niet als ergens anders gewijzigd
        val own = JSONObject().apply(build).takeIf { it.has("pincode") }?.optString("id")
        scope.launch {
            val run: suspend () -> Unit = {
            val r = app.cerbo.command(name, pin, build)
            busy = false
            at = r?.optLong("ts")?.takeIf { it > 0 }
            message = when {
                r == null -> "Geen antwoord van de Cerbo. Beheer kan alleen thuis of via VPN."
                r!!.optBoolean("ok") -> {
                    r!!.optJSONObject("tijdelijk")?.let { temp = com.victronapp.victron.TempPin(it.optString("pincode"), it.optString("naam")) }
                    onOk?.invoke(); null
                }
                else -> r!!.optString("fout").ifEmpty { "Mislukt" }.also { f -> if (f.contains("Pincode")) app.sessions.cerboPin = null }
            }
            }
            if (own != null) app.ownPin(listOf(own), run) else run()
        }
    }

    /** Verder met de opdracht waarvoor de pincode gevraagd is. */
    fun resume(build: JSONObject.() -> Unit) = send(afterOk, build)

    /** De beheerder wijzigde de eigen naam: volgende opdrachten gaan onder de nieuwe naam. */
    fun renamed(name: String) = app.sessions.elevatedBy?.let { app.sessions.updateElevated(name, it.second) } ?: app.sessions.renameSession(name)

    /** De beheerder wijzigde de eigen pincode: volgende opdrachten gaan met de nieuwe pincode. */
    fun newPin(pin: String) { app.sessions.elevatedBy?.let { app.sessions.updateElevated(it.first, pin) } ?: run { app.sessions.cerboPin = pin } }
}

@Composable
private fun CerboAdminDialogs(admin: CerboAdmin) {
    admin.temp?.let { t -> TempPinDialog(t) { admin.temp = null } }
    admin.askPin?.let { pending ->
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { admin.askPin = null },
            title = { Text("Pincode beheerder") },
            text = {
                Column {
                    Text("Beheer op de Cerbo vraagt je pincode (één keer per sessie).", style = MaterialTheme.typography.bodySmall)
                    PinField(pin, { pin = it }, label = "Jouw pincode")
                }
            },
            confirmButton = { TextButton(onClick = { admin.app.sessions.cerboPin = pin; admin.askPin = null; admin.resume(pending) }) { Text("Bevestigen") } },
            dismissButton = { TextButton(onClick = { admin.askPin = null }) { Text("Annuleren") } },
        )
    }
}

/** Accounts op de Cerbo (RESS-toegangsmodule): knop Gebruikers en per account een nieuwe pincode. */
@Composable
private fun CerboAccountsSection(app: VictronApp, list: com.victronapp.victron.CerboAccountList) {
    val scope = rememberCoroutineScope()
    val admin = remember { CerboAdmin(app, scope) }
    var users by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf<String?>(null) }
    SectionCard("Accounts") {
        ControlLock { Button(onClick = { users = true }, modifier = Modifier.fillMaxWidth()) {
            Text(if (list.requests.isEmpty()) "Gebruikers" else "Gebruikers (${list.requests.size} aanvraag)")
        } }
        Text("De gebruikers staan op de Cerbo; alle telefoons en het dashboard gebruiken dezelfde lijst.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        val me = app.sessions.elevatedBy?.first ?: app.sessions.session.collectAsState().value?.account?.name
        if (list.forgotten.isNotEmpty()) Column(
            Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Pincode vergeten", style = MaterialTheme.typography.titleSmall, color = com.victronapp.ui.theme.VC.Sun)
            list.forgotten.forEach { f ->
                Text("${f.name} · ${lastLoginText(f.since)}", style = MaterialTheme.typography.bodyLarge)
                Text("Weet de herstelgegevens niet meer." + (f.by?.takeIf { !it.equals(me, ignoreCase = true) }?.let { " $it is hiermee bezig." } ?: ""), style = MaterialTheme.typography.bodySmall)
                if (f.name.equals(me, ignoreCase = true)) Text("Dit is je eigen account: een andere beheerder moet dit doen.", style = MaterialTheme.typography.bodySmall)
                else ControlLock { Row {
                    TextButton(enabled = !admin.busy, onClick = { admin.send { put("actie", "tijdelijk"); put("id", f.id) } }) { Text("Tijdelijke pincode maken") }
                    TextButton(enabled = !admin.busy, onClick = { admin.send { put("actie", "vergetenAfwijzen"); put("id", f.id) } }) { Text("Afwijzen", color = MaterialTheme.colorScheme.error) }
                } }
            }
            HorizontalDivider()
        }
        list.accounts.forEach { a ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${a.name} · ${a.role.label}" + (if (!a.active) " · niet actief" else "") + (if (a.blockedMin > 0) " · geblokkeerd" else "") +
                        if ((a.tempUntil ?: 0) > System.currentTimeMillis()) " · tijdelijke pincode" else "",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                )
                ControlLock { TextButton(onClick = { admin.message = null; manage = a.id }) { Text("Beheren") } }
            }
        }
        admin.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    if (users) CerboUsersDialog(app, list, admin) { users = false }
    manage?.let { id -> list.accounts.find { it.id == id }?.let { a -> ManageUserDialog(app, a, list, admin) { manage = null } } }
    CerboAdminDialogs(admin)
}

/**
 * Alles van één gebruiker op de Cerbo: naam, rol en actief (samen opgeslagen met Bevestigen), nieuwe pincode, deblokkeren en
 * verwijderen (direct). De Cerbo controleert alles, ook dat er een actieve beheerder overblijft.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManageUserDialog(app: VictronApp, a: com.victronapp.victron.CerboAccount, list: com.victronapp.victron.CerboAccountList, admin: CerboAdmin, onDismiss: () -> Unit) {
    var name by remember(a.id) { mutableStateOf(a.name) }
    var role by remember(a.id) { mutableStateOf(a.role) }
    var active by remember(a.id) { mutableStateOf(a.active) }
    var error by remember(a.id) { mutableStateOf<String?>(null) }
    var note by remember(a.id) { mutableStateOf<String?>(null) }
    var newPin by remember(a.id) { mutableStateOf(false) }
    var delete by remember(a.id) { mutableStateOf(false) }
    // Wie nu beheert: diens naam gaat met elke opdracht mee
    val by = app.sessions.elevatedBy?.first ?: app.sessions.session.collectAsState().value?.account?.name
    val self = a.role == Role.ADMIN && a.name.equals(by, ignoreCase = true)
    val changed = name.trim() != a.name || role != a.role || active != a.active
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${a.name} beheren") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Laatst ingelogd: " + (if (a.lastLogin > 0) lastLoginText(a.lastLogin) else "nog niet") +
                        if (a.blockedMin > 0) " · geblokkeerd" else "",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    name, { if (it.length <= 20) { name = it; error = null; note = null } },
                    label = { Text("Naam") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Text("Rol", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Role.ADMIN, Role.USER, Role.GUEST).forEach { r ->
                        FilterChip(selected = role == r, enabled = !self, onClick = { role = r; note = null }, label = { Text(r.label) })
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Actief", Modifier.weight(1f))
                    Switch(checked = active, enabled = !self, onCheckedChange = { active = it; note = null })
                }
                if (self) Text("Je eigen rol en Actief kun je hier niet wijzigen.", style = MaterialTheme.typography.bodySmall)
                if (a.blockedMin > 0) OutlinedButton(
                    enabled = !admin.busy, modifier = Modifier.fillMaxWidth(),
                    onClick = { admin.send({ note = "Blokkade opgeheven" }) { put("actie", "wijzig"); put("id", a.id); put("deblokkeer", true) } },
                ) { Text("Blokkade opheffen") }
                OutlinedButton(enabled = !admin.busy, modifier = Modifier.fillMaxWidth(), onClick = { newPin = true }) { Text("Nieuwe pincode instellen") }
                if (list.recovery && !self && a.active) OutlinedButton(enabled = !admin.busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    admin.send(onDismiss) { put("actie", "tijdelijk"); put("id", a.id) }
                }) { Text("Tijdelijke pincode maken") }
                if (!self) OutlinedButton(enabled = !admin.busy, modifier = Modifier.fillMaxWidth(), onClick = { delete = true }) {
                    Text("Gebruiker verwijderen", color = MaterialTheme.colorScheme.error)
                }
                note?.let { Text(it, color = com.victronapp.ui.theme.VC.Green, style = MaterialTheme.typography.bodySmall) }
                (error ?: admin.message)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !admin.busy, onClick = {
                error = com.victronapp.victron.CerboAccountStore.nameProblem(name, a.id, list.accounts)
                if (error == null) {
                    if (!changed) onDismiss() else {
                        val n = name.trim()
                        admin.send({ if (self) admin.renamed(n); onDismiss() }) {
                            put("actie", "wijzig"); put("id", a.id)
                            if (n != a.name) put("naam", n)
                            if (role != a.role) put("rol", com.victronapp.victron.CerboAccountStore.apiRole(role))
                            if (active != a.active) put("actief", active)
                        }
                    }
                }
            }) { Text("Bevestigen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
    if (newPin) NewPinDialog(
        "Nieuwe pincode voor ${a.name}", check = { com.victronapp.victron.CerboAccountStore.pinProblem(it) }, onDismiss = { newPin = false },
        label = "Nieuwe pincode (4 tot 8 cijfers)", hint = "Geldt direct, ook op het dashboard.",
    ) { p ->
        note = null
        admin.send({
            if (self) admin.newPin(p)
            // Staat dit account ook op deze telefoon (onderweg en na vergrendelen), dan daar dezelfde pincode
            app.repo.config.value.accounts.find { it.id == com.victronapp.data.ConfigRepository.CERBO + a.id }?.let { app.repo.setPin(it, p, admin.at) }
            note = "Nieuwe pincode ingesteld"
        }) { put("actie", "wijzig"); put("id", a.id); put("pincode", p) }
    }
    if (delete) AlertDialog(
        onDismissRequest = { delete = false },
        title = { Text("Zeker?") },
        text = { Text("${a.name} verwijderen.") },
        confirmButton = { TextButton(onClick = { delete = false; admin.send(onDismiss) { put("actie", "verwijder"); put("id", a.id) } }) { Text("Ja") } },
        dismissButton = { TextButton(onClick = { delete = false }) { Text("Nee") } },
    )
}

/** "vandaag 08:12", "gisteren 21:40" of "12-12-2026 09:05". */
private fun lastLoginText(ms: Long): String {
    val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
    val time = "%02d:%02d".format(t.hour, t.minute)
    val today = java.time.LocalDate.now()
    return when (t.toLocalDate()) {
        today -> "vandaag $time"
        today.minusDays(1) -> "gisteren $time"
        else -> "%02d-%02d-%d %s".format(t.dayOfMonth, t.monthValue, t.year, time)
    }
}

/** Pop-up Gebruikers voor de Cerbo: aanvragen bovenaan, daarna per naam Actief, Gebruiker/Gast en verwijderen. */
@Composable
private fun CerboUsersDialog(app: VictronApp, list: com.victronapp.victron.CerboAccountList, admin: CerboAdmin, onDismiss: () -> Unit) {
    var deleteFor by remember { mutableStateOf<com.victronapp.victron.CerboAccount?>(null) }
    val nameW = Modifier.width(96.dp)
    val colW = Modifier.width(64.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gebruikers") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (list.requests.isNotEmpty()) {
                    Text("Aanvragen", style = MaterialTheme.typography.titleSmall, color = com.victronapp.ui.theme.VC.Sun)
                    list.requests.forEach { q ->
                        var role by remember(q.id) { mutableStateOf(Role.GUEST) }
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(q.name, style = MaterialTheme.typography.bodyLarge)
                            if (q.note.isNotBlank()) Text(q.note, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(Role.GUEST, Role.USER, Role.ADMIN).forEach { r ->
                                    FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.label) })
                                }
                            }
                            Row {
                                TextButton(enabled = !admin.busy, onClick = {
                                    admin.send { put("actie", "goedkeuren"); put("id", q.id); put("rol", com.victronapp.victron.CerboAccountStore.apiRole(role)) }
                                }) { Text("Goedkeuren") }
                                TextButton(enabled = !admin.busy, onClick = { admin.send { put("actie", "afwijzen"); put("id", q.id) } }) {
                                    Text("Afwijzen", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Naam", nameW, style = MaterialTheme.typography.labelSmall)
                    Text("Actief", colW, style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text("Gebruiker/\nGast", colW, style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                HorizontalDivider()
                list.accounts.sortedWith(compareBy<com.victronapp.victron.CerboAccount>({ it.role != Role.ADMIN }, { it.name.lowercase() })).forEach { a ->
                    Row(Modifier.height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(nameW) {
                            Text(a.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            if (a.role == Role.ADMIN) Text(a.role.label, style = MaterialTheme.typography.labelSmall)
                        }
                        if (a.role != Role.ADMIN) {
                            Box(colW, contentAlignment = Alignment.Center) {
                                Switch(checked = a.active, enabled = !admin.busy, onCheckedChange = { on ->
                                    admin.send { put("actie", "actief"); put("id", a.id); put("actief", on) }
                                })
                            }
                            Box(colW, contentAlignment = Alignment.Center) {
                                Switch(checked = a.role == Role.USER, enabled = !admin.busy, onCheckedChange = { on ->
                                    admin.send { put("actie", "wijzig"); put("id", a.id); put("rol", if (on) "gebruiker" else "gast") }
                                })
                            }
                            IconButton(onClick = { deleteFor = a }) {
                                Icon(androidx.compose.material.icons.Icons.Default.Delete, contentDescription = "Verwijderen")
                            }
                        }
                    }
                    HorizontalDivider()
                }
                Text("Rechter switch aan = Gebruiker, uit = Gast.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                admin.message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Sluiten") } },
    )
    deleteFor?.let { a ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("Zeker?") },
            text = { Text("${a.name} verwijderen.") },
            confirmButton = { TextButton(onClick = { admin.send { put("actie", "verwijder"); put("id", a.id) }; deleteFor = null }) { Text("Ja") } },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("Nee") } },
        )
    }
}

/** Pop-up Gebruikers: per naam Actief, Gebruiker/Gast en verwijderen. Kopjes staan één keer bovenaan. */
@Composable
private fun UsersDialog(app: VictronApp, onDismiss: () -> Unit) {
    val config by app.repo.config.collectAsState()
    var deleteFor by remember { mutableStateOf<Account?>(null) }
    val nameW = Modifier.width(96.dp)
    val colW = Modifier.width(64.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gebruikers") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Naam", nameW, style = MaterialTheme.typography.labelSmall)
                    Text("Actief", colW, style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text("Gebruiker/\nGast", colW, style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                HorizontalDivider()
                config.accounts.sortedWith(compareBy<Account>({ it.role != Role.ADMIN }, { it.name.lowercase() })).forEach { a ->
                    Row(Modifier.height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(nameW) {
                            Text(a.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            if (a.role == Role.ADMIN) Text(a.role.label, style = MaterialTheme.typography.labelSmall)
                        }
                        if (a.role != Role.ADMIN) {
                            Box(colW, contentAlignment = Alignment.Center) {
                                Switch(checked = a.active, onCheckedChange = { on -> app.repo.replaceAccount(a.copy(active = on)) })
                            }
                            Box(colW, contentAlignment = Alignment.Center) {
                                Switch(
                                    checked = a.role == Role.USER,
                                    onCheckedChange = { on -> app.repo.replaceAccount(a.copy(role = if (on) Role.USER else Role.GUEST)) },
                                )
                            }
                            IconButton(onClick = { deleteFor = a }) {
                                Icon(androidx.compose.material.icons.Icons.Default.Delete, contentDescription = "Verwijderen")
                            }
                        }
                    }
                    HorizontalDivider()
                }
                Text("Rechter switch aan = Gebruiker, uit = Gast.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Sluiten") } },
    )
    deleteFor?.let { a ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("Zeker?") },
            text = { Text("${a.name} verwijderen.") },
            confirmButton = { TextButton(onClick = { app.repo.deleteAccount(a.id); deleteFor = null }) { Text("Ja") } },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("Nee") } },
        )
    }
}

@Composable
private fun OptionsSection(app: VictronApp) {
    val options = app.repo.config.collectAsState().value.options
    fun set(change: (com.victronapp.data.AppOptions) -> com.victronapp.data.AppOptions) =
        app.repo.update { it.copy(options = change(it.options)) }
    SectionCard("App-opties") {
        Text("Automatisch vergrendelen na")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Minimaal 5 min na de laatste activiteit; zelf vergrendelen kan altijd.
            listOf(5 to "5 min", 15 to "15 min", 30 to "30 min").forEach { (m, label) ->
                FilterChip(selected = maxOf(5, options.autoLockMinutes) == m, onClick = { set { it.copy(autoLockMinutes = m) } }, label = { Text(label) })
            }
        }
        SwitchRow("Vingerafdruk of gezicht toestaan", options.allowBiometric) { v -> set { it.copy(allowBiometric = v) } }
        SwitchRow("Bevestiging vragen bij ingrijpende acties", options.confirmCritical) { v -> set { it.copy(confirmCritical = v) } }
        Text("Positie inlogknop (zodat het vingerafdrukvenster de knop precies afdekt): ${options.loginSheetDp} dp")
        androidx.compose.material3.Slider(
            value = options.loginSheetDp.toFloat(),
            onValueChange = { v -> set { it.copy(loginSheetDp = (v / 10).toInt() * 10) } },
            valueRange = 280f..560f,
        )
    }
}

@Composable
private fun WidgetSection(app: VictronApp) {
    val config by app.repo.config.collectAsState()
    val w = config.widget
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun set(change: (com.victronapp.data.WidgetConfig) -> com.victronapp.data.WidgetConfig) {
        app.repo.update { it.copy(widget = change(it.widget)) }
        scope.launch { VictronWidget().updateAll(context) }
    }
    SectionCard("Widget") {
        Text("De widget voert acties uit met de rechten van dit account:")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            config.accounts.forEach { a ->
                FilterChip(selected = w.accountId == a.id, onClick = { set { it.copy(accountId = a.id) } }, label = { Text(a.name) })
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Weergave")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = w.layout == "charger", onClick = { set { it.copy(layout = "charger") } }, label = { Text("Laadpaal 2x2") })
            FilterChip(selected = w.layout == "buttons", onClick = { set { it.copy(layout = "buttons") } }, label = { Text("Knoppen") })
        }
        Spacer(Modifier.height(8.dp))
        Text("Knoppen (weergave Knoppen)")
        WidgetAction.entries.forEach { action ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = action in w.actions, onCheckedChange = { on ->
                    set { it.copy(actions = if (on) it.actions + action else it.actions - action) }
                })
                Text(action.label + if (action.critical) " (vraagt altijd bevestiging)" else "")
            }
        }
        SwitchRow("Status tonen (accu, zon, laadpaal)", w.showStatus) { v -> set { it.copy(showStatus = v) } }
        SwitchRow("Pincode vragen voor elke knop", w.confirmActions) { v -> set { it.copy(confirmActions = v) } }
        Text("Plaats de widget via het startscherm: lang drukken → Widgets → Laadpaal.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ResetSection(app: VictronApp) {
    var confirm by remember { mutableStateOf(false) }
    SectionCard("App resetten") {
        Text("Wist alle accounts, verbindingen en instellingen. De standaardaccounts komen terug.")
        TextButton(onClick = { confirm = true }) { Text("Alles wissen", color = MaterialTheme.colorScheme.error) }
    }
    if (confirm) ConfirmDialog("Alles wissen?", "Dit kan niet ongedaan worden gemaakt.", onDismiss = { confirm = false }) {
        app.connection.stop(); app.repo.resetAll(); app.sessions.lock()
    }
}

@Composable
internal fun NewPinDialog(
    title: String, check: (String) -> String?, onDismiss: () -> Unit,
    label: String = "Nieuwe pincode (6 cijfers)",
    hint: String = "Niet 123456 of 654321 en niet de pincode van een ander account.",
    onSave: (String) -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                PinField(pin, { pin = it; error = null }, label = label)
                PinField(pin2, { pin2 = it; error = null }, label = "Herhaal pincode", matchWith = pin)
                Text(hint, style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = check(pin) ?: if (pin != pin2) "Pincodes komen niet overeen" else null
                if (error == null) { onSave(pin); onDismiss() }
            }) { Text("Bevestigen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

@Composable
internal fun NewPasswordDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wachtwoord") },
        text = {
            Column {
                Text("Met een wachtwoord moet je bij de eerste aanmelding op een nieuw toestel ook dit wachtwoord invoeren.")
                PasswordField(pw, { pw = it }, label = "Nieuw wachtwoord")
                PasswordField(pw2, { pw2 = it }, label = "Herhaal wachtwoord", matchWith = pw)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = when { pw.length < 6 -> "Minstens 6 tekens"; pw != pw2 -> "Wachtwoorden komen niet overeen"; else -> null }
                if (error == null) { onSave(pw); onDismiss() }
            }) { Text("Opslaan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

@Composable
private fun AddAccountDialog(pinCheck: (String) -> String?, onDismiss: () -> Unit, onAdd: (String, Role, String, String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(Role.USER) }
    var pin by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Account toevoegen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Naam") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Role.ADMIN, Role.USER).forEach { r ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.label) })
                    }
                }
                PinField(pin, { pin = it }, label = "Pincode (6 cijfers)")
                PasswordField(pw, { pw = it }, label = "Wachtwoord (optioneel)")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = when {
                    name.isBlank() -> "Vul een naam in"
                    pinCheck(pin) != null -> pinCheck(pin)
                    pw.isNotEmpty() && pw.length < 6 -> "Wachtwoord minstens 6 tekens"
                    else -> null
                }
                if (error == null) { onAdd(name, role, pin, pw.ifEmpty { null }); onDismiss() }
            }) { Text("Toevoegen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}
