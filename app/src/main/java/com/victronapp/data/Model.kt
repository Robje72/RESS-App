package com.victronapp.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * De rol bepaalt wat iemand mag; dat staat vast en is gelijk aan het RESS-dashboard. Iedereen ziet alles. Een Gebruiker bedient ook alles,
 * behalve Instellingen, accounts en de accutest: die zijn van de Beheerder. Een Gast bedient niets.
 */
enum class Role(val label: String) {
    ADMIN("Beheerder"), USER("Gebruiker"), GUEST("Gast");

    val canControl get() = this != GUEST
}

/** Acties die op de widget kunnen staan. */
enum class WidgetAction(val label: String, val critical: Boolean) {
    EV_START("Laden start", false),
    EV_STOP("Laden stop", false),
    EV_MODE_AUTO("Laadpaal auto", false),
    EV_MODE_MANUAL("Laadpaal handm.", false),
    INVERTER_ON("Inverter aan", true),
    INVERTER_CHARGER_ONLY("Alleen laden", true),
    INVERTER_OFF("Inverter uit", true),
    OPEN_APP("Open app", false),
}

data class Account(
    val id: String,
    val name: String,
    val role: Role,
    val pinSalt: String,
    val pinHash: String,
    val pwSalt: String? = null,
    val pwHash: String? = null,
    val biometric: Boolean = false,
    /** Staat de standaardpincode nog ingesteld? */
    val defaultPin: Boolean = false,
    /** Mag inloggen; een nieuwe Gebruiker of Gast staat uit tot een beheerder hem aanzet. */
    val active: Boolean = true,
    /** Eigen keuze op deze telefoon: naam tonen op het inlogscherm; null = niet gekozen, zie [LoginName]. */
    val showName: Boolean? = null,
    /** Tijd op de Cerbo (ms) waarop deze pincode voor het laatst klopte; null = nog niet bekend. Zie [ConfigRepository.syncCerbo]. */
    val pinAt: Long? = null,
) {
    /** Vanaf build 63 kiest ook een Gast een eigen pincode. */
    val pinFixed get() = false

    /** De pincode is ergens anders gewijzigd: de oude is van deze telefoon gewist. */
    val pinGone get() = pinHash.isEmpty()

    val needsPassword get() = role != Role.GUEST && pwHash != null

    fun toJson() = JSONObject().apply {
        put("id", id); put("name", name); put("role", role.name)
        put("pinSalt", pinSalt); put("pinHash", pinHash)
        pwSalt?.let { put("pwSalt", it) }; pwHash?.let { put("pwHash", it) }
        put("biometric", biometric)
        put("defaultPin", defaultPin)
        put("active", active)
        showName?.let { put("showName", it) }
        pinAt?.let { put("pinAt", it) }
    }

    companion object {
        fun fromJson(o: JSONObject) = Account(
            id = o.getString("id"),
            name = o.getString("name"),
            role = Role.valueOf(o.getString("role")),
            pinSalt = o.getString("pinSalt"),
            pinHash = o.getString("pinHash"),
            pwSalt = o.optString("pwSalt").ifEmpty { null },
            pwHash = o.optString("pwHash").ifEmpty { null },
            biometric = o.optBoolean("biometric", false),
            defaultPin = o.optBoolean("defaultPin", false),
            active = o.optBoolean("active", true),
            showName = o.opt("showName") as? Boolean,
            pinAt = o.optLong("pinAt").takeIf { it > 0 },
        )
    }
}

data class ConnectionConfig(
    val localHost: String = "",
    val localPort: Int = 1883,
    val localTls: Boolean = false,
    val localUser: String = "",
    val localPassword: String = "",
    /** Cerbo via VPN (bijv. Tailscale): tweede MQTT-adres, geprobeerd als lokaal niet lukt. Zelfde gebruiker/wachtwoord. */
    val vpnEnabled: Boolean = false,
    val vpnHost: String = "",
    val vpnPort: Int = 1883,
    val vpnTls: Boolean = false,
    val portalId: String = "",
    val vrmEnabled: Boolean = false,
    val vrmEmail: String = "",
    val vrmToken: String = "",
    /** Laadtimer draait op de Cerbo (onderdeel van RESS) in plaats van op de telefoon. */
    val cerboTimer: Boolean = false,
) {
    fun toJson() = JSONObject().apply {
        put("localHost", localHost); put("localPort", localPort); put("localTls", localTls)
        put("localUser", localUser); put("localPassword", localPassword); put("portalId", portalId)
        put("vpnEnabled", vpnEnabled); put("vpnHost", vpnHost); put("vpnPort", vpnPort); put("vpnTls", vpnTls)
        put("vrmEnabled", vrmEnabled); put("vrmEmail", vrmEmail); put("vrmToken", vrmToken)
        put("cerboTimer", cerboTimer)
    }

    companion object {
        fun fromJson(o: JSONObject?) = if (o == null) ConnectionConfig() else ConnectionConfig(
            localHost = o.optString("localHost"),
            localPort = o.optInt("localPort", 1883),
            localTls = o.optBoolean("localTls"),
            localUser = o.optString("localUser"),
            localPassword = o.optString("localPassword"),
            vpnEnabled = o.optBoolean("vpnEnabled"),
            vpnHost = o.optString("vpnHost"),
            vpnPort = o.optInt("vpnPort", 1883),
            vpnTls = o.optBoolean("vpnTls"),
            portalId = o.optString("portalId"),
            vrmEnabled = o.optBoolean("vrmEnabled"),
            cerboTimer = o.optBoolean("cerboTimer"),
            vrmEmail = o.optString("vrmEmail"),
            vrmToken = o.optString("vrmToken"),
        )
    }
}

data class AppOptions(
    val autoLockMinutes: Int = 5,
    val allowBiometric: Boolean = true,
    val blockScreenshots: Boolean = false,
    val confirmCritical: Boolean = true,
    /** Hoogte (dp) van de zone onderaan het inlogscherm die het vingerafdrukvenster afdekt. */
    val loginSheetDp: Int = 400,
) {
    fun toJson() = JSONObject().apply {
        put("autoLockMinutes", autoLockMinutes); put("allowBiometric", allowBiometric)
        put("blockScreenshots", blockScreenshots); put("confirmCritical", confirmCritical)
        put("loginSheetDp", loginSheetDp)
    }

    companion object {
        fun fromJson(o: JSONObject?) = if (o == null) AppOptions() else AppOptions(
            autoLockMinutes = o.optInt("autoLockMinutes", 5),
            allowBiometric = o.optBoolean("allowBiometric", true),
            blockScreenshots = false, // optie vervallen: schermafbeeldingen altijd toegestaan
            confirmCritical = o.optBoolean("confirmCritical", true),
            loginSheetDp = o.optInt("loginSheetDp", 400),
        )
    }
}

data class WidgetConfig(
    val accountId: String? = null,
    val actions: List<WidgetAction> = listOf(WidgetAction.EV_START, WidgetAction.EV_STOP, WidgetAction.OPEN_APP),
    val showStatus: Boolean = true,
    /** Acties die op de widget eerst een pincode vragen. Kritieke acties vragen het altijd. */
    val confirmActions: Boolean = false,
    /** "charger": compacte 2x2 laadpaalwidget met één start/stop-knop; "buttons": statusregel + knoppen. */
    val layout: String = "charger",
) {
    fun toJson() = JSONObject().apply {
        accountId?.let { put("accountId", it) }
        put("actions", JSONArray(actions.map { it.name }))
        put("showStatus", showStatus); put("confirmActions", confirmActions)
        put("layout", layout)
    }

    companion object {
        fun fromJson(o: JSONObject?) = if (o == null) WidgetConfig() else WidgetConfig(
            accountId = o.optString("accountId").ifEmpty { null },
            actions = o.optJSONArray("actions")?.let { a ->
                (0 until a.length()).mapNotNull { runCatching { WidgetAction.valueOf(a.getString(it)) }.getOrNull() }
            } ?: WidgetConfig().actions,
            showStatus = o.optBoolean("showStatus", true),
            confirmActions = o.optBoolean("confirmActions", false),
            layout = o.optString("layout").ifEmpty { "charger" },
        )
    }
}

data class AppConfig(
    val accounts: List<Account> = emptyList(),
    val connection: ConnectionConfig = ConnectionConfig(),
    val options: AppOptions = AppOptions(),
    val widget: WidgetConfig = WidgetConfig(),
    /** Accounts die op dit toestel al met wachtwoord zijn aangemeld. */
    val trustedAccounts: Set<String> = emptySet(),
    /** Het account waarmee op dit toestel is ingelogd; null = eerste keer (keuzescherm). */
    val deviceAccountId: String? = null,
    /** Dashboard-tegels: volgorde, aan/uit en vol/half breed. */
    val tiles: List<TileSetting> = TileSetting.DEFAULT,
) {
    fun toJson(): String = JSONObject().apply {
        put("accounts", JSONArray(accounts.map { it.toJson() }))
        put("connection", connection.toJson())
        put("options", options.toJson())
        put("widget", widget.toJson())
        put("trusted", JSONArray(trustedAccounts.toList()))
        deviceAccountId?.let { put("deviceAccountId", it) }
        put("tiles", JSONArray(tiles.map { it.toJson() }))
    }.toString()

    companion object {
        fun fromJson(text: String): AppConfig {
            val o = JSONObject(text)
            val accounts = o.optJSONArray("accounts")?.let { a ->
                (0 until a.length()).map { Account.fromJson(a.getJSONObject(it)) }
            }.orEmpty()
            val trusted = o.optJSONArray("trusted")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
            return AppConfig(
                accounts = accounts,
                connection = ConnectionConfig.fromJson(o.optJSONObject("connection")),
                options = AppOptions.fromJson(o.optJSONObject("options")),
                widget = WidgetConfig.fromJson(o.optJSONObject("widget")),
                trustedAccounts = trusted,
                deviceAccountId = o.optString("deviceAccountId").ifEmpty { null },
                tiles = TileSetting.fromJson(o.optJSONArray("tiles")),
            )
        }
    }
}

enum class DashTile(val label: String) {
    NET("Net"), VERBRUIK("Verbruik"), ZON("Zon"), LAADPAAL("Laadpaal"), ESS("ESS"), ACCU("Accu"), INVERTER("Inverter")
}

data class TileSetting(val tile: DashTile, val on: Boolean, val half: Boolean) {
    fun toJson() = JSONObject().apply { put("tile", tile.name); put("on", on); put("half", half) }

    companion object {
        val DEFAULT = listOf(
            TileSetting(DashTile.NET, true, false),
            TileSetting(DashTile.VERBRUIK, true, true),
            TileSetting(DashTile.ZON, true, true),
            TileSetting(DashTile.LAADPAAL, true, true),
            TileSetting(DashTile.ESS, true, true),
            TileSetting(DashTile.ACCU, true, false),
            TileSetting(DashTile.INVERTER, false, false),
        )

        /** Opgeslagen volgorde, aangevuld met tegels die er later bij kwamen. */
        fun fromJson(a: JSONArray?): List<TileSetting> {
            if (a == null) return DEFAULT
            val read = (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val t = runCatching { DashTile.valueOf(o.optString("tile")) }.getOrNull() ?: return@mapNotNull null
                TileSetting(t, o.optBoolean("on", true), o.optBoolean("half", false))
            }.distinctBy { it.tile }
            return read + DEFAULT.filter { d -> read.none { it.tile == d.tile } }
        }
    }
}

/** Standaardpincodes bij eerste start. */
object DefaultPins {
    const val ADMIN = "654321"
    const val USER = "123456"
    const val GUEST = "00000"
}
