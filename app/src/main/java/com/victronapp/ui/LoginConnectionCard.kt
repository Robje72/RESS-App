package com.victronapp.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.victronapp.VictronApp
import com.victronapp.data.LoginConnection
import kotlinx.coroutines.launch

/**
 * Verbinding instellen op het inlogscherm: alleen de velden die nodig zijn om de Cerbo te bereiken. Wat al bekend is staat er
 * gemaskeerd (alleen dát het is ingesteld, nooit de waarde). Alle instellingen staan na het inloggen bij Instellingen › Verbinding.
 */
@Composable
fun LoginConnectionCard(app: VictronApp, onConnected: () -> Unit) {
    val saved = app.repo.config.collectAsState().value.connection
    val known = LoginConnection.isKnown(saved)
    var c by remember { mutableStateOf(LoginConnection()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun connect() {
        val next = c.applyTo(saved)
        busy = true; message = null
        scope.launch {
            // Pas bewaren als de verbinding lukt: een foute invoer verandert niets aan de bekende instellingen.
            val error = app.connection.probe(next)
            busy = false
            if (error == null) {
                app.repo.update { it.copy(connection = next) }
                if (known && c.newAddress) app.forgetCerbo()
                app.connection.reconnect()
                onConnected()
            } else message = error
        }
    }

    @Composable
    fun Field(value: String, set: (String) -> Unit, label: String, isSet: Boolean, keyboard: KeyboardType = KeyboardType.Uri) = OutlinedTextField(
        value, { set(it.trim()); message = null }, label = { Text(label) }, singleLine = true, enabled = !busy,
        placeholder = if (isSet) ({ Text(MASK) }) else null,
        supportingText = if (isSet && value.isEmpty()) ({ Text("$MASK  Ingesteld") }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = Modifier.fillMaxWidth(),
    )

    SectionCard("Verbinding") {
        Text(
            if (known) "Er is al een verbinding ingesteld. Om veiligheidsredenen zie je hier de gegevens niet. Vul alleen in wat je wilt wijzigen."
            else "Vul het adres van de Cerbo in: het adres thuis, het VPN-adres of allebei.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(10.dp))
        Field(c.home, { c = c.copy(home = it) }, "Adres thuis (IP-adres of naam)", saved.localHost.isNotBlank() && !c.newAddress)
        Field(c.vpn, { c = c.copy(vpn = it) }, "VPN-adres (niet verplicht)", saved.vpnHost.isNotBlank() && !c.newAddress)
        Field(c.user, { c = c.copy(user = it) }, "Gebruikersnaam (als de Cerbo die vraagt)", saved.localUser.isNotBlank() && !c.newAddress, KeyboardType.Text)
        PasswordField(c.password, { c = c.copy(password = it); message = null }, label = "Wachtwoord Cerbo")
        if (saved.localPassword.isNotEmpty() && c.password.isEmpty() && !c.newAddress) Text(
            "$MASK  Ingesteld", Modifier.padding(start = 16.dp, top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Alleen bij een nieuw adres: de beveiliging van de bekende verbinding kan hier niet uit.
        if (!known || c.newAddress) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("TLS (beveiligd profiel op de Cerbo)", Modifier.weight(1f))
            Switch(c.tls, { c = c.copy(tls = it); message = null }, enabled = !busy)
        }
        if (known && c.newAddress) Text(
            "Bij een ander adres worden de bewaarde verbinding, het wachtwoord, de VRM- en de RESS-gegevens op deze telefoon gewist. Een beheerder vult die na het inloggen opnieuw in.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
        )
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(10.dp))
        PillButton(if (busy) "Verbinden…" else "Verbinden", enabled = !busy && c.canConnect(saved), onClick = {
            if (known && c.newAddress) confirm = true else connect()
        })
    }
    if (confirm) ConfirmDialog(
        "Verbinding vervangen?", "De bewaarde verbinding, het wachtwoord, de VRM- en de RESS-gegevens op deze telefoon worden gewist zodra de nieuwe verbinding lukt.",
        onDismiss = { confirm = false }, onConfirm = { connect() },
    )
}

private const val MASK = "••••••••"
