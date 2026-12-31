package com.victronapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.RessLearning
import com.victronapp.victron.RessOff
import com.victronapp.victron.RessSetup
import kotlinx.coroutines.delay

/**
 * Waarom de bediening dicht is. [ressOff]: RESS staat uit of is nog niet ingesteld; dan kan stoppen nog wel. [guest]: een Gast kijkt alleen, maar zijn eigen
 * pincode wijzigt hij wel. Anders loopt de leersessie. [explain] opent de uitleg.
 */
class Lock(val ressOff: Boolean, val guest: Boolean, val explain: () -> Unit)

/** null = alles is te bedienen. */
val LocalControlLock = compositionLocalOf<Lock?> { null }

/**
 * Bediening die dicht is zolang de leersessie (accutest) loopt, RESS uit staat of nog niet is ingesteld, en altijd voor een Gast: grijs, en een tik opent de uitleg.
 * Anders staat de inhoud er ongewijzigd. Scrollen over een dicht deel blijft werken.
 * [whenOff] = false: blijft open als RESS uit staat of nog niet is ingesteld, zoals een laadsessie stoppen. [forGuest] = false: blijft open voor een Gast.
 */
@Composable
fun ControlLock(modifier: Modifier = Modifier, whenOff: Boolean = true, forGuest: Boolean = true, content: @Composable () -> Unit) {
    val lock = LocalControlLock.current?.takeIf { (whenOff || !it.ressOff) && (forGuest || !it.guest) }
    Box(modifier) {
        // Een dicht deel in een dicht deel niet nog eens grijzer maken
        Box(if (lock != null) Modifier.alpha(0.45f) else Modifier, propagateMinConstraints = true) {
            if (lock == null) content() else CompositionLocalProvider(LocalControlLock provides null, content = content)
        }
        if (lock != null) Box(
            Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Uitleg waarom dit niet kan", onClick = lock.explain),
        )
    }
}

/**
 * Volgt of er een leersessie loopt, RESS uit staat of nog niet is ingesteld, en toont de uitleg. Het resultaat hoort in [LocalControlLock].
 * Een Gast ([canControl] = false) bedient nooit iets, ook niet stoppen als RESS uit staat; alleen de leersessie gaat voor.
 * [toSession] = naar Accugezondheid, null = die pagina is er niet voor deze gebruiker.
 */
@Composable
fun rememberControlLock(app: VictronApp, isAdmin: Boolean, canControl: Boolean, toSession: (() -> Unit)?): Lock? {
    val data by app.ress.data.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    val off = remember(data, now) { app.ress.off() }
    val learning = remember(data, now) { app.ress.learning() }
    val kind = if (learning != null && off == null) "leersessie" else if (!canControl) "gast" else if (off != null) "uit" else null
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(kind) { if (kind == null) open = false }
    if (open) when (kind) {
        "gast" -> GuestDialog { open = false }
        "uit" -> off?.let { RessOffDialog(it, isAdmin) { open = false } }
        else -> learning?.let { LearningDialog(it, isAdmin, toSession) { open = false } }
    }
    return remember(kind) { kind?.let { Lock(ressOff = it == "uit", guest = it == "gast") { open = true } } }
}

@Composable
fun GuestDialog(onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Alleen kijken") },
    text = { Text("Als Gast zie je alles, maar kun je niets bedienen. Een beheerder kan je account de rol Gebruiker geven.") },
    confirmButton = { TextButton(onDismiss) { Text("Sluiten") } },
)

/** Regel boven een pagina met bediening: waarom de knoppen voor een Gast grijs zijn. */
@Composable
fun GuestNote() {
    if (LocalControlLock.current?.guest == true)
        Text("Alleen kijken: als Gast kun je niets bedienen.", style = ts(13.sp, 18.sp, color = VC.Muted), modifier = Modifier.padding(horizontal = 4.dp))
}

/** Sinds wanneer RESS uit staat, bijvoorbeeld " sinds 25-12 22:41"; leeg als dat niet bekend is. */
fun RessOff.sinceText(): String = if (since <= 0) "" else
    " sinds " + java.time.Instant.ofEpochMilli(since).atZone(java.time.ZoneId.of("Europe/Amsterdam")).format(java.time.format.DateTimeFormatter.ofPattern("dd-MM HH:mm"))

/** Wie de accu nu stuurt. */
fun RessOff.whoControls(): String = if (setup != null) "RESS houdt de accu in de wachtstand en laadt of ontlaadt niet volgens een planning." else when (dess) {
    true -> "Dynamic ESS van Victron stuurt nu de accu."
    false -> "Victron regelt nu het eigen verbruik: zon gaat naar het huis en de accu, zonder planning."
    null -> "Victron stuurt nu de accu."
}

/** Hoe het weer verder gaat, en wie dat kan. */
private fun RessOff.howTo(isAdmin: Boolean): String = when {
    setup != null -> if (isAdmin) "De eerste installatie maak je af op het dashboard van RESS." else "Een beheerder maakt de eerste installatie af op het dashboard van RESS."
    isAdmin -> "Aanzetten doe je in Node-RED op de Cerbo, tabblad 0. Toegang."
    else -> "Een beheerder kan RESS weer aanzetten."
}

/** Welke stap van de eerste installatie aan de beurt is. */
fun RessSetup.next(): String? = when {
    restart -> "De toegangsmodule staat klaar. Zet Node-RED op de Cerbo nog een keer uit en aan."
    step == "module" -> "Nu aan de beurt: de toegangsmodule plaatsen."
    step == "beheerder" -> "Nu aan de beurt: de eerste beheerder aanmaken."
    step == "omvormers" -> "Nu aan de beurt: de omvormers instellen."
    else -> null
}

@Composable
fun RessOffDialog(o: RessOff, isAdmin: Boolean, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(o.title) },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (o.setup != null) "De eerste installatie van RESS op deze Cerbo is nog niet af. Laden starten, timers en alles van RESS kan pas ${o.until}."
                else "RESS is uitgezet${o.sinceText()}. Laden starten, timers en alles van RESS kan pas weer als RESS aan staat.",
            )
            Text("Laden stoppen kan wel.", style = ts(14.sp, 19.sp, FontWeight.SemiBold))
            o.setup?.next()?.let { Text(it) }
            Text(o.howTo(isAdmin), style = ts(13.sp, 18.sp, color = VC.Muted))
        }
    },
    confirmButton = { TextButton(onDismiss) { Text("Sluiten") } },
)

/** In plaats van oude gegevens zolang RESS uit staat of nog niet is ingesteld. [received]: onderweg, wanneer de laatste status binnenkwam (ms); null = rechtstreeks verbonden. [who]: ook wie de accu nu stuurt. */
@Composable
fun RessOffCard(o: RessOff, isAdmin: Boolean, lines: List<String>, received: Long? = null, who: Boolean = true) = Column(
    Modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(18.dp)).border(1.dp, VC.Border, RoundedCornerShape(18.dp)).padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(if (o.setup != null) Icons.Default.Settings else Icons.Default.PowerSettingsNew, null, tint = if (o.setup != null) VC.Sun else VC.Red)
        Column {
            Text(o.title, style = ts(17.sp, 21.sp, FontWeight.Bold))
            if (o.since > 0) Text(o.sinceText().trim().replaceFirstChar { it.uppercase() }, style = ts(12.sp, 16.sp, color = VC.Muted))
        }
    }
    ((if (who) listOf(o.whoControls()) else emptyList()) + lines + listOfNotNull(o.setup?.next())).forEach { Text(it, style = ts(14.sp, 20.sp)) }
    Text(o.howTo(isAdmin), style = ts(13.sp, 18.sp, color = VC.Muted))
    received?.let {
        Text(
            "Laatst ontvangen " + java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.of("Europe/Amsterdam")).format(java.time.format.DateTimeFormatter.ofPattern("dd-MM HH:mm")) +
                ". Of ${if (o.setup != null) "RESS intussen is ingesteld" else "RESS intussen weer aan staat"}, ziet de app thuis of via VPN.",
            style = ts(12.sp, 17.sp, color = VC.Muted),
        )
    }
}

/** De stand van de hoofdschakelaar op dit moment, bijgehouden voor een scherm; null = RESS staat aan en is ingesteld. */
@Composable
fun rememberRessOff(app: VictronApp): RessOff? {
    val data by app.ress.data.collectAsState()
    val conn by app.connection.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    return remember(data, conn, now) { app.ress.off() }
}

/** Waarom prijzen of zonverwachting ontbreken; null = onbekend, een oudere RESS, of de status is niet meer actueel. */
@Composable
fun rememberPriceGaps(app: VictronApp): com.victronapp.victron.RessGaps? {
    val data by app.ress.data.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    return data.status?.takeIf { app.ress.demo || now - it.heartbeat <= com.victronapp.victron.RessStore.ALIVE_MS }?.gaps
}

/** Voor [RessOffCard]: wanneer de laatste status binnenkwam, als de app nu niet rechtstreeks met de Cerbo verbonden is. */
fun ressReceived(app: VictronApp): Long? = if (app.ress.demo || app.connection.mqtt.isLocal) null else app.ress.data.value.status?.heartbeat?.takeIf { it > 0 }

@Composable
fun LearningDialog(l: RessLearning, isAdmin: Boolean, toSession: (() -> Unit)?, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Leersessie loopt") },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (l.note.isNotBlank()) Text(l.note)
            if (l.doing.isNotBlank()) Text("Nu bezig: ${l.doing}", style = ts(14.sp, 19.sp, FontWeight.SemiBold))
            if (l.ready.isNotBlank()) Text("Klaar rond ${l.ready}", style = ts(14.sp, 19.sp, FontWeight.SemiBold))
            Text("Bedienen en wijzigen kan weer als de leersessie klaar of gestopt is. Anders klopt de meting van de accu niet.")
            if (!isAdmin) Text("Een beheerder kan de leersessie stoppen.", style = ts(13.sp, 18.sp, color = VC.Muted))
        }
    },
    confirmButton = {
        if (toSession != null) TextButton({ onDismiss(); toSession() }) { Text("Naar de leersessie") }
    },
    dismissButton = { TextButton(onDismiss) { Text("Sluiten") } },
)
