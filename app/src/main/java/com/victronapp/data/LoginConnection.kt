package com.victronapp.data

/**
 * Verbinding instellen vanaf het inlogscherm, dus zonder dat iemand is ingelogd. Alleen wat minimaal nodig is om de Cerbo te bereiken.
 * Bekende gegevens worden nooit getoond of ingevuld: een leeg veld betekent "zo laten".
 */
data class LoginConnection(
    val home: String = "", val vpn: String = "", val user: String = "", val password: String = "", val tls: Boolean = false,
) {
    /** Er is een adres ingevuld: dit wordt (mogelijk) een andere Cerbo. */
    val newAddress get() = home.isNotBlank() || vpn.isNotBlank()

    /** Iets ingevuld waarmee verbinden zin heeft. Zonder bekende verbinding is een adres nodig. */
    fun canConnect(saved: ConnectionConfig) = newAddress || (isKnown(saved) && (user.isNotBlank() || password.isNotEmpty()))

    /**
     * De nieuwe verbinding. Bij een ander adres gaan de bewaarde gebruikersnaam, het wachtwoord en de VRM-gegevens niet mee:
     * anders kan iemand zonder inloggen de app naar een eigen server laten wijzen en die gegevens zo alsnog in handen krijgen.
     */
    fun applyTo(saved: ConnectionConfig): ConnectionConfig {
        if (!newAddress) return saved.copy(
            localUser = user.trim().ifEmpty { saved.localUser }, localPassword = password.ifEmpty { saved.localPassword },
        )
        val port = if (tls) 8883 else 1883
        return ConnectionConfig(
            localHost = home.trim(), localPort = port, localTls = tls,
            localUser = user.trim(), localPassword = password,
            vpnEnabled = vpn.isNotBlank(), vpnHost = vpn.trim(), vpnPort = port, vpnTls = tls,
            cerboTimer = saved.cerboTimer,
        )
    }

    companion object {
        fun isKnown(c: ConnectionConfig) = c.localHost.isNotBlank() || c.vpnHost.isNotBlank() || c.portalId.isNotBlank()
    }
}
