package com.victronapp.victron

import android.content.Context
import com.victronapp.data.Role
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID

/** Account zoals de toegangsmodule op de Cerbo het publiceert (zonder pincode). */
data class CerboAccount(
    val id: String, val name: String, val role: Role, val active: Boolean, val blockedMin: Int,
    /** Laatst ingelogd (ms), op het dashboard of in de app; 0 = nog nooit. */
    val lastLogin: Long = 0,
    /** Laatste wijziging van de pincode (ms, klok van de Cerbo); null = niet bekend (vóór RESS build 76, of daarna nog niet gewijzigd). */
    val pinTs: Long? = null,
    /** Er staat een tijdelijke pincode open tot dit moment. */
    val tempUntil: Long? = null,
)

/** Iemand die de pincode en de herstelgegevens niet meer weet en een beheerder om hulp vraagt. */
data class ForgottenPin(val id: String, val name: String, val since: Long, /** Beheerder die er net mee bezig is. */ val by: String?) {
    val key get() = id + since
}

/** Een net gemaakte tijdelijke pincode: één keer tonen, nooit bewaren. */
class TempPin(val pin: String, val name: String)

/** Wat iemand nog moet kiezen: een eigen pincode en/of de gegevens voor als de pincode vergeten is. [token] geldt 5 minuten. */
class PinSetup(
    val token: String, val kind: String, val needsPin: Boolean, val needsRecovery: Boolean,
    /** Mag worden uitgesteld. */ val later: Boolean,
    /** Een gast mag de herstelgegevens leeg laten. */ val mayBeEmpty: Boolean,
    val questions: List<Pair<Int, String>>,
) {
    companion object {
        const val FIRST = "eerste"; const val EXISTING = "bestaand"; const val TEMP = "tijdelijk"; const val FORGOTTEN = "vergeten"

        fun questions(o: JSONObject): List<Pair<Int, String>> = o.optJSONArray("vragen").let { l ->
            (0 until (l?.length() ?: 0)).mapNotNull { i -> l!!.optJSONObject(i)?.let { it.optInt("id") to it.optString("tekst") } }.filter { it.first > 0 }
        }

        fun parse(o: JSONObject?): PinSetup? {
            val token = o?.optString("token")?.takeIf { it.isNotEmpty() && it != "null" } ?: return null
            return PinSetup(
                token, o.optString("soort"), o.optBoolean("pincode"), o.optBoolean("herstel"), o.optBoolean("later"), o.optBoolean("magLeeg"), questions(o),
            )
        }
    }
}

/** Open aanvraag van het startscherm van het dashboard. */
data class CerboRequest(val id: String, val name: String, val note: String, val at: Long)

data class CerboAccountList(
    val accounts: List<CerboAccount>,
    val requests: List<CerboRequest>,
    /** Beheerders bevestigen met een Authenticator-code van de Cerbo. */
    val auth: Boolean,
    /** Gastaccounts toegestaan. */
    val guests: Boolean,
    val ts: Long,
    /** De Cerbo kent Pincode vergeten (RESS build 76, toegangsmodule 1.4.0). */
    val recovery: Boolean = false,
    val forgotten: List<ForgottenPin> = emptyList(),
) {
    /** Namen op het inlogscherm: alleen actieve accounts (gasten alleen als die zijn toegestaan). */
    val loginAccounts get() = accounts.filter { it.active && (it.role != Role.GUEST || guests) }
}

/** Uitkomst van de controle van alleen de Authenticator-code. */
sealed interface CodeCheck {
    /** Code goed; [proof] = bewijs voor het inloggen (null bij een oudere toegangsmodule). */
    data class Good(val proof: String?) : CodeCheck
    data class Bad(val message: String) : CodeCheck
}

/** De 6 cijfers uit getypte of geplakte tekst, ook met spaties of tekst eromheen (zoals "123 456"). */
fun totpDigits(text: String): String =
    (Regex("(?<![0-9])[0-9]{3}[^0-9]?[0-9]{3}(?![0-9])").find(text)?.value ?: text).filter { it in '0'..'9' }.takeLast(6)

/**
 * Gebruikers van de Cerbo (RESS-toegangsmodule 1.2.0, RESS build 56) via MQTT:
 * robosoft/ress/accounts/{lijst, inloggen, pincode, opdracht, antwoord}. De lijst wordt bewaard,
 * zodat het inlogscherm ook onderweg (VRM) dezelfde namen toont.
 */
class CerboAccountStore(context: Context, private val scope: CoroutineScope, private val conn: ConnectionManager) {
    private val prefs = context.getSharedPreferences("cerbo_accounts", Context.MODE_PRIVATE)
    private var rawList: String? = prefs.getString(LIST, null)
    private val _list = MutableStateFlow(rawList?.let { parse(it) })
    /** null = de Cerbo heeft (nog) geen accountlijst gepubliceerd: de app gebruikt de accounts op de telefoon. */
    val list: StateFlow<CerboAccountList?> = _list

    init {
        scope.launch {
            conn.mqtt.extra.collect { m ->
                val v = m[LIST] ?: return@collect
                if (v == rawList) return@collect
                rawList = v
                prefs.edit().putString(LIST, v).apply()
                _list.value = parse(v)
            }
        }
    }

    /**
     * De lijst zoals de Cerbo hem nu publiceert: alleen bij een verbinding thuis of via VPN en opgehaald sinds die verbinding
     * (bij elke start van de app en na Opnieuw proberen). null = geen verbinding met de Cerbo of (nog) geen lijst.
     */
    val liveList: StateFlow<CerboAccountList?> = kotlinx.coroutines.flow.combine(conn.state, conn.mqtt.extra) { st, m ->
        if (st is ConnState.Connected && conn.mqtt.isLocal) m[LIST]?.let { parse(it) } else null
    }.stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)

    /** Thuis of via VPN verbonden: alleen dan bereikt de app de RESS-flow. */
    val live get() = conn.mqtt.isLocal && conn.state.value is ConnState.Connected

    /** Vraag naar de flow en wacht op het antwoord met dezelfde ref; null = geen verbinding of geen antwoord. */
    private suspend fun request(topic: String, reply: String, body: JSONObject, timeoutMs: Long = 8_000): JSONObject? {
        if (!live) return null
        val ref = UUID.randomUUID().toString()
        body.put("ref", ref).put("apparaat", android.os.Build.MODEL ?: "app")
        return withTimeoutOrNull(timeoutMs) {
            if (runCatching { conn.mqtt.publish(topic, body.toString()) }.isFailure) return@withTimeoutOrNull null
            conn.mqtt.extra.first { m ->
                m[reply]?.let { runCatching { JSONObject(it) }.getOrNull() }?.optString("ref") == ref
            }[reply]?.let { JSONObject(it) }
        }
    }

    /**
     * Vraagt de Cerbo bij een beheerder om de Authenticator-code? Uit de lijst, en ook onthouden uit het laatste antwoord van de
     * Cerbo, zodat de app de code nooit overslaat als de lijst (nog) niet klopt.
     */
    @Volatile var authSeen: Boolean = prefs.getBoolean(AUTH_SEEN, false)
        private set

    fun adminNeedsCode(): Boolean = (liveList.value ?: _list.value)?.auth == true || authSeen

    /** Pogingen over volgens het laatste antwoord van de Cerbo, per account (5 keer fout = 15 minuten geblokkeerd). */
    private val left = mutableMapOf<String, Int>()

    /**
     * Alleen de Authenticator-code controleren, vóór de pincode. Vanaf toegangsmodule 1.2.3 geeft de Cerbo een bewijs terug dat
     * 5 minuten geldt. Een oudere module kent dit niet en controleert ook de (lege) pincode: "Pincode onjuist" betekent dan dat de
     * code goed is. Dat telt daar als poging tot de goede pincode volgt; is er nog maar 1 over, dan controleert de app niet vooraf.
     */
    suspend fun checkCode(id: String, code: String): CodeCheck {
        if (left[id] == 1) return CodeCheck.Good(null)
        val r = request(
            "robosoft/ress/accounts/inloggen", "robosoft/ress/accounts/inloggen/antwoord",
            JSONObject().put("id", id).put("alleenCode", true).put("pincode", "").put("code", code.filter { it.isDigit() }),
        ) ?: return CodeCheck.Bad("Geen antwoord van de Cerbo. Probeer het opnieuw.")
        note(id, r)
        val blocked = r.optInt("geblokkeerdMin")
        return when {
            r.optBoolean("ok") -> CodeCheck.Good(r.optString("bewijs").takeIf { it.isNotEmpty() && it != "null" })
            blocked > 0 -> CodeCheck.Bad("Account geblokkeerd, nog $blocked min")
            r.optBoolean("code") -> CodeCheck.Bad("Foute Authenticator-code. Gebruik de nieuwste code van \"RESS dashboard\"" + attempts(r))
            r.optString("fout") == "Pincode onjuist" -> CodeCheck.Good(null)
            else -> CodeCheck.Bad(r.optString("fout").ifEmpty { "Controleren van de code mislukt" })
        }
    }

    private fun note(id: String, r: JSONObject) {
        if (r.optBoolean("ok") || r.optInt("geblokkeerdMin") > 0) left.remove(id) else r.optInt("over", -1).takeIf { it >= 0 }?.let { left[id] = it }
    }

    /** " (nog 3 pogingen)" bij een foute code of pincode. */
    fun attempts(r: JSONObject): String = r.optInt("over", -1).takeIf { it in 1..4 }?.let { if (it == 1) " (nog 1 poging)" else " (nog $it pogingen)" }.orEmpty()

    /** Inloggen met pincode (en voor een beheerder met de Authenticator-code, of het bewijs van [checkCode], als de Cerbo daarom vraagt). */
    suspend fun login(id: String, pin: String, code: String?, proof: String? = null): JSONObject? {
        val digits = code?.filter { it.isDigit() }.orEmpty()
        val r = request(
            "robosoft/ress/accounts/inloggen", "robosoft/ress/accounts/inloggen/antwoord",
            JSONObject().put("id", id).put("pincode", pin).apply { if (digits.isNotEmpty()) put("code", digits); if (proof != null) put("bewijs", proof) },
        )
        if (r != null) note(id, r)
        if (r != null && r.has("code") && (r.optBoolean("ok") || r.optBoolean("code"))) {
            authSeen = r.optBoolean("code")
            prefs.edit().putBoolean(AUTH_SEEN, authSeen).apply()
        }
        return r
    }

    /** Eigen pincode wijzigen. */
    suspend fun changePin(id: String, old: String, new: String): JSONObject? = request(
        "robosoft/ress/accounts/pincode", ANSWER,
        JSONObject().put("id", id).put("oud", old).put("nieuw", new),
    )

    /** Pincode vergeten en de eerste keer inloggen: stap vraag, controleren, kiezen of hulp. Geboortedatum en antwoord gaan alleen mee, de app bewaart ze niet. */
    suspend fun recover(step: String, id: String, build: JSONObject.() -> Unit = {}): JSONObject? = request(
        "robosoft/ress/accounts/herstel", "robosoft/ress/accounts/herstel/antwoord", JSONObject().apply(build).put("stap", step).put("id", id),
    )

    /** Beheer: actief, wijzig, verwijder, goedkeuren, afwijzen of recht; met naam en pincode van de beheerder. */
    suspend fun command(adminName: String, adminPin: String, build: JSONObject.() -> Unit): JSONObject? = request(
        "robosoft/ress/accounts/opdracht", ANSWER,
        JSONObject().apply(build).put("beheerder", JSONObject().put("naam", adminName).put("pincode", adminPin)),
    )

    companion object {
        const val LIST = "robosoft/ress/accounts/lijst"
        const val ANSWER = "robosoft/ress/accounts/antwoord"
        private const val AUTH_SEEN = "auth_seen"

        fun roleOf(s: String?) = when (s?.lowercase()) {
            "beheerder" -> Role.ADMIN
            "gebruiker" -> Role.USER
            else -> Role.GUEST
        }

        fun apiRole(r: Role) = when (r) {
            Role.ADMIN -> "beheerder"
            Role.USER -> "gebruiker"
            Role.GUEST -> "gast"
        }

        /** Pincoderegels van de Cerbo: 4 tot 8 cijfers. */
        fun pinProblem(pin: String): String? =
            if (pin.length in 4..8 && pin.all { it.isDigit() }) null else "Kies 4 tot 8 cijfers"

        /** Naamregels van de Cerbo: 1 tot 20 tekens en uniek (hoofdletters tellen niet). */
        fun nameProblem(name: String, id: String, accounts: List<CerboAccount>): String? = when {
            name.trim().length !in 1..20 -> "Vul een naam in (maximaal 20 tekens)"
            accounts.any { it.id != id && it.name.equals(name.trim(), ignoreCase = true) } -> "Deze naam bestaat al"
            else -> null
        }

        fun parse(text: String): CerboAccountList? = runCatching {
            val o = JSONObject(text)
            val acc = o.optJSONArray("accounts")
            val req = o.optJSONArray("aanvragen")
            CerboAccountList(
                accounts = (0 until (acc?.length() ?: 0)).mapNotNull { i ->
                    val a = acc!!.optJSONObject(i) ?: return@mapNotNull null
                    CerboAccount(a.optString("id"), a.optString("naam"), roleOf(a.optString("rol")), a.optBoolean("actief"), a.optInt("geblokkeerdMin"), a.optLong("laatst"),
                        pinTs = a.optLong("pinTs").takeIf { it > 0 }, tempUntil = a.optLong("tijdelijkTot").takeIf { it > 0 })
                }.filter { it.id.isNotEmpty() },
                requests = (0 until (req?.length() ?: 0)).mapNotNull { i ->
                    val a = req!!.optJSONObject(i) ?: return@mapNotNull null
                    CerboRequest(a.optString("id"), a.optString("naam"), a.optString("toelichting"), a.optLong("aangevraagd"))
                }.filter { it.id.isNotEmpty() },
                auth = o.optBoolean("auth"),
                guests = o.optBoolean("gast", true),
                ts = o.optLong("ts"),
                recovery = o.optBoolean("herstel"),
                forgotten = o.optJSONArray("vergeten").let { l ->
                    (0 until (l?.length() ?: 0)).mapNotNull { i -> l!!.optJSONObject(i) }.map { v ->
                        ForgottenPin(v.optString("id"), v.optString("naam"), v.optLong("sinds"), v.optString("opgepaktDoor").takeIf { it.isNotEmpty() && it != "null" })
                    }.filter { it.id.isNotEmpty() }
                },
            )
        }.getOrNull()
    }
}
