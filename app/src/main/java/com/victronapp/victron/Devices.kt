package com.victronapp.victron

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/*
 * Externe apparaten (vanaf RESS build 78): eigen apparaten, zoals een ESP32, die zelf melden wat ze meten. RESS toont het en stuurt er niets mee aan.
 * Alleen een beheerder ziet dit en mag koppelen; elke opdracht gaat met naam en pincode naar de Cerbo. Het bericht komt op elke telefoon binnen,
 * daarom bewaart de app het niet op de telefoon.
 */

/** Eén waarde van een apparaat. [text] is kant-en-klaar, null = onbekend. [main]: ook ingeklapt in beeld. [warn]: vraagt aandacht. */
data class DeviceField(val id: String, val name: String, val group: String, val text: String?, val main: Boolean, val warn: Boolean, /** Gaat over het apparaat zelf, zoals wifi en batterij. */ val own: Boolean = false)

data class ExtDevice(
    val id: String, val name: String, val brand: String, val firmware: String,
    /** null = nog niets van gehoord. */
    val online: Boolean?,
    /** false = er komt al te lang niets nieuws binnen. */
    val fresh: Boolean,
    /** Moment van de meting, null = nog geen meting. */
    val at: Long?,
    val empty: Boolean, val bridgeGone: Boolean, val tooNew: Boolean,
    val fields: List<DeviceField>,
    /** Basistopic van een zelf toegevoegd apparaat, anders null. */
    val base: String? = null,
    /** Eigen webpagina, werkt alleen in het eigen netwerk. [webOwn]: wat de beheerder zelf invulde. null [knowsWeb]: RESS vóór build 82. */
    val web: String? = null, val webOwn: String = "", val knowsWeb: Boolean = false,
) {
    /** Kleur van het label: null = onbekend, true = in orde. */
    val ok: Boolean? get() = online?.let { it && (fresh || at == null) && !empty && !warn }
    val warn get() = fresh && fields.any { it.warn }
    val state: String get() = when {
        online == null -> "nog niets ontvangen"
        bridgeGone -> "tussenschakel offline"
        !online -> "offline"
        at != null && !fresh -> "verouderd"
        empty -> "geen waarden"
        warn -> "let op"
        else -> "online"
    }
    val make: String get() = listOf(brand, firmware).filter { it.isNotBlank() }.joinToString(" · ")
    /** Waarden van het apparaat zelf: altijd in beeld, wat onbekend is niet. Spanning en percentage van de batterij staan bij elkaar, en voeding met haar bron. */
    val top: List<DeviceField> get() {
        val l = fields.filter { it.own && it.text != null }
        fun f(id: String) = l.firstOrNull { it.id == id }
        val volt = f("batterijSpanning"); val from = f("voedingBron")
        return l.filterNot { it.id == "batterijSpanning" && f("batterij") != null || it.id == "voedingBron" && f("voeding") != null }.map {
            if (it.id == "batterij" && volt != null) it.copy(text = "${volt.text} · ${it.text}", warn = it.warn || volt.warn)
            else if (it.id == "voeding" && from != null) it.copy(text = "${it.text} (${from.text})", warn = it.warn || from.warn) else it
        }
    }
    val rest: List<DeviceField> get() = fields.filterNot { it.own }
    val groups: List<Pair<String, List<DeviceField>>> get() = rest.groupBy { it.group }.toList()
}

/** Gevonden, nog niet gekoppeld. */
data class NewDevice(val id: String, val name: String, val brand: String, val count: Int, val tooNew: Boolean, /** Verbonden, maar leest nog niets uit: koppelen kan nog niet. */ val waiting: Boolean = false) {
    val text: String get() = if (tooNew) "vraagt een nieuwere versie van RESS" else if (waiting) "Verbonden, leest nog niets uit. Koppelen kan zodra er waarden zijn." else "${brand.ifBlank { id }} · $count ${if (count == 1) "waarde" else "waarden"}"
}

data class CarReading(val name: String, val soc: Int?, val at: Long?)

/** De lezer voor de accustand van de auto (OBD2); koppelen van een dongle gaat op de laadpaalpagina. */
data class CarReader(val online: Boolean?, val validHours: Int, val found: Boolean, val cars: List<CarReading>)

data class Devices(val at: Long, val linked: List<ExtDevice>, val found: List<NewDevice>, /** null = er is geen lezer ingesteld. */ val reader: CarReader?) {
    val summary: String get() = (if (linked.isEmpty()) "Nog niets gekoppeld" else "${linked.size} gekoppeld") +
        (if (found.isNotEmpty()) " · ${found.size} nieuw gevonden" else if (linked.any { it.online == false || it.warn }) " · let op" else "")

    companion object {
        const val MAX = 10
        const val NAME_MAX = 40
        const val BASE_MAX = 64
        const val WEB_MAX = 80
        val HOURS = 1..48

        private fun JSONObject.yes(k: String): Boolean? = opt(k) as? Boolean
        private fun JSONObject.time(k: String): Long? = num(k)?.toLong()?.takeIf { it > 0 }

        fun parse(text: String?): Devices? = runCatching {
            val o = JSONObject(text!!)
            Devices(
                o.optLong("ts"),
                o.optJSONArray("apparaten").items().filter { it.str("id").isNotBlank() }.map { d ->
                    ExtDevice(
                        d.str("id"), d.str("naam").ifBlank { d.str("id") }, d.str("merk"), d.str("firmware"), d.yes("online"), d.optBoolean("vers"), d.time("ts"),
                        d.optBoolean("leeg"), d.optBoolean("viaWeg"), d.optBoolean("teNieuw"),
                        d.optJSONArray("velden").items().map { DeviceField(it.str("id"), it.str("naam").ifBlank { it.str("id") }, it.str("groep"), it.str("tekst").ifBlank { null }, it.optBoolean("hoofd"), it.optBoolean("let"), it.optBoolean("boven")) },
                        d.str("basis").ifBlank { null }, d.str("web").takeIf { it.startsWith("http://") || it.startsWith("https://") }, d.str("webZelf"), d.has("web"),
                    )
                },
                o.optJSONArray("nieuw").items().filter { it.str("id").isNotBlank() }.map { NewDevice(it.str("id"), it.str("naam").ifBlank { it.str("id") }, it.str("merk"), it.optInt("aantal"), it.optBoolean("teNieuw"), it.optBoolean("wacht")) },
                o.optJSONObject("auto")?.takeIf { it.optBoolean("kan") && it.optBoolean("sleutel") }?.let { a ->
                    CarReader(a.yes("online"), a.optInt("geldigUur", 12).coerceIn(HOURS), a.optInt("nieuw") > 0, a.optJSONArray("autos").items().map { CarReading(it.str("naam"), it.num("soc")?.toInt(), it.time("ts")) })
                },
            )
        }.getOrNull()
    }
}

class DeviceStore(private val ress: RessStore) {
    private val _data = MutableStateFlow<Devices?>(null)
    /** null = geen bericht: een oudere RESS, of de app was sinds het openen nog niet thuis of op VPN. */
    val data: StateFlow<Devices?> = _data
    private var demo: DeviceDemo? = null

    internal fun load(text: String?, demoMode: Boolean) {
        demo = if (demoMode) demo ?: DeviceDemo() else null
        _data.value = Devices.parse(demo?.json(System.currentTimeMillis()) ?: text)
    }

    sealed interface Result {
        class Ok(val text: String) : Result
        /** [admin]: naam of pincode van de beheerder klopt niet. */
        class No(val text: String, val admin: Boolean) : Result
    }

    suspend fun link(admin: Pair<String, String>, device: String) = order("koppel", admin) { put("apparaat", device) }
    suspend fun unlink(admin: Pair<String, String>, device: String) = order("ontkoppel", admin) { put("apparaat", device) }
    suspend fun rename(admin: Pair<String, String>, device: String, name: String, web: String? = null) = order("naam", admin) { put("apparaat", device).put("naam", name); web?.let { put("web", it) } }
    /** Apparaat met een eigen basistopic; het is meteen gekoppeld. */
    suspend fun add(admin: Pair<String, String>, name: String, base: String) = order("toevoegen", admin) { put("naam", name).put("basis", base) }
    /** Hoelang een gemeten accustand van de auto telt. */
    suspend fun validHours(admin: Pair<String, String>, hours: Int) = order("opslaan", admin) { put("geldigUur", hours) }

    private suspend fun order(action: String, admin: Pair<String, String>, fill: JSONObject.() -> Unit): Result {
        demo?.let { d -> delay(200); val text = d.command(JSONObject().put("actie", action).apply(fill)); load(null, true); return Result.Ok(text) }
        val r = ress.order(CMD, REPLY, action, timeoutMs = 25_000) { fill(); put("beheerder", JSONObject().put("naam", admin.first).put("pincode", admin.second)) }
        if (r.error != null) return Result.No(r.error, r.body?.optString("code") in listOf("beheerder", "pincode", "geblokkeerd"))
        return Result.Ok(r.body?.str("tekst").orEmpty().ifBlank { "Opgeslagen." })
    }

    companion object {
        const val TOPIC = "robosoft/ress/apparaten"
        const val CMD = "robosoft/ress/apparaten/cmd"
        const val REPLY = "robosoft/ress/apparaten/antwoord"
    }
}

/** Voorbeeld voor de demo: verzonnen apparaten, de knoppen werken maar er gaat niets naar de Cerbo. */
internal class DeviceDemo {
    private class Dev(val id: String, var name: String, val brand: String, var linked: Boolean, val fields: List<List<Any>>, var web: String = "", val base: String? = null)
    private var hours = 12
    /** Per veld: naam, tekst, groep, ook ingeklapt tonen, vraagt aandacht. */
    private val all = mutableListOf(
        Dev("warmtepomp-demo", "Warmtepomp", "Demo-warmtepomp", true, listOf(
            listOf("Wifi-signaal", "-61 dBm", "Apparaat", false, false, "wifi"), listOf("Draait al", "2 d 5 u", "Apparaat", false, false, "looptijd"),
            listOf("Batterijspanning", "3,69 V", "Apparaat", false, false, "batterijSpanning"), listOf("Batterij", "48 %", "Apparaat", false, false, "batterij"), listOf("Voedingsspanning", "5,13 V", "Apparaat", false, false, "voeding"), listOf("Bron", "USB", "Apparaat", false, false, "voedingBron"),
            listOf("Stand", "Verwarmen", "Bedrijf", true, false), listOf("Aanvoer", "35,2 °C", "Temperaturen", true, false), listOf("Retour", "30,1 °C", "Temperaturen", false, false),
            listOf("Boiler", "51,4 °C", "Temperaturen", true, false), listOf("Buiten", "4,5 °C", "Temperaturen", false, false), listOf("Waterdruk", "1,6 bar", "Water", false, false),
            listOf("Warmte nu", "5,8 kW", "Energie", false, false), listOf("Stroom nu (geschat)", "1,4 kW", "Energie", false, false), listOf("Starts vandaag", "3", "Energie", false, false)), "192.168.10.41"),
        Dev("ventilatie-demo", "Ventilatie", "Demo-ventilatie", true, listOf(
            listOf("Toevoer", "146 m³/h", "Lucht", true, false), listOf("Afvoer", "149 m³/h", "Lucht", true, false), listOf("Filter", "Vervangen", "Onderhoud", true, true))),
        Dev("sensor-demo", "Tuinsensor", "Demo-sensor", false, listOf(listOf("Temperatuur", "4,5 °C", "Weer", true, false), listOf("Luchtvochtigheid", "81%", "Weer", true, false))),
    )

    fun command(b: JSONObject): String {
        val d = all.firstOrNull { it.id == b.optString("apparaat") }
        return when (b.optString("actie")) {
            "koppel" -> { d?.linked = true; "${d?.name} is gekoppeld." }
            "ontkoppel" -> { if (d?.base != null) all.remove(d) else d?.linked = false; "${d?.name} is ontkoppeld." }
            "naam" -> { d?.name = b.optString("naam"); if (b.has("web")) d?.web = b.optString("web"); "Opgeslagen." }
            "toevoegen" -> { all += Dev("eigen-${all.size}", b.optString("naam"), "", true, emptyList(), base = b.optString("basis")); "${b.optString("naam")} is toegevoegd." }
            else -> { hours = b.optInt("geldigUur", 12); "Opgeslagen." }
        }
    }

    fun json(now: Long): String = JSONObject().put("v", 1).put("ts", now)
        .put("apparaten", JSONArray(all.filter { it.linked }.map { d ->
            JSONObject().put("id", d.id).put("naam", d.name).put("merk", d.brand).put("firmware", if (d.base == null) "1.0.0" else "").put("online", if (d.base == null) true else JSONObject.NULL).put("vers", d.base == null).put("ts", if (d.base == null) now - now % 60_000 else JSONObject.NULL)
                .put("basis", d.base ?: JSONObject.NULL).put("web", if (d.web.isBlank()) JSONObject.NULL else "http://" + d.web).put("webZelf", d.web.ifBlank { null } ?: JSONObject.NULL)
                .put("velden", JSONArray(d.fields.mapIndexed { i, f -> JSONObject().put("id", f.getOrNull(5) ?: "v$i").put("boven", f.size > 5).put("naam", f[0]).put("tekst", f[1]).put("groep", f[2]).put("hoofd", f[3]).put("let", f[4]) }))
        }))
        .put("nieuw", JSONArray(all.filter { !it.linked }.map { JSONObject().put("id", it.id).put("naam", it.name).put("merk", it.brand).put("aantal", it.fields.size) } + JSONObject().put("id", "vloer-demo").put("naam", "Vloerverwarming").put("merk", "").put("aantal", 0).put("wacht", true)))
        .put("auto", JSONObject().put("kan", true).put("sleutel", true).put("online", true).put("geldigUur", hours).put("nieuw", 0)
            .put("autos", JSONArray().put(JSONObject().put("naam", "Gezinsauto").put("soc", 35).put("ts", now - 75 * 60_000))))
        .toString()
}
