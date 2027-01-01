package com.victronapp.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.victronapp.VictronApp
import com.victronapp.data.WidgetAction
import com.victronapp.victron.ConnState
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.sp

/** De app na het inloggen, met de handleiding eroverheen als die open staat. */
@Composable
fun MainScreen(app: VictronApp, biometric: Biometric) {
    // Na vergrendelen of afmelden is de handleiding weer dicht
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { app.manual = null; app.courseDay = null; app.restartOpen = false } }
    val session by app.sessions.session.collectAsState()
    val health by app.ress.health.data.collectAsState()
    val rights = remember(session) { roleRights(session) }
    Box(Modifier.fillMaxSize()) {
        MainPages(app, biometric)
        ManualOverlay(app, rights, rights.find { it.me }?.appPages(health != null).orEmpty())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainPages(app: VictronApp, biometric: Biometric) {
    val session by app.sessions.session.collectAsState()
    val config by app.repo.config.collectAsState()
    val conn by app.connection.state.collectAsState()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val s = session ?: return
    val scope = rememberCoroutineScope()
    // Elke rol ziet elke pagina
    val tabs = remember {
        listOf(
            TabDef("dash", "Dashboard", Icons.Default.Dashboard),
            TabDef("stats", "Statistieken", Icons.Default.BarChart),
            TabDef("dess", "DESS", Icons.Default.Timeline),
            TabDef("jk", "JK-BMS", Icons.Default.BatteryChargingFull),
            TabDef("ev", "Laadpaal", Icons.Default.EvStation),
        )
    }
    val pager = rememberPagerState(initialPage = app.lastPage.coerceIn(0, tabs.size - 1)) { tabs.size }
    androidx.compose.runtime.LaunchedEffect(pager.currentPage) { app.lastPage = pager.currentPage }
    val ressData by app.ress.data.collectAsState()
    // RESS draait als de flow meldt dat DESS uit staat: het tabblad DESS heet dan RESS.
    val ressOn = ressData.status?.let { it.off == null && !it.dess } == true
    var showRess by rememberSaveable { mutableStateOf(app.lastInRess) }
    androidx.compose.runtime.LaunchedEffect(showRess) { app.lastInRess = showRess }
    // Ingelogd gaat het onderweg vanzelf via VRM; alleen als ook VRM niet bereikbaar is de vraag of internet aan staat.
    val offline by app.connection.offline.collectAsState()
    var offlineHidden by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(offline) { if (!offline) offlineHidden = false }
    if (offline && !offlineHidden && !s.demo) {
        val ctx = LocalContext.current
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { offlineHidden = true },
            title = { Text("Geen verbinding") },
            text = { Text("De Cerbo is thuis, via VPN en via VRM niet bereikbaar. Staat internet (wifi of mobiele data) aan op je telefoon?") },
            dismissButton = {
                androidx.compose.material3.TextButton({
                    runCatching {
                        ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }) { Text("Instellingen") }
            },
            confirmButton = { androidx.compose.material3.TextButton({ offlineHidden = true; app.connection.reconnect() }) { Text("Opnieuw proberen") } },
        )
    }
    // Loopt de leersessie van de accu of staat RESS uit, dan is de bediening dicht; een tik op een grijze knop legt uit waarom
    val healthData by app.ress.health.data.collectAsState()
    val jkTab = tabs.indexOfFirst { it.id == "jk" }
    val controlLock = rememberControlLock(app, s.isAdmin, s.canControl, if (healthData == null) null else {
        { showRess = false; showSettings = false; app.openHealth = true; scope.launch { pager.scrollToPage(jkTab) } }
    })
    // Link in de handleiding naar een pagina. Staat RESS al open, dan doet RessScreen zijn eigen pagina's zelf.
    // Bestand van het dashboard, gekozen vóór de eerste inlog: een beheerder gaat er meteen mee verder
    val pendingContext = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(s.isAdmin) {
        if (app.pendingImport == null || s.demo) return@LaunchedEffect
        if (s.isAdmin) { app.openSection = "Backup"; app.goTo = "set" } else {
            app.pendingImport = null
            android.widget.Toast.makeText(pendingContext, "De backup is niet teruggezet: dat kan alleen een beheerder.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    androidx.compose.runtime.LaunchedEffect(app.goTo) {
        val page = app.goTo ?: return@LaunchedEffect
        if (page in RESS_PAGES) {
            if (showRess) return@LaunchedEffect
            if (page == "rset") app.stayInSettings = true else app.lastRessTab = RESS_PAGES.indexOf(page)
            showSettings = false; showRess = true
        } else {
            val tab = tabs.indexOfFirst { it.id == if (page == "gez") "jk" else page }
            if (page == "jk" || page == "gez") app.openHealth = page == "gez"
            showRess = false; showSettings = page == "set"
            if (tab >= 0) scope.launch { pager.scrollToPage(tab) }
        }
        app.goTo = null
    }
    ModuleUpdate(app, s.isAdmin && !s.demo)
    SdCardNotice(app, s.isAdmin && !s.demo)
    ForgottenNotice(app)
    WarningNotice(app)
    if (s.isAdmin) RestartDialog(app)
    if (showRess) {
        androidx.compose.runtime.CompositionLocalProvider(LocalControlLock provides controlLock) { RessScreen(app, s.isAdmin) { if (app.stayInSettings) showSettings = true; app.stayInSettings = false; showRess = false } }
        return
    }
    ReportPage(app, if (showSettings) null else when (tabs.getOrNull(pager.currentPage)?.id) {
        "dash" -> "dashboard"
        "stats" -> "statistieken"
        "dess" -> "ress"
        "jk" -> if (app.healthOpen) "accugezondheid" else "jkbms"
        "ev" -> "laadpaal"
        else -> null
    })
    val context = LocalContext.current
    var refreshing by remember { mutableStateOf(false) }
    var refreshNote by remember { mutableStateOf<RefreshNote?>(null) }

    /** Schrijft een waarde, met foutmelding als het niet lukt. */
    val send: (Pair<String, Any>) -> Unit = { (path, value) ->
        if (!s.canControl) Toast.makeText(context, com.victronapp.victron.RessStore.GUEST, Toast.LENGTH_SHORT).show()
        // De laadpaal gaat buiten RESS om, dus hier zelf tegenhouden
        else if (app.ress.learning() != null) Toast.makeText(context, com.victronapp.victron.RessStore.LEARNING, Toast.LENGTH_LONG).show()
        else if (app.ress.off() != null && com.victronapp.victron.VictronCommands.startsCharging(path, value)) Toast.makeText(context, app.ress.refusal(), Toast.LENGTH_LONG).show()
        else if (path.startsWith("evcharger/")) app.evOrders.send(path, value)
        else scope.launch {
            try {
                app.connection.write(path, value)
            } catch (e: Throwable) {
                Toast.makeText(context, "Mislukt: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // Verversen (omlaag trekken): opnieuw verbinden en VRM ophalen
    val doRefresh: () -> Unit = {
        refreshing = true
        scope.launch {
            val started = System.currentTimeMillis()
            val ok = app.connection.reconnectNow()
            app.stats.refreshAll()
            app.accuForecast.refreshNow()
            // Animatie minstens 0,8 s tonen, ook als het meteen klaar is (Demo)
            kotlinx.coroutines.delay((800 - (System.currentTimeMillis() - started)).coerceAtLeast(0))
            val vrmErr = app.stats.state.value.error
            refreshing = false
            val t = java.time.LocalTime.now(java.time.ZoneId.of("Europe/Amsterdam")).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
            refreshNote = when {
                !ok -> RefreshNote("Cerbo niet bereikbaar", false)
                vrmErr != null && app.stats.configured -> RefreshNote("VRM niet bereikbaar", false)
                else -> RefreshNote("Bijgewerkt $t", true)
            }
        }
    }

    HoldToLock({ app.sessions.lock() }) {
    androidx.compose.runtime.CompositionLocalProvider(LocalControlLock provides controlLock) {
    Scaffold(
        topBar = {
            // Bovenbalk: links ESS (het deel waar je in zit), tag in het midden tussen de knoppen, rechts het tandwiel.
            Row(
                Modifier.fillMaxWidth().background(com.victronapp.ui.theme.VC.Bg).statusBarsPadding().height(64.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PartButton(ress = false) {
                    // Naar RESS (Status), of naar de RESS-instellingen als de instellingen open staan
                    app.stayInSettings = showSettings; if (!showSettings) app.lastRessTab = 0; showSettings = false; showRess = true
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    ConnTag(
                        if (refreshing) "Verbinden…" else when (val c = conn) {
                            is ConnState.Connected -> if (s.demo) "● DEMO" else "● ${c.via}"
                            is ConnState.Restoring -> "● ${c.via}"
                            is ConnState.Connecting -> "… ${c.via}"
                            is ConnState.Failed -> "Offline"
                            ConnState.Idle -> "Offline"
                        },
                        if (s.demo) DemoOrange else if (conn is ConnState.Restoring) com.victronapp.ui.theme.VC.Muted else androidx.compose.ui.graphics.Color.Unspecified,
                    ) { app.connection.reconnect() }
                }
                SettingsGear(showSettings) { showSettings = !showSettings }
                ManualButton {
                    app.manual = if (showSettings) "set" else when (val id = tabs.getOrNull(pager.currentPage)?.id) { "jk" -> if (app.healthOpen) "gez" else "jk"; else -> id ?: MANUAL_ALL }
                }
            }
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = !showSettings && pager.currentPage == i,
                        onClick = { showSettings = false; scope.launch { pager.animateScrollToPage(i) } },
                        icon = { Icon(t.icon, null) },
                        label = {
                            val ress = t.id == "dess" && ressOn
                            Text(if (ress) "RESS" else t.label, maxLines = 1, softWrap = false,
                                // Middelste tab: DESS groen of RESS oranje, naar wat er op de Cerbo actief is
                                color = if (ress) com.victronapp.ui.theme.VC.Sun else if (t.id == "dess") com.victronapp.ui.theme.VC.Green else androidx.compose.ui.graphics.Color.Unspecified,
                                style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(letterSpacing = (-0.2).sp))
                        },
                        alwaysShowLabel = true,
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
          // Streep onder de bovenbalk: groen in ESS (oranje in RESS).
          Box(Modifier.fillMaxWidth().height(2.dp).background(com.victronapp.ui.theme.VC.Green))
          if (s.demo) DemoBar(app)
          ForgottenBar(app)
          PullRefresh(refreshing, doRefresh, Modifier.weight(1f)) {
          Box(Modifier.fillMaxSize()) {
            if (showSettings) {
                androidx.activity.compose.BackHandler { showSettings = false }
                SettingsScreen(app, biometric)
            } else {
                // Swipen tussen de schermen; bij het eerste en laatste scherm houdt het op.
                HorizontalPager(state = pager, beyondViewportPageCount = 0) { page ->
                    when (tabs.getOrNull(page)?.id) {
                        "dash" -> DashboardScreen(app, conn, send)
                        "stats" -> StatsScreen(app, pager.settledPage == page)
                        "dess" -> DessScreen(app, s.isAdmin)
                        "jk" -> JkBmsScreen(app, s.isAdmin)
                        "ev" -> EvScreen(app, s.isAdmin, config.options.confirmCritical, send)
                        else -> {}
                    }
                }
            }
            RefreshPill(refreshNote, { refreshNote = null }, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
          }
          }
        }
    }
    }
    }
}

/** Laat RESS weten welke pagina open staat zolang deze op het scherm is (dus niet na vergrendelen). */
@Composable
fun ReportPage(app: VictronApp, page: String?) {
    androidx.compose.runtime.LaunchedEffect(page) { app.ress.openPage.page.value = page }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { app.ress.openPage.page.value = null } }
}

private data class TabDef(val id: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

/** Bevestiging van een widget-actie in de app (na pincode of vingerafdruk). */
@Composable
fun WidgetActionDialog(app: VictronApp, action: WidgetAction, biometric: Biometric, onDone: () -> Unit, run: () -> Unit) {
    val session by app.sessions.session.collectAsState()
    val s = session ?: return
    var open by remember { mutableStateOf(true) }
    if (!open) return
    val close = { open = false; onDone() }
    val config = app.repo.config.value
    PinConfirmDialog(
        title = action.label,
        text = "Bevestig met je pincode om \"${action.label}\" uit te voeren.",
        onDismiss = close,
        onBiometric = if (config.options.allowBiometric && s.account.biometric) {
            { biometric("Bevestig ${action.label}") { run(); close() } }
        } else null,
        verify = { app.sessions.verifyPinOf(s.account, it) },
        onConfirmed = { run(); close() },
    )
}
