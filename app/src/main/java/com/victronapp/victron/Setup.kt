package com.victronapp.victron

import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

/*
 * Jouw opstelling en Snel instellen (vanaf RESS build 82): wat de Cerbo over de aansluiting weet, en de omvormers, zekeringen en accu's.
 * Alleen een beheerder wijzigt iets, altijd na een bevestiging; de Cerbo controleert naam en pincode. RESS rekent, de app toont het.
 */

/** Grens per fase zoals hij op de Cerbo staat: een getal in A, of uit. */
data class GridLimit(/** null = uit. */ val amps: Int?) {
    val text get() = amps?.let { "$it A" } ?: "uit"
    val raw: Any get() = amps ?: "uit"
}

/** Ingangsstroom van de omvormers. [fixed]: waarom hij niet te wijzigen is, null = wijzigen kan. */
data class InputCurrent(val amps: Int, val min: Int, val max: Int, val fixed: String?)

data class Layout(
    /** 0 niet beschikbaar, 1 net, 2 aggregaat, 3 walstroom. */
    val ac1: Int?, val ac2: Int?,
    /** Waar huis en auto zitten: "uit" = achter de omvormers, "in" = ervoor, "beide". [placeCerbo]: wat de Cerbo zegt. */
    val place: String?, val placeCerbo: String?,
    /** "extern" of "omvormer". */
    val meter: String?,
    /** null = niet gelezen, of geen externe meter. */
    val import: GridLimit?, val export: GridLimit?,
    /** De laagste ingevulde zekering waar alles doorheen gaat: hoger mag een grens nooit. */
    val fuse: Int?,
    /** "altijd" of "minsoc". */
    val peak: String?,
    val phases: Int, /** De grens per fase waar RESS mee rekent. */ val phaseAmps: Double?, val gridKw: Double?,
    val mainFuse: Int?, val evFuse: Int?,
) {
    val acNames: List<Pair<String, String>> get() = listOfNotNull("AC ingang 1" to ac(ac1), ac2?.takeIf { it != 0 }?.let { "AC ingang 2" to ac(it) })
    val needsFuse get() = meter == "extern" && fuse == null

    companion object {
        /** Zekeringen om uit te kiezen, als RESS de lijst nog niet stuurde. */
        val FUSES = listOf(16, 20, 25, 32, 35, 40, 50, 63, 80, 100)
        val PLACES = listOf("uit" to "Alles achter de omvormers", "in" to "Alles vóór de omvormers", "beide" to "Voor en achter de omvormers")

        private fun ac(v: Int?) = when (v) { 0 -> "Niet beschikbaar"; 1 -> "Net"; 2 -> "Aggregaat"; 3 -> "Walstroom"; else -> "onbekend" }
        private fun JSONObject.whole(k: String) = num(k)?.toInt()
        private fun limit(v: Any?): GridLimit? = when (v) { is Number -> GridLimit(v.toInt()); "uit" -> GridLimit(null); else -> null }

        /** null = RESS weet nog niets van de aansluiting, of is ouder dan build 82. */
        fun of(settings: Map<String, Any?>): Layout? {
            val o = settings["opstelling"] as? JSONObject ?: return null
            return Layout(
                o.whole("ac1"), o.whole("ac2"), o.str("waar").ifBlank { null }, o.str("waarCerbo").ifBlank { null }, o.str("meter").ifBlank { null },
                limit(o.opt("afnameStaat")), limit(o.opt("terugStaat")), o.whole("zekA")?.takeIf { it > 0 }, o.str("peak").ifBlank { null },
                o.whole("fasen") ?: 3, o.num("faseA"), o.num("netKw"), o.whole("hoofdA"), o.whole("laadpaalA")?.takeIf { it > 0 },
            )
        }

        fun input(settings: Map<String, Any?>): InputCurrent? = (settings["ingangsstroom"] as? JSONObject)?.let { g ->
            InputCurrent(g.whole("a") ?: return null, g.whole("min") ?: 1, g.whole("max") ?: return null, if (g.isNull("vast")) null else g.str("reden").ifBlank { "Deze waarde is niet te wijzigen." })
        }

        /** RESS kent deze onderdelen, ook als hij nog niets van de aansluiting weet. */
        fun known(settings: Map<String, Any?>) = "opstelling" in settings

        /** Is het vinkje voor een auto in de nacht nodig? Alleen als de Cerbo de auto niet zelf ziet. */
        fun needsCar(place: String?, meter: String?) = place != "uit" && meter != "extern"
    }
}

/**
 * Laadpaal max (kW) met de grens van de aansluiting en de zekering van de laadpaal erin. RESS stuurt de waarde voor wat er opgeslagen is;
 * is er iets gewijzigd maar nog niet opgeslagen, dan rekent de app het op dezelfde manier uit.
 */
fun evMaxKw(settings: Map<String, Any?>, gridKw: Double?, nightW: Double?, nightUseKw: Double?): Double? {
    fun n(k: String) = (settings[k] as? Number)?.toDouble()
    if ("laadpaalMaxKw" in settings && gridKw == n("aansluitlimietNet") && nightW == n("ladenNacht") && nightUseKw == n("nachtverbruikKw")) return n("laadpaalMaxKw")
    val l = Layout.of(settings)
    val own = listOfNotNull(gridKw ?: return null, l?.gridKw).min() - (nightW ?: 0.0) / 1000 - (nightUseKw ?: 0.0)
    return l?.evFuse?.let { minOf(own, it * 0.23 * l.phases) } ?: own
}

data class BatteryUnit(val kwh: String = "", val amps: String = "")

/** Wat er bij Snel instellen is ingevuld. Leeg = nog niet gekozen. */
data class SetupInput(
    /** Naam uit de lijst, of "eigen". */
    val type: String = "", val ownW: String = "", val ownA: String = "",
    val phases: Int? = null, val mainA: Int? = null, val count: Int? = null, val inA: Int? = null, val outA: Int? = null, val evA: Int? = null,
    /** null = alleen de totalen zijn bekend ([kwh] en [amps]). */
    val units: List<BatteryUnit>? = emptyList(), val kwh: String = "", val amps: String = "",
    val car: Boolean = false, /** null = volgens de Cerbo. */ val place: String? = null,
    /** Gemeten door de Cerbo bij het zoeken. */
    val maxChargeA: Double? = null,
) {
    fun json(): JSONObject {
        fun d(s: String): Any = s.replace(',', '.').toDoubleOrNull() ?: JSONObject.NULL
        return JSONObject().put("type", type).put("eigenW", d(ownW)).put("eigenA", d(ownA)).put("fasen", phases ?: JSONObject.NULL).put("hoofdA", mainA ?: JSONObject.NULL)
            .put("aantal", count ?: JSONObject.NULL).put("inA", inA ?: JSONObject.NULL).put("uitA", outA ?: JSONObject.NULL).put("laadpaalA", evA ?: JSONObject.NULL)
            .put("accus", units?.let { l -> JSONArray(l.map { JSONObject().put("kwh", d(it.kwh)).put("a", d(it.amps)) }) } ?: JSONObject.NULL)
            .put("kwh", d(kwh)).put("accuA", d(amps)).put("auto", car).put("waar", place ?: JSONObject.NULL).put("maxLaadA", maxChargeA ?: JSONObject.NULL)
    }

    /** Ander aantal accu's. Totalen worden verdeeld, niet vermenigvuldigd; een accu erbij krijgt de waarden van de eerste. */
    fun withUnits(n: Int): SetupInput {
        fun part(s: String) = s.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }?.let { plain(Math.round(it / n * 10_000) / 10_000.0) }.orEmpty()
        val old = units
        return copy(units = if (old == null) List(n) { BatteryUnit(part(kwh), part(amps)) } else List(n) { old.getOrNull(it) ?: old.firstOrNull() ?: BatteryUnit() })
    }

    val sameUnits get() = units.orEmpty().distinct().size <= 1

    companion object {
        internal fun plain(v: Double) = (if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()).replace('.', ',')

        fun counts(phases: Int?) = when (phases) { null -> emptyList(); 3 -> listOf(1, 2, 3, 6, 9, 12); else -> listOf(1, 2, 3, 4, 5, 6) }

        /** De laatste keuzes zoals RESS ze bewaart. */
        fun of(settings: Map<String, Any?>): SetupInput {
            val o = settings["omvormers"] as? JSONObject ?: return SetupInput()
            fun t(k: String) = o.num(k)?.takeIf { it > 0 }?.let { plain(it) }.orEmpty()
            fun i(k: String) = o.num(k)?.toInt()?.takeIf { it > 0 }
            val list = o.optJSONArray("accus").items().map { BatteryUnit(it.num("kwh")?.let { v -> plain(v) }.orEmpty(), it.num("a")?.let { v -> plain(v) }.orEmpty()) }
            return SetupInput(
                o.str("type"), t("eigenW"), t("eigenA"), i("fasen"), i("hoofdA"), i("aantal"), i("inA"), i("uitA"), i("laadpaalA"),
                list.ifEmpty { if (t("kwh").isBlank()) emptyList() else null }, t("kwh"), t("accuA"), o.optBoolean("auto", false), o.str("waar").ifBlank { null },
            )
        }
    }
}

/** Keuzelijsten van RESS. */
data class SetupLists(val types: List<String>, val grids: List<Pair<Int, Int>>, val fuses: List<Int>)

/** Wat de Cerbo zelf van de omvormers weet. [text]: reden als er niets is gevonden. */
data class FoundInverters(val type: String?, val count: Int?, val phases: Int?, val maxChargeA: Double?, val text: String)

/** Een regel van het voorstel, met waar hij vandaan komt. [key]: de instelling van RESS waar hij bij hoort. */
data class ProposalRow(val key: String, val label: String, val value: Double, val why: String) {
    val kilo get() = key == "aansluitlimietNet"
    fun show(v: Double?): String = when {
        v == null -> "-"
        kilo -> String.format(NL, "%.2f kW", v)
        key == "capaciteit" -> SetupInput.plain(v) + " kWh"
        else -> String.format(NL, "%,d W", Math.round(v)).replace('-', '−')
    }
    private companion object { val NL = java.util.Locale("nl", "NL") }
}

data class SetupProposal(
    val rows: List<ProposalRow>, val warnings: List<String>, val info: List<String>,
    /** Totaal van de accu's waarmee RESS rekent, met uitleg. */
    val kwh: Double?, val amps: Double?, val explain: String, val needsCar: Boolean,
) {
    /** Instellingen die door het opslaan veranderen: naam, nu, wordt. */
    fun changes(settings: Map<String, Any?>): List<Triple<String, String, String>> = rows.mapNotNull { r ->
        val now = (settings[r.key] as? Number)?.toDouble()
        if (now != null && Math.abs(now - r.value) < 0.005) null else Triple(r.label, r.show(now), r.show(r.value))
    }

    companion object {
        private val WHY = mapOf("omvormers" to "bepaald door de omvormers", "zekering" to "bepaald door de zekering vóór de omvormers", "net" to "bepaald door de netaansluiting", "accu" to "bepaald door de accu")
        private val GRID = mapOf("cerbo" to "de grens op de Cerbo", "zekering" to "80% van de zekering vóór de omvormers", "net" to "80% van de hoofdzekering")

        fun parse(o: JSONObject): SetupProposal? {
            val w = o.optJSONObject("waarden") ?: return null
            val d = o.optJSONObject("door") ?: JSONObject()
            fun row(key: String, label: String, from: String, why: String?) = w.num(from)?.let { ProposalRow(key, label, it, why.orEmpty()) }
            fun lines(k: String) = o.optJSONArray(k).let { a -> (0 until (a?.length() ?: 0)).map { a!!.optString(it) }.filter { it.isNotBlank() } }
            val b = o.optJSONObject("accu")
            return SetupProposal(
                listOfNotNull(
                    row("aansluitlimietNet", "Aansluitlimiet net in", "aansluitlimietNetKw", GRID[d.str("aansluit")]),
                    row("ladenDag", "Laden dag max", "ladenDagAcSetpointW", WHY[d.str("laden")]),
                    row("ladenNacht", "Laden nacht max", "ladenNachtAcSetpointW", if (d.str("nacht") == "auto") "ruimte voor de auto (6 A per fase) en het huis" else "gelijk aan de dag"),
                    row("ontladenDag", "Ontladen dag max", "ontlaadDagAcSetpointW", WHY[d.str("ontladen")]),
                    row("ontladenNacht", "Ontladen nacht max", "ontlaadNachtAcSetpointW", "gelijk aan de dag"),
                    row("capaciteit", "Accucapaciteit", "accuCapaciteitKwh", null),
                ),
                lines("let"), lines("info"), b?.num("kwh"), b?.num("a"), b?.optJSONArray("uitleg")?.let { a -> sentence(a.optString(0), a.optJSONObject(1)) }.orEmpty(),
                o.optJSONObject("opstelling")?.optBoolean("autoNodig", false) == true,
            )
        }

        /** Zin van RESS met {namen} waar een waarde in komt. */
        private fun sentence(text: String, values: JSONObject?): String {
            var t = text
            values?.keys()?.forEach { k -> t = t.replace("{$k}", values.num(k)?.let { SetupInput.plain(it) } ?: values.optString(k)) }
            return t
        }
    }
}

class SetupStore(private val ress: RessStore) {
    private suspend fun order(action: String, admin: Pair<String, String>?, timeoutMs: Long = 12_000, fill: JSONObject.() -> Unit = {}): RessReply =
        if (ress.demo) { delay(500); SetupDemo.answer(action, JSONObject().apply(fill)) }
        // Zonder beheerder wijzigt de opdracht niets en mag hij altijd
        else ress.order(RessTransfer.CMD, RessTransfer.REPLY, action, always = admin == null, timeoutMs = timeoutMs) { fill(); admin?.let { put("beheerder", JSONObject().put("naam", it.first).put("pincode", it.second)) } }

    private fun result(r: RessReply, ok: String) = if (r.error == null) DeviceStore.Result.Ok(ok) else DeviceStore.Result.No(r.error, r.body?.str("code") in listOf("beheerder", "pincode", "geblokkeerd"))

    /** Eigen keuze van de opstelling bewaren. De vermogens en de aansluitlimiet veranderen niet. null = leeg maken. */
    suspend fun keep(admin: Pair<String, String>, place: String?, inA: Int?, evA: Int?) =
        order("opstelling", admin) { put("waar", place ?: JSONObject.NULL).put("inA", inA ?: JSONObject.NULL).put("laadpaalA", evA ?: JSONObject.NULL) }.let { r ->
            if (r.error == null) ress.patchSettings {
                fun JSONObject.own() = put("waar", place ?: JSONObject.NULL).put("inA", inA ?: JSONObject.NULL).put("laadpaalA", evA ?: JSONObject.NULL)
                put("omvormers", (optJSONObject("omvormers") ?: JSONObject()).own())
                optJSONObject("opstelling")?.let { o -> o.own(); if (place == null) o.put("waar", o.opt("waarCerbo") ?: JSONObject.NULL) }
            }
            result(r, "Opgeslagen.")
        }

    /** Ingangsstroom van de omvormers op de Cerbo; RESS leest hem na het schrijven terug. */
    suspend fun inputCurrent(admin: Pair<String, String>, amps: Int, was: Int): DeviceStore.Result {
        val r = order("ingang", admin, 20_000) { put("a", amps).put("was", was) }
        if (r.error == null) ress.patchSettings { optJSONObject("ingangsstroom")?.put("a", r.body?.num("a") ?: amps) }
        return result(r, "Gewijzigd. De omvormers staan nu op ${r.body?.num("a")?.toInt() ?: amps} A.")
    }

    /** Grens per fase van de Cerbo. [kind]: "afname" of "terug". */
    suspend fun gridLimit(admin: Pair<String, String>, kind: String, amps: Int, was: GridLimit): DeviceStore.Result {
        val r = order("netgrens", admin, 20_000) { put("soort", kind).put("a", amps).put("was", was.raw) }
        if (r.error == null) ress.patchSettings {
            val o = optJSONObject("opstelling") ?: return@patchSettings
            val a = r.body?.num("a") ?: amps.toDouble()
            o.put(if (kind == "afname") "afnameStaat" else "terugStaat", a)
            // De laagste van de grens en de zekering telt, zoals RESS hem ook bepaalt
            val fuse = o.num("zekA")
            if (kind == "afname" && fuse != null) { val f = minOf(a, fuse); o.put("faseA", f); o.num("fasen")?.let { n -> o.put("netKw", Math.round(f * n * 23) / 100.0) } }
        }
        return result(r, "Gewijzigd. De grens staat nu op ${r.body?.num("a")?.toInt() ?: amps} A per fase.")
    }

    suspend fun lists(): Pair<SetupLists?, String?> {
        val r = order("lijst", null)
        val b = r.body?.takeIf { r.error == null } ?: return null to r.error
        fun ints(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { a!!.optInt(it) }
        return SetupLists(b.optJSONArray("types").items().map { it.str("naam") }.filter { it.isNotBlank() },
            b.optJSONArray("net").let { a -> (0 until (a?.length() ?: 0)).mapNotNull { a!!.optJSONArray(it) }.map { it.optInt(0) to it.optInt(1) } }, ints(b.optJSONArray("zekeringen"))) to null
    }

    /** De Cerbo de omvormers laten zoeken; duurt 6 tot 10 seconden. */
    suspend fun find(): FoundInverters {
        val r = order("herken", null, 20_000)
        val b = r.body?.takeIf { r.error == null } ?: return FoundInverters(null, null, null, null, r.error.orEmpty())
        val count = b.num("aantal")?.toInt()?.takeIf { it > 0 }
        val type = b.str("omvormer").takeIf { b.optBoolean("gevonden", false) && it.isNotBlank() }
        return FoundInverters(type, count, b.num("fasen")?.toInt(), b.num("maxLaadA"), type?.let { "Gevonden: " + (count?.let { n -> "$n × " } ?: "") + it + "." } ?: b.str("fout").ifBlank { "Geen omvormer gevonden. Vul alles zelf in." })
    }

    /** null = nog niet alles is ingevuld, of de reden als RESS niet antwoordt. */
    suspend fun propose(input: SetupInput): Pair<SetupProposal?, String?> {
        val r = order("reken", null) { put("invoer", input.json()) }
        return if (r.error == null) r.body?.let { SetupProposal.parse(it) } to null else null to r.error.takeIf { r.body?.str("code") != "velden" }
    }

    suspend fun save(admin: Pair<String, String>, input: SetupInput, proposal: SetupProposal): DeviceStore.Result {
        val r = order("bewaar", admin, 15_000) { put("invoer", input.json()) }
        if (r.error == null) ress.patchSettings {
            put("omvormers", input.json().apply { proposal.kwh?.let { put("kwh", it) }; proposal.amps?.let { put("accuA", it) } })
            proposal.rows.forEach { put(it.key, it.value) }
            optJSONObject("opstelling")?.put("hoofdA", input.mainA)?.put("inA", input.inA)?.put("laadpaalA", input.evA ?: JSONObject.NULL)
        }
        return result(r, "Opgeslagen op de Cerbo.")
    }
}

/** Voorbeeld voor de demo: rekent zoals RESS, met verzonnen waarden. Er gaat niets naar de Cerbo. */
internal object SetupDemo {
    private val TYPES = listOf("MultiPlus-II 48/3000/35-32" to Triple(2400, 35, 32), "MultiPlus-II 48/5000/70-50" to Triple(4000, 70, 50), "MultiPlus-II 48/8000/110-100" to Triple(6400, 110, 100), "MultiPlus-II 48/10000/140-100" to Triple(8000, 140, 100))
    private val GRIDS = listOf(1 to 25, 1 to 35, 1 to 40, 3 to 20, 3 to 25, 3 to 35, 3 to 40, 3 to 50, 3 to 63, 3 to 80)

    fun inverters(): JSONObject = JSONObject().put("type", TYPES[1].first).put("fasen", 3).put("hoofdA", 25).put("aantal", 3).put("inA", 25).put("uitA", 25).put("laadpaalA", 20)
        .put("kwh", 32).put("accuA", 150).put("accus", JSONArray(List(2) { JSONObject().put("kwh", 16).put("a", 75) })).put("auto", false).put("waar", JSONObject.NULL)

    private fun inverters(s: Map<String, Any?>) = s["omvormers"] as? JSONObject ?: inverters()
    fun input(s: Map<String, Any?>): JSONObject = s["ingangsstroom"] as? JSONObject ?: JSONObject().put("a", 25).put("min", 5).put("max", 50).put("vast", JSONObject.NULL)

    /** De opstelling volgt uit de keuzes en de grenzen; [limits] zijn de grenzen die in de demo zijn aangepast. */
    fun layout(s: Map<String, Any?>): JSONObject {
        val o = inverters(s); val old = s["demoGrens"] as? JSONObject
        val main = o.num("hoofdA") ?: 25.0; val inA = o.num("inA") ?: main
        val place = o.str("waar").ifBlank { "uit" }; val fuse = if (place == "uit") minOf(main, inA) else main
        val phases = o.num("fasen")?.toInt() ?: 3; val import = old?.num("afname") ?: 25.0; val phase = minOf(import, fuse)
        return JSONObject().put("bekend", true).put("ac1", 1).put("ac2", 0).put("waar", place).put("waarCerbo", "uit").put("meter", "extern").put("afnameStaat", import).put("terugStaat", old?.num("terug") ?: 25.0)
            .put("zekA", fuse).put("peak", "altijd").put("fasen", phases).put("faseA", phase).put("door", "cerbo").put("netKw", Math.round(phase * phases * 23) / 100.0).put("netWeg", false).put("hoofdA", main).put("inA", inA).put("laadpaalA", o.num("laadpaalA") ?: JSONObject.NULL)
    }

    private fun set(vararg v: Pair<String, Any>) = Demo.command(JSONObject().put("cmd", "instellingen").put("waarden", JSONObject().apply { v.forEach { (k, x) -> put(k, x) } }))
    private fun no(code: String, text: String) = RessReply(text, JSONObject().put("ok", false).put("code", code))

    fun answer(action: String, b: JSONObject): RessReply {
        val s = Demo.state.value.settings
        val ok = JSONObject().put("ok", true)
        when (action) {
            "lijst" -> ok.put("types", JSONArray(TYPES.map { JSONObject().put("naam", it.first) })).put("net", JSONArray(GRIDS.map { JSONArray(listOf(it.first, it.second)) })).put("zekeringen", JSONArray(Layout.FUSES))
            "herken" -> ok.put("gevonden", true).put("omvormer", TYPES[1].first).put("aantal", 3).put("fasen", 3)
            "opstelling" -> set("omvormers" to JSONObject(inverters(s).toString()).put("waar", b.opt("waar")).put("inA", b.opt("inA")).put("laadpaalA", b.opt("laadpaalA")))
            "ingang" -> { set("ingangsstroom" to JSONObject(input(s).toString()).put("a", b.optInt("a"))); ok.put("a", b.optInt("a")) }
            "netgrens" -> { set("demoGrens" to JSONObject((s["demoGrens"] ?: JSONObject()).toString()).put(b.optString("soort"), b.optInt("a"))); ok.put("a", b.optInt("a")) }
            "reken", "bewaar" -> {
                val i = b.optJSONObject("invoer") ?: JSONObject()
                val r = calc(i, s) ?: return no("velden", "Nog niet alles is ingevuld.")
                if (action == "reken") return RessReply(null, r)
                val w = r.getJSONObject("waarden"); val a = r.getJSONObject("accu")
                set("omvormers" to JSONObject(i.toString()).put("kwh", a.opt("kwh")).put("accuA", a.opt("a")), "aansluitlimietNet" to w.opt("aansluitlimietNetKw"), "ladenDag" to w.opt("ladenDagAcSetpointW"), "ladenNacht" to w.opt("ladenNachtAcSetpointW"),
                    "ontladenDag" to w.opt("ontlaadDagAcSetpointW"), "ontladenNacht" to w.opt("ontlaadNachtAcSetpointW"), "capaciteit" to w.opt("accuCapaciteitKwh"))
            }
        }
        return RessReply(null, ok)
    }

    private fun calc(i: JSONObject, s: Map<String, Any?>): JSONObject? {
        val t = TYPES.firstOrNull { it.first == i.str("type") }?.second
        val watt = (if (i.str("type") == "eigen") i.num("eigenW") else t?.first?.toDouble()) ?: return null
        val charge = (if (i.str("type") == "eigen") i.num("eigenA") else t?.second?.toDouble()) ?: return null
        val f = i.num("fasen") ?: return null; val main = i.num("hoofdA") ?: return null; val n = i.num("aantal") ?: return null; val inA = i.num("inA") ?: return null
        i.num("uitA") ?: return null
        val units = i.optJSONArray("accus").items().map { (it.num("kwh") ?: return null) to (it.num("a") ?: return null) }
        if (units.any { it.first <= 0 || it.second <= 0 }) return null
        val kwh = if (units.isEmpty()) i.num("kwh") ?: return null else units.sumOf { it.first }
        val all = if (units.isEmpty()) i.num("accuA") ?: return null else units.sumOf { it.second }
        val amps = if (units.distinct().size <= 1) all else Math.floor(units.minOf { (k, a) -> a / maxOf(k / kwh, 1.0 / units.size) })
        val limit = layout(s).num("afnameStaat") ?: main
        val fuse = minOf(main, inA); val grid = minOf(limit, fuse) * f * 230; val ac = inA * 230 * 0.8 * n
        fun down(w: Double) = Math.floor(w / 100) * 100
        val (cw, cd) = listOf(n * charge * 52 to "omvormers", (ac - 800) * 0.94 to "zekering", (minOf(f * main * 230 * 0.8, grid) - 800) * 0.94 to "net", amps * 52 to "accu").minBy { it.first }
        val (dw, dd) = listOf(n * watt to "omvormers", ac to "zekering", f * main * 230 * 0.8 to "net", amps * 52 to "accu").minBy { it.first }
        return JSONObject().put("ok", true)
            .put("waarden", JSONObject().put("aansluitlimietNetKw", Math.round(grid / 10) / 100.0).put("ladenDagAcSetpointW", down(cw)).put("ladenNachtAcSetpointW", down(cw)).put("ontlaadDagAcSetpointW", -down(dw)).put("ontlaadNachtAcSetpointW", -down(dw)).put("accuCapaciteitKwh", Math.round(kwh * 100) / 100.0))
            .put("door", JSONObject().put("aansluit", if (limit <= fuse) "cerbo" else "zekering").put("laden", cd).put("ontladen", dd).put("nacht", "dag")).put("let", JSONArray())
            .put("info", JSONArray(listOf("Controleer in VEConfigure of de ingangsstroom (AC input current limit) niet hoger is dan ${SetupInput.plain(fuse)} A.")))
            .put("accu", JSONObject().put("kwh", Math.round(kwh * 100) / 100.0).put("a", amps).put("uitleg", when {
                units.size < 2 -> JSONObject.NULL
                amps >= all -> JSONArray(listOf("RESS gaat ervan uit dat de accu's parallel staan. De stroom telt dan op.", JSONObject()))
                else -> JSONArray().put("Verschillende accu's verdelen de stroom niet altijd gelijk. RESS rekent daarom met {a} A in plaats van {b} A (alles opgeteld), om geen accu te zwaar te belasten.").put(JSONObject().put("a", amps).put("b", all))
            }))
            .put("opstelling", JSONObject().put("autoNodig", false))
    }
}
