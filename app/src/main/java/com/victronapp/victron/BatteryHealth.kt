package com.victronapp.victron

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Accugezondheid: gezondheid, rendement en weerstand van de thuisaccu en de leersessie (eerst vol, dan leeg en weer vol).
 * RESS meet, rekent en stuurt; de app toont robosoft/ress/accugezondheid (retained) en geeft opdrachten door.
 * Teksten komen kant en klaar van RESS en zijn alleen om te tonen. Zie docs/ress-mqtt.md.
 */

data class HealthTile(val label: String, val value: String, val sub: String, val alert: Boolean)

/** kind: l = laden, o = ontladen, w = rust of wachten. state: ok = klaar, nu = bezig, leeg = moet nog. */
data class HealthStep(val name: String, val kind: Char, val state: String, val time: String, val info: String, val noReserve: String)

data class HealthPoint(val time: Long, val volt: Float, val amps: Float, val kw: Float)

data class HealthStage(val from: Long, val to: Long, val kind: Char)

/** measured: gemeten per minuut. expected: verwachting (gestippeld). noReserve: accu onder de Min SoC. */
data class HealthGraph(val stages: List<HealthStage>, val noReserve: Pair<Long, Long>?, val measured: List<HealthPoint>, val expected: List<HealthPoint>, val source: String)

data class HealthTable(val title: String, val rows: List<List<String>>, val note: String)

/** Een moment voor de leersessie. id: snel | voor | nu. [empty] gevuld = nog niet te plannen, met de reden. */
data class HealthChoice(
    val id: String, val name: String, val day: String, val times: List<String>, val duration: String, val noReserve: String, val noReserveHours: String,
    val cost: String, val provisional: Boolean, val empty: String,
    /** Begin en einde van dit plan; gaan mee met de opdracht, zodat RESS weigert als de planning intussen anders is. */
    val start: Long, val end: Long,
)

/** Een leersessie: de geplande of lopende, of een eerdere ([id] > 0). */
data class HealthSession(val id: Long, val title: String, val sub: String, val steps: List<HealthStep>, val total: HealthTile?, val table: HealthTable?)

/** value: het getal dat bij overnemen ongewijzigd terug naar RESS gaat. */
data class HealthAdopt(val now: String, val new: String, val same: Boolean, val value: Double?)

/** id 0 = geen metingen bewaard, dus geen grafiek. */
data class HealthEntry(val id: Long, val date: String, val capacity: String, val health: String, val efficiency: String, val note: String, val flagged: Boolean)

data class HealthTrend(val name: String, val unit: String, val digits: Int, val step: Double, val max: Double?, val points: List<Pair<String, Double>>)

/** Rendement van de omvormers in één maand (vanaf RESS build 77), in procenten; null = nog te weinig gemeten. */
data class InverterRow(val name: String, val charge: Double?, val discharge: Double?, val both: Double?)

/** warning: waarom een uitkomst niet kan kloppen; meestal leeg. */
data class InverterMonth(val name: String, val rows: List<InverterRow>, val warning: String)

data class HealthSettings(val watt: Int, val emptyVolt: Double, val remindMonths: Int, val maxWatt: Int)

data class BatteryHealth(
    val ts: Long,
    val tiles: List<HealthTile>,
    val running: Boolean,
    val planned: Boolean,
    /** De lopende of geplande leersessie. */
    val current: HealthSession?,
    val choices: List<HealthChoice>,
    val explain: String,
    val reserveText: String,
    /** Waarom starten nu niet kan. */
    val objections: List<String>,
    /** Laatste leersessie met metingen. */
    val last: HealthSession?,
    val adoptEfficiency: HealthAdopt?,
    val adoptCapacity: HealthAdopt?,
    val adoptNote: String,
    val reminder: String,
    val entries: List<HealthEntry>,
    val trends: List<HealthTrend>,
    val settings: HealthSettings?,
    /** Acties die nu niet mogen, met de reden. */
    val blocked: Map<String, String> = emptyMap(),
    /** RESS wil bij wijzigen de naam en pincode van de beheerder. */
    val pinNeeded: Boolean = false,
    /** Rendement van de omvormers per maand, de nieuwste eerst; leeg = nog niets gemeten of een oudere RESS. */
    val inverters: List<InverterMonth> = emptyList(),
    val inverterNote: String = "",
) {
    val busy get() = running || planned

    companion object {
        private fun JSONObject.text(k: String) = if (isNull(k)) "" else optString(k, "")
        private fun JSONObject.num(k: String) = (opt(k) as? Number)?.toDouble()
        private fun <T> JSONArray?.items(f: (JSONObject) -> T): List<T> =
            if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }.map(f)
        private fun <T> JSONArray?.arrays(f: (JSONArray) -> T): List<T> =
            if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONArray(it) }.map(f)
        private fun JSONArray?.texts(): List<String> = if (this == null) emptyList() else (0 until length()).map { if (isNull(it)) "-" else optString(it) }

        fun parse(text: String?): BatteryHealth? = runCatching { parse(JSONObject(text!!)) }.getOrNull()

        private fun parse(o: JSONObject): BatteryHealth {
            val running = o.optBoolean("loopt", false); val planned = o.optBoolean("gepland", false)
            val adopt = o.optJSONObject("uitkomst")
            fun adopt(k: String) = adopt?.optJSONObject(k)?.let { HealthAdopt(it.text("nu"), it.text("nieuw"), it.optBoolean("gelijk", false), it.num("waarde")) }
            return BatteryHealth(
                ts = o.optLong("ts"),
                tiles = o.optJSONArray("tegels").items { tile(it) },
                running = running, planned = planned,
                current = if (running || planned) session(o) else null,
                choices = o.optJSONArray("keuzes").items {
                    HealthChoice(it.text("id"), it.text("n"), it.text("dag"), it.optJSONArray("t").texts(), it.text("duur"), it.text("geen"), it.text("geenUur"),
                        it.text("kosten"), it.optBoolean("vl", false), it.text("leeg"), it.optLong("start"), it.optLong("eind"))
                },
                explain = o.text("uitleg"), reserveText = o.text("reserve"),
                objections = o.optJSONArray("bezwaren").texts(),
                last = o.optJSONObject("sessie")?.let { session(it) },
                adoptEfficiency = adopt("rend"), adoptCapacity = adopt("cap"), adoptNote = adopt?.text("jk").orEmpty(),
                reminder = o.text("herinner"),
                entries = o.optJSONArray("sessies").items { HealthEntry(it.optLong("id"), it.text("d"), it.text("a"), it.text("g"), it.text("r"), it.text("o"), it.optBoolean("let", false)) },
                trends = o.optJSONArray("trend").items { t ->
                    HealthTrend(t.text("n"), t.text("e"), t.optInt("d", 0), t.num("st")?.takeIf { it > 0 } ?: 1.0, t.num("max"),
                        t.optJSONArray("p").arrays { it.optString(0) to it.optDouble(1) }.filter { !it.second.isNaN() })
                }.filter { it.points.size > 1 },
                settings = o.optJSONObject("instellingen")?.let { HealthSettings(it.num("w")?.toInt() ?: 5000, it.num("leegV") ?: 3.0, it.num("herinnerMnd")?.toInt() ?: 12, it.num("maxW")?.toInt() ?: 10_000) },
                blocked = o.optJSONObject("kan")?.let { k -> k.keys().asSequence().mapNotNull { a -> k.text(a).ifBlank { null }?.let { a to it } }.toMap() }.orEmpty(),
                pinNeeded = o.optBoolean("pincode", false),
                inverters = o.optJSONObject("omvormers")?.optJSONArray("maanden").items { m ->
                    InverterMonth(m.text("n"), m.optJSONArray("rijen").items { InverterRow(it.text("n"), it.num("laden"), it.num("ontladen"), it.num("samen")) }, m.text("let"))
                },
                inverterNote = o.optJSONObject("omvormers")?.text("voet").orEmpty(),
            )
        }

        private fun tile(o: JSONObject) = HealthTile(o.text("l"), o.text("w"), o.text("s"), o.text("k") == "rood")

        fun session(o: JSONObject) = HealthSession(
            id = o.optLong("id"), title = o.text("kop"), sub = o.text("sub"),
            steps = o.optJSONArray("stappen").items { HealthStep(it.text("n"), it.text("k").firstOrNull() ?: 'w', it.text("s"), it.text("t"), it.text("i"), it.text("g")) },
            total = o.optJSONObject("totaal")?.let { tile(it) },
            table = o.optJSONObject("rend")?.let { r -> HealthTable(r.text("kop"), r.optJSONArray("rijen").arrays { it.texts() }, r.text("voet")) },
        )

        /** Punten: [seconden na begin a, V, A, kW]. */
        fun graph(o: JSONObject): HealthGraph? {
            val a = o.optLong("a")
            fun points(k: String) = o.optJSONArray(k).arrays { HealthPoint(a + it.optLong(0) * 1000, it.optDouble(1).toFloat(), it.optDouble(2).toFloat(), it.optDouble(3).toFloat()) }
                .filter { !it.volt.isNaN() && !it.amps.isNaN() && !it.kw.isNaN() }
            val stages = o.optJSONArray("st").arrays { HealthStage(it.optLong(0), it.optLong(1), it.optString(2).firstOrNull() ?: 'w') }
            if (stages.isEmpty()) return null
            val gap = o.optJSONArray("geen")?.takeIf { it.length() == 2 && !it.isNull(0) && !it.isNull(1) }?.let { it.optLong(0) to it.optLong(1) }
            val p = points("p"); val v = points("v")
            if (p.isEmpty() && v.isEmpty()) return null
            return HealthGraph(stages, gap, p, v, o.text("bron"))
        }
    }
}

/** Grafiek die de pagina apart bij RESS opvraagt. */
sealed interface HealthGraphState {
    data object Loading : HealthGraphState
    data class Failed(val reason: String, val retry: Boolean = true) : HealthGraphState
    /** version: waarvoor hij gemaakt is (bij een plan het begin), zodat een ander plan opnieuw wordt opgevraagd. */
    data class Ready(val graph: HealthGraph, val version: Long) : HealthGraphState
}

class HealthStore(private val ress: RessStore, private val scope: CoroutineScope) {
    private val _data = MutableStateFlow<BatteryHealth?>(null)
    /** null = RESS stuurt Accugezondheid niet: de app toont de pagina dan niet. */
    val data: StateFlow<BatteryHealth?> = _data
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy
    /** Uitkomst van de laatste opdracht: tekst en of het een fout is. */
    private val _message = MutableStateFlow<Pair<String, Boolean>?>(null)
    val message: StateFlow<Pair<String, Boolean>?> = _message
    /** Een eerdere leersessie die de gebruiker heeft gekozen. */
    private val _viewed = MutableStateFlow<HealthSession?>(null)
    val viewed: StateFlow<HealthSession?> = _viewed
    private val _graphs = MutableStateFlow<Map<String, HealthGraphState>>(emptyMap())
    val graphs: StateFlow<Map<String, HealthGraphState>> = _graphs
    /** RESS weigerde zonder pincode: vanaf dan vraagt de app hem, ook als het bericht dat niet zegt. */
    @Volatile private var pinAsked = false
    /** Eén vraag tegelijk: alle antwoorden komen op hetzelfde topic. */
    private val one = Mutex()
    private var demo = false

    fun load(text: String?, demoMode: Boolean) {
        if (demo != demoMode || text == null) { _viewed.value = null; _message.value = null; _graphs.value = emptyMap() }
        demo = demoMode
        _data.value = if (demoMode) HealthDemo.data(System.currentTimeMillis()) else BatteryHealth.parse(text)
    }

    /** Zelfde regel als bij Slim laden: leeft RESS maar is dit bericht oud, dan stuurt deze RESS het niet meer. */
    fun current(d: BatteryHealth?, now: Long): BatteryHealth? = d?.takeUnless { ress.off(now) != null || !demo && ress.link(now) == RessLink.LIVE && now - it.ts > SmartStore.OLD_MS }

    fun clearMessage() { _message.value = null }
    fun closeViewed() { _viewed.value = null }

    /** Moet er een pincode mee? Stoppen kan altijd zonder. */
    fun needsPin(action: String) = !demo && action in PIN_ACTIONS && (pinAsked || _data.value?.pinNeeded == true)

    /**
     * Opdracht van een knop. [admin]: naam en pincode, alleen als RESS die wil ([needsPin]). [onPinRefused]: RESS keurde de pincode af.
     */
    fun run(action: String, admin: Pair<String, String>? = null, onPinRefused: () -> Unit = {}, onOk: () -> Unit = {}, fill: JSONObject.() -> Unit = {}) {
        if (!_busy.compareAndSet(null, action)) return
        _message.value = null
        scope.launch {
            try {
                if (demo) { _message.value = "Niet beschikbaar in Demo." to true; return@launch }
                val r = one.withLock {
                    ress.order(CMD, REPLY, action) {
                        fill()
                        if (admin != null) put("beheerder", JSONObject().put("naam", admin.first).put("pincode", admin.second))
                    }
                }
                val b = r.body
                if (r.error != null) {
                    if (b?.optString("code") == "beheerder") { pinAsked = true; onPinRefused() }
                    _message.value = r.error to true
                    return@launch
                }
                val text = b?.let { if (it.isNull("tekst")) "" else it.optString("tekst") }.orEmpty()
                listOf(text, notesOf(b)).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null }?.let { _message.value = it to false }
                onOk()
            } finally { _busy.value = null }
        }
    }

    /**
     * Grafiek ophalen: [key] is snel, voor, nu, loopt, gepland of een sessie-id. Een al getoonde grafiek blijft staan tot de nieuwe er is.
     * Bij een eerdere sessie komen ook de stappen en het rendement mee.
     */
    suspend fun loadGraph(key: String, version: Long, open: Boolean = false) {
        val old = _graphs.value[key]
        if (old is HealthGraphState.Ready && old.version == version && !open) return
        if (demo) { HealthDemo.graph(key, System.currentTimeMillis())?.let { g -> _graphs.update { it + (key to HealthGraphState.Ready(g, version)) } }; return }
        if (old !is HealthGraphState.Ready) _graphs.update { it + (key to HealthGraphState.Loading) }
        val r = one.withLock { ress.order(CMD, REPLY, "grafiek") { put("wat", key.toLongOrNull() ?: key) } }
        val body = r.body
        val g = body?.takeIf { r.error == null }?.let { it.optJSONObject("graf") ?: it.optJSONObject("sessie")?.optJSONObject("graf") }?.let { runCatching { BatteryHealth.graph(it) }.getOrNull() }
        if (open && r.error == null) body?.optJSONObject("sessie")?.let { runCatching { BatteryHealth.session(it) }.getOrNull() }?.let { _viewed.value = it }
        when {
            g != null -> _graphs.update { it + (key to HealthGraphState.Ready(g, version)) }
            // Mislukt verversen: de vorige grafiek blijft staan
            _graphs.value[key] !is HealthGraphState.Ready -> _graphs.update { it + (key to HealthGraphState.Failed(when {
                r.error == null -> notesOf(body).ifBlank { "Van deze leersessie zijn geen metingen bewaard." }
                body == null -> "RESS stuurde de grafiek niet."
                else -> r.error
            }, retry = r.error != null)) }
        }
        if (open && r.error != null) _message.value = (if (body == null) "RESS stuurde de leersessie niet. Probeer het opnieuw." else r.error) to true
    }

    /** De meldingen (let) uit een antwoord, als één tekst. */
    private fun notesOf(b: JSONObject?): String =
        b?.optJSONArray("let")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().filter { it.isNotBlank() }.joinToString(" ")

    fun retryGraph(key: String, version: Long) { scope.launch { loadGraph(key, version) } }

    /** Een eerdere leersessie openen; de laatste staat al in de gegevens. */
    fun open(id: Long) {
        if (id == _data.value?.last?.id) { _viewed.value = null; return }
        if (!_busy.compareAndSet(null, "grafiek")) return
        _message.value = null
        scope.launch { try { loadGraph(id.toString(), id, open = true) } finally { _busy.value = null } }
    }

    companion object {
        const val TOPIC = "robosoft/ress/accugezondheid"
        const val CMD = "robosoft/ress/accugezondheid/cmd"
        const val REPLY = "robosoft/ress/accugezondheid/antwoord"
        val PIN_ACTIONS = setOf("plan", "nu", "rendement", "capaciteit", "instellingen")
    }
}

/** Voorbeeldgegevens voor de demo-modus. */
internal object HealthDemo {
    private const val MIN = 60_000L
    private val zone = ZoneId.of("Europe/Amsterdam")
    private val nl = Locale("nl", "NL")
    private fun hm(t: Long) = Instant.ofEpochMilli(t).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
    private fun day(t: Long) = Instant.ofEpochMilli(t).atZone(zone).format(DateTimeFormatter.ofPattern("EEE dd-MM HH:mm", nl))
    private fun date(t: Long) = Instant.ofEpochMilli(t).atZone(zone).format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))

    /** Begintijden van vol, rust, ontladen, rust en laden, en het einde. */
    private fun times(start: Long, wait: Long) = listOf(0L, 60, 90 + wait, 375 + wait, 405 + wait, 720 + wait).map { start + it * MIN }

    private fun graph(t: List<Long>, measured: Boolean): HealthGraph {
        val stages = "lwowl".mapIndexed { i, k -> HealthStage(t[i], t[i + 1], k) }
        val pts = ArrayList<HealthPoint>()
        stages.forEachIndexed { n, s ->
            var x = s.from
            while (x < s.to) {
                val f = (x - s.from).toFloat() / (s.to - s.from)
                val kw = when (s.kind) { 'o' -> -6f; 'w' -> 0f; else -> if (f > 0.85f) 5.6f * (1 - f) / 0.15f else 5.6f }
                val soc = when (n) { 0 -> 0.8f + 0.2f * f; 1 -> 1f; 2 -> 1 - f; 3 -> 0f; else -> f }
                val v = 16 * (3.2f + 0.14f * soc - (if (soc < 0.06f) (0.06f - soc) * 3.5f else 0f) + kw * 0.0023f)
                pts += HealthPoint(x, v, kw * 1000 / v, kw)
                x += 3 * MIN
            }
        }
        return HealthGraph(stages, gapOf(t), if (measured) pts else emptyList(), if (measured) emptyList() else pts, if (measured) "omvormers" else "")
    }

    private fun gapOf(t: List<Long>) = (t[3] - 15 * MIN) to (t[4] + 17 * MIN)
    private fun quarter(now: Long) = (now / (15 * MIN) + 1) * 15 * MIN

    fun graph(key: String, now: Long): HealthGraph? = when (key) {
        "snel" -> graph(times(quarter(now) + 60 * MIN, 0), false)
        "voor" -> graph(times(quarter(now) + 120 * MIN, 480), false)
        "nu" -> graph(times(now, 0), false)
        else -> graph(times(now - 180L * 86_400_000L, 0), true)
    }

    private fun months(now: Long) = (0..2).map { ago ->
        val m = java.time.YearMonth.from(Instant.ofEpochMilli(now).atZone(ZoneId.of("Europe/Amsterdam"))).minusMonths(ago.toLong())
        val d = ago * 0.3
        InverterMonth(m.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale("nl", "NL"))), listOf(
            InverterRow("Alles samen", 93.1 - d, 94.2 - d, 87.7 - 2 * d), InverterRow("tot 2 kW", null, 90.4 - d, null), InverterRow("2 tot 4 kW", 93.8 - d, 94.9 - d, 89.0 - 2 * d),
            InverterRow("4 tot 6 kW", 93.5 - d, 94.6 - d, 88.5 - 2 * d), InverterRow("6 tot 10 kW", 92.4 - d, 93.7 - d, 86.6 - 2 * d)), "")
    }

    fun data(now: Long): BatteryHealth {
        val q = quarter(now)
        fun choice(id: String, name: String, start: Long, wait: Long, cost: String, vl: Boolean): HealthChoice {
            val t = times(start, wait); val gap = gapOf(t)
            return HealthChoice(id, name, day(start), listOf(0 to 1, 2 to 3, 4 to 5).map { (a, b) -> hm(t[a]) + " – " + hm(t[b]) }, "${(t[5] - t[0]) / 3_600_000} uur",
                hm(gap.first) + " – " + hm(gap.second), "1:02 uur", cost, vl, "", t[0], t[5])
        }
        val then = now - 180L * 86_400_000L; val t = times(then, 0)
        fun gap(a: Long, b: Long) = "Geen reserve ${hm(a)} – ${hm(b)}"
        val last = HealthSession(1, "Laatste leersessie, ${date(then)}", "", listOf(
            HealthStep("Eerst vol", 'l', "ok", hm(t[0]) + " – " + hm(t[1]), "5,6 kWh · kost € 1,63", ""),
            HealthStep("Rust, vol", 'w', "ok", hm(t[1]) + " – " + hm(t[2]), "huis op het net", ""),
            HealthStep("Ontladen", 'o', "ok", hm(t[2]) + " – " + hm(t[3]), "28,3 kWh · levert € 7,36", gap(t[3] - 15 * MIN, t[3])),
            HealthStep("Rust, leeg", 'w', "ok", hm(t[3]) + " – " + hm(t[4]), "huis op het net", gap(t[3], t[4])),
            HealthStep("Weer laden", 'l', "ok", hm(t[4]) + " – " + hm(t[5]), "29,1 kWh · kost € 6,69", gap(t[4], t[4] + 17 * MIN)),
        ), HealthTile("Kosten", "€ 0,96", "klaar " + hm(t[5]), false),
            HealthTable("Rendement", listOf(listOf("Omvormers, netkant", "31,3 kWh", "27,4 kWh", "87,5%"), listOf("Omvormers, accukant", "29,4 kWh", "28,3 kWh", "96,3%"), listOf("JK-BMS, ter controle", "29,1 kWh", "28,3 kWh", "97,3%")),
                "Eerste cel leeg: cel 7. Eerste cel vol: cel 3."))
        fun entry(id: Long, ago: Int, a: String, g: String, r: String) = HealthEntry(id, date(now - ago * 86_400_000L), a, g, r, "Rendement accu 97,3% · 19 °C · eerst leeg: cel 7", false)
        return BatteryHealth(
            ts = now,
            tiles = listOf(HealthTile("Gezondheid", "98%", "gemeten ${date(then)}", false), HealthTile("Capaciteit", "549 Ah", "was 560 Ah bij de eerste meting", false),
                HealthTile("Op vol vermogen", "27,2 kWh", "96% van de hele accu", false), HealthTile("Rendement totaal", "87%", "laden 93%, ontladen 94%", false),
                HealthTile("Inwendige weerstand", "8,2 mΩ", "vorige maand, bij 19 °C", false)),
            running = false, planned = false, current = null,
            choices = listOf(choice("snel", "Snelste", q + 60 * MIN, 0, "− € 1,49", false), choice("voor", "Voordeligste", q + 120 * MIN, 480, "− € 3,15", true), choice("nu", "Nu starten", now, 0, "€ 2,81", false)),
            explain = "SoC nu 80%: eerst vol, dan leeg en weer vol. Ontladen op 6 kW.",
            reserveText = "Geen reserve: de accu staat dan onder je Min SoC (10%). Valt het net uit, dan is er bijna geen stroom.",
            objections = emptyList(), last = last,
            adoptEfficiency = HealthAdopt("90%", "88%", false, 88.0), adoptCapacity = HealthAdopt("32,0 kWh", "28,3 kWh", false, 28.3), adoptNote = "",
            reminder = "Volgende herinnering over een half jaar",
            entries = listOf(entry(1, 180, "549 Ah", "98%", "88%"), entry(0, 365, "554 Ah", "99%", "88%"), entry(0, 545, "560 Ah", "100%", "88%")),
            trends = listOf(HealthTrend("Gezondheid", "%", 0, 1.0, 100.0, listOf("01-2025" to 100.0, "07-2025" to 98.9, "01-2026" to 97.6)),
                HealthTrend("Weerstand", " mΩ", 1, 0.5, null, listOf("12-2025" to 7.8, "01-2026" to 7.9, "02-2026" to 8.0, "03-2026" to 8.2))),
            settings = HealthSettings(6000, 3.0, 12, 6000),
            inverters = months(now), inverterNote = "Netkant van de omvormers tegenover de JK-BMS, zonder het verlies in de accu zelf. Samen is nauwkeuriger dan laden en ontladen apart.",
        )
    }
}
