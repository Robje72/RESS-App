package com.victronapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.victronapp.BuildConfig
import com.victronapp.VictronApp
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.victronapp.data.Role
import com.victronapp.data.loginNames
import com.victronapp.data.mayHideName
import com.victronapp.data.visibleNames

/** Profiel: uitklapblok onderin Instellingen met naam, pincode, vingerafdruk en wisselen van accounttype. */
@Composable
fun ProfileSection(app: VictronApp, biometric: Biometric) {
    val session by app.sessions.session.collectAsState()
    val config by app.repo.config.collectAsState()
    val s = session ?: return
    val me = config.accounts.find { it.id == s.account.id } ?: s.account
    var name by remember(me.id) { mutableStateOf(me.name) }
    var changePin by remember { mutableStateOf(false) }
    var confirmSwitch by remember { mutableStateOf(false) }

    SectionCard("Profiel") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            run {
                // De naam van een Cerbo-account wijzigt de beheerder op de Cerbo
                if (!me.id.startsWith(com.victronapp.data.ConfigRepository.CERBO)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Gebruikersnaam") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextButton(
                        enabled = name.isNotBlank() && name.trim() != me.name,
                        onClick = { app.repo.replaceAccount(me.copy(name = name.trim())); app.sessions.refreshAccount() },
                    ) { Text("Naam opslaan") }
                } else Text("${me.name} · ${me.role.label} (account op de Cerbo)")
                // Een Cerbo-account wijzigt via RESS; dat kan niet tijdens een leersessie, wel als RESS uit staat
                val change = @Composable { TextButton(onClick = { changePin = true }) { Text("Pincode wijzigen") } }
                if (me.id.startsWith(com.victronapp.data.ConfigRepository.CERBO)) ControlLock(whenOff = false, forGuest = false) { change() } else change()
                if (config.options.allowBiometric) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Inloggen met vingerafdruk of gezicht", Modifier.weight(1f))
                        Switch(checked = me.biometric, onCheckedChange = { on ->
                            if (on) biometric("Vingerafdruk of gezicht koppelen") {
                                app.repo.replaceAccount(me.copy(biometric = true)); app.sessions.refreshAccount()
                            } else {
                                app.repo.replaceAccount(me.copy(biometric = false)); app.sessions.refreshAccount()
                            }
                        })
                    }
                }
                LoginNameSwitch(app, me)
            }
        }
    }

    if (changePin && me.id.startsWith(com.victronapp.data.ConfigRepository.CERBO)) CerboPinDialog(app, me) { changePin = false }
    else if (changePin) NewPinDialog("Nieuwe pincode", check = { app.repo.pinProblem(me.id, it) }, onDismiss = { changePin = false }) { pin ->
        app.repo.setPin(me, pin); app.sessions.refreshAccount()
    }
    if (confirmSwitch) ConfirmDialog(
        "Afmelden",
        "Je wordt afgemeld en ziet weer het inlogscherm met alle namen.",
        onDismiss = { confirmSwitch = false },
    ) { app.sessions.logout() }
}

/** Eigen naam wel of niet op het inlogscherm van deze telefoon. De laatste zichtbare naam blijft staan. */
@Composable
private fun LoginNameSwitch(app: VictronApp, me: com.victronapp.data.Account) {
    val config by app.repo.config.collectAsState()
    val list by app.cerbo.list.collectAsState()
    val names = config.loginNames(list?.loginAccounts.orEmpty())
    val id = me.id.removePrefix(com.victronapp.data.ConfigRepository.CERBO)
    if (app.repo.isDemo || names.none { it.id == id }) return
    val shown = id in visibleNames(names)
    val locked = shown && !mayHideName(id, names)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Naam tonen op het inlogscherm")
            Text(
                when {
                    names.size < 2 -> "Er is maar één account, dus je naam blijft staan."
                    locked -> "Je bent de laatste zichtbare naam. Er moet er altijd één te zien zijn."
                    shown -> "Alleen op deze telefoon."
                    else -> "Je naam verschijnt als je het inlogscherm 5 seconden vasthoudt. Alleen op deze telefoon."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = shown, enabled = !locked, onCheckedChange = { on ->
            app.repo.replaceAccount(me.copy(showName = on)); app.sessions.refreshAccount()
        })
    }
}

/** Eigen pincode wijzigen op de Cerbo (geldt ook op het dashboard en op andere telefoons). */
@Composable
private fun CerboPinDialog(app: VictronApp, me: com.victronapp.data.Account, onDismiss: () -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var old by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pincode wijzigen") },
        text = {
            Column {
                PinField(old, { old = it; error = null }, label = "Huidige pincode")
                PinField(pin, { pin = it; error = null }, label = "Nieuwe pincode (4 tot 8 cijfers)")
                PinField(pin2, { pin2 = it; error = null }, label = "Herhaal pincode", matchWith = pin)
                Text("Geldt direct op de Cerbo: ook op het dashboard en op andere telefoons.", style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                error = com.victronapp.victron.CerboAccountStore.pinProblem(pin) ?: if (pin != pin2) "Pincodes komen niet overeen" else null
                if (error != null) return@TextButton
                busy = true
                val id = me.id.removePrefix(com.victronapp.data.ConfigRepository.CERBO)
                scope.launch { app.ownPin(listOf(id)) {
                    val r = app.cerbo.changePin(id, old, pin)
                    busy = false
                    when {
                        r == null -> error = "Geen antwoord van de Cerbo. Pincode wijzigen kan alleen thuis of via VPN."
                        r!!.optBoolean("ok") -> {
                            app.repo.setPin(me, pin, r!!.optLong("ts")); app.sessions.cerboPin = pin; app.sessions.refreshAccount(); onDismiss()
                        }
                        else -> error = r!!.optString("fout").ifEmpty { "Mislukt" }
                    }
                } }
            }) { Text("Bevestigen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}
