package com.victronapp.victron

import com.victronapp.data.AppConfig
import com.victronapp.data.ConfigTransfer
import com.victronapp.data.ConfigTransfer.Change
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Backup maken en importeren (robosoft/ress/installatie, vanaf RESS build 70). De Cerbo maakt, controleert en leest het bestand, dus een
 * bestand van de app en een van het dashboard zijn hetzelfde. Naam en pincode van de beheerder gaan met elke opdracht mee. Alleen op een lege
 * Cerbo (nog geen beheerder, vanaf RESS build 72) ontbreken die: dan is er alleen de pincode van het bestand.
 */
class RessTransfer(private val ress: RessStore) {
    /** Wat er mis ging. */
    enum class Why { ADMIN_PIN, FILE_PIN, OTHER }

    /** [code]: de code van RESS, zoals "vol" of "module". */
    class Failure(val why: Why, val text: String?, val code: String = "")

    sealed interface Result<out T> {
        class Ok<T>(val value: T) : Result<T>
        class No(val failure: Failure) : Result<Nothing>
    }

    class Export(val name: String, val bytes: ByteArray)

    /** Een geopend bestand; er verandert pas iets na [apply]. */
    class Opened(
        val token: String, val madeAt: String?, val build: String, val account: String?,
        /** Er is op de Cerbo al een account met die naam: dat krijgt bij overnemen de pincode uit het bestand en de rol Beheerder. */
        val accountExists: Boolean,
        /** Wat er wijzigt als het account meegaat (vanaf RESS build 72); null = een oudere RESS, die meldt dat niet. */
        val accountRows: List<Change>?,
        val ress: List<Change>, val app: AppConfig?, val typedPin: String?,
        /** Er zit een deel van de app in het bestand, ook als het niet te lezen is. */
        val hasApp: Boolean = app != null,
    )

    class Applied(val count: Int, val account: String?, /** Tijd op de Cerbo; null = niet gemeld. */ val at: Long? = null)

    suspend fun export(admin: Pair<String, String>, config: AppConfig): Result<Export> {
        val r = order("exporteer", admin)
        failure(r)?.let { return Result.No(it) }
        val file = r.body?.optJSONObject("bestand") ?: return Result.No(Failure(Why.OTHER, "De Cerbo gaf geen bestand terug. Probeer het opnieuw."))
        val bytes = withContext(Dispatchers.Default) {
            file.put(ConfigTransfer.FIELD, ConfigTransfer.seal(config, admin.second)).toString().toByteArray(Charsets.UTF_8)
        }
        return Result.Ok(Export(r.body.optString("naam").ifBlank { fallbackName() }, bytes))
    }

    /** Is dit een exportbestand van RESS (van de app of van het dashboard)? null = nee. */
    fun read(bytes: ByteArray?): JSONObject? = bytes?.takeIf { it.size <= MAX_BYTES }
        ?.let { runCatching { JSONObject(String(it, Charsets.UTF_8)) }.getOrNull() }
        ?.takeIf { it.optString("ress") == "instellingen" && it.has("iv") && it.has("tag") && it.has("data") }

    /** Openen met de eigen pincode; past die niet ([Why.FILE_PIN]), dan met [filePin]: de pincode van het bestand. */
    suspend fun open(admin: Pair<String, String>?, file: JSONObject, filePin: String?): Result<Opened> {
        val own = JSONObject(file.toString()).apply { remove(ConfigTransfer.FIELD) }
        return opened(admin, order("importeer", admin) { put("bestand", own); if (filePin != null) put("bestandPincode", filePin) }, file.optJSONObject(ConfigTransfer.FIELD), filePin)
    }

    /** Een backup die op de Cerbo, een stick of een kaart staat (vanaf RESS build 73); verder gelijk aan [open]. */
    suspend fun openStored(admin: Pair<String, String>?, place: String, name: String, filePin: String?): Result<Opened> {
        if (ress.demo) return demoNo()
        val r = order("importeer", admin) { put("backup", JSONObject().put("plek", place).put("naam", name)); if (filePin != null) put("bestandPincode", filePin) }
        return opened(admin, r, r.body?.optJSONObject("app"), filePin)
    }

    private suspend fun opened(admin: Pair<String, String>?, r: RessReply, part: JSONObject?, filePin: String?): Result<Opened> {
        failure(r)?.let { return Result.No(it) }
        val b = r.body!!
        val app = withContext(Dispatchers.Default) {
            admin?.let { ConfigTransfer.open(part, it.second) } ?: filePin?.let { ConfigTransfer.open(part, it) }
        }
        return Result.Ok(Opened(
            token = b.optString("token"), madeAt = b.str("gemaakt").ifBlank { null }, build = b.str("build"),
            account = b.optJSONObject("account")?.str("naam")?.ifBlank { null },
            accountExists = b.optJSONObject("account")?.optBoolean("bestaat") == true,
            accountRows = b.optJSONObject("account")?.optJSONArray("regels")?.let { changes(it) },
            ress = b.optJSONArray("regels")?.let { changes(it) }.orEmpty(),
            app = app, typedPin = filePin, hasApp = part != null,
        ))
    }

    /** Het geopende bestand overnemen op de Cerbo. [withAccount]: ook de beheerder en de Authenticator-codes uit het bestand. */
    suspend fun apply(admin: Pair<String, String>?, file: Opened, withAccount: Boolean): Result<Applied> {
        val r = order("overnemen", admin) { put("token", file.token); put("metAccount", withAccount) }
        failure(r)?.let { return Result.No(it) }
        return Result.Ok(Applied(r.body!!.optInt("aantal"), r.body.optJSONObject("account")?.str("naam")?.ifBlank { null }, r.body.optLong("ts").takeIf { it > 0 }))
    }

    // ---- Backups op de Cerbo, een stick of een kaart (vanaf RESS build 73) ----
    private fun <T> demoNo(): Result<T> = Result.No(Failure(Why.OTHER, "Niet beschikbaar in Demo."))

    private fun places(r: RessReply): Result<List<BackupPlace>> = failure(r)?.let { Result.No(it) } ?: Result.Ok(BackupPlace.list(r.body?.optJSONArray("plekken")))
    private fun demoPlaces(error: String? = null): Result<List<BackupPlace>> = if (error != null) Result.No(Failure(Why.OTHER, error, "vol")) else Result.Ok(Demo.backups.places())

    /** [admin] null: alleen op een lege Cerbo. */
    suspend fun places(admin: Pair<String, String>?): Result<List<BackupPlace>> = if (ress.demo) demoPlaces() else places(order("backups", admin))

    suspend fun make(admin: Pair<String, String>, place: String, config: AppConfig): Result<List<BackupPlace>> {
        if (ress.demo) return demoPlaces(Demo.backups.make(place))
        val part = withContext(Dispatchers.Default) { ConfigTransfer.seal(config, admin.second) }
        return places(order("backupMaken", admin, 40_000) { put("plek", place).put(ConfigTransfer.FIELD, part) })
    }

    /** Naar de telefoon: hetzelfde bestand, het origineel blijft staan. */
    suspend fun fetch(admin: Pair<String, String>, place: String, name: String): Result<Export> {
        if (ress.demo) return demoNo()
        val r = order("backupOphalen", admin) { put("plek", place).put("naam", name) }
        failure(r)?.let { return Result.No(it) }
        val file = r.body?.optJSONObject("bestand") ?: return Result.No(Failure(Why.OTHER, "De Cerbo gaf geen bestand terug. Probeer het opnieuw."))
        return Result.Ok(Export(r.body.optString("naam").ifBlank { name }, file.toString().toByteArray(Charsets.UTF_8)))
    }

    /** Een backup van de telefoon in de lijst op de Cerbo zetten. */
    suspend fun add(admin: Pair<String, String>, file: JSONObject): Result<List<BackupPlace>> = if (ress.demo) demoNo() else places(order("backupToevoegen", admin, 40_000) { put("bestand", file) })

    /** Van of naar de Cerbo. */
    suspend fun copy(admin: Pair<String, String>, from: String, to: String, name: String): Result<List<BackupPlace>> =
        if (ress.demo) demoPlaces(Demo.backups.copy(from, name)) else places(order("backupKopieren", admin, 60_000) { put("van", from).put("naar", to).put("namen", JSONArray().put(name)) })

    suspend fun wipe(admin: Pair<String, String>, place: String, name: String): Result<List<BackupPlace>> {
        if (ress.demo) { Demo.backups.wipe(place, name); return demoPlaces() }
        return places(order("backupWissen", admin, 40_000) { put("plek", place).put("namen", JSONArray().put(name)) })
    }

    /** kaartGezien, kaartVergeten, kaartAfmelden, kaartGebruiken of geschiedenisTerug. */
    suspend fun card(admin: Pair<String, String>, action: String): Result<JSONObject> {
        if (ress.demo) { Demo.backups.card(action); ress.refreshDemo(); return Result.Ok(JSONObject()) }
        val r = order(action, admin, if (action == "geschiedenisTerug") 180_000 else 40_000)
        return failure(r)?.let { Result.No(it) } ?: Result.Ok(r.body!!)
    }

    // ---- Logboek op de SD-kaart (vanaf RESS build 74), nieuwste dag eerst ----
    suspend fun logDays(admin: Pair<String, String>): Result<List<LogDay>> {
        if (ress.demo) return Result.Ok(Demo.backups.days())
        val r = order("logDagen", admin)
        return failure(r)?.let { Result.No(it) } ?: Result.Ok(
            r.body?.optJSONArray("dagen").items().mapNotNull { d -> runCatching { LogDay(java.time.LocalDate.parse(d.optString("dag")), d.optDouble("kb", 0.0)) }.getOrNull() }.sortedByDescending { it.day })
    }

    suspend fun logDay(admin: Pair<String, String>, day: java.time.LocalDate): Result<List<LogLine>> {
        if (ress.demo) return Result.Ok(Demo.backups.lines(day))
        return when (val r = logText(admin, day, all = false)) { is Result.Ok -> Result.Ok(withContext(Dispatchers.Default) { LogLine.parse(r.value) }); is Result.No -> r }
    }

    /** Het logboek van een dag in stukken van hooguit 64 kB. [all]: ook de metingen per minuut. */
    suspend fun logText(admin: Pair<String, String>, day: java.time.LocalDate, all: Boolean): Result<String> {
        if (ress.demo) return demoNo()
        val out = StringBuilder(); var part = 1; var parts = 1
        while (part <= parts) {
            val r = order("logDag", admin) { put("dag", "$day").put("deel", part); if (all) put("alles", true) }
            failure(r)?.let { return Result.No(it) }
            out.append(r.body!!.str("tekst")); parts = r.body.optInt("delen", 1).coerceAtMost(400); part++
        }
        return Result.Ok(out.toString())
    }

    /** De nieuwere toegangsmodule op de Cerbo plaatsen, met een back-up. Daarna moet Node-RED nog een keer uit en aan. null = gelukt. */
    suspend fun placeModule(admin: Pair<String, String>): Failure? = failure(order("module", admin, timeoutMs = 60_000))

    private suspend fun order(action: String, admin: Pair<String, String>?, timeoutMs: Long = 25_000, fill: JSONObject.() -> Unit = {}): RessReply {
        // Bekijken mag ook als RESS uit staat of tijdens een leersessie; overnemen niet, behalve op een lege Cerbo: die is nog niet ingesteld
        val r = ress.order(CMD, REPLY, action, always = action != "overnemen" && action != "module" || admin == null, timeoutMs = timeoutMs) {
            fill(); if (admin != null) put("beheerder", JSONObject().put("naam", admin.first).put("pincode", admin.second))
        }
        if (admin == null && r.body?.str("fout")?.contains("geen actieve Beheerder") == true)
            return RessReply("Hiervoor is RESS build 72 of nieuwer nodig. Zet de backup terug op het dashboard.", null)
        if (admin == null && r.body?.optString("code") == "beheerder")
            return RessReply("Er is intussen een Beheerder. Log eerst in en zet de backup daarna terug bij Instellingen, Backup.", null)
        return if (r.error != null && r.body == null && ress.link(System.currentTimeMillis()) == RessLink.LIVE && r.error.startsWith("Geen antwoord"))
            RessReply("Geen antwoord van de Cerbo. Hiervoor is RESS build 70 of nieuwer nodig.", null) else r
    }

    private fun failure(r: RessReply): Failure? {
        if (r.error == null) return null
        val b = r.body ?: return Failure(Why.OTHER, r.error)
        val text = b.str("fout").ifBlank { null }
        val left = b.optInt("over", 0)
        return when (b.optString("code")) {
            // Zonder uitleg, of met het aantal pogingen: het gaat om de pincode van het bestand. Anders om die van de beheerder.
            "pincode" -> if (text == null || left > 0) Failure(Why.FILE_PIN, text?.let { "$it Nog $left ${if (left == 1) "poging" else "pogingen"}, daarna 15 minuten wachten." })
                else Failure(Why.ADMIN_PIN, text)
            "beheerder" -> Failure(Why.ADMIN_PIN, text ?: "Onjuiste pincode")
            else -> Failure(Why.OTHER, r.error, b.optString("code"))
        }
    }

    private fun changes(rows: JSONArray) = (0 until rows.length()).mapNotNull { i -> rows.optJSONObject(i)?.let { Change(it.str("l"), it.str("nu"), it.str("w")) } }

    /** Alleen als RESS geen naam meegeeft. */
    private fun fallbackName() = "RESS-Backup_" + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm")) + ".json"

    companion object {
        const val CMD = "robosoft/ress/installatie/cmd"
        const val REPLY = "robosoft/ress/installatie/antwoord"
        private const val MAX_BYTES = 1_500_000
    }
}
