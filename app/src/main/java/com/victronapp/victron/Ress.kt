package com.victronapp.victron

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * RESS: eigen laad- en ontlaadsturing in Node-RED op de Cerbo.
 * De flow publiceert retained JSON op robosoft/ress/{status,schema,analyse,meldingen,instellingen};
 * de app stuurt opdrachten naar robosoft/ress/cmd. Zie docs/ress-mqtt.md voor de velden.
 * Alleen lokaal (wifi): de VRM-broker geeft eigen topics niet door. Onderweg toont de app de laatst bekende gegevens.
 */

data class RessNext(val title: String, val text: String)

data class RessManual(val stand: String, val until: Long)

/** Een apparaat bij Actieve modus. state: laadt | ontlaadt | levert | gepland | rust | onbekend. De teksten komen kant en klaar van RESS. */
data class RessDevice(val id: String, val name: String, val state: String, val text: String, val sub: String)

/** De leersessie (accutest) die nu loopt; RESS weigert dan alle bediening. ready: verwacht einde als tekst, bv. "14:30" of "morgen 02:10". */
data class RessLearning(val step: String, val ready: String, val text: String) {
    /** Wat er nu gebeurt, bv. "laden (stap 1 van 3)". Het stapnummer stuurt RESS alleen in [text]. */
    val doing: String get() {
        val name = when (val s = step.trim().lowercase()) { "rust", "wacht" -> "de accu rust"; else -> s }
        val nr = Regex("""stap (\d+)/(\d+)""").find(text)?.destructured?.let { (a, b) -> "stap $a van $b" }
        return listOfNotNull(name.ifBlank { null }, nr?.let { if (name.isBlank()) it else "($it)" }).joinToString(" ")
    }

    /** Eigen toelichting van RESS; leeg als er alleen de regel staat die [doing] en [ready] al vertellen. */
    val note: String get() = text.takeUnless { it.startsWith("LEERSESSIE:") }.orEmpty()
}

/**
 * De eerste installatie op de Cerbo is nog niet af (vanaf RESS build 70). step: module, beheerder of omvormers.
 * restart: de toegangsmodule is geplaatst, Node-RED moet nog een keer uit en aan.
 */
data class RessSetup(val step: String, val restart: Boolean)

/**
 * RESS stuurt nu niet en weigert opdrachten; alleen de statistieken lopen door. Uitgezet met de hoofdschakelaar (vanaf build 69), of nog
 * niet ingesteld als [setup] is ingevuld. since: moment van uitzetten in ms, 0 = onbekend. dess: staat Dynamic ESS op de Cerbo aan, null = onbekend.
 */
data class RessOff(val since: Long, val dess: Boolean?, val setup: RessSetup? = null) {
    val title: String get() = if (setup == null) "RESS staat uit" else "RESS is nog niet ingesteld"
    /** Wanneer alles weer werkt, als vervolg op een zin. */
    val until: String get() = if (setup == null) "als RESS weer aan staat" else "als de eerste installatie klaar is"
    /** Waarom een opdracht niet doorgaat. */
    val refusal: String get() = "Niet mogelijk: $title."
    /** Bij een timer die niet gestart is, zie TimerRunner. */
    val timer: String get() = "Niet gestart: $title. " + (if (setup == null) "Zet RESS aan" else "Maak de eerste installatie af") + " en start de timer opnieuw."
}

/** placed: geplaatst, Node-RED op de Cerbo moet nog een keer uit en aan. */
data class RessModule(val version: String, val newer: String, val placed: Boolean)

/** Waarom de prijzen of de zonverwachting ontbreken, met kant-en-klare zinnen van RESS. early: morgen is vóór 13:00 nog niet te verwachten, dus geen fout. */
data class RessGap(val head: String, val reason: String, val next: String, val doing: String, val early: Boolean) {
    val text get() = listOf(head, reason, next, doing).filter { it.isNotBlank() }.joinToString(" ") { if (it.last() in ".!?") it else "$it." }
}

/** Wat er ontbreekt (vanaf RESS build 74); null = in orde. */
data class RessGaps(
    val today: RessGap?, val tomorrow: RessGap?, val sun: RessGap?,
    /** De accucapaciteit staat op 0 (vanaf RESS build 77): dan is er geen planning en blijft de accu in de wachtstand. */
    val battery: RessGap? = null,
)

/** Verbruik van de laatste uren tegenover normaal; zoveel telt mee in de planning (vanaf RESS build 83). */
data class UsageNow(val percent: Int, val hours: Double) {
    /** Kleine verschillen zijn niet het noemen waard, net als op het dashboard. */
    val notable get() = Math.abs(percent - 100) >= 10
    val text get() = "$percent% van normaal"
}

data class RessStatus(
    val heartbeat: Long = 0,
    /** Buildnummer van RESS op de Cerbo; null = deze RESS meldt het nog niet. */
    val build: Int? = null,
    /** Versienaam van RESS, zoals "Pre-release 1.0.0" (vanaf RESS build 78); alleen om te tonen, vergelijken gaat op [build]. */
    val version: String? = null,
    /** true = DESS regelt (VRM), false = RESS met eigen blokken. */
    val dess: Boolean = false,
    /** laden | ontladen | wacht | handmatig */
    val mode: String = "",
    val modeText: String = "",
    val soc: Double? = null,
    val kwhMeasured: Double? = null,
    val setpoint: Double? = null,
    val minSoc: Double? = null,
    val sunHours: String = "",
    val sunBonus: Boolean = false,
    val next: RessNext? = null,
    val manual: RessManual? = null,
    /** null = staat uit, te weinig gemeten of een oudere RESS. */
    val usageNow: UsageNow? = null,
    val defaultDuration: Int = 60,
    val warnings: Int = 0,
    val warningText: String = "",
    /** Thuisaccu, laadpaal en zonopbrengst, elk een eigen regel; leeg = RESS stuurt ze niet (t/m build 63). */
    val devices: List<RessDevice> = emptyList(),
    /** null = er loopt geen leersessie, of RESS stuurt het niet (t/m build 68). */
    val learning: RessLearning? = null,
    /** null = RESS staat aan en is ingesteld, of het is een oudere RESS zonder hoofdschakelaar (t/m build 68). */
    val off: RessOff? = null,
    /** Er staat een nieuwere toegangsmodule klaar dan er op de Cerbo draait (vanaf RESS build 70); null = de module is bij, of dat is onbekend. */
    val module: RessModule? = null,
    /** De toegangsmodule is te oud voor backups en de SD-kaart. Vanaf RESS build 75 zegt RESS dat zelf, eerder gold dat voor elke oudere module. */
    val backupBlocked: Boolean = false,
    /** RESS kent backups op de Cerbo en de SD-kaart (vanaf build 73). */
    val knowsBackups: Boolean = false,
    /** null = er is geen kaart en er was er ook geen. */
    val card: SdCard? = null,
    /** RESS meldt de uitkomst van een herberekening (vanaf build 70). */
    val reportsRecalc: Boolean = false,
    /** null = RESS stuurt het niet (t/m build 73). */
    val gaps: RessGaps? = null,
    /** null = er is geen maximum ingevuld, of RESS stuurt het niet (t/m build 77). */
    val bonusMax: BonusMax? = null,
    /** Wat de accu bij laden uit het net echt haalde (vanaf RESS build 81). */
    val reached: ReachedPower = ReachedPower(),
    /** null = RESS kan Node-RED niet herstarten (t/m build 81). */
    val nodeRed: NodeRed? = null,
)

/** Gehaald laadvermogen in W aan de accukant, overdag en 's nachts; null = te weinig gemeten, of de accu haalt het ingestelde vermogen. */
data class ReachedPower(val day: Double? = null, val night: Double? = null) {
    /** Waar de app mee rekent: nooit meer dan is ingesteld. */
    fun charge(isDay: Boolean, set: Double): Double = (if (isDay) day else night)?.takeIf { it > 0 && it < set } ?: set
}

/** Het maximum van de zonnebonus per kalenderjaar (vanaf RESS build 78), in kWh. used: null tot de teller loopt. reached: het maximum is bereikt. text: uitleg van RESS. */
data class BonusMax(val max: Double, val used: Double?, val reached: Boolean, val text: String) {
    val short: String get() = (used?.let { kwh(it) } ?: "-") + " van ${kwh(max)} kWh"
    val explain: String get() = (text + if (reached) "" else " Is het maximum bereikt, dan rekent RESS tot 1 januari met de gewone verkoopformule.").trim()

    private fun kwh(v: Double) = String.format(java.util.Locale("nl", "NL"), "%,d", Math.round(v))
}

/** soc: doel/ondergrens van het blok. measured: gemeten SoC (verleden). forecast: verwachte SoC (vanaf nu). solar: verwachte zonopbrengst in kWh, null = geen voorspelling.
 * solarToBattery: zon die naar de accu ging of naar verwachting gaat in kWh, null = niet gestuurd (RESS t/m build 67). */
data class RessQuarter(
    val start: Long, val mode: String, val buy: Double?, val sell: Double?, val soc: Double?, val kwh: Double,
    val measured: Double? = null, val forecast: Double? = null, val solar: Double? = null,
    val solarToBattery: Double? = null,
    /** Energie naar de auto in kWh (vanaf RESS build 75), geladen of nog gepland; null = de auto laadt dan niet. */
    val car: Double? = null, val carPlanned: Boolean = false,
) {
    /** Half geel in de tijdlijn, net als op het dashboard; niet bij ontladen. */
    val sunCharge get() = mode != "ontladen" && (solarToBattery ?: 0.0) >= SUN_MIN_KWH

    companion object { const val SUN_MIN_KWH = 0.1 }
}

data class RessBlock(val from: String, val to: String, val value: Double?)

data class RessCycle(
    val nr: Int, val margin: Double?,
    val charge: RessBlock?, val wait: RessBlock?, val discharge: RessBlock?,
    val low: Double?, val peak: Double?,
)

data class RessDay(val date: LocalDate, val quarters: List<RessQuarter>, val cycles: List<RessCycle>, val message: String?, val generated: Long? = null) {
    /** Kwartieren van ontlaadblokken met verwachte (of gemeten) energie. Een blok zonder energie is alleen reserve: de accu is er te leeg voor. */
    val realDischarge: Set<Long> by lazy {
        val out = HashSet<Long>(); val run = ArrayList<RessQuarter>()
        fun flush() { if (run.sumOf { kotlin.math.abs(it.kwh) } >= MIN_BLOCK_KWH) run.mapTo(out) { it.start }; run.clear() }
        quarters.sortedBy { it.start }.forEach { q ->
            if (q.mode != "ontladen" || run.lastOrNull()?.let { q.start != it.start + 900_000L } == true) flush()
            if (q.mode == "ontladen") run += q
        }
        flush()
        out
    }

    companion object { const val MIN_BLOCK_KWH = 0.05 }
}

/** Voorlopige planning na de laatste bekende prijs, op gemiddelde prijzen (vanaf RESS build 69). soc: verwacht aan het einde. */
data class RessProvisional(val from: Long, val to: Long, val mode: String, val soc: Double?)

/** Dezelfde regel als op het dashboard, met hooguit drie keer laden; null = er wordt voorlopig niet geladen. */
fun List<RessProvisional>.sentence(now: Long): String? {
    val charge = filter { it.mode == "laden" && it.to > now }.ifEmpty { return null }
    val zone = ZoneId.of("Europe/Amsterdam")
    val time = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
    val day = java.time.format.DateTimeFormatter.ofPattern("EEE", java.util.Locale("nl", "NL"))
    var last: LocalDate? = null
    val parts = charge.take(3).map {
        val a = Instant.ofEpochMilli(it.from).atZone(zone)
        val name = if (a.toLocalDate() != last) a.format(day).trimEnd('.') + " " else ""
        last = a.toLocalDate()
        name + a.format(time) + "–" + Instant.ofEpochMilli(it.to).atZone(zone).format(time)
    }
    return "Daarna voorlopig: laden " + parts.joinToString(", ") + (if (charge.size > 3) " …" else "") +
        ", op gemiddelde prijzen. RESS plant opnieuw zodra de prijzen bekend zijn."
}

data class RessCheck(val label: String, val value: String, val level: String)

data class RessPlanRow(val time: String, val price: Double?, val watt: Double?, val kwh: Double?)

data class RessAnalysis(val checks: List<RessCheck> = emptyList(), val planText: String = "", val planRows: List<RessPlanRow> = emptyList())

data class RessNotice(val text: String, val time: Long, val level: String)

data class RessData(
    val status: RessStatus? = null,
    val days: List<RessDay> = emptyList(),
    /** Leeg = alle kwartieren hebben al een prijs, of een oudere RESS (t/m build 68). */
    val provisional: List<RessProvisional> = emptyList(),
    val analysis: RessAnalysis? = null,
    val notices: List<RessNotice> = emptyList(),
    val settings: Map<String, Any?> = emptyMap(),
)

/** RESTORING: de verbinding wordt stil hersteld; de laatste gegevens staan er nog, bedienen kan zo weer. */
enum class RessLink { LIVE, VRM, UNREACHABLE, OFFLINE, RESTORING }

/** error: waarom RESS de opdracht niet uitvoert, null = aangenomen. body: het hele antwoord. */
data class RessReply(val error: String?, val body: JSONObject?)

class RessStore(context: Context, private val scope: CoroutineScope, private val conn: ConnectionManager) {
    private val prefs = context.getSharedPreferences("ress", Context.MODE_PRIVATE)
    private val raw = HashMap<String, String>()
    private val _data = MutableStateFlow(RessData())
    val data: StateFlow<RessData> = _data
    /** Eigen metingen van de Cerbo; de laatst ontvangen gegevens blijven bewaard voor onderweg. */
    private val _stats = MutableStateFlow(CerboStats())
    val stats: StateFlow<CerboStats> = _stats
    /** Verwachting voor Statistieken (vandaag vanaf nu en morgen); null = RESS stuurt die niet. */
    private val _forecast = MutableStateFlow<EnergyForecast?>(null)
    val forecast: StateFlow<EnergyForecast?> = _forecast
    /** Bedragen voor Statistieken; null = RESS stuurt die niet (t/m build 72). */
    private val _money = MutableStateFlow<Money?>(null)
    val money: StateFlow<Money?> = _money
    /** Waarschuwingen die de gebruiker al in Analyse heeft gezien (tekst als kenmerk). */
    private val _seenWarnings = kotlinx.coroutines.flow.MutableStateFlow(prefs.getString("gezien_waarschuwingen", "") ?: "")
    val seenWarnings: kotlinx.coroutines.flow.StateFlow<String> = _seenWarnings
    fun markWarningsSeen(sig: String) { if (demo) return; _seenWarnings.value = sig; prefs.edit().putString("gezien_waarschuwingen", sig).apply() }

    private var demoJob: kotlinx.coroutines.Job? = null

    /** Demo: verzonnen gegevens in plaats van de Cerbo. Er gaat dan niets naar de Cerbo en er wordt niets bewaard. */
    @Volatile var demo = false
        set(v) {
            if (field == v) return
            field = v
            history.forget(); recalc.close(); restart.reset()
            rebuild(); rebuildStats(); rebuildForecast(); rebuildSmart(); rebuildHealth(); rebuildDevices(); rebuildAlerts()
            demoJob?.cancel()
            // Een knop in de demo werkt meteen; verder schuift de demo mee met de klok
            demoJob = if (v) scope.launch {
                launch { Demo.state.collect { rebuild() } }
                while (true) { kotlinx.coroutines.delay(30_000); rebuild(); rebuildForecast() }
            } else null
        }

    /** Na een knop in de demo die niet via [Demo.command] gaat. */
    internal fun refreshDemo() { if (demo) rebuild() }

    /** Een Gast is ingelogd: alleen kijken. De knoppen zijn dan al dicht; dit houdt ook tegen wat er toch nog doorheen komt. */
    @Volatile var viewOnly = false

    /** Slim laden op de laadpaalpagina. */
    val smart = SmartStore(this, scope)

    /** Accugezondheid en de leersessie. */
    val health = HealthStore(this, scope)

    /** Externe apparaten, alleen voor een beheerder. */
    val devices = DeviceStore(this)

    /** Waarschuwingen over de planning; null = RESS stuurt ze niet (t/m build 79). */
    private val _alerts = MutableStateFlow<RessWarnings?>(null)
    val alerts: StateFlow<RessWarnings?> = _alerts
    /** De waarschuwingen waarvan de gebruiker op deze telefoon op Gezien tikte; alleen die RESS nu nog noemt. */
    private val _seenAlerts = MutableStateFlow(prefs.getString("gezien_planning", "").orEmpty().split('\n').filter { it.isNotBlank() }.toSet())
    val seenAlerts: StateFlow<Set<String>> = _seenAlerts
    fun markAlertSeen(mark: String) {
        val known = _alerts.value?.items.orEmpty().map { it.mark }
        _seenAlerts.value = _seenAlerts.value.filter { it in known }.toSet() + mark
        if (!demo) prefs.edit().putString("gezien_planning", _seenAlerts.value.joinToString("\n")).apply()
    }

    /** Node-RED herstarten, alleen voor een beheerder. */
    val restart = RestartStore(this, scope)
    /** Jouw opstelling en Snel instellen, alleen voor een beheerder. */
    val setup = SetupStore(this)
    /** Node-RED sluit af of start: RESS antwoordt dan niet en de bewaarde berichten zijn oud. */
    val restarting: Boolean get() = restart.busy || _data.value.status.let { it?.nodeRed?.closing == true && System.currentTimeMillis() - it.heartbeat < RestartStore.SLOW_MS }
    private var lastDevices: String? = null
    /** Alleen in het geheugen: een oude waarschuwing zegt niets over nu. */
    private var lastAlerts: String? = null

    /** Bericht dat RESS in deze verbinding stuurde; null = nog niet binnen. */
    fun received(topic: String): String? = conn.mqtt.extra.value[topic]

    /** De instellingen van RESS zijn sinds deze verbinding van de Cerbo gekomen. Eerder niet opslaan: dan staan er oude of standaardwaarden in beeld. */
    val settingsReceived: Flow<Boolean> = kotlinx.coroutines.flow.combine(conn.state, conn.mqtt.extra) { st, m -> demo || st is ConnState.Connected && conn.mqtt.isLocal && m[SETTINGS] != null }

    /** Meldt RESS welke pagina open staat, voor het tempo van verversen. */
    val openPage = OpenPage(
        scope,
        device = prefs.getString("toestel", null) ?: java.util.UUID.randomUUID().toString().take(8).also { prefs.edit().putString("toestel", it).apply() },
        direct = conn.state.map { it is ConnState.Connected && conn.mqtt.isLocal && !demo },
    ) { if (!demo) conn.mqtt.publish(OpenPage.TOPIC, it) }

    init {
        (TOPICS + STAT_TOPICS + EnergyForecast.TOPIC + Money.TOPIC + SmartStore.TOPIC + HealthStore.TOPIC).forEach { t -> prefs.getString(t, null)?.let { raw[t] = it } }
        rebuild(); rebuildStats(); rebuildForecast(); rebuildSmart(); rebuildHealth(); _money.value = Money.parse(raw[Money.TOPIC])
        scope.launch {
            conn.mqtt.extra.collect { m ->
                fun store(topics: List<String>) = topics.count { t ->
                    val v = m[t]
                    (v != null && raw[t] != v && !(t == SETTINGS && v == patchedFrom)).also { if (it) { raw[t] = v!!; prefs.edit().putString(t, v).apply() } }
                } > 0
                if (store(TOPICS)) rebuild()
                if (store(STAT_TOPICS)) rebuildStats()
                if (store(listOf(EnergyForecast.TOPIC))) rebuildForecast()
                if (store(listOf(Money.TOPIC))) _money.value = Money.parse(raw[Money.TOPIC])
                if (store(listOf(SmartStore.TOPIC))) rebuildSmart()
                if (store(listOf(HealthStore.TOPIC))) rebuildHealth()
                // Niet bewaren: het bericht komt op elke telefoon, maar is alleen voor een beheerder
                m[DeviceStore.TOPIC]?.takeIf { it != lastDevices }?.let { lastDevices = it; rebuildDevices() }
                m[RessWarnings.TOPIC]?.takeIf { it != lastAlerts }?.let { lastAlerts = it; rebuildAlerts() }
                smart.retryReset()
            }
        }
        // Vlak na het verbinden kan het laadbericht er al zijn voordat de verbinding telt: dan hier nog eens
        scope.launch { conn.state.collect { if (it is ConnState.Connected) smart.retryReset() } }
    }

    fun link(now: Long): RessLink {
        if (demo) return RessLink.LIVE
        if (conn.state.value is ConnState.Restoring) return RessLink.RESTORING
        if (conn.state.value !is ConnState.Connected) return RessLink.OFFLINE
        if (!conn.mqtt.isLocal) return RessLink.VRM
        if (restarting) return RessLink.UNREACHABLE
        val hb = _data.value.status?.heartbeat ?: 0
        return if (now - hb <= ALIVE_MS) RessLink.LIVE else RessLink.UNREACHABLE
    }

    /**
     * De leersessie die nu loopt; null = geen, of niet bekend (onderweg via VRM, oude status). [status] = een status die net zelf is
     * opgehaald (widget en laadtimer); zonder is het de laatst ontvangen status.
     */
    fun learning(now: Long = System.currentTimeMillis(), status: String? = null): RessLearning? {
        val s = status?.let { parseStatus(it) } ?: _data.value.status
        return s?.learning?.takeIf { demo || now - s.heartbeat <= ALIVE_MS }
    }

    /**
     * RESS staat uit met de hoofdschakelaar of is nog niet ingesteld; null = aan, of niet bekend. Onderweg telt de laatst ontvangen stand, want die blijft zo tot
     * iemand de schakelaar omzet. Thuis telt alleen een status die nog leeft: draait Node-RED niet, dan zegt een oude status niets.
     * [status]: zie [learning].
     */
    fun off(now: Long = System.currentTimeMillis(), status: String? = null): RessOff? {
        val s = status?.let { parseStatus(it) } ?: _data.value.status
        val direct = status != null || conn.mqtt.isLocal
        return s?.off?.takeIf { demo || !direct || now - s.heartbeat <= ALIVE_MS }
    }

    /** Opdracht naar de flow. Alleen thuis (wifi). Voor een Gast, tijdens een leersessie of als RESS uit staat alleen verversen, zie [refusal]. */
    fun send(cmd: String, extra: JSONObject.() -> Unit = {}): Boolean {
        if (demo) { Demo.command(JSONObject().put("cmd", cmd).put("sentAt", System.currentTimeMillis()).apply(extra)); return true }
        if (!conn.mqtt.isLocal || conn.state.value !is ConnState.Connected) return false
        if (cmd != "ververs" && (viewOnly || learning() != null || off() != null)) return false
        val o = JSONObject().put("cmd", cmd).put("sentAt", System.currentTimeMillis())
        o.extra()
        scope.launch { runCatching { conn.mqtt.publish(CMD_TOPIC, o.toString()) } }
        return true
    }

    /** Waarom [send] niets verstuurde. */
    fun refusal(): String = if (viewOnly) GUEST else off()?.refusal ?: if (learning() != null) LEARNING else notSent(link(System.currentTimeMillis()), "Niet gelukt")

    /** Instellingen opslaan en wachten op de uitkomst: RESS slaat niets op als een waarde niet klopt. error = null: opgeslagen. */
    suspend fun saveSettings(block: String, values: JSONObject): RessReply = save("instellingen") { put("blok", block); put("waarden", values) }

    /** Systeemrendement van de zonnepanelen (vanaf RESS build 70); alleen wat gewijzigd is gaat mee. */
    suspend fun saveEfficiency(percent: Int?, auto: Boolean?): RessReply = save("rendement") { percent?.let { put("pct", it) }; auto?.let { put("auto", it) } }

    /** Opdracht die iets wijzigt en waarop RESS antwoordt: volladen, formules, herstel. */
    suspend fun command(cmd: String, fill: JSONObject.() -> Unit): RessReply = save(cmd, fill)

    private suspend fun save(cmd: String, fill: JSONObject.() -> Unit): RessReply {
        var at = 0L
        if (demo) { kotlinx.coroutines.delay(400); send(cmd, fill); return RessReply(null, null) }
        if (!send(cmd) { fill(); at = getLong("sentAt") }) return RessReply(refusal(), null)
        val r = withTimeoutOrNull(10_000) {
            conn.mqtt.extra.mapNotNull { m -> m[CMD_REPLY]?.let { runCatching { JSONObject(it) }.getOrNull() } }.first { it.optLong("sentAt") == at && !RecalcStore.isOutcome(it) }
        } ?: return RessReply("Geen antwoord van RESS. Kijk of de wijziging is overgenomen en probeer het anders opnieuw.", null)
        return RessReply(if (r.optBoolean("ok", false)) null else r.str("melding").ifBlank { "RESS heeft de instellingen niet opgeslagen." }, r)
    }

    /** Prijzen en planning opnieuw laten berekenen. */
    val recalc = RecalcStore(this, scope, conn.mqtt.extra)

    /** Het laatste antwoord op een opdracht, van welke telefoon dan ook. */
    fun reply(): String? = conn.mqtt.extra.value[CMD_REPLY]

    /** Backups maken en terugzetten, hetzelfde bestand als van het dashboard. */
    val transfer = RessTransfer(this)

    /** Dagen terugkijken in Statistieken. */
    val history = HistoryStore(this)

    /** Een dag werkelijk naast gepland. */
    val course = CourseStore(this)

    /**
     * Vraag aan de flow; wacht op het antwoord met hetzelfde id. Andere telefoons krijgen hun antwoord op hetzelfde topic.
     * null = niet thuis of via VPN, of geen antwoord binnen [timeoutMs].
     */
    suspend fun ask(topic: String, reply: String, body: JSONObject, timeoutMs: Long = 10_000): JSONObject? {
        if (demo || !conn.mqtt.isLocal || conn.state.value !is ConnState.Connected) return null
        val id = java.util.UUID.randomUUID().toString()
        body.put("id", id).put("ts", System.currentTimeMillis())
        return withTimeoutOrNull(timeoutMs) {
            if (runCatching { conn.mqtt.publish(topic, body.toString()) }.isFailure) return@withTimeoutOrNull null
            conn.mqtt.extra.mapNotNull { m -> m[reply]?.takeIf { id in it }?.let { runCatching { JSONObject(it) }.getOrNull() } }
                .first { it.optString("id") == id }
        }
    }

    /** Staat de verbinding op VRM of wordt hij net hersteld, dan eerst proberen of de Cerbo nu wel rechtstreeks bereikbaar is. */
    private suspend fun connected(): RessLink {
        fun now() = link(System.currentTimeMillis())
        val first = now()
        if (first == RessLink.RESTORING || first == RessLink.VRM && conn.stepUp()) withTimeoutOrNull(6_000) { while (now() != RessLink.LIVE) kotlinx.coroutines.delay(150) }
        return now()
    }

    /** Waarom een opdracht niet weg kon, en wat je eraan doet. */
    private fun notSent(l: RessLink, start: String = "Niet verstuurd"): String = "$start: " + when (l) {
        RessLink.VRM -> "je bent onderweg verbonden (VRM). Bedienen kan alleen thuis via wifi of via VPN. Ben je thuis of staat VPN aan, tik dan bovenin op VRM om opnieuw te verbinden."
        RessLink.RESTORING -> "de verbinding wordt nog hersteld. Probeer het zo opnieuw."
        RessLink.OFFLINE -> if (conn.state.value is ConnState.Connecting) "de app is nog aan het verbinden. Probeer het zo opnieuw."
            else "er is geen verbinding. Zet wifi of VPN aan en tik bovenin op Offline om opnieuw te verbinden."
        RessLink.UNREACHABLE -> if (restarting) "Node-RED herstart nu. Probeer het over 2 minuten opnieuw." else "RESS op de Cerbo antwoordt niet. Kijk of Node-RED draait en probeer het over een minuut opnieuw."
        RessLink.LIVE -> "probeer het opnieuw."
    }

    /**
     * Opdracht met antwoord (Slim laden, Accugezondheid, backups). error = null: RESS heeft hem aangenomen. Wordt nooit vanzelf herhaald.
     * [always]: mag ook als RESS uit staat of tijdens een leersessie, omdat er niets door verandert.
     */
    suspend fun order(
        topic: String, reply: String, action: String, always: Boolean = false, timeoutMs: Long = 10_000, fill: JSONObject.() -> Unit = {},
    ): RessReply {
        val at = connected()
        if (at != RessLink.LIVE) return RessReply(notSent(at), null)
        if (viewOnly && action != "grafiek") return RessReply(GUEST, null)
        if (!always) off()?.let { return RessReply(it.refusal, null) }
        // Tijdens een leersessie mag alleen de leersessie zelf stoppen; grafieken bekijken kan altijd
        if (!always && learning() != null && !(topic == HealthStore.CMD && action in listOf("stop", "grafiek"))) return RessReply(LEARNING, null)
        val r = ask(topic, reply, JSONObject().put("actie", action).apply(fill), timeoutMs)
            ?: return RessReply("Geen antwoord van RESS. Kijk of de wijziging is overgenomen en probeer het anders opnieuw.", null)
        if (r.optBoolean("ok", false)) return RessReply(null, r)
        val reason = if (r.isNull("fout")) "" else r.optString("fout")
        return RessReply(reason.ifBlank { if (r.optString("code") == "tijd") "Niet uitgevoerd: de klok van de telefoon en die van de Cerbo lopen niet gelijk." else "RESS heeft de opdracht niet uitgevoerd." }, r)
    }

    /** Andere Cerbo ingesteld zonder in te loggen: de bewaarde gegevens (met o.a. adres en VRM-site) van de telefoon halen. */
    fun forget() {
        raw.clear(); lastDevices = null; lastAlerts = null; _seenAlerts.value = emptySet(); restart.reset()
        prefs.edit().clear().apply()
        rebuild(); rebuildForecast(); rebuildSmart(); rebuildHealth(); rebuildDevices(); rebuildAlerts(); _stats.value = CerboStats(); _money.value = null; history.forget()
    }

    private fun rebuildForecast() {
        _forecast.value = if (demo) EnergyForecast.demo(System.currentTimeMillis()) else EnergyForecast.parse(raw[EnergyForecast.TOPIC])
    }

    private fun rebuildAlerts() { _alerts.value = if (demo) null else RessWarnings.parse(lastAlerts) }

    private fun rebuildDevices() = devices.load(lastDevices, demo)

    private fun rebuildHealth() = health.load(raw[HealthStore.TOPIC], demo)

    private fun rebuildSmart() = smart.load(raw[SmartStore.TOPIC], demo)

    private fun demoFetch(): VrmFetch { val d = DemoDay.today(System.currentTimeMillis()); return VrmFetch(DemoDay.start(d.minusDays(5)) + 845 * 60_000L, 26, 30, d.minusDays(35), d.minusDays(6)) }

    private fun rebuildStats() { if (demo) _stats.value = CerboStats(vrmFetch = demoFetch()) else CerboStats.parse(raw[CerboStats.QUARTERS], raw[CerboStats.DAYS])?.let { _stats.value = it } }

    /** Het bericht waarop [patchSettings] een wijziging heeft gezet; zolang RESS niets nieuws stuurt, blijft die staan. */
    @Volatile private var patchedFrom: String? = null

    /** RESS stuurt de instellingen hooguit elke minuut: wat net bevestigd is, staat zo meteen goed in beeld. */
    internal fun patchSettings(change: JSONObject.() -> Unit) {
        if (demo) return
        val text = raw[SETTINGS] ?: return
        val new = runCatching { JSONObject(text).apply(change).toString() }.getOrNull() ?: return
        patchedFrom = conn.mqtt.extra.value[SETTINGS] ?: text
        raw[SETTINGS] = new; rebuild()
    }

    private fun rebuild() {
        val src: Map<String, String> = if (demo) RessDemo.topics() else raw
        _data.value = RessData(
            status = src[STATUS]?.let { parseStatus(it) },
            days = src[SCHEMA]?.let { parseSchema(it) } ?: emptyList(),
            provisional = src[SCHEMA]?.let { parseProvisional(it) } ?: emptyList(),
            analysis = src[ANALYSE]?.let { parseAnalysis(it) },
            notices = src[NOTICES]?.let { parseNotices(it) } ?: emptyList(),
            settings = src[SETTINGS]?.let { parseSettings(it) } ?: emptyMap(),
        )
    }

    companion object {
        const val STATUS = "robosoft/ress/status"
        const val SCHEMA = "robosoft/ress/schema"
        const val ANALYSE = "robosoft/ress/analyse"
        const val NOTICES = "robosoft/ress/meldingen"
        const val SETTINGS = "robosoft/ress/instellingen"
        const val CMD_TOPIC = "robosoft/ress/cmd"
        const val CMD_REPLY = "robosoft/ress/antwoord"
        val TOPICS = listOf(STATUS, SCHEMA, ANALYSE, NOTICES, SETTINGS)
        val STAT_TOPICS = listOf(CerboStats.QUARTERS, CerboStats.DAYS)
        const val ALIVE_MS = 90_000L
        const val GUEST = "Als Gast kun je niets bedienen."
        const val LEARNING = "Niet mogelijk: de leersessie van de accu loopt."
        private val zone = ZoneId.of("Europe/Amsterdam")

        private fun JSONObject.dbl(k: String): Double? = (opt(k) as? Number)?.toDouble()

        fun parseStatus(text: String): RessStatus? = runCatching {
            val o = JSONObject(text)
            RessStatus(
                heartbeat = o.optLong("heartbeat"),
                build = Regex("\\d+").find(o.optString("build"))?.value?.toIntOrNull(),
                version = o.optJSONObject("versie")?.optString("tekst")?.trim()?.takeIf { it.isNotEmpty() },
                dess = o.optBoolean("dess", false),
                mode = o.str("modus"),
                modeText = o.str("modusTekst"),
                soc = o.dbl("soc"),
                kwhMeasured = o.dbl("kwhGemeten"),
                setpoint = o.dbl("setpoint"),
                minSoc = o.dbl("minSoc"),
                sunHours = o.str("zonuren"),
                sunBonus = o.optBoolean("zonnebonus", false),
                next = o.optJSONObject("volgende")?.let { RessNext(it.str("titel"), it.str("tekst")) },
                manual = o.optJSONObject("handmatig")?.let { RessManual(it.str("stand"), it.optLong("tot")) },
                defaultDuration = o.optInt("standaardDuur", 60),
                warnings = o.optInt("waarschuwingen", 0),
                warningText = o.str("waarschuwingTekst"),
                devices = o.optJSONArray("apparaten")?.let { a ->
                    (0 until a.length()).mapNotNull { i -> a.optJSONObject(i) }.map { RessDevice(it.str("id"), it.str("naam"), it.str("stand"), it.str("tekst"), it.str("sub")) }
                }.orEmpty(),
                learning = o.optJSONObject("leersessie")?.takeIf { it.optBoolean("loopt", false) }?.let { RessLearning(it.str("stap"), readyText(it), it.str("tekst")) },
                // Ontbreekt "aan", dan is het een oudere RESS en staat hij aan
                off = if (!o.optBoolean("aan", true)) RessOff(o.optLong("uitSinds"), if (o.isNull("dessCerbo")) null else o.optBoolean("dessCerbo"))
                    else o.optJSONObject("installatie")?.takeIf { it.optBoolean("nodig", false) }?.let {
                        RessOff(0, false, RessSetup(it.str("stap"), it.optJSONObject("module")?.optBoolean("klaargezet", false) == true))
                    },
                module = o.optJSONObject("installatie")?.takeIf { !it.optBoolean("nodig", false) }?.optJSONObject("module")
                    ?.takeIf { it.optBoolean("oud", false) && it.str("versie").isNotBlank() }?.let { RessModule(it.str("versie"), it.str("nieuw"), it.optBoolean("klaargezet", false)) },
                backupBlocked = o.optJSONObject("installatie")?.optJSONObject("module")?.let { if (it.has("backup")) !it.optBoolean("backup", true) else it.optBoolean("oud", false) } ?: false,
                knowsBackups = o.has("sdKaart"),
                card = SdCard.of(o.optJSONObject("sdKaart")),
                bonusMax = o.optJSONObject("zonnebonusMax")?.let { b -> b.dbl("max")?.takeIf { it > 0 }?.let { BonusMax(it, b.dbl("gebruikt"), (b.dbl("bereikt") ?: 0.0) > 0, b.str("tekst")) } },
                reached = o.optJSONObject("laadvermogen")?.let { ReachedPower(it.dbl("dag"), it.dbl("nacht")) } ?: ReachedPower(),
                nodeRed = if (!o.has("nodeRed")) null else o.optJSONObject("nodeRed").let { n -> NodeRed(n?.dbl("gestart")?.toLong()?.takeIf { it > 0 }, n?.optBoolean("herstart", false) == true) },
                usageNow = o.optJSONObject("verbruikNu")?.let { u -> u.dbl("pct")?.let { UsageNow(Math.round(it).toInt(), u.dbl("uren") ?: 4.0) } },
                reportsRecalc = o.has("installatie"),
                gaps = o.optJSONObject("prijzen")?.let { p -> RessGaps(gap(p, "vandaag"), gap(p, "morgen"), gap(p, "zon"), gap(p, "accu")) },
            )
        }.getOrNull()

        private fun gap(p: JSONObject, k: String): RessGap? = p.optJSONObject(k)?.takeIf { !it.optBoolean("ok", true) }
            ?.let { RessGap(it.str("kop"), it.str("reden"), it.str("volgende"), it.str("doet"), it.str("code") == "vroeg") }

        /** klaar: tijdstip in ms, of al een tekst. */
        private fun readyText(o: JSONObject): String {
            val t = (o.opt("klaar") as? Number)?.toLong() ?: return o.str("klaar")
            if (t <= 0) return ""
            val at = java.time.Instant.ofEpochMilli(t).atZone(zone)
            val time = at.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
            return when (at.toLocalDate()) {
                LocalDate.now(zone) -> time
                LocalDate.now(zone).plusDays(1) -> "morgen $time"
                else -> at.format(java.time.format.DateTimeFormatter.ofPattern("dd-MM HH:mm"))
            }
        }

        private fun block(o: JSONObject?, key: String): RessBlock? =
            o?.let { RessBlock(it.str("van"), it.str("tot"), it.dbl(key)) }

        fun parseSchema(text: String): List<RessDay>? = runCatching {
            val days = JSONObject(text).optJSONArray("dagen") ?: JSONArray()
            (0 until days.length()).mapNotNull { i ->
                val d = days.optJSONObject(i) ?: return@mapNotNull null
                val qa = d.optJSONArray("kwartieren") ?: JSONArray()
                val quarters = (0 until qa.length()).mapNotNull { j ->
                    val q = qa.optJSONObject(j) ?: return@mapNotNull null
                    RessQuarter(q.optLong("t"), q.str("modus"), q.dbl("inkoop"), q.dbl("verkoop"), q.dbl("soc"), q.dbl("kwh") ?: 0.0, q.dbl("gemeten"), q.dbl("prognose"), q.dbl("zon"), q.dbl("zonAccu"),
                        q.optJSONObject("autoLaden")?.dbl("kwh"), q.optJSONObject("autoLaden")?.optBoolean("gepland") == true)
                }
                val ca = d.optJSONArray("cycli") ?: JSONArray()
                val cycles = (0 until ca.length()).mapNotNull { j ->
                    val c = ca.optJSONObject(j) ?: return@mapNotNull null
                    RessCycle(
                        c.optInt("nr", j + 1), c.dbl("marge"),
                        block(c.optJSONObject("laden"), "doel"), block(c.optJSONObject("wacht"), "min"),
                        block(c.optJSONObject("ontladen"), "kwartieren"), c.dbl("dal"), c.dbl("piek"),
                    )
                }
                val date = runCatching { LocalDate.parse(d.str("datum")) }.getOrNull()
                    ?: quarters.firstOrNull()?.let { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }
                    ?: return@mapNotNull null
                RessDay(date, quarters, cycles, d.str("melding").ifBlank { null }, d.optLong("gegenereerd").takeIf { it > 0 })
            }
        }.getOrNull()

        fun parseProvisional(text: String): List<RessProvisional>? = runCatching {
            val a = JSONObject(text).optJSONArray("voorlopig") ?: return@runCatching emptyList()
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { RessProvisional(it.optLong("van"), it.optLong("tot"), it.str("modus"), it.dbl("soc")) }
        }.getOrNull()

        fun parseAnalysis(text: String): RessAnalysis? = runCatching {
            val o = JSONObject(text)
            val ra = o.optJSONArray("regels") ?: JSONArray()
            val checks = (0 until ra.length()).mapNotNull { i ->
                ra.optJSONObject(i)?.let { RessCheck(it.str("label"), it.str("waarde"), it.str("niveau")) }
            }
            val plan = o.optJSONObject("ontlaadplan")
            val rows = plan?.optJSONArray("rijen") ?: JSONArray()
            RessAnalysis(checks, plan?.str("tekst") ?: "", (0 until rows.length()).mapNotNull { i ->
                rows.optJSONObject(i)?.let { RessPlanRow(it.str("t"), it.dbl("prijs"), it.dbl("w"), it.dbl("kwh")) }
            })
        }.getOrNull()

        fun parseNotices(text: String): List<RessNotice>? = runCatching {
            val a = JSONObject(text).optJSONArray("items") ?: JSONArray()
            (0 until a.length()).mapNotNull { i ->
                a.optJSONObject(i)?.let { RessNotice(it.str("tekst"), it.optLong("tijd"), it.str("niveau")) }
            }
        }.getOrNull()

        fun parseSettings(text: String): Map<String, Any?>? = runCatching {
            val o = JSONObject(text)
            o.keys().asSequence().associateWith { k -> o.opt(k).takeIf { it != JSONObject.NULL } }
        }.getOrNull()
    }
}

/** Systeemrendement van de zonnepanelen; null = RESS stuurt het niet mee (tot en met build 69). */
data class SolarEfficiency(val percent: Int, val auto: Boolean, /** Uit de metingen; null = nog te weinig bruikbare dagen. */ val calculated: Int?, val days: Int) {
    val explain get() = (if (calculated != null) "Berekend uit de laatste $days bruikbare dagen: $calculated%." else "Nog te weinig bruikbare dagen ($days van 5).") + " Bijstellen gaat elke nacht met hooguit 2%."

    companion object {
        val RANGE = 50..100
        fun of(settings: Map<String, Any?>): SolarEfficiency? = (settings["zonRendement"] as? JSONObject)?.let { o ->
            SolarEfficiency(Math.round(o.optDouble("pct", 85.0)).toInt(), o.optBoolean("auto", false), if (o.isNull("berekend")) null else Math.round(o.optDouble("berekend")).toInt(), o.optInt("dagen"))
        }
    }
}

/** De omvormers en de aansluiting zoals gekozen bij Snel instellen op het dashboard, als regels om te tonen; leeg = nog niets gekozen. */
fun inverterChoices(settings: Map<String, Any?>): List<Pair<String, String>> {
    val o = settings["omvormers"] as? JSONObject ?: return emptyList()
    fun n(k: String): String? = (o.opt(k) as? Number)?.toDouble()?.takeIf { it > 0 }?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString().replace('.', ',') }
    val own = o.optString("type") == "eigen"
    return listOfNotNull(
        (if (own) "Eigen type" else o.optString("type")).takeIf { it.isNotBlank() }?.let { "Type omvormer" to it },
        if (own) n("eigenW")?.let { "Vermogen per stuk" to "$it W" } else null,
        if (own) n("eigenA")?.let { "Laadstroom per stuk" to "$it A" } else null,
        n("aantal")?.let { "Aantal omvormers" to it },
        n("hoofdA")?.let { "Netaansluiting" to (n("fasen") ?: "1") + " x $it A" },
        n("inA")?.let { "Zekering vóór elke omvormer" to "$it A" },
        n("uitA")?.let { (if (Layout.known(settings)) "Zekering huis" else "Zekering ná elke omvormer") to "$it A" },
        n("laadpaalA")?.let { "Zekering laadpaal" to "$it A" },
        // Vanaf RESS build 82 zijn de accu's ook per stuk bekend
        o.optJSONArray("accus").items().takeIf { it.size > 1 }?.let { l ->
            val one = l.map { a -> SetupInput.plain(a.num("kwh") ?: 0.0) + " kWh, " + SetupInput.plain(a.num("a") ?: 0.0) + " A" }
            "Accu's" to if (one.distinct().size == 1) "${l.size} x ${one[0]}" else one.joinToString("\n")
        },
        n("kwh")?.let { "Accucapaciteit" to "$it kWh" },
        n("accuA")?.let { "Max stroom van de accu" to "$it A" },
        // Ziet de Cerbo de auto zelf, dan doet deze keuze niets
        if (Layout.known(settings) && !Layout.needsCar(Layout.of(settings)?.place, Layout.of(settings)?.meter)) null
        else "'s Nachts laadt een auto" to if (o.optBoolean("auto")) "Ja" else "Nee",
    )
}

/** Een regel van het (ont)laadplan. */
data class PlanLine(val start: Long, val mode: String, val price: Double?, val watt: Double, /** Accustand bij het begin. */ val soc: Double?)

/**
 * Het (ont)laadplan zoals op het dashboard: elk kwartier van nu tot en met het laatste laad- of ontlaadkwartier, ook elk wachtkwartier.
 * Het vermogen komt uit de instellingen, bij laden is het wat de accu echt haalt als dat minder is, bij ontladen vandaag uit de live verdeling. De prijs bij ontladen is wat er overblijft na
 * verlies en slijtage, net als op het dashboard. Leeg = er is niets gepland.
 */
fun RessData.planLines(now: Long, zone: ZoneId = ZoneId.of("Europe/Amsterdam")): List<PlanLine> {
    val step = 900_000L
    val all = days.flatMap { it.quarters }.sortedBy { it.start }
    val last = all.lastOrNull { it.start + step > now && it.mode.lowercase() in setOf("laden", "ontladen") } ?: return emptyList()
    fun num(k: String): Double? = (settings[k] as? Number)?.toDouble()
    fun minute(k: String, def: String): Int = (settings[k] as? String ?: def).split(':', '.').let { (it.getOrNull(0)?.toIntOrNull() ?: 0) % 24 * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }
    val day = minute("dagStart", "06:00"); val night = minute("nachtStart", "21:00").let { if (it == 0) 1440 else it }
    val left = (num("rendement") ?: 100.0).coerceIn(50.0, 100.0) / 100; val wear = num("slijtage") ?: 0.03
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    var before = all.lastOrNull { it.start + step <= now }?.let { it.measured ?: it.forecast }
    val rows = all.filter { it.start + step > now && it.start <= last.start }
    return rows.mapIndexed { i, q ->
        val at = Instant.ofEpochMilli(q.start).atZone(zone)
        val m = at.hour * 60 + at.minute
        val isDay = if (day <= night) m in day until night else m >= day || m < night
        val mode = q.mode.lowercase()
        val watt = when (mode) {
            "laden" -> Math.abs(num(if (isDay) "ladenDag" else "ladenNacht") ?: 0.0).let { status?.reached?.charge(isDay, it) ?: it }
            "ontladen" -> {
                val live = if (at.toLocalDate() == today) analysis?.planRows?.find { it.time == "%02d:%02d".format(at.hour, at.minute) }?.watt else null
                -Math.abs(live ?: num(if (isDay) "ontladenDag" else "ontladenNacht") ?: 0.0)
            }
            else -> num("wachtSetpoint") ?: -50.0
        }
        // De planning geeft de stand aan het einde van een kwartier; die is ook de stand bij het begin van het volgende
        val soc = if (q.start <= now) status?.soc ?: before else before
        // Van het lopende kwartier is alleen de stand van nu bekend: het einde ligt op de lijn naar het volgende kwartier, als dat dezelfde stand heeft
        val next = rows.getOrNull(i + 1)?.takeIf { it.mode == q.mode }?.forecast
        val left15 = ((q.start + step - now).toDouble() / step).coerceIn(0.0, 1.0)
        before = q.forecast ?: if (next != null && soc != null) soc + (next - soc) * left15 / (left15 + 1) else soc ?: q.measured
        PlanLine(q.start, mode, if (mode == "ontladen") q.sell?.let { it * left - wear } else q.buy, watt, soc)
    }
}
