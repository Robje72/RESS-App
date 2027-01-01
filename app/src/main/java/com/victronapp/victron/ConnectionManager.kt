package com.victronapp.victron

import com.victronapp.data.ConfigRepository
import com.victronapp.data.ConnectionConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

sealed interface ConnState {
    data object Idle : ConnState
    data class Connecting(val via: String) : ConnState
    data class Connected(val via: String) : ConnState
    /** Net nog verbonden via [via]; de app herstelt de verbinding op de achtergrond en toont zolang de laatste gegevens. */
    data class Restoring(val via: String) : ConnState
    data class Failed(val message: String) : ConnState
}

/** Kiest het pad: eerst lokaal (Cerbo), dan VPN (als aan), anders VRM. */
class ConnectionManager(
    private val scope: CoroutineScope,
    private val repo: ConfigRepository,
    private val snapshots: SnapshotStore,
    /** Kenmerk van het mobiele netwerk, of null op wifi of zonder netwerk. */
    private val mobileNetwork: () -> Long? = { null },
    /** Antwoordt er iets op dit adres? */
    private val reachable: suspend (MqttTarget) -> Boolean = ::answers,
) {
    val mqtt = VictronMqtt(scope)
    private val demoValues = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Any?>?>(null)
    val isDemo get() = demoValues.value != null

    /** Live waarden, of de vaste voorbeeldwaarden als Demo actief is. */
    val values: StateFlow<Map<String, Any?>> =
        kotlinx.coroutines.flow.combine(mqtt.values, demoValues) { live, demo -> demo ?: live }
            .stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyMap())

    /** Demo aan: verbinding dicht en voorbeeldwaarden tonen. Demo uit: terug naar live. */
    fun setDemo(on: Boolean) {
        if (on) {
            if (demoValues.value != null) return
            Demo.reset()
            demoValues.value = Demo.values()
            stop()
            _vpnDown.value = false; _offline.value = false
            _state.value = ConnState.Connected("DEMO")
            // Een knop in de demo werkt meteen; verder schuiven de waarden mee met de klok
            demoJob = scope.launch {
                launch { Demo.state.collect { demoValues.update { v -> v?.let { Demo.values() } } } }
                while (true) { delay(10_000); demoValues.update { v -> v?.let { Demo.values() } } }
            }
        } else if (demoValues.value != null) {
            demoJob?.cancel(); demoJob = null
            demoValues.value = null
            _state.value = ConnState.Idle
        }
    }

    private var demoJob: Job? = null
    /** Tijdens de demo zegt een verbinding die nog bezig was niets meer. */
    private fun show(s: ConnState) { if (demoValues.value == null) _state.value = s }

    private val _state = MutableStateFlow<ConnState>(ConnState.Idle)
    val state: StateFlow<ConnState> = _state

    /** Lokaal én VPN mislukten terwijl VPN aan staat: de app wacht met VRM en vraagt "Opnieuw" of "Via VRM". */
    private val _vpnDown = MutableStateFlow(false)
    val vpnDown: StateFlow<Boolean> = _vpnDown

    /** Gebruiker koos in de pop-up "Via VRM": tot de volgende lokale/VPN-verbinding mag VRM zonder te vragen. */
    @Volatile private var vrmChosen = false

    /**
     * Ingelogd (geen pincode nodig): lukken lokaal en VPN niet, dan zonder te vragen via VRM. Op het inlogscherm niet,
     * want inloggen met pincode kan alleen thuis of via VPN.
     */
    @Volatile var autoVrm = false

    /** Ingelogd en ook VRM niet bereikbaar: de app vraagt of internet aan staat. */
    private val _offline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline

    /** Pop-up: "Via VRM". */
    fun useVrm() { vrmChosen = true; _vpnDown.value = false; reconnect() }

    /** Pad en mobiel netwerk van de laatste gelukte verbinding. */
    @Volatile private var lastVia: String? = null
    @Volatile private var lastNetwork: Long? = null
    /** App in beeld; op de achtergrond sinds [hiddenSince]. */
    @Volatile private var visible = true
    @Volatile private var hiddenSince = 0L
    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        // De verbroken status is bij HiveMQ pas na deze melding zichtbaar, daarom even wachten.
        mqtt.onLost = { scope.launch { delay(300); wake.trySend(Unit) } }
    }

    private val mutex = Mutex()
    private var watchdog: Job? = null
    private var snapshotJob: Job? = null

    fun start() {
        if (demoValues.value != null) return
        if (watchdog?.isActive == true) return
        watchdog = scope.launch {
            while (true) {
                check()
                withTimeoutOrNull(15_000) { wake.receive() }
            }
        }
        snapshotJob = scope.launch {
            mqtt.values.collect { if (it.isNotEmpty()) snapshots.save(it) }
        }
    }

    fun stop() {
        watchdog?.cancel(); watchdog = null
        snapshotJob?.cancel(); snapshotJob = null
        scope.launch { mutex.withLock { mqtt.disconnect() }; if (demoValues.value == null) _state.value = ConnState.Idle }
    }

    /**
     * Herstelt een weggevallen verbinding. Zijn de gegevens niet ouder dan [KEEP_MS] en stond de verbinding er net nog, dan stil:
     * de laatste gegevens blijven staan en er komt geen melding. Op de achtergrond alleen stil en hooguit [KEEP_MS] lang.
     */
    private suspend fun check() {
        if (mqtt.isConnected()) {
            if (visible && !mqtt.isLocal && System.currentTimeMillis() >= nextUp) stepUp()
            return
        }
        val now = System.currentTimeMillis()
        val wasUp = _state.value is ConnState.Connected || _state.value is ConnState.Restoring
        val quiet = wasUp && lastVia != null && now - mqtt.lastData <= KEEP_MS
        if (!visible && (!quiet || now - hiddenSince > KEEP_MS)) return
        connect(quiet)
    }

    // ---- Van VRM terug naar thuis of VPN ----
    private val upMutex = Mutex()
    /** Wanneer de app weer kijkt of thuis of VPN bereikbaar is, en hoe vaak dat al niet lukte. */
    @Volatile private var nextUp = 0L
    @Volatile private var upTries = 0
    /** Schrijft er iets via de verbinding, dan nu niet overstappen. */
    private val writing = java.util.concurrent.atomic.AtomicInteger()

    /** Ander netwerk (wifi, mobiel of VPN): zit de app op VRM, dan meteen kijken of het thuis of via VPN kan. */
    fun onNetwork() {
        upTries = 0; nextUp = 0
        if (demoValues.value == null && mqtt.isConnected() && !mqtt.isLocal) wake.trySend(Unit)
    }

    /**
     * Zit de app op VRM, kijk dan of de Cerbo thuis of via VPN bereikbaar is en stap over. De verbinding via VRM blijft staan tot vaststaat dat
     * de andere werkt. Steeds minder vaak, hooguit elke [UP_MAX_MS]. true = de app is nu rechtstreeks met de Cerbo verbonden.
     */
    suspend fun stepUp(): Boolean = upMutex.withLock {
        if (demoValues.value != null || !mqtt.isConnected()) return false
        if (mqtt.isLocal) return true
        if (writing.get() > 0) return false
        nextUp = System.currentTimeMillis() + minOf(UP_MIN_MS shl minOf(upTries++, 10), UP_MAX_MS)
        val cfg = repo.config.value.connection
        val target = targets(cfg).filter { it.label != VRM }.firstOrNull { works(it, cfg) } ?: return false
        if (!mqtt.isConnected() || writing.get() > 0) return false
        connect(quiet = true, up = target.label)
        mqtt.isConnected() && mqtt.isLocal
    }

    private suspend fun works(target: MqttTarget, cfg: ConnectionConfig): Boolean {
        if (!reachable(target)) return false
        val tester = VictronMqtt(scope)
        return try { tester.connect(target, cfg.portalId); true } catch (e: kotlinx.coroutines.CancellationException) { if (e is kotlinx.coroutines.TimeoutCancellationException) false else throw e }
            catch (e: Throwable) { false } finally { tester.disconnect() }
    }

    fun onBackground() { hiddenSince = System.currentTimeMillis(); visible = false }

    /** Terug in de app: niet wachten op de volgende controle. Stond de verbinding stil, dan eerst kijken of hij nog leeft. */
    fun onForeground() {
        visible = true
        upTries = 0; nextUp = 0
        if (demoValues.value != null || watchdog?.isActive != true) return
        scope.launch {
            if (mqtt.isConnected() && System.currentTimeMillis() - mqtt.lastData > 10_000 && !mqtt.alive())
                mutex.withLock { if (System.currentTimeMillis() - mqtt.lastData > 10_000) mqtt.disconnect() }
            wake.trySend(Unit)
        }
    }

    fun reconnect() = scope.launch { reconnectNow() }

    /** Opnieuw verbinden en wachten op het resultaat (ververs-knop). */
    suspend fun reconnectNow(): Boolean {
        if (demoValues.value != null) return true
        mutex.withLock { mqtt.disconnect() }
        return connect(quiet = false)
    }

    /**
     * Eerst thuis, dan VPN, dan VRM. Stil herstellen op hetzelfde mobiele netwerk begint met het pad dat net nog werkte:
     * onderweg is de Cerbo thuis toch niet bereikbaar. Op wifi altijd eerst thuis.
     */
    private fun order(list: List<MqttTarget>, quiet: Boolean): List<MqttTarget> {
        val network = mobileNetwork()
        val last = lastVia
        if (!quiet || network == null || network != lastNetwork || (last == VRM && !autoVrm)) return list
        return list.sortedByDescending { it.label == last }
    }

    /** [up]: overstappen van VRM naar dit pad. */
    private suspend fun connect(quiet: Boolean, up: String? = null): Boolean = mutex.withLock {
        if (demoValues.value != null) return@withLock false
        if (mqtt.isConnected() && (up == null || mqtt.isLocal)) return@withLock true // een andere poging was net klaar
        val cfg = repo.config.value.connection
        val errors = mutableListOf<String>()
        val failed = mutableSetOf<String>()
        val via = lastVia
        if (quiet && via != null) show(ConnState.Restoring(via))
        for (target in if (up != null) targets(cfg).sortedByDescending { it.label == up } else order(targets(cfg), quiet)) {
            if (target.label == VRM && VPN in failed && !vrmChosen && !autoVrm) break // eerst vragen: Opnieuw of Via VRM
            if (!quiet) show(ConnState.Connecting(target.label))
            try {
                mqtt.connect(target, cfg.portalId, keepValues = quiet)
                if (demoValues.value != null) { mqtt.disconnect(); return@withLock false } // intussen de demo geopend
                lastVia = target.label
                lastNetwork = mobileNetwork()
                show(ConnState.Connected(target.label))
                _vpnDown.value = false
                _offline.value = false
                if (target.label != VRM) vrmChosen = false
                // Thuis en VPN zijn net geprobeerd
                else nextUp = System.currentTimeMillis() + UP_MIN_MS
                mqtt.portalId?.let { id ->
                    if (cfg.portalId.isBlank()) repo.update { it.copy(connection = it.connection.copy(portalId = id)) }
                }
                return@withLock true
            } catch (e: Throwable) {
                errors += "${target.label}: ${describeError(e)}"
                failed += target.label
                runCatching { mqtt.disconnect() }
            }
        }
        // Op de achtergrond mislukt: Android houdt het netwerk dan vaak tegen. Geen melding; bij terugkomst opnieuw.
        if (quiet && !visible || demoValues.value != null) return@withLock false
        _vpnDown.value = VPN in failed && !vrmChosen && !autoVrm
        _offline.value = autoVrm && errors.isNotEmpty()
        _state.value = ConnState.Failed(
            if (errors.isEmpty()) "Geen verbinding ingesteld. Vul de gegevens in bij Instellingen → Verbinding."
            else errors.joinToString("\n")
        )
        false
    }

    suspend fun write(path: String, value: Any) {
        if (demoValues.value != null) { delay(600); Demo.write(path, value); return }
        if (!mqtt.isConnected() && !connect(quiet = false)) error("Geen verbinding met de installatie")
        writing.incrementAndGet()
        try { mqtt.write(path, value) } finally { writing.decrementAndGet() }
    }

    /** Test één pad zonder de lopende verbinding te storen. */
    suspend fun test(cfg: ConnectionConfig, label: String): String {
        if (demoValues.value != null) return "Niet beschikbaar in de demo"
        val target = targets(cfg.copy(vpnEnabled = true, vrmEnabled = true)).find { it.label == label }
            ?: return "Niet ingevuld"
        val tester = VictronMqtt(scope)
        return try {
            tester.connect(target, cfg.portalId)
            delay(2500)
            "Verbonden via ${target.label}. Portal ID ${tester.portalId}, ${tester.values.value.size} waarden ontvangen."
        } catch (e: Throwable) {
            "Mislukt: ${describeError(e)}"
        } finally {
            tester.disconnect()
        }
    }

    /**
     * Voor het inlogscherm: lukt lokaal of VPN met deze gegevens? null = gelukt. De melding noemt bewust geen adres, Portal ID of
     * andere bekende gegevens.
     */
    suspend fun probe(cfg: ConnectionConfig): String? {
        var text = ""
        for (target in targets(cfg).filter { it.label != VRM }) {
            val tester = VictronMqtt(scope)
            try {
                tester.connect(target, cfg.portalId)
                return null
            } catch (e: Throwable) {
                text += generateSequence(e) { it.cause }.take(6).joinToString(" ") { (it.message ?: "") + " " + it.javaClass.simpleName }
            } finally {
                tester.disconnect()
            }
        }
        return if ("NOT_AUTHORIZED" in text || "BAD_USER_NAME_OR_PASSWORD" in text) "De Cerbo weigert de gebruikersnaam of het wachtwoord."
        else "Geen verbinding. Controleer het adres, TLS en of wifi of de VPN aan staat. Er is niets gewijzigd."
    }

    companion object {
        /** Leesbare foutmelding, met de onderliggende oorzaak. */
        fun describeError(e: Throwable): String {
            val chain = generateSequence(e) { it.cause }.take(6).toList()
            val text = chain.joinToString(" ") { (it.message ?: "") + " " + it.javaClass.simpleName }
            return when {
                "NOT_AUTHORIZED" in text || "BAD_USER_NAME_OR_PASSWORD" in text ->
                    "Inloggen geweigerd. Controleer e-mailadres en token (wachtwoord is \"Token <token>\", dat doet de app zelf)."
                "SSLHandshake" in text || "CertPath" in text || "Certificate" in text ->
                    "Beveiligde verbinding mislukt (certificaat)."
                "UnknownHost" in text || "UnresolvedAddress" in text -> "Server niet gevonden. Controleer adres en internet."
                "Timeout" in text -> "Geen antwoord (time-out). Controleer adres, poort en of MQTT aan staat."
                "Connection refused" in text || "ConnectException" in text -> "Verbinding geweigerd. Controleer poort en of MQTT aan staat."
                else -> chain.lastOrNull { it.message != null }?.message ?: e.javaClass.simpleName
            } + " [" + chain.last().javaClass.simpleName + "]"
        }

        /** Zo oud mogen de gegevens hooguit zijn om de verbinding stil te herstellen. */
        const val KEEP_MS = 5 * 60_000L

        private const val UP_MIN_MS = 30_000L
        private const val UP_MAX_MS = 5 * 60_000L

        private suspend fun answers(t: MqttTarget): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { java.net.Socket().use { it.connect(java.net.InetSocketAddress(t.host, t.port), 2_500) } }.isSuccess
        }

        const val LOCAL = "Lokaal"
        const val VRM = "VRM"
        const val VPN = "VPN"

        fun targets(cfg: ConnectionConfig): List<MqttTarget> = buildList {
            if (cfg.localHost.isNotBlank()) add(
                MqttTarget(
                    label = LOCAL,
                    host = cfg.localHost.trim(),
                    port = cfg.localPort,
                    tls = cfg.localTls,
                    acceptSelfSigned = true,
                    username = cfg.localUser.ifBlank { null },
                    password = cfg.localPassword,
                )
            )
            if (cfg.vpnEnabled && cfg.vpnHost.isNotBlank()) add(
                MqttTarget(
                    label = VPN,
                    host = cfg.vpnHost.trim(),
                    port = cfg.vpnPort,
                    tls = cfg.vpnTls,
                    acceptSelfSigned = true,
                    username = cfg.localUser.ifBlank { null },
                    password = cfg.localPassword,
                )
            )
            if (cfg.vrmEnabled && cfg.portalId.isNotBlank() && cfg.vrmEmail.isNotBlank() && cfg.vrmToken.isNotBlank()) add(
                MqttTarget(
                    label = VRM,
                    host = VictronMqtt.vrmHost(cfg.portalId),
                    port = 8883,
                    tls = true,
                    acceptSelfSigned = false,
                    victronCa = true,
                    username = cfg.vrmEmail.trim(),
                    password = "Token " + cfg.vrmToken.trim(),
                )
            )
        }
    }
}
