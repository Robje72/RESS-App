package com.victronapp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.Application
import com.victronapp.data.ConfigRepository
import com.victronapp.data.SessionManager
import com.victronapp.security.SecureStore
import com.victronapp.victron.ConnectionManager
import com.victronapp.victron.SnapshotStore
import com.victronapp.victron.VrmStats
import androidx.glance.appwidget.updateAll
import com.victronapp.widget.WidgetRefreshWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class VictronApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var repo: ConfigRepository
        private set
    lateinit var sessions: SessionManager
        private set
    lateinit var snapshots: SnapshotStore
        private set
    lateinit var connection: ConnectionManager
        private set
    lateinit var stats: VrmStats
        private set
    lateinit var timer: com.victronapp.timer.EvTimerStore
        private set
    /** Timer die de app toont: telefoon of Cerbo. */
    val activeTimer by lazy { com.victronapp.timer.ActiveTimer(this, scope) }
    /** RESS-gegevens van de Cerbo (Node-RED). */
    val ress by lazy { com.victronapp.victron.RessStore(this, scope, connection) }
    /** Bediening van de laadpaal, met de melding of de klik is aangekomen. */
    val evOrders by lazy { com.victronapp.victron.EvOrders(scope, connection.values) { path, value -> connection.write(path, value) } }
    /** Prognose naast de accu (wanneer Min SoC of het laaddoel bereikt wordt). */
    val accuForecast by lazy { com.victronapp.victron.AccuForecast(this, scope) }
    /** Laatst geopende scherm, zodat de app na vergrendelen en ontgrendelen daar terugkeert (alleen zolang de app in het geheugen staat). */
    var lastPage = 0
    var lastInRess = false
    /** Wisselen tussen ESS en RESS vanuit Instellingen: in Instellingen blijven. */
    var stayInSettings = false
    /** Bedrijfslogo bij het starten is getoond (één keer per keer dat de app opstart). */
    var logoShown = false
    /** Handmatige RESS-stand: (stand, begintijd) voor de aftelklok. */
    var manualStart: Pair<String, Long>? = null
    var lastRessTab = 0
    /** Bij JK-BMS staat Accugezondheid open in plaats van de BMS-gegevens. */
    var healthOpen by androidx.compose.runtime.mutableStateOf(false)
    /** Vraag om bij JK-BMS meteen Accugezondheid (true) of de BMS-gegevens (false) te openen; null = geen vraag. */
    var openHealth by androidx.compose.runtime.mutableStateOf<Boolean?>(null)
    /** De handleiding: null = dicht, MANUAL_ALL = helemaal, anders de sleutel van een pagina. */
    var manual by androidx.compose.runtime.mutableStateOf<String?>(null)
    /** Bestand van het dashboard, gekozen op een nieuwe telefoon. Het gaat verder zodra een beheerder inlogt. Alleen in het geheugen en versleuteld. */
    var pendingImport by androidx.compose.runtime.mutableStateOf<org.json.JSONObject?>(null)
    /** Versie van de toegangsmodule waarvan de melding met Later is gesloten; komt terug bij de volgende aanmelding. */
    var moduleLater by androidx.compose.runtime.mutableStateOf<String?>(null)
    /** De melding over de SD-kaart is met Later gesloten; komt terug bij de volgende aanmelding. */
    var cardLater by androidx.compose.runtime.mutableStateOf(false)
    /** Meldingen Pincode vergeten waarvoor een beheerder Later koos of die al bekeken zijn. */
    var forgottenSeen by androidx.compose.runtime.mutableStateOf<Set<String>>(emptySet())
    /** Blok dat bij het openen van Instellingen (ESS of RESS) meteen open moet. */
    var openSection by androidx.compose.runtime.mutableStateOf<String?>(null)
    /** De melding van een nieuwe toegangsmodule staat open. */
    var moduleOpen by androidx.compose.runtime.mutableStateOf(false)
    /** Bestand van de app met zijn pincode, net geopend op een nieuwe telefoon: is de Cerbo nog leeg, dan gaat het daar ook in. Alleen in het geheugen. */
    var pendingEmpty by androidx.compose.runtime.mutableStateOf<Pair<org.json.JSONObject, String>?>(null)

    /** Dag waarvan Verloop open staat bij RESS Planning; null = dicht. */
    var courseDay by androidx.compose.runtime.mutableStateOf<java.time.LocalDate?>(null)
    /** Het venster Node-RED herstarten staat open. */
    var restartOpen by androidx.compose.runtime.mutableStateOf(false)
    /** Pagina die de handleiding wil openen (zelfde sleutels), of null. */
    var goTo by androidx.compose.runtime.mutableStateOf<String?>(null)
    /** Gebruikers van de Cerbo (RESS-toegangsmodule); null-lijst = accounts op de telefoon. */
    val cerbo by lazy { com.victronapp.victron.CerboAccountStore(this, scope, connection) }

    override fun onCreate() {
        super.onCreate()
        repo = ConfigRepository(SecureStore(this))
        sessions = SessionManager(repo)
        snapshots = SnapshotStore(this)
        connection = ConnectionManager(scope, repo, snapshots, ::mobileNetwork)
        // Wifi, mobiel of VPN erbij of eraf: van VRM meteen terug naar de Cerbo zelf als dat kan
        runCatching {
            getSystemService(android.net.ConnectivityManager::class.java)?.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) { connection.onNetwork() }
            })
        }
        stats = VrmStats(scope, repo, getSharedPreferences("statistieken", MODE_PRIVATE), { ress }) {
            when (connection.state.value) {
                is com.victronapp.victron.ConnState.Connected -> connection.mqtt.isLocal
                is com.victronapp.victron.ConnState.Failed -> false
                else -> null
            }
        }
        sessions.onDemoEnd = { setDemo(false) }
        timer = com.victronapp.timer.EvTimerStore(this)
        com.victronapp.timer.TimerScheduler.schedule(this, timer.timer.value)
        WidgetRefreshWorker.schedule(this)
        activeTimer
        ress
        accuForecast // meet meteen mee, zodat de prognose er snel staat
        // Ingelogd: geen pincode meer nodig, dus onderweg vanzelf via VRM. Kwam er nog geen verbinding, dan nu opnieuw proberen.
        scope.launch {
            sessions.session.collect { s ->
                val auto = s != null && !s.demo
                val was = connection.autoVrm
                connection.autoVrm = auto
                ress.viewOnly = s?.canControl == false
                if (auto && !was && connection.state.value !is com.victronapp.victron.ConnState.Connected) connection.reconnect()
            }
        }
        // Pagina Laadpaal verlaten (andere pagina, Instellingen of vergrendelen): keuzes die niet gestart zijn vervallen. Kort wegvegen of draaien telt niet.
        scope.launch {
            var was = false
            ress.openPage.page.collectLatest { p ->
                if (p == "laadpaal") was = true
                else if (was) { kotlinx.coroutines.delay(1_000); was = false; activeTimer.leave(); ress.smart.leave() }
            }
        }
        // Ander account bij de widget, of een andere rol: meteen laten zien
        scope.launch {
            repo.config.map { c -> c.widget to c.accounts.map { it.id to it.role } }.distinctUntilChanged().drop(1).collect { com.victronapp.widget.VictronWidget().updateAll(this@VictronApp) }
        }
        // Namen, rollen en actief van de Cerbo overnemen in de accounts op de telefoon (voor rechten, vingerafdruk en onderweg inloggen).
        scope.launch { cerbo.list.collect { syncAccounts() } }
    }

    private fun syncAccounts() {
        val l = cerbo.list.value ?: return
        val gone = repo.syncCerbo(l.accounts, l.ts)
        sessions.syncAccount()
        if (gone.isNotEmpty()) sessions.pinsGone(gone)
    }

    /** De app wijzigt zelf een pincode op de Cerbo: [block] doet dat en bewaart hem hier. [ids] = de accounts op de Cerbo waar het om kan gaan. */
    suspend fun <T> ownPin(ids: Collection<String>, block: suspend () -> T): T {
        repo.ownPins = ids.toSet()
        try { return block() } finally { repo.ownPins = emptySet(); syncAccounts() }
    }

    private var demoStarting = false

    /** Demo vanaf het inlogscherm: zonder account en zonder verbinding. De demo opent pas als overal verzonnen gegevens staan. */
    fun startDemo() {
        if (demoStarting) return
        demoStarting = true
        setDemo(true)
        scope.launch {
            val ready = kotlinx.coroutines.withTimeoutOrNull(3_000) { connection.values.first { it["battery/2/Mgmt/Connection"] == "Demo" } } != null
            demoStarting = false
            if (ready) sessions.startDemo { com.victronapp.victron.Demo.config(it) } else setDemo(false)
        }
    }

    private fun setDemo(on: Boolean) {
        ress.demo = on
        activeTimer.setDemo(on)
        connection.setDemo(on)
        stats.setDemo(on)
        accuForecast.reset()
        lastPage = 0; lastInRess = false; lastRessTab = 0; manualStart = null; healthOpen = false; stayInSettings = false
        if (!on) connection.start()
    }

    /** Kenmerk van het mobiele netwerk waar de telefoon nu op zit; null op wifi, bekabeld of zonder netwerk. */
    private fun mobileNetwork(): Long? = runCatching {
        val cm = getSystemService(android.net.ConnectivityManager::class.java) ?: return null
        val network = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(network) ?: return null
        network.networkHandle.takeIf {
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) &&
                !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
        }
    }.getOrNull()

    /** De verbinding is zonder inloggen naar een andere Cerbo gezet: niets van de vorige Cerbo op de telefoon laten staan. */
    fun forgetCerbo() { ress.forget(); snapshots.clear(); stats.forget() }
}
