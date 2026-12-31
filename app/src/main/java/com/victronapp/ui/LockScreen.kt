package com.victronapp.ui

import com.victronapp.victron.PinSetup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import kotlinx.coroutines.delay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Box
import com.victronapp.data.AppConfig
import com.victronapp.data.ConfigRepository
import com.victronapp.victron.CerboAccount
import com.victronapp.victron.CerboAccountStore
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.victronapp.VictronApp
import com.victronapp.data.Account
import com.victronapp.data.DefaultPins
import com.victronapp.data.LoginResult
import com.victronapp.data.Role
import com.victronapp.data.loginNames
import com.victronapp.data.visibleNames

private fun LoginResult.message(): String? = when (this) {
    LoginResult.Ok -> null
    LoginResult.WrongPin -> "Onjuiste pincode"
    LoginResult.WrongPassword -> "Onjuist wachtwoord"
    LoginResult.Inactive -> "Dit account is nog niet actief. Vraag de beheerder om het aan te zetten."
    is LoginResult.LockedOut -> "Te veel pogingen. Probeer het over $seconds seconden opnieuw."
}

val DemoOrange = androidx.compose.ui.graphics.Color(0xFFF5A623)

/** Eén naam op het inlogscherm: een account van de Cerbo, met het spiegelaccount op de telefoon (na de eerste inlog). */
private data class LoginEntry(val key: String, val name: String, val role: Role, val cerbo: CerboAccount, val local: Account?)

@Composable
fun LockScreen(app: VictronApp, biometric: Biometric) {
    val config by app.repo.config.collectAsState()
    // De namen komen bij elke start van de app (en na Afmelden) vers van de Cerbo; zonder verbinding thuis of via VPN geen namen.
    val live by app.cerbo.liveList.collectAsState()
    val list = live?.takeIf { l -> l.accounts.any { it.active && it.role == Role.ADMIN } }
    val entries = list?.loginAccounts.orEmpty().map { c ->
        LoginEntry(c.id, c.name, c.role, c, config.accounts.find { it.id == ConfigRepository.CERBO + c.id })
    }.sortedWith(compareBy<LoginEntry>({ it.role.ordinal }, { it.name.lowercase() }))

    // Vergrendeld (knop, vasthouden of automatisch): alleen dat account, met de knop Pincode. Een andere naam pas na Afmelden.
    var locked by remember { mutableStateOf(app.sessions.lockedAccount) }
    // Steeds zoals het account nu op de telefoon staat: is de pincode ergens anders gewijzigd, dan is de oude gewist
    val lockedAccount = locked?.let { l -> config.accounts.find { it.id == l.id } ?: l }
    val lockedEntry = remember(lockedAccount) {
        lockedAccount?.takeIf { it.id.startsWith(ConfigRepository.CERBO) }?.let { a ->
            val id = a.id.removePrefix(ConfigRepository.CERBO)
            LoginEntry(id, a.name, a.role, CerboAccount(id, a.name, a.role, a.active, 0), a)
        }
    }
    var selected by remember { mutableStateOf<String?>(null) }
    var setup by remember { mutableStateOf(false) }
    // Verborgen namen (standaard de beheerders, verder wie daar bij Profiel voor koos) staan pas in de lijst na 5 seconden vasthouden.
    var showAll by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, ev -> if (ev == androidx.lifecycle.Lifecycle.Event.ON_STOP) showAll = false }
        lifecycle.addObserver(o)
        onDispose { lifecycle.removeObserver(o) }
    }
    val visible = visibleNames(config.loginNames(entries.map { it.cerbo }))
    val shown = if (showAll) entries else entries.filter { it.key in visible }
    val hidden = shown.size < entries.size
    val hold = remember { HoldState() }
    val entry = lockedEntry ?: entries.find { it.key == selected }
    if ((lockedEntry == null && entry != null) || setup) androidx.activity.compose.BackHandler { selected = null; setup = false }
    // Uit de lijst én uit het laatste antwoord van de Cerbo: zo vraagt de app een beheerder nooit eerst alleen de pincode.
    val cerboAuth = (live ?: app.cerbo.list.value)?.auth == true || app.cerbo.authSeen

    Scaffold { padding ->
        val names = entry == null && !setup && list != null
        androidx.compose.foundation.layout.BoxWithConstraints(
            // Overal op het scherm, ook op het scherm van een naam en na vergrendelen (dan eerst afmelden). Bij een invoerveld is lang
            // drukken (plakken) gewoon mogelijk: daar telt het vasthouden pas als de ring verschijnt.
            Modifier.fillMaxSize().holdForAdmin(
                hold, enabled = !setup && if (names) hidden else entry != null && entry.role != Role.ADMIN,
                quiet = if (names) 500 else 3000, move = 48.dp,
            ) {
                if (locked != null) { app.sessions.logout(); locked = null }
                selected = null; showAll = true
            }.padding(padding),
        ) {
            val screen = maxHeight
            Column(
                Modifier.fillMaxSize().padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    entry != null -> {
                        ResssLogo(app)
                        AccountLogin(app, entry, locked = lockedEntry != null, recovery = list?.recovery == true, knowsRecovery = app.cerbo.list.value?.recovery == true, cerboAuth = cerboAuth, allowBiometric = config.options.allowBiometric, biometric = biometric,
                            onBack = { selected = null }, onLogout = { app.sessions.logout(); locked = null; selected = null })
                        // Na vergrendelen begint de app hier; bij een gekozen naam staat de demo een stap terug, onder de namen
                        if (lockedEntry != null) { Spacer(Modifier.height(24.dp)); DemoButton(app) } else FirstImport(app, Modifier.padding(top = 24.dp))
                        Spacer(Modifier.height(24.dp))
                    }
                    setup -> {
                        BackLink { setup = false }
                        Text("Verbinding met de Cerbo", style = MaterialTheme.typography.titleLarge)
                        LoginConnectionCard(app) { setup = false }
                        FirstImport(app) { setup = false }
                        Spacer(Modifier.height(24.dp))
                    }
                    // RESSS bovenin, tekst onderaan; de namen precies in het midden daartussen (SpaceBetween). Past het niet, dan scrolt het.
                    else -> Column(
                        Modifier.fillMaxWidth().heightIn(min = screen),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ResssLogo(app)
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (list == null) LoadingUsers(app, live != null) { setup = true }
                            else NameList(shown) { selected = it.key }
                        }
                        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (list != null) Text(
                                "Nieuw account? Vraag toegang aan op het startscherm van het dashboard van de Cerbo.",
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                            )
                            FirstImport(app, Modifier.padding(top = 10.dp), onNeedAddress = { setup = true })
                            DemoButton(app)
                        }
                    }
                }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { ManualButton { app.manual = "inloggen" } }
            if (HoldGuard.admin >= 0f) HoldRing(HoldGuard.admin, Icons.Default.AdminPanelSettings, "Vasthouden voor alle namen")
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { app.manual = null } }
    ManualOverlay(app, remember { roleRights(null) }, loggedIn = false)
}

/** De app laten zien met verzonnen gegevens: zonder account en ook zonder verbinding. */
@Composable
private fun DemoButton(app: VictronApp) = Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
    OutlinedButton(
        onClick = { app.startDemo() }, modifier = Modifier.fillMaxWidth(),
        border = androidx.compose.foundation.BorderStroke(1.dp, DemoOrange.copy(alpha = 0.7f)),
    ) { Text("Demo bekijken", color = DemoOrange) }
    Text("Verzonnen gegevens, zonder account of verbinding", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** De balk bovenin zolang de demo open staat. */
@Composable
fun DemoBar(app: VictronApp) = Row(
    Modifier.fillMaxWidth().background(DemoOrange.copy(alpha = 0.15f)).padding(start = 16.dp, end = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text("Demo: verzonnen gegevens, er wordt niets echt bediend", Modifier.weight(1f), color = DemoOrange, style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { app.sessions.lock() }) { Text("Afsluiten", color = DemoOrange) }
}

/** Geen gebruikerslijst van de Cerbo: ophalen, of melden dat inloggen zonder verbinding niet kan. */
@Composable
private fun LoadingUsers(app: VictronApp, noAdmin: Boolean, onSetup: () -> Unit) {
    val conn by app.connection.state.collectAsState()
    var attempt by remember { mutableStateOf(0) }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) { waited = false; delay(15_000); waited = true }
    val local = conn is com.victronapp.victron.ConnState.Connected && app.connection.mqtt.isLocal
    // Nieuwe telefoon: er is nog geen adres ingevuld, dus proberen of een VPN aanzetten heeft geen zin
    val saved by app.repo.config.collectAsState()
    if (!com.victronapp.data.LoginConnection.isKnown(saved.connection)) {
        Text("Welkom", style = MaterialTheme.typography.titleLarge)
        Text(
            "Verbind de app eerst met je Cerbo: vul het adres in, of zet een backup terug. Alleen even rondkijken? Dat kan met de demo.",
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        )
        PillButton("Verbinding instellen", onSetup)
        return
    }
    // RESS op de Cerbo is nog niet ingesteld: dan zijn er nog geen gebruikers
    val ress by app.ress.data.collectAsState()
    val todo = ress.status?.let { app.ress.off()?.setup }?.takeIf { local }
    val noConnection = !local && (conn is com.victronapp.victron.ConnState.Connected || conn is com.victronapp.victron.ConnState.Failed || waited)
    when {
        todo != null -> {
            Text("RESS is nog niet ingesteld", style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull((if (todo.step == "beheerder") "Zet hieronder een backup terug, of maak" else "Maak") +
                    " de eerste installatie af op het dashboard van RESS. Daarna kun je hier inloggen.", todo.next()).joinToString(" "),
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            )
        }
        noAdmin -> Text(
            "Er is nog geen actieve beheerder op de Cerbo. Maak er een aan in het dashboard: Instellingen › 5. Toegang › Accounts. Of zet hieronder een backup terug.",
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        )
        local && !waited -> {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(32.dp))
            Text("Gebruikers ophalen van de Cerbo…", style = MaterialTheme.typography.bodyMedium)
        }
        local -> Text(
            "De app is verbonden met de Cerbo, maar krijgt geen gebruikers door. Staat het RESS-dashboard op de Cerbo, met de toegangsmodule (versie 1.2.0 of nieuwer)?",
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        )
        noConnection -> Text(
            "Geen verbinding met de Cerbo. Inloggen met pincode kan alleen thuis of via VPN. Staat wifi (thuis) of de VPN (bijv. Tailscale) aan?",
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        )
        else -> {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(32.dp))
            Text("Verbinden met de Cerbo…", style = MaterialTheme.typography.bodyMedium)
        }
    }
    OutlinedButton(onClick = { attempt++; app.connection.reconnect() }, modifier = Modifier.fillMaxWidth()) { Text("Opnieuw proberen") }
    if (noConnection) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        TextButton(onClick = {
            runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_VPN_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }) { Text("VPN-instellingen") }
    }
    TextButton(onClick = onSetup) { Text("Verbinding instellen") }
}

@Composable
private fun BackLink(onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        TextButton(onClick = onBack) { Text("‹ Terug", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Het woord RESSS (met de RoboSoftNL-R) hoog bovenin het inlogscherm: transparant, met een dun wit randje. Daaronder de build van de app en van RESS. */
@Composable
private fun ResssLogo(app: VictronApp) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    androidx.compose.foundation.Image(
        androidx.compose.ui.res.painterResource(com.victronapp.R.drawable.resss_rand), contentDescription = "RESSS",
        modifier = Modifier.padding(top = 14.dp).width(240.dp),
    )
    Text(
        "$APP_BUILD\n${ressBuild(app)}", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
    )
}

/** Inlogscherm: alleen de namen van actieve gebruikers; een tik opent het scherm van die naam. */
@Composable
private fun NameList(entries: List<LoginEntry>, onPick: (LoginEntry) -> Unit) {
    if (entries.isEmpty()) Text("Er zijn geen actieve accounts op de Cerbo.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    entries.forEach { e ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                .clickable { onPick(e) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(e.name, 34.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.titleMedium)
                Text(e.role.label, style = MaterialTheme.typography.bodySmall)
            }
            Text("›", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Avatar(name: String, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
        Text(
            name.take(1).uppercase(),
            style = if (size > 50.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
        )
    }
}

/**
 * Scherm van één naam. Na een tik op de naam meteen de velden: een beheerder met Authenticator eerst alleen de code,
 * daarna op dezelfde plek alleen de pincode. Alleen na vergrendelen staat er eerst een knop Pincode; de code vraagt
 * de app dan pas weer na 1 uur zonder activiteit. Vingerafdruk of gezicht (indien aan) staat erbij als alternatief.
 */
@Composable
private fun AccountLogin(app: VictronApp, e: LoginEntry, locked: Boolean, recovery: Boolean, knowsRecovery: Boolean, cerboAuth: Boolean, allowBiometric: Boolean, biometric: Biometric, onBack: () -> Unit, onLogout: () -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var showPin by remember(e.key, locked) { mutableStateOf(!locked) }
    var pin by remember(e.key) { mutableStateOf("") }
    val admin = e.cerbo.role == Role.ADMIN
    var forceCode by remember(e.key) { mutableStateOf(false) }
    // De pincode is ergens anders gewijzigd: de Cerbo controleert de nieuwe, ook na vergrendelen
    val pinGone = e.local?.pinGone == true
    val needCode = forceCode || (admin && cerboAuth && (!locked || pinGone || app.sessions.codeExpired()))
    var codeDone by remember(e.key) { mutableStateOf(false) }
    var code by remember(e.key) { mutableStateOf("") }
    var proof by remember(e.key) { mutableStateOf<String?>(null) }
    var error by remember(e.key) { mutableStateOf<String?>(null) }
    var busy by remember(e.key) { mutableStateOf(false) }
    val local = e.local
    var forgot by remember(e.key) { mutableStateOf(false) }
    // Wat iemand nog moet kiezen, met de pincode waarmee net is ingelogd (null = nog niet ingelogd)
    var setup by remember(e.key) { mutableStateOf<Pair<PinSetup, String?>?>(null) }
    var note by remember(e.key) { mutableStateOf<String?>(null) }

    /** De Cerbo heeft de pincode goedgekeurd: account op de telefoon bijwerken en naar binnen. */
    fun enter(name: String, role: Role, pin: String, at: Long?) {
        app.sessions.cerboPin = pin
        app.sessions.startVerified(app.repo.upsertCerbo(e.cerbo.copy(name = name, role = role), pin, at))
    }
    // Vingerafdruk vervangt de pincode, niet de Authenticator-code
    val useBiometric = allowBiometric && local?.biometric == true && !needCode

    /** De Authenticator-code meteen controleren; pas als hij goed is, volgt de pincode. */
    fun checkCode() {
        if (busy) return
        if (!app.cerbo.live) { code = ""; error = "Geen verbinding met de Cerbo. Inloggen kan alleen thuis of via VPN."; return }
        busy = true
        scope.launch {
            when (val r = app.cerbo.checkCode(e.cerbo.id, code)) {
                is com.victronapp.victron.CodeCheck.Good -> { proof = r.proof; codeDone = true }
                is com.victronapp.victron.CodeCheck.Bad -> { code = ""; error = r.message }
            }
            busy = false
        }
    }

    fun submit() {
        if (busy) return
        val c = e.cerbo
        if (needCode && !codeDone) return
        // Vergrendeld en geen code nodig: een beheerder controleert de pincode op de telefoon (de Cerbo eist bij een beheerder
        // altijd de code); de anderen bij de Cerbo, en zonder verbinding met de laatst goed gebruikte pincode.
        val viaCerbo = app.cerbo.live && (!locked || needCode || !(admin && cerboAuth))
        if (!viaCerbo && (!locked || local == null || pinGone)) {
            error = if (pinGone) "Je pincode is gewijzigd. Inloggen met de nieuwe pincode kan alleen thuis of via VPN." else "Geen verbinding met de Cerbo. Inloggen kan alleen thuis of via VPN."
            return
        }
        busy = true
        scope.launch {
            val r = if (viaCerbo) app.cerbo.login(c.id, pin, if (needCode) code else null, proof) else null
            when {
                !viaCerbo -> {
                    val res = app.sessions.login(local!!, pin, null)
                    if (res == LoginResult.Ok) app.sessions.cerboPin = pin else error = res.message()
                }
                r == null -> error = "Geen antwoord van de Cerbo. Probeer het opnieuw."
                r!!.optBoolean("ok") -> {
                    val todo = PinSetup.parse(r!!.optJSONObject("instellen"))
                    // Alleen de herstelgegevens ontbreken nog: dat mag later, dus na vergrendelen vraagt de app het niet steeds opnieuw
                    if (todo == null || (locked && todo.later)) enter(r!!.optString("naam").ifEmpty { c.name }, CerboAccountStore.roleOf(r!!.optString("rol")), pin, r!!.optLong("ts").takeIf { it > 0 })
                    else setup = todo to pin
                }
                // Tijdelijke pincode: eerst een eigen pincode kiezen, daarna pas naar binnen
                PinSetup.parse(r!!.optJSONObject("instellen")) != null -> setup = PinSetup.parse(r!!.optJSONObject("instellen"))!! to null
                else -> {
                    val codeFout = r!!.optBoolean("code") && needCode
                    error = (if (codeFout) "De Authenticator-code is verlopen. Vul de nieuwste code in" else r!!.optString("fout").ifEmpty { "Inloggen mislukt" }) +
                        app.cerbo.attempts(r!!)
                    // Alleen bij een foute of verlopen code terug naar de code; bij een foute pincode blijft de code staan
                    if (r!!.optBoolean("code")) { forceCode = true; code = ""; proof = null; codeDone = false }
                }
            }
            pin = ""; busy = false
        }
    }

    val todo = setup
    if (forgot || todo != null) {
        // Hier staan meer velden: de naam klein, zodat alles op het scherm past
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            Avatar(e.name, 34.dp)
            Text("${e.name} · ${e.role.label}", style = MaterialTheme.typography.titleMedium)
        }
        fun reset(text: String?) { setup = null; forgot = false; showPin = true; pin = ""; code = ""; proof = null; codeDone = false; error = text }
        if (todo != null) PinSetupForm(
            app, e.cerbo.id, e.name, todo.first,
            onDone = { new, at ->
                val logged = todo.second
                reset(null)
                when {
                    logged != null -> enter(e.cerbo.name, e.cerbo.role, new ?: logged, at)
                    new != null && !needCode -> { pin = new; submit() }
                    else -> note = "Je nieuwe pincode is opgeslagen. Log er nu mee in."
                }
            },
            onExpired = { reset(it) }, onCancel = { reset(null) },
        ) else ForgotPinForm(app, e.cerbo.id, onSetup = { setup = it to null }, onBack = { reset(null); if (locked) showPin = false })
        return
    }
    Spacer(Modifier.height(16.dp))
    Avatar(e.name, 72.dp)
    Text(e.name, style = MaterialTheme.typography.headlineSmall)
    Text(e.role.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(40.dp))
    note?.let { Text(it, color = com.victronapp.ui.theme.VC.Green, textAlign = TextAlign.Center) }
    if (locked && pinGone) Text("Je pincode is gewijzigd. Log in met je nieuwe pincode.", textAlign = TextAlign.Center)
    if (showPin) {
        if (needCode && !codeDone) {
            TotpField(code) { if (!busy && it != code) { code = it; error = null; if (it.length == 6) checkCode() } }
            Text("Na 6 cijfers volgt de pincode.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        } else {
            PinField(pin, { pin = it; error = null }, label = "Pincode", modifier = Modifier.fillMaxWidth())
        }
        if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp))
        // Annuleren: na vergrendelen naar de knoppen van die naam, anders naar de namen (ook van de pincode na de Authenticator-code)
        fun back() {
            pin = ""; code = ""; proof = null; codeDone = false; error = null
            if (locked) showPin = false else onBack()
        }
        androidx.activity.compose.BackHandler(enabled = !busy) { back() }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { back() }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Annuleren") }
            if (!needCode || codeDone) androidx.compose.material3.Button(
                onClick = { submit() }, enabled = !busy && pin.length in 4..8, modifier = Modifier.weight(1f),
            ) { Text("Bevestigen") }
        }
    } else {
        Text("Vergrendeld", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PillButton("Pincode", onClick = { showPin = true; error = null })
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
    if (useBiometric) OutlinedButton(
        onClick = { error = null; biometric("Inloggen als ${e.name}") { app.sessions.loginBiometric(local!!) } },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Default.Fingerprint, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Vingerafdruk of gezicht")
    }
    if (locked && !showPin) OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text("Afmelden") }
    if (recovery) TextButton(onClick = { forgot = true; error = null; note = null }, enabled = !busy) { Text("Pincode vergeten?") }
    else Text(
        if (knowsRecovery) "Pincode vergeten? Een nieuwe kiezen kan alleen thuis of via VPN." else "Pincode vergeten? Vraag een beheerder om een nieuwe pincode.",
        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
    )
}

@Composable
internal fun TotpField(code: String, onChange: (String) -> Unit) = OutlinedTextField(
    code, { v -> onChange(com.victronapp.victron.totpDigits(v)) },
    label = { Text("Code uit Authenticator (RESS dashboard)") }, singleLine = true,
    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
    modifier = Modifier.fillMaxWidth(),
)

/** Gebruiker met de standaardpincode: eerst een eigen pincode kiezen, pas daarna verder. */
@Composable
fun MustChangePinScreen(app: VictronApp) {
    val session by app.sessions.session.collectAsState()
    val me = session?.account ?: return
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(32.dp))
            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onBackground)
            Text("Kies je eigen pincode", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (app.sessions.pinRecovered) "Je pincode is hersteld. Kies een nieuwe pincode van 6 cijfers om verder te gaan."
                else if (me.role == com.victronapp.data.Role.ADMIN) "Je logt voor het eerst in als Beheerder met de standaardpincode. Kies een eigen pincode van 6 cijfers om verder te gaan."
                else "Je logt voor het eerst in als Gebruiker met de standaardpincode. Kies een nieuwe pincode van 6 cijfers om verder te gaan.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            )
            PinField(pin, { pin = it; error = null }, label = "Nieuwe pincode")
            PinField(pin2, { pin2 = it; error = null }, label = "Herhaal pincode", matchWith = pin)
            Text("Niet 123456 of 654321 en niet de pincode van een ander account.", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PillButton("Bevestigen", onClick = {
                error = app.repo.pinProblem(me.id, pin) ?: if (pin != pin2) "Pincodes komen niet overeen" else null
                if (error == null) {
                    val fresh = app.repo.config.value.accounts.find { it.id == me.id } ?: me
                    app.repo.setPin(fresh, pin)
                    app.sessions.pinRecovered = false
                    app.sessions.refreshAccount()
                }
            })
            TextButton(onClick = { app.sessions.lock() }) { Text("Afmelden") }
        }
    }
}

