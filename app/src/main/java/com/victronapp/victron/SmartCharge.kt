package com.victronapp.victron

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * Slim laden: RESS plant de laadpaal samen met de thuisaccu en bedient hem zelf. De app toont de planning
 * (robosoft/ress/laden, retained) en stuurt opdrachten (robosoft/ress/laden/cmd); elk krijgt een antwoord.
 * Teksten komen kant en klaar van RESS en zijn alleen om te tonen. Zie docs/ress-mqtt.md.
 */

data class SmartCar(val id: String, val name: String, val capacity: Double, val loss: Double, val label: String, /** null = er is geen lezer (OBD2) ingesteld. */ val obd: CarLink? = null)

/** Accustand uit de auto via een dongle (OBD2, vanaf RESS build 78). */
data class CarLink(
    /** Er is een dongle aan dit profiel gekoppeld. */
    val linked: Boolean,
    /** De lezer heeft een nieuwe sleutel: de dongle moet opnieuw gekoppeld worden. */
    val again: Boolean,
    val type: String?,
    /** Tijdens het laden de gemeten accustand volgen. */
    val follow: Boolean,
    /** Het laadverlies bijstellen met de meting. */
    val learn: Boolean,
    /** De auto achter de dongle is een andere dan in het profiel. */
    val otherCar: Boolean,
    /** Laatste meting; null = nog geen. */
    val at: Long?, val soc: Int?, val km: Double?,
    /** Alle gelezen waarden per groep, alleen wat de auto doorgeeft. */
    val values: List<Pair<String, List<Pair<String, String>>>>,
    /** Moment waarop [values] gelezen zijn. */
    val valuesAt: Long?,
)

/** Gemelde dongle die nog bij geen auto hoort. */
data class NewDongle(val id: String, val soc: Int?, val km: Double?, val at: Long)

/** De lezer bij de laadpaal. online: null = nog niets gehoord. types: id en naam. */
data class CarObd(val online: Boolean?, val found: List<NewDongle>, val types: List<Pair<String, String>>)

/** Meting die RESS tijdens het laden volgt. valid = false: te oud, RESS rekent verder met de geladen kWh. */
data class SmartFollow(val text: String, val valid: Boolean)

/** Uitweg bij te weinig tijd. kind: "16" (16 A, voorrang auto) of "later" (latere eindtijd [ready]). */
data class SmartOption(val kind: String, val title: String, val value: String, val sub: String, val ready: String?)

data class SmartShortage(val title: String, val text: String, val options: List<SmartOption>, val anyway: String, val anywayPct: Int)

/** Kwartier in de grafiek. height 0-100 is de inkoopprijs, color wat de auto doet, battery wat de thuisaccu doet (ARGB). */
data class SmartBar(val start: Long, val height: Float, val color: Long, val battery: Long?, val label: String)

/** Eén cijfer van de planning: waarde met een regel eronder. */
data class SmartFigure(val value: String, val sub: String)

data class SmartSummary(
    val barNow: Int, val barAdded: String, val readyTitle: String,
    val ready: SmartFigure, val cost: SmartFigure, val needed: SmartFigure, val quarters: SmartFigure, val sun: SmartFigure, val battery: SmartFigure,
)

data class SmartSession(val started: Long, val measured: String)

/** Voorstel om de thuisaccu in dure kwartieren voor de auto in te zetten. */
data class SmartAssist(val text: String, val used: Boolean)

/** Vraag na een sessie (leercurve van het laadverlies). */
data class SmartQuestion(val start: Long, val text: String)

data class SmartNotice(val text: String, val color: Long?)

/** Waarom de laadpaal doet wat hij doet, of waarom hij stopte ([id]: "klaar", "hulp", "laag", "aansluiting" of "doorladen"). */
data class SmartReason(val id: String, val text: String, val color: Long?)

/**
 * Er staat geen net op de omvormers (vanaf RESS build 82). RESS houdt het laden van de auto dan tegen, wie het ook startte; het gaat vanzelf
 * verder als het net terug is. Met toestemming laadt hij uit de accu tot [until].
 */
data class GridGone(
    val title: String, val text: String, val color: Long?,
    /** null = de auto laadt niet, "accu" = laadt uit de accu, "net" = het net is terug en hij laadt door tot hij vol is. */
    val phase: String?,
    /** Laadstroom in A per fase, 0 = wacht op het huis. */
    val amps: Int,
    val soc: Int?, val can: Boolean,
    /** De accu is al ver leeg: waarschuwen dat de stroom in huis kan uitvallen. */
    val low: Boolean,
    val bottom: Int, val top: Int, val suggest: Int,
    val capacity: Double?, val houseW: Double?, val phases: Int, val connected: Boolean,
) {
    private fun kwh(pct: Int) = maxOf(0, pct) / 100.0 * (capacity ?: 0.0) * 0.94
    private val known get() = (capacity ?: 0.0) > 0 && houseW != null
    private val house get() = maxOf(150.0, houseW ?: 0.0)

    /** Hoeveel de auto ongeveer krijgt als de accu tot [to] mag; het huis gebruikt intussen ook. null = niet te zeggen. */
    fun carKwh(to: Int): Int? = if (!known || soc == null) null else (maxOf(6, amps) * 230.0 * phases).let { car -> (kwh(soc - to) * car / (car + house)).roundToInt() }

    /** Hoelang het huis daarna nog stroom heeft, tot de accu op 5% staat. */
    fun houseLeft(to: Int): String? = if (!known) null else (kwh(to - 5) * 1000 / house).let { h -> if (h > 48) "meer dan 48 uur" else if (h < 1) "minder dan 1 uur" else "${h.roundToInt()} uur" }

    /** Volgende keuze: per 5%, en per 1% als de accu al ver leeg is. */
    fun step(from: Int, up: Boolean): Int { val s = if (low) 1 else 5; return ((if (up) from / s + 1 else (from + s - 1) / s - 1) * s).coerceIn(bottom, maxOf(bottom, top)) }
}

data class SmartPlan(
    val cars: List<SmartCar> = emptyList(),
    val chosen: String? = null,
    /** Accu van de auto bij aanvang in %, null = nog invullen. */
    val from: Int? = null,
    val goal: Int = 100,
    val goalMin: Int = 25,
    /** Vanaf 75% bij aanvang is het doel altijd 100%. */
    val goalFixed: Boolean = false,
    val ready: String = "07:00",
    val readySub: String = "",
    /** Laadstroom als de thuisaccu ook laadt: "10" of "16". */
    val choice: String = "10",
    val explain: String = "",
    val session: SmartSession? = null,
    val summary: SmartSummary? = null,
    val error: String = "",
    val shortText: String = "",
    val provisional: String = "",
    val shortage: SmartShortage? = null,
    val assist: SmartAssist? = null,
    val noAssist: String = "",
    val bars: List<SmartBar> = emptyList(),
    val moments: List<String> = emptyList(),
    val question: SmartQuestion? = null,
    /** Laadduur die uit aanvang en doel volgt (ms), voor Start/stop en het laadvoorstel. */
    val goalDuration: Long? = null,
    val goalText: String = "",
    /** Regel tijdens een sessie, met auto, doel en eindtijd (vanaf RESS build 73). */
    val runText: String = "",
    /** Er zitten kwartieren op 6 A in de planning (vanaf RESS build 76). */
    val low: Boolean = false,
    /** Regel onder Accu bij aanvang; leeg = zelf invullen. */
    val fromText: String = "",
    /** Accu bij aanvang komt uit de auto. */
    val fromCar: Boolean = false,
    val follow: SmartFollow? = null,
    /** null = geen lezer ingesteld, of een oudere RESS (t/m build 77). */
    val obd: CarObd? = null,
)

/** mode: 1 Start/stop of 2 Stop; start is null bij Stop. */
data class SmartDraft(val mode: Int, val start: Long?, val stop: Long)

data class SmartCharge(
    val ts: Long,
    /** Stand Slim laden is gekozen: de timer op de Cerbo staat uit en de app schrijft niet zelf naar de laadpaal. */
    val on: Boolean,
    /** Er loopt een sessie (Start timer is gedrukt). */
    val running: Boolean,
    val canStart: Boolean,
    val canStop: Boolean,
    /** Per stand (Uit, Start/stop, Stop, Slim laden) of RESS hem nu toestaat. */
    val canMode: List<Boolean>,
    val plan: SmartPlan?,
    val notices: List<SmartNotice> = emptyList(),
    /** RESS bewaart keuzes pas bij Start timer (vanaf build 71) en kent de opdracht om ze terug te zetten. */
    val savesAtStart: Boolean = false,
    /** Planning die op het dashboard gekozen is maar nog niet gestart. */
    val draft: SmartDraft? = null,
    /** null = RESS stuurt nog geen redenen (vóór build 75). */
    val reasons: List<SmartReason>? = null,
    /** De auto laadt na 100% door om de cellen te balanceren, hoogstens tot dit moment. */
    val extendUntil: Long? = null,
    /** null = er is net, of RESS weet het niet (vóór build 82). */
    val gridGone: GridGone? = null,
) {
    companion object {
        private fun JSONObject.text(k: String) = if (isNull(k)) "" else optString(k, "")
        private fun JSONObject.num(k: String) = (opt(k) as? Number)?.toDouble()
        private fun <T> JSONArray?.items(f: (JSONObject) -> T): List<T> =
            if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }.map(f)

        private fun color(s: String): Long? = s.removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { it or 0xFF000000L }

        private const val GREY = 0xFF4A5160
        private val NL = Locale("nl", "NL")

        fun parse(text: String?): SmartCharge? = runCatching {
            val o = JSONObject(text!!)
            val can = o.optJSONArray("standKan")
            SmartCharge(
                ts = o.optLong("ts"),
                on = o.optBoolean("slimStand", false),
                running = o.optBoolean("slimLoopt", false),
                canStart = o.optBoolean("startKan", false),
                canStop = o.optBoolean("stopKan", false),
                canMode = (0..3).map { can?.optBoolean(it, false) ?: false },
                plan = o.optJSONObject("slim")?.let { plan(it) },
                notices = o.optJSONArray("meldingen").items { SmartNotice(it.text("tekst"), color(it.text("kleur"))) }.filter { it.text.isNotBlank() },
                savesAtStart = o.has("concept"),
                reasons = if (o.has("redenen")) o.optJSONArray("redenen").items { SmartReason(it.text("id"), it.text("tekst"), color(it.text("kleur"))) }.filter { it.text.isNotBlank() } else null,
                extendUntil = o.optJSONObject("doorladen")?.num("tot")?.toLong(),
                gridGone = o.optJSONObject("nood")?.let { gone(it) },
                draft = o.optJSONObject("concept")?.let { SmartDraft(it.optInt("stand"), it.num("start")?.toLong()?.takeIf { t -> t > 0 }, it.optLong("stop")) }?.takeIf { it.mode in 1..2 && it.stop > 0 },
            )
        }.getOrNull()

        private fun gone(n: JSONObject): GridGone {
            fun i(k: String) = n.num(k)?.roundToInt()
            val bottom = i("onder") ?: 20
            return GridGone(
                n.text("kop").ifBlank { "Geen netspanning op de omvormers" }, n.text("tekst"), color(n.text("kleur")), n.text("fase").ifBlank { null }, i("a") ?: 0, i("soc"),
                // Zonder grenzen valt er niets te kiezen
                n.optBoolean("kan", false) && i("onder") != null && i("top") != null, n.optBoolean("laag", false), bottom, i("top") ?: bottom, i("voor") ?: bottom,
                n.num("cap"), n.num("huisW"), i("fasen") ?: 3, n.optBoolean("aangesloten", true),
            )
        }

        private fun plan(s: JSONObject) = SmartPlan(
            cars = s.optJSONArray("autos").items { SmartCar(it.text("id"), it.text("naam"), it.num("cap") ?: 0.0, it.num("verlies") ?: 10.0, it.text("label"), if (it.has("dongle")) link(it) else null) },
            chosen = s.text("gekozen").ifBlank { null },
            from = s.num("aanvang")?.roundToInt(),
            goal = s.num("doel")?.roundToInt() ?: 100,
            goalMin = s.num("doelMin")?.roundToInt()?.coerceIn(0, 100) ?: 25,
            goalFixed = s.optBoolean("doelVast", false),
            ready = s.text("klaar").ifBlank { "07:00" },
            readySub = s.text("klaarSub"),
            choice = s.text("keuze").ifBlank { "10" },
            explain = s.text("uitleg"),
            session = s.optJSONObject("sessie")?.let { SmartSession(it.optLong("gestart"), it.text("gemeten")) },
            summary = s.optJSONObject("samenvatting")?.let { m ->
                fun fig(k: String) = SmartFigure(m.text(k), m.text(k + "Sub"))
                SmartSummary(m.num("balkNu")?.roundToInt() ?: 0, m.text("balkErbij"), m.text("klaarKop").ifBlank { "Auto klaar" },
                    fig("klaar"), fig("kosten"), fig("nodig"), fig("kwartieren"), fig("zon"), fig("accu"))
            },
            error = s.text("fout"),
            shortText = s.text("tekort"),
            provisional = s.text("voorlopig"),
            shortage = s.optJSONObject("popup")?.let { p ->
                SmartShortage(p.text("titel"), p.text("tekst"),
                    p.optJSONArray("opties").items { SmartOption(it.text("soort"), it.text("titel"), it.text("waarde"), it.text("sub"), it.text("klaar").ifBlank { null }) },
                    p.text("toch"), p.num("tochPct")?.roundToInt() ?: 0)
            },
            assist = s.optJSONObject("voorstel")?.let { SmartAssist(it.text("tekst"), it.optBoolean("ingezet", false)) },
            noAssist = s.text("geenVoorstel"),
            bars = s.optJSONArray("grafiek").items {
                SmartBar(it.optLong("ts"), (it.num("h") ?: 0.0).toFloat().coerceIn(0f, 100f), color(it.text("kleur")) ?: GREY, color(it.text("accu")), it.text("titel"))
            },
            moments = s.optJSONArray("laadmomenten")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
            question = s.optJSONObject("vraag")?.let { SmartQuestion(it.optLong("start"), it.text("tekst")) },
            goalDuration = s.num("duurDoel")?.toLong()?.takeIf { it > 0 },
            goalText = s.text("doelTekst"),
            runText = s.text("loopTekst"),
            low = s.optBoolean("laag", false),
            fromText = s.text("aanvangTekst"),
            fromCar = s.optJSONObject("aanvangVan")?.text("bron") == "auto",
            follow = s.optJSONObject("volgt")?.let { SmartFollow(it.text("tekst"), it.optBoolean("geldig", true)) }?.takeIf { it.text.isNotBlank() },
            obd = s.optJSONObject("obd")?.let { o ->
                CarObd(o.opt("lezer") as? Boolean, o.optJSONArray("nieuw").items { NewDongle(it.text("dongle"), it.num("soc")?.roundToInt(), it.num("km"), it.optLong("ts")) }.filter { it.id.isNotBlank() },
                    o.optJSONArray("types").items { it.text("id") to it.text("naam") })
            },
        )

        private fun link(o: JSONObject): CarLink {
            val m = o.optJSONObject("meting"); val d = o.optJSONObject("details")
            return CarLink(o.text("dongle").isNotBlank(), o.optBoolean("opnieuw"), o.text("type").ifBlank { null }, o.optBoolean("volgen", true), o.optBoolean("leren", true), o.text("vin") == "anders",
                m?.num("ts")?.toLong() ?: d?.num("ts")?.toLong(), (m?.num("soc") ?: d?.num("soc"))?.roundToInt(), m?.num("km") ?: d?.num("km"), values(m, d), (d ?: m)?.num("ts")?.toLong())
        }

        /** Dezelfde groepen en namen als op het dashboard. Wat de auto niet doorgeeft, staat er niet bij. */
        private fun values(m: JSONObject?, d: JSONObject?): List<Pair<String, List<Pair<String, String>>>> {
            fun raw(k: String) = d?.num(k) ?: m?.num(k)
            fun v(k: String, unit: String, dec: Int = 0) = raw(k)?.let { String.format(NL, "%,.${dec}f", it) + unit }
            fun cell(k: String) = raw(k)?.let { String.format(NL, "%.3f V", it / 1000) + (raw(k + "Nr")?.let { n -> " (cel ${n.roundToInt()})" } ?: "") }
            val lo = raw("celMin"); val hi = raw("celMax")
            val faults = d?.optJSONArray("foutcodes")?.let { a -> a.items { it.text("code") + if (it.optBoolean("actief")) "" else " (oud)" }.joinToString(", ").ifBlank { "geen storingen" } }
            fun group(name: String, vararg rows: Pair<String, String?>) = name to rows.mapNotNull { (l, x) -> x?.let { l to it } }
            return listOf(
                group("Accu van de auto", "Accustand" to v("soc", "%"), "Gezondheid" to v("soh", "%"), "Accuspanning" to v("spanning", " V", 1), "Accustroom" to v("stroom", " A", 1), "Temperatuur" to v("temp", " °C"),
                    "Capaciteit nu" to v("capNu", " Ah", 1), "Capaciteit nieuw" to v("capNieuw", " Ah", 1)),
                group("Cellen", "Laagste cel" to cell("celMin"), "Hoogste cel" to cell("celMax"), "Verschil" to if (lo != null && hi != null) "${(hi - lo).roundToInt()} mV" else null, "Koudste" to v("tempMin", " °C"), "Warmste" to v("tempMax", " °C")),
                group("Laden", "Laadcycli" to v("cycli", ""), "Vol geladen" to v("volGeladen", " keer"), "Laadsessies" to v("laadsessies", ""), "Totaal geladen" to v("kwhGeladen", " kWh"), "Totaal ontladen" to v("kwhOntladen", " kWh")),
                group("Overige gegevens", "Kilometerstand" to v("km", " km"), "12V-accu" to v("v12", " V", 1), "Foutcodes" to faults),
            ).filter { it.second.isNotEmpty() }
        }
    }
}

/** Laatst ontvangen planning en de opdrachten voor Slim laden. */
class SmartStore(private val ress: RessStore, private val scope: CoroutineScope) {
    private val _data = MutableStateFlow<SmartCharge?>(null)
    /** null = RESS stuurt Slim laden niet (oudere RESS): de app toont het dan nergens. */
    val data: StateFlow<SmartCharge?> = _data

    /** Verschoven waarden die nog naar RESS moeten, per actie. Zolang er iets staat kan Start timer niet. */
    private val _pending = MutableStateFlow<Map<String, Any>>(emptyMap())
    val pending: StateFlow<Map<String, Any>> = _pending
    private val jobs = HashMap<String, Job>()

    /** Actie van een knop die nog op antwoord wacht. */
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    /** Eén opdracht tegelijk: de antwoorden komen op hetzelfde topic. */
    private val one = Mutex()
    private var demo: SmartDemo? = null

    fun load(text: String?, demoMode: Boolean) {
        demo = if (demoMode) demo ?: SmartDemo() else null
        val d = demo?.data() ?: SmartCharge.parse(text)
        watchEnd(_data.value, d)
        _data.value = d
        tryReset()
    }

    /** Oudere RESS (zonder redenen) laat een sessie stil stoppen. Dan ziet de app zelf dat het doel niet gehaald is. */
    private val _stopped = MutableStateFlow<String?>(null)
    val stopped: StateFlow<String?> = _stopped
    /** Op deze telefoon is op stoppen gedrukt: dan is het einde bedoeld. */
    private var ending = false

    private fun watchEnd(old: SmartCharge?, new: SmartCharge?) {
        if (new == null || new.running || new.reasons != null || demo != null) { if (new?.running == true || new?.reasons != null) _stopped.value = null; return }
        if (old?.running != true) return
        if (ending) { ending = false; return }
        if (new.ts - old.ts > OLD_MS) return
        fun num(s: String?) = s?.let { Regex("[0-9]+(,[0-9]+)?").find(it)?.value?.replace(',', '.')?.toDoubleOrNull() }
        val got = num(old.plan?.session?.measured); val need = num(old.plan?.summary?.needed?.value)
        val short = old.plan?.session?.let { new.ts - it.started < 10 * 60_000L } == true
        if (short || got != null && need != null && got < need * 0.9) _stopped.value =
            "Slim laden is gestopt voordat het doel gehaald was. Laadt de auto niet, ontgrendel de auto dan en vergrendel hem weer, of haal de stekker eruit en steek hem er opnieuw in. Start daarna de timer opnieuw."
    }

    /** Er is op deze telefoon iets gekozen dat nog niet gestart is. */
    private var dirty = false
    /** De keuzes die nog terug moeten naar de standaard: bij het verlaten van de pagina was RESS niet bereikbaar. */
    private var reset: List<Any?>? = null

    private fun choices(d: SmartCharge?) = d?.let { listOf(it.on, it.plan?.from, it.plan?.goal, it.plan?.ready, it.plan?.choice) }
    private fun touched(action: String) { if (action in CHOICES) { dirty = true; reset = null } }

    /** Pagina Laadpaal verlaten zonder te starten: de keuzes van deze telefoon gaan terug naar de standaard, zoals op het dashboard (vanaf RESS build 71). */
    fun leave() {
        if (!dirty) return
        dirty = false
        jobs.values.forEach { it.cancel() }; jobs.clear(); _pending.value = emptyMap(); _error.value = null
        reset = choices(_data.value)
        tryReset()
    }

    /** Ook als de verbinding of het levensteken van RESS terugkomt: dan hoeft er geen nieuw laadbericht te zijn. */
    internal fun retryReset() = tryReset()

    /** Eén tegelijk: het laadbericht en het levensteken komen na het verbinden vlak na elkaar, en er hoort één opdracht uit te komen. */
    @Synchronized private fun tryReset() {
        val want = reset ?: return
        // Alleen met wat RESS in deze verbinding stuurde: vlak na het verbinden staat hier nog een oud bericht
        val d = (if (demo != null) _data.value else SmartCharge.parse(ress.received(TOPIC))) ?: return
        // Loopt er intussen een sessie, of koos iemand anders iets, dan blijft alles staan
        if (!d.savesAtStart || d.running || d.draft != null || choices(d) != want) { reset = null; return }
        if (demo == null && ress.link(System.currentTimeMillis()) != RessLink.LIVE) return
        reset = null
        scope.launch { command("standaard") {} }
    }

    /** RESS herhaalt het bericht elke 5 minuten. Leeft RESS wel maar is dit bericht oud, dan draait er een versie zonder Slim laden voor de app. Staat RESS uit, dan bedient RESS de laadpaal niet. */
    fun current(d: SmartCharge?, now: Long): SmartCharge? =
        d?.takeUnless { ress.off(now) != null || demo == null && ress.link(now) == RessLink.LIVE && now - it.ts > OLD_MS }

    fun current(now: Long = System.currentTimeMillis()) = current(_data.value, now)

    fun clearError() { _error.value = null }

    /** Knop: verstuurt meteen. [onDone] krijgt null als RESS de opdracht heeft aangenomen, anders de reden. */
    fun run(action: String, onDone: (String?) -> Unit = {}, fill: JSONObject.() -> Unit = {}) = runCode(action, { e, _ -> onDone(e) }, fill)

    /** Als [run], met ook de code van RESS, zoals "vin". */
    fun runCode(action: String, onDone: (String?, String) -> Unit, fill: JSONObject.() -> Unit = {}) {
        if (!_busy.compareAndSet(null, action)) return
        _error.value = null; touched(action); _stopped.value = null
        if (action == "stop" || action == "stopTimer") ending = _data.value?.running == true
        scope.launch {
            val r = try { order(action, fill = fill) } finally { _busy.value = null }
            val e = r.error
            if (e != null) ending = false
            if (action == "start" && e == null) dirty = false
            _error.value = e
            onDone(e, r.body?.optString("code").orEmpty())
        }
    }

    /**
     * Start timer. Is er net iets gewijzigd, dan rekent RESS (vanaf build 72) eerst en antwoordt pas daarna. Past het dan toch niet, dan komt de
     * keuze (16 A, later klaar, toch starten) met het volgende bericht mee: [onShort].
     */
    fun start(onShort: () -> Unit) {
        if (!_busy.compareAndSet(null, "start")) return
        _error.value = null; _stopped.value = null; ending = false
        scope.launch {
            val r = try { order("start", START_MS) } finally { _busy.value = null }
            if (r.error == null) dirty = false
            val short = r.body?.optString("code") == "tekort" && withTimeoutOrNull(3_000) { _data.first { it?.plan?.shortage != null } } != null
            if (short) onShort() else _error.value = r.error
        }
    }

    /** Schuif of plus/min: toont meteen, verstuurt 600 ms na de laatste beweging. */
    fun edit(action: String, value: Any) {
        _error.value = null; touched(action)
        _pending.update { it + (action to value) }
        jobs[action]?.cancel()
        jobs[action] = scope.launch {
            delay(EDIT_MS)
            val e = command(action) { put("waarde", value) }
            if (e != null) _error.value = e
            // Tot RESS de nieuwe waarde terugstuurt blijft de gekozen waarde staan
            else withTimeoutOrNull(3_000) { _data.first { d -> valueOf(d, action) == value } }
            _pending.update { it - action }
        }
    }

    private fun valueOf(d: SmartCharge?, action: String): Any? = when (action) {
        FROM -> d?.plan?.from
        GOAL -> d?.plan?.goal
        READY -> d?.plan?.ready
        else -> null
    }

    private suspend fun command(action: String, fill: JSONObject.() -> Unit): String? = order(action, fill = fill).error

    private suspend fun order(action: String, timeoutMs: Long = 10_000, fill: JSONObject.() -> Unit = {}): RessReply = one.withLock {
        demo?.let { d -> delay(150); val e = d.command(JSONObject().put("actie", action).apply(fill)); _data.value = d.data(); return@withLock RessReply(e, null) }
        ress.order(CMD, REPLY, action, timeoutMs = timeoutMs, fill = fill)
    }

    companion object {
        const val TOPIC = "robosoft/ress/laden"
        const val CMD = "robosoft/ress/laden/cmd"
        const val REPLY = "robosoft/ress/laden/antwoord"
        const val FROM = "slimAanvang"
        const val GOAL = "slimDoel"
        const val READY = "slimKlaar"
        private const val EDIT_MS = 600L
        private const val START_MS = 25_000L
        private val CHOICES = setOf("stand", "slimKies", FROM, GOAL, READY, "slimKeuze", "stopTimer", "stop")
        /** RESS herhaalt elk bericht minstens elke 5 minuten. */
        const val OLD_MS = 15 * 60_000L
    }
}

/** Voorbeeld voor de demo-modus: rekent een eenvoudige planning uit, zodat de knoppen en schuiven iets doen. */
internal class SmartDemo(private val clock: () -> Long = System::currentTimeMillis) {
    private val zone = ZoneId.of("Europe/Amsterdam")
    private val nl = Locale("nl", "NL")
    private var on = false
    private var started: Long? = null
    private var from: Int? = 35
    private var goal = 80
    private var ready = "07:30"
    private var choice = "10"
    private var assist = false
    private var question = true
    private var until: Int? = null
    /** In de demo kan het net uitvallen, om te laten zien wat er dan gebeurt. */
    private var gridGone = false
    private var emergency: Int? = null
    private val cars = mutableListOf(SmartCar("a1", "Gezinsauto", 60.0, 10.0, "", CarLink(true, false, TYPE, true, true, false, null, null, null, emptyList(), null)))
    /** Accu bij aanvang komt uit de auto, tot iemand hem zelf wijzigt. */
    private var measured = true
    private val readAt = clock() - 75 * 60_000
    private fun SmartCar.change(f: (CarLink) -> CarLink) = copy(obd = f(obd ?: CarLink(false, false, null, true, true, false, null, null, null, emptyList(), null)))
    private fun reading(c: SmartCar): SmartCar = if (c.obd?.linked != true) c.change { it } else c.change {
        it.copy(at = readAt, soc = MEASURED, km = 48210.0, valuesAt = readAt, values = listOf(
            "Accu van de auto" to listOf("Accustand" to "$MEASURED%", "Gezondheid" to "94%", "Accuspanning" to "356,2 V", "Temperatuur" to "11 °C"),
            "Cellen" to listOf("Laagste cel" to "3,702 V (cel 17)", "Hoogste cel" to "3,711 V (cel 62)", "Verschil" to "9 mV"),
            "Overige gegevens" to listOf("Kilometerstand" to "48.210 km", "12V-accu" to "12,6 V", "Foutcodes" to "geen storingen")))
    }
    /** Gekoppelde auto met een meting: dan vult RESS Accu bij aanvang zelf in. */
    private fun fill() { measured = cars.firstOrNull { it.id == chosen }?.obd?.linked == true; from = if (measured) MEASURED else null }
    private var chosen: String? = "a1"

    private fun hm(t: Long) = "%02d:%02d".format(Instant.ofEpochMilli(t).atZone(zone).hour, Instant.ofEpochMilli(t).atZone(zone).minute)
    private fun n(v: Double, d: Int) = String.format(nl, "%.${d}f", v)
    private fun price(t: Long) = DemoDay.buy(DemoDay.quarter(t))
    private fun home(t: Long) = Instant.ofEpochMilli(t).atZone(zone).hour in 2..4

    /** Laadkwartieren tot [end]: de goedkoopste, met wat er dan geladen is. */
    private class Pick(val quarters: Map<Long, Int>, val kwh: Double)
    private fun pick(start: Long, end: Long, kwh: Double, amps: String): Pick {
        val out = HashMap<Long, Int>(); var got = 0.0
        generateSequence(start) { it + Q }.takeWhile { it < end }.sortedBy { price(it) }.forEach { t ->
            if (got < kwh - 0.01) { val a = if (home(t) && amps == "10") 10 else 16; out[t] = a; got += a * 0.69 / 4 }
        }
        // Aan één stuk: duurdere kwartieren ertussen op 6 A, daarvoor vervalt er wat aan het einde
        if (out.isNotEmpty()) {
            var t = out.keys.min(); while (t < out.keys.max()) { if (t !in out) { out[t] = 6; got += 6 * 0.69 / 4 }; t += Q }
            while (out.size > 1) { val last = out.keys.max(); val k = out.getValue(last) * 0.69 / 4; if (got - k < kwh - 0.01) break; out.remove(last); got -= k }
        }
        return Pick(out, minOf(got, kwh))
    }

    fun command(b: JSONObject): String? {
        val v = b.opt("waarde")
        when (b.optString("actie")) {
            "stand" -> { if (started != null) return "Stop eerst de timer."; on = v == 3 }
            "standaard" -> if (started == null) { on = false; fill(); goal = 100; ready = "07:00"; choice = "10" }
            "start" -> { started = clock(); until = b.optInt("tochTot", 0).takeIf { it > 0 } }
            "demoNet" -> { gridGone = !gridGone; if (emergency != null || gridGone) charge(0); emergency = null }
            "noodStart" -> { emergency = b.optInt("tot"); charge(NO_GRID_A) }
            "stopTimer", "stop" -> { if (emergency != null) charge(0); emergency = null; if (started != null) { from = null; measured = false }; started = null; until = null; assist = false }
            "slimAanvang" -> { from = v as? Int; measured = false; from?.let { goal = if (it >= 75) 100 else maxOf(goal, it + 25) } }
            "slimDoel" -> goal = (v as Int)
            "slimKlaar" -> ready = v as String
            "slimKeuze" -> choice = v as String
            "slimInzet" -> assist = b.optBoolean("aan")
            "slimBereikt" -> question = false
            "slimKies" -> { chosen = b.optString("auto"); fill() }
            "slimAuto" -> {
                val name = b.optString("naam")
                if (cars.any { it.name.equals(name, true) && it.id != b.optString("auto") }) return "Er is al een auto met deze naam."
                val i = cars.indexOfFirst { it.id == b.optString("auto") }
                val c = SmartCar(if (i >= 0) cars[i].id else "a" + clock(), name, b.optDouble("cap"), b.optDouble("verlies"), "", cars.getOrNull(i)?.obd)
                if (i >= 0) cars[i] = c else { cars += c; chosen = c.id; fill() }
            }
            "slimAutoWeg" -> { cars.removeAll { it.id == b.optString("auto") }; if (cars.none { it.id == chosen }) { chosen = cars.firstOrNull()?.id; fill() } }
            "dongleKoppel", "dongleLos", "autoType", "autoVolgen" -> {
                val i = cars.indexOfFirst { it.id == b.optString("auto") }; if (i < 0) return "Dit autoprofiel bestaat niet meer."
                cars[i] = cars[i].change { l -> when (b.optString("actie")) {
                    "dongleKoppel" -> l.copy(linked = true)
                    "dongleLos" -> l.copy(linked = false, at = null, soc = null, km = null, values = emptyList(), valuesAt = null)
                    "autoType" -> l.copy(type = if (b.isNull("type")) null else b.optString("type"))
                    else -> l.copy(follow = b.optBoolean("volgen", l.follow), learn = b.optBoolean("leren", l.learn))
                } }
                if (started == null && cars[i].id == chosen && b.optString("actie").startsWith("dongle")) fill()
            }
            else -> return "Onbekende opdracht."
        }
        return null
    }

    private fun charge(amps: Int) { Demo.write("evcharger/40/StartStop", if (amps > 0) 1 else 0); Demo.write("evcharger/40/SetCurrent", if (amps > 0) amps else 16) }

    private fun gone(now: Long): GridGone? {
        if (!gridGone) return null
        val soc = DemoDay.socNow(now).roundToInt(); val top = soc - 1; val to = emergency
        return GridGone(if (to != null) "De auto laadt uit de accu, tot $to%" else "Geen netspanning op de omvormers",
            if (to != null) "Geen netspanning op de omvormers. Laadstroom $NO_GRID_A A, aangepast aan het verbruik van het huis." else "Het huis draait op de accu. De auto laadt niet en gaat vanzelf verder als het net terug is.",
            0xFFFB8C00, if (to != null) "accu" else null, NO_GRID_A, soc, to == null && top >= 20, false, 20, top, if (soc >= 55) 50 else maxOf(20, (soc - 10) / 5 * 5), DemoDay.CAP, DemoDay.home(DemoDay.quarter(now)), 3, true)
    }

    fun data(): SmartCharge {
        val now = clock(); val q0 = now / Q * Q
        val car = cars.firstOrNull { it.id == chosen }
        val at = from
        val t = LocalTime.parse(ready); var day = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone)
        var end = day.atTime(t).atZone(zone).toInstant().toEpochMilli()
        if (end <= now + Q) { day = day.plusDays(1); end = day.atTime(t).atZone(zone).toInstant().toEpochMilli() }
        val dayWord = if (day == LocalDate.ofInstant(Instant.ofEpochMilli(now), zone)) "vandaag" else "morgen"
        var plan = SmartPlan(
            cars = cars.map { reading(it).copy(label = "${it.name} · ${n(it.capacity, 0)} kWh") }, chosen = chosen, from = at, goal = goal,
            goalMin = at?.let { minOf(100, it + 25) } ?: 25, goalFixed = at != null && at >= 75, ready = ready,
            readySub = "$dayWord, planning mikt op een half uur eerder", choice = choice,
            session = started?.let { SmartSession(it, n(0.0, 1)) },
            error = if (car == null) "Kies of maak eerst een autoprofiel." else if (at == null) "Vul de accu bij aanvang in." else "",
            fromText = when { started != null || car?.obd?.linked != true -> ""; measured && at != null -> "gemeten in de auto om ${hm(readAt)}"; at != null -> "zelf ingevuld, gemeten: $MEASURED% om ${hm(readAt)}"; else -> "geen geldige meting, vul zelf in" },
            fromCar = measured && at != null, follow = if (started != null && car?.obd?.let { it.linked && it.follow } == true) SmartFollow("Gemeten in de auto: $at% om ${hm(now)}", true) else null,
            obd = CarObd(true, if (cars.any { it.obd?.linked == true }) emptyList() else listOf(NewDongle("demo", MEASURED, 48210.0, readAt)), listOf(TYPE to "BYD Dolphin Surf")),
            question = if (question && started == null) SmartQuestion(1, "Vorige sessie: Gezinsauto van 35% tot 80% (30,0 kWh). Is dat doel gehaald?") else null,
        )
        if (car != null && at != null) {
            val need = car.capacity * (goal - at) / 100 / (1 - car.loss / 100)
            fun pct(kwh: Double) = (at + kwh * (1 - car.loss / 100) / car.capacity * 100).roundToInt()
            val p = pick(q0, end - 2 * Q, need, choice)
            val enough = p.kwh >= need - 0.05
            val list = p.quarters.keys.sorted()
            val moments = ArrayList<Pair<Long, Long>>()
            list.forEach { s -> if (moments.isNotEmpty() && moments.last().second == s) moments[moments.size - 1] = moments.last().first to s + Q else moments += s to s + Q }
            val all = generateSequence(q0) { it + Q }.takeWhile { it < end }.toList()
            val hi = all.maxOf { price(it) }
            val p16 = pick(q0, end - 2 * Q, need, "16")
            val later = generateSequence(end) { it + Q }.first { pick(q0, it - 2 * Q, need, choice).kwh >= need - 0.05 }
            plan = plan.copy(
                explain = if (choice == "16") "De auto gaat voor: overal 16 A in de goedkoopste kwartieren. De thuisaccu laadt in die kwartieren met wat er op de aansluiting overblijft."
                    else "De thuisaccu houdt zijn goedkoopste kwartieren. De auto laadt daar met 10 A naast, ervoor en erna met 16 A.",
                summary = SmartSummary(at, n(car.capacity * (goal - at) / 100, 1), if (enough) "Auto klaar" else "Auto haalt",
                    if (enough) SmartFigure("$goal% om ${hm(list.last() + Q)}", "verwacht") else SmartFigure("${pct(p.kwh)}% om $ready", "doel was $goal%"),
                    SmartFigure("€ " + n(p.quarters.entries.sumOf { (s, a) -> a * 0.69 / 4 * price(s) }, 2), "uit het net, zon is gratis"),
                    SmartFigure(n(need, 1) + " kWh", "${n(car.capacity * (goal - at) / 100, 1)} kWh in de auto, ${n(car.loss, 0)}% verlies"),
                    SmartFigure("${list.size} (%d:%02d u)".format(list.size / 4, list.size % 4 * 15), if (moments.size == 1) "1 laadmoment" else "${moments.size} laadmomenten"),
                    SmartFigure("0,0 kWh", "geen zon op deze tijden"), SmartFigure("62% → 100%", "volgens de planning van de thuisaccu")),
                shortText = if (enough || until != null) "" else "Te weinig tijd voor $goal%. Om $ready is de auto op ongeveer ${pct(p.kwh)}%.",
                shortage = if (enough) null else SmartShortage("Te weinig tijd voor $goal%",
                    "Met ${if (choice == "16") "16 A, voorrang auto" else "10 A naast de thuisaccu"} is ${car.name} om $ready ($dayWord) op ongeveer ${pct(p.kwh)}%.",
                    listOfNotNull(
                        if (choice == "16") null else SmartOption("16", "16 A, voorrang auto", "${pct(p16.kwh)}%", if (p16.kwh >= need - 0.05) "haalt het doel" else "haalt ook met 16 A niet meer dan ${pct(p16.kwh)}%", null),
                        SmartOption("later", "Latere eindtijd", hm(later), "met de instellingen van nu", hm(later)),
                    ), "Toch starten, tot ${pct(p.kwh)}%", pct(p.kwh)),
                assist = if (enough) SmartAssist("Bespaart ongeveer € 0,32. De auto krijgt 2,7 kWh uit de thuisaccu in 4 dure kwartieren. De thuisaccu gaat van 62% naar 54%; minimaal 35% blijft over voor het huis tot het bijladen.", assist) else null,
                bars = all.map { s ->
                    val a = p.quarters[s]
                    SmartBar(s, (100 * price(s) / hi).toFloat(), when (a) { null -> 0xFF4A5160; 16 -> 0xFF42A5F5; 6 -> 0xFF90A4AE; else -> 0xFF1565C0 }, if (home(s)) 0xFFAB47BC else null,
                        "${hm(s)} · € ${n(price(s), 2)}" + (a?.let { " · $it A" } ?: ""))
                },
                moments = moments.map { hm(it.first) + "–" + hm(it.second) },
                goalDuration = ceil(need / (16 * 0.69) * 4).toLong() * Q,
                goalText = "${car.name}, van $at% naar $goal%", runText = if (started != null) "${car.name}, van $at% naar $goal%, klaar om $ready" else "",
                low = p.quarters.values.any { it == 6 },
            )
        }
        val run = started != null
        return SmartCharge(now, on, run, canStart = on && !run && !gridGone && plan.summary != null, canStop = run,
            canMode = (0..3).map { !run && (if (it == 3) !on else on) }, plan = plan, savesAtStart = true, reasons = emptyList(), gridGone = gone(now))
    }

    private companion object { const val Q = 900_000L; const val MEASURED = 35; const val NO_GRID_A = 9; const val TYPE = "byd-dolphin-surf" }
}
