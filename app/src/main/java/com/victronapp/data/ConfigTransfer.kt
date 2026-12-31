package com.victronapp.data

import android.util.Base64
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * De eigen instellingen van de app in een backup van RESS. Dat bestand maakt en leest de Cerbo (zie
 * [com.victronapp.victron.RessTransfer]); de app voegt alleen het veld [FIELD] toe, dat het dashboard overslaat. Een bestand van het
 * dashboard heeft dat deel niet. Versleuteld met dezelfde pincode als de rest (AES-256-GCM, sleutel via PBKDF2).
 * Gaat mee: VPN, VRM, laadtimer op de Cerbo, app-opties, widget en dashboard-tegels. Accounts, pincodes en vingerafdruk niet.
 */
object ConfigTransfer {
    const val FIELD = "app"
    /** Hoog, want een pincode is kort: elke gok op een gestolen bestand moet tijd kosten. */
    private const val ITERATIONS = 600_000

    /** Regel in het overzicht van wat er wijzigt. */
    data class Change(val label: String, val now: String, val new: String)

    /** Rekent ongeveer een seconde aan de sleutel, net als [open]: niet op de hoofdthread aanroepen. */
    fun seal(config: AppConfig, pin: String): JSONObject {
        val full = JSONObject(config.toJson())
        full.remove("accounts"); full.remove("trusted"); full.remove("deviceAccountId")
        full.optJSONObject("widget")?.remove("accountId")
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(pin, salt), GCMParameterSpec(128, iv))
        return JSONObject().put("v", 1).put("salt", b64(salt)).put("iv", b64(iv))
            .put("data", b64(cipher.doFinal(full.toString().toByteArray(Charsets.UTF_8))))
    }

    /** Het app-deel van een backup; null = er is geen app-deel, of deze pincode past er niet bij. */
    fun open(part: JSONObject?, pin: String): AppConfig? {
        if (part == null || part.optInt("v") != 1) return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(pin, unb64(part.getString("salt"))), GCMParameterSpec(128, unb64(part.getString("iv"))))
            AppConfig.fromJson(String(cipher.doFinal(unb64(part.getString("data"))), Charsets.UTF_8))
        } catch (e: GeneralSecurityException) { null } catch (e: org.json.JSONException) { null } catch (e: IllegalArgumentException) { null }
    }

    /**
     * De nieuwe configuratie. De verbinding waarmee deze telefoon nu werkt, blijft altijd staan; VPN en VRM komen alleen mee als het
     * bestand van dezelfde Cerbo is en ze daar zijn ingevuld. Accounts en de widget-koppeling blijven van dit toestel.
     * [allOfConnection]: de hele verbinding uit het bestand, voor een nieuwe telefoon die nog geen werkende verbinding heeft.
     */
    fun merge(current: AppConfig, file: AppConfig, allOfConnection: Boolean = false): AppConfig {
        val f = file.connection
        var c = current.connection
        if (allOfConnection) c = f
        else if (c.portalId.isBlank() || c.portalId == f.portalId) {
            if (c.localHost.isBlank()) c = c.copy(localHost = f.localHost, localPort = f.localPort, localTls = f.localTls)
            if (f.vpnHost.isNotBlank()) c = c.copy(vpnEnabled = f.vpnEnabled, vpnHost = f.vpnHost, vpnPort = f.vpnPort, vpnTls = f.vpnTls)
            if (f.vrmToken.isNotBlank()) c = c.copy(vrmEnabled = f.vrmEnabled, vrmEmail = f.vrmEmail, vrmToken = f.vrmToken)
            c = c.copy(cerboTimer = f.cerboTimer)
        }
        return current.copy(connection = c, options = file.options, widget = file.widget.copy(accountId = current.widget.accountId), tiles = file.tiles)
    }

    /** Wat er in de app wijzigt; leeg = alles is al gelijk. */
    fun changes(current: AppConfig, file: AppConfig): List<Change> {
        val new = merge(current, file)
        val rows = mutableListOf<Change>()
        fun row(label: String, a: Any?, b: Any?, show: (Any?) -> String = { v -> if (v is Boolean) (if (v) "aan" else "uit") else "$v".ifBlank { "-" } }) {
            if (a != b) rows += Change(label, show(a), show(b))
        }
        val c = current.connection; val n = new.connection
        row("Cerbo", c.localHost, n.localHost)
        row("VPN", c.vpnEnabled, n.vpnEnabled)
        row("VPN-adres", c.vpnHost, n.vpnHost)
        row("VPN-poort", c.vpnPort, n.vpnPort)
        row("VPN met TLS", c.vpnTls, n.vpnTls)
        row("VRM", c.vrmEnabled, n.vrmEnabled)
        row("VRM e-mailadres", c.vrmEmail, n.vrmEmail)
        row("VRM access token", c.vrmToken, n.vrmToken) { v -> "$v".let { if (it.isEmpty()) "-" else "eindigt op " + it.takeLast(4) } }
        row("Laadtimer op Cerbo", c.cerboTimer, n.cerboTimer)
        val o = current.options; val p = new.options
        row("Automatisch vergrendelen", o.autoLockMinutes, p.autoLockMinutes) { "$it min" }
        row("Vingerafdruk of gezicht", o.allowBiometric, p.allowBiometric)
        row("Bevestigen bij ingrijpende acties", o.confirmCritical, p.confirmCritical)
        row("Positie inlogknop", o.loginSheetDp, p.loginSheetDp) { "$it dp" }
        if (current.tiles != new.tiles) rows += Change("Dashboard-tegels", "ingesteld", "uit de backup")
        if (current.widget != new.widget) rows += Change("Widget", "ingesteld", "uit de backup")
        return rows
    }

    private fun key(pin: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
