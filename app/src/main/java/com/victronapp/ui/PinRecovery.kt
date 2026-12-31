package com.victronapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.data.ConfigRepository
import com.victronapp.ui.theme.VC
import com.victronapp.victron.CerboAccountStore
import com.victronapp.victron.ForgottenPin
import com.victronapp.victron.PinSetup
import com.victronapp.victron.TempPin
import kotlinx.coroutines.launch
import org.json.JSONObject

private const val NO_ANSWER = "Geen antwoord van de Cerbo. Probeer het opnieuw."

/** "03021980" als 03-02-1980 tonen terwijl er alleen cijfers worden getypt. */
private fun showDate(t: AnnotatedString): TransformedText {
    val out = buildString { t.text.forEachIndexed { i, c -> if (i == 2 || i == 4) append('-'); append(c) } }
    return TransformedText(AnnotatedString(out), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = offset + (if (offset > 4) 2 else if (offset > 2) 1 else 0)
        override fun transformedToOriginal(offset: Int) = (offset - (if (offset > 5) 2 else if (offset > 2) 1 else 0)).coerceIn(0, t.text.length)
    })
}

/** "03021980" → "1980-02-03"; null = geen bestaande datum in het verleden. */
internal fun isoDate(digits: String): String? = runCatching {
    require(digits.length == 8)
    java.time.LocalDate.of(digits.drop(4).toInt(), digits.substring(2, 4).toInt(), digits.take(2).toInt())
}.getOrNull()?.takeIf { it.year >= 1900 && it.isBefore(java.time.LocalDate.now()) }?.toString()

@Composable
private fun DateField(digits: String, onChange: (String) -> Unit) = OutlinedTextField(
    digits, { v -> onChange(v.filter { it in '0'..'9' }.take(8)) }, label = { Text("Geboortedatum (dag-maand-jaar)") }, singleLine = true,
    visualTransformation = ::showDate, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
)

@Composable
private fun AnswerField(answer: String, onChange: (String) -> Unit) = OutlinedTextField(
    answer, { onChange(it.take(60)) }, label = { Text("Antwoord") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
)

/** Een van de vragen kiezen: een tik klapt de lijst open. */
@Composable
private fun QuestionPicker(questions: List<Pair<Int, String>>, chosen: Int?, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)
    Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, MaterialTheme.colorScheme.outline, shape)) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(questions.find { it.first == chosen }?.second ?: "Kies een controlevraag", Modifier.weight(1f))
            Text(if (open) "▴" else "▾")
        }
        if (open) questions.forEach { (id, text) ->
            Text(
                text, color = if (id == chosen) VC.Green else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().clickable { onPick(id); open = false }.padding(horizontal = 14.dp, vertical = 11.dp),
            )
        }
    }
}

@Composable
private fun Info(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)

@Composable
private fun Fout(text: String?) { text?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) } }

@Composable
private fun TwoButtons(left: String, onLeft: () -> Unit, right: String?, enabled: Boolean, onRight: () -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    OutlinedButton(onLeft, modifier = Modifier.weight(1f)) { Text(left) }
    if (right != null) Button(onRight, enabled = enabled, modifier = Modifier.weight(1f)) { Text(right, textAlign = TextAlign.Center) }
}

/**
 * Kiezen wat er nog moet: een eigen pincode en/of de gegevens voor als je de pincode vergeet. Niets hiervan blijft in de app, behalve de
 * nieuwe pincode als hash. [onDone]: vastgelegd op de Cerbo, met de nieuwe pincode (null = pincode niet gewijzigd) en de tijd op de Cerbo.
 */
@Composable
internal fun PinSetupForm(app: VictronApp, id: String, name: String, setup: PinSetup, onDone: (String?, Long?) -> Unit, onExpired: (String) -> Unit, onCancel: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pin by remember(setup) { mutableStateOf("") }
    var pin2 by remember(setup) { mutableStateOf("") }
    var date by remember(setup) { mutableStateOf("") }
    var question by remember(setup) { mutableStateOf<Int?>(null) }
    var answer by remember(setup) { mutableStateOf("") }
    var error by remember(setup) { mutableStateOf<String?>(null) }
    var busy by remember(setup) { mutableStateOf(false) }

    fun send(later: Boolean) {
        val empty = setup.mayBeEmpty && date.isEmpty() && answer.isBlank()
        val recovery = setup.needsRecovery && !empty
        if (!later) error = when {
            setup.needsPin && CerboAccountStore.pinProblem(pin) != null -> CerboAccountStore.pinProblem(pin)
            setup.needsPin && pin != pin2 -> "Pincodes komen niet overeen"
            recovery && isoDate(date) == null -> "Vul je geboortedatum in als dag, maand en jaar, bijvoorbeeld 03-02-1980"
            recovery && question == null -> "Kies een controlevraag"
            recovery && answer.trim().length < 2 -> "Vul een antwoord in van minstens 2 tekens"
            else -> null
        }
        if (!later && error != null) return
        busy = true
        scope.launch {
            var stop: String? = null
            var at: Long? = null
            val ok = app.ownPin(listOf(id)) {
                val r = app.cerbo.recover("kiezen", id) {
                    put("token", setup.token)
                    if (later) put("later", true) else {
                        if (setup.needsPin) put("pincode", pin)
                        if (recovery) { put("datum", isoDate(date)); put("vraag", question); put("antwoord", answer.trim()) }
                    }
                }
                val good = r?.optBoolean("ok") == true
                if (good) at = r!!.optLong("ts").takeIf { it > 0 }
                // Staat dit account al op deze telefoon, dan geldt de nieuwe pincode hier meteen
                if (good && setup.needsPin) app.repo.config.value.accounts.find { it.id == ConfigRepository.CERBO + id }?.let { app.repo.setPin(it, pin, at) }
                if (!good) (r?.optString("tekst")?.takeIf { it.isNotEmpty() && it != "null" } ?: if (r == null) NO_ANSWER else "Niet gelukt").let {
                    if (r?.optString("fout") in setOf("verlopen", "account", "module")) stop = it else error = it
                }
                good
            }
            busy = false
            if (ok) onDone(pin.takeIf { setup.needsPin && !later }, at) else stop?.let(onExpired)
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            when (setup.kind) { PinSetup.FIRST -> "Welkom, $name"; PinSetup.EXISTING -> "Voor als je je pincode vergeet"; else -> "Kies een nieuwe pincode" },
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        )
        Info(when (setup.kind) {
            PinSetup.FIRST -> "Kies je eigen pincode. Je geboortedatum en controlevraag heb je nodig als je de pincode vergeet."
            PinSetup.TEMP -> "Je bent er met een tijdelijke pincode. Kies nu een eigen pincode en een controlevraag."
            PinSetup.EXISTING -> "Vul je geboortedatum in en kies een controlevraag. Dan kun je later zelf een nieuwe pincode kiezen. Niemand kan je antwoorden lezen."
            else -> "Je gegevens kloppen."
        })
        if (setup.needsPin) {
            PinField(pin, { pin = it; error = null }, label = "Nieuwe pincode (4 tot 8 cijfers)")
            PinField(pin2, { pin2 = it; error = null }, label = "Herhaal pincode", matchWith = pin)
        }
        if (setup.needsRecovery) {
            if (setup.mayBeEmpty) Text("Geboortedatum en controlevraag mag je leeg laten.", style = MaterialTheme.typography.bodySmall)
            DateField(date) { date = it; error = null }
            QuestionPicker(setup.questions, question) { question = it; error = null }
            AnswerField(answer) { answer = it; error = null }
        }
        if (setup.kind == PinSetup.FORGOTTEN || setup.kind == PinSetup.TEMP) Text(
            "Je oude pincode vervalt. Op andere telefoons en op het dashboard moet je opnieuw inloggen.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
        )
        Fout(error)
        if (busy) CircularProgressIndicator(Modifier.size(28.dp))
        androidx.activity.compose.BackHandler(enabled = !busy) { if (setup.later) send(true) else onCancel() }
        TwoButtons(
            if (setup.later) "Later" else "Annuleren", { if (!busy) { if (setup.later) send(true) else onCancel() } },
            if (setup.needsPin) "Opslaan en inloggen" else "Opslaan", !busy, { send(false) },
        )
    }
}

/**
 * Pincode vergeten op het inlogscherm. De Cerbo bepaalt de weg: zelf met geboortedatum en controlevraag, via een beheerder met een tijdelijke
 * pincode, of (als er geen andere beheerder is) in Node-RED. [onSetup]: de gegevens klopten, nu een nieuwe pincode kiezen.
 */
@Composable
internal fun ForgotPinForm(app: VictronApp, id: String, onSetup: (PinSetup) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var info by remember(id) { mutableStateOf<JSONObject?>(null) }
    var askHelp by remember(id) { mutableStateOf(false) }
    var sent by remember(id) { mutableStateOf(false) }
    var date by remember(id) { mutableStateOf("") }
    var answer by remember(id) { mutableStateOf("") }
    var code by remember(id) { mutableStateOf("") }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var busy by remember(id) { mutableStateOf(false) }

    fun call(step: String, build: JSONObject.() -> Unit = {}, ok: (JSONObject) -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch {
            val r = app.cerbo.recover(step, id, build)
            busy = false
            when {
                r == null -> error = if (app.cerbo.live) NO_ANSWER else "Geen verbinding met de Cerbo. Dit kan alleen thuis of via VPN."
                r.optBoolean("ok") -> ok(r)
                else -> {
                    code = ""
                    val left = r.optInt("over", -1)
                    error = (r.optString("tekst").takeIf { it.isNotEmpty() && it != "null" } ?: "Niet gelukt") +
                        if (r.optString("fout") == "herstel" && left > 0) (if (left == 1) " (nog 1 poging)" else " (nog $left pogingen)") else ""
                    // Te vaak fout: opnieuw vragen wat er nog kan
                    if (r.optString("fout") in setOf("wacht", "dicht")) { date = ""; answer = ""; app.cerbo.recover("vraag", id)?.takeIf { it.optBoolean("ok") }?.let { info = it; error = null } }
                }
            }
        }
    }
    fun load() = call("vraag") { info = it }
    LaunchedEffect(id) { load() }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        androidx.activity.compose.BackHandler(enabled = !busy) { if (askHelp && !sent) askHelp = false else onBack() }
        val i = info
        val self = i?.optString("weg") == "zelf"
        val nodeRed = i != null && !sent && (i.optString("weg") == "nodered" || (askHelp && !i.optBoolean("hulp")))
        Text(if (sent) "Beheerder gevraagd" else "Pincode vergeten", style = MaterialTheme.typography.titleLarge)
        when {
            i == null -> { if (busy) CircularProgressIndicator(Modifier.size(28.dp)); Fout(error); TwoButtons("Annuleren", onBack, if (error != null) "Opnieuw proberen" else null, !busy) { load() } }
            sent -> {
                Info("De beheerders krijgen een melding.")
                Info("Je krijgt van een beheerder een tijdelijke pincode. Log daarmee in. Daarna kies je een eigen pincode en een nieuwe controlevraag.")
                PillButton("Naar inloggen", onBack)
            }
            nodeRed -> {
                Info("Er is geen andere beheerder die je kan helpen. Zet in Node-RED, tabblad 0. Toegang, Toegang UIT. Open daarna het dashboard en geef je account bij Instellingen, 5. Toegang, Accounts een nieuwe pincode. Zet Toegang daarna weer AAN.")
                TwoButtons("Annuleren", { if (askHelp) askHelp = false else onBack() }, null, false) {}
            }
            !self || askHelp -> {
                Info(if (i.optBoolean("open")) "De beheerders hebben al een melding. Een beheerder kan je een tijdelijke pincode geven." else "Een beheerder kan je een tijdelijke pincode geven. Zal RESS de beheerders een melding sturen?")
                Fout(error)
                TwoButtons("Annuleren", { if (askHelp) { askHelp = false; error = null } else onBack() }, if (i.optBoolean("open")) null else "Melding sturen", !busy) { call("hulp") { sent = true } }
            }
            else -> {
                val wait = i.optInt("min")
                if (wait > 0) Info("Te vaak fout. Probeer het over $wait min opnieuw.")
                else {
                    Info("Vul je geboortedatum in en beantwoord je controlevraag. Daarna kies je meteen een nieuwe pincode.")
                    DateField(date) { date = it; error = null }
                    Text(PinSetup.questions(i).find { it.first == i.optInt("vraag") }?.second ?: "Controlevraag", fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                    AnswerField(answer) { answer = it; error = null }
                    if (i.optBoolean("code")) TotpField(code) { code = it; error = null }
                    Text("3 keer fout = een uur niet opnieuw proberen", style = MaterialTheme.typography.bodySmall)
                }
                Fout(error)
                if (busy) CircularProgressIndicator(Modifier.size(28.dp))
                TwoButtons(
                    "Annuleren", onBack, if (wait > 0) null else "Verder",
                    !busy && answer.isNotBlank() && date.length == 8 && (!i.optBoolean("code") || code.length == 6),
                ) {
                    val iso = isoDate(date)
                    if (iso == null) error = "Vul je geboortedatum in als dag, maand en jaar, bijvoorbeeld 03-02-1980"
                    else call("controleren", { put("datum", iso); put("antwoord", answer.trim()); if (i.optBoolean("code")) put("code", code) }) { r ->
                        PinSetup.parse(r)?.let(onSetup) ?: run { error = "Niet gelukt" }
                    }
                }
                TextButton({ askHelp = true; error = null }, enabled = !busy) { Text("Ik weet het niet meer") }
            }
        }
    }
}

/** De open meldingen Pincode vergeten die voor de ingelogde beheerder zijn: niet het eigen account en niet wat een ander net oppakte. */
@Composable
private fun forgotten(app: VictronApp): List<ForgottenPin> {
    val list by app.cerbo.liveList.collectAsState()
    val session by app.sessions.session.collectAsState()
    val s = session?.takeIf { it.isAdmin && !it.demo } ?: return emptyList()
    val me = app.sessions.elevatedBy?.first ?: s.account.name
    return list?.forgotten.orEmpty().filter { !it.name.equals(me, ignoreCase = true) && (it.by == null || it.by.equals(me, ignoreCase = true)) }
}

/** Naar Accounts. Is de pincode van de beheerder bekend, dan zien andere beheerders de melding 15 minuten niet. */
private fun toAccounts(app: VictronApp, l: List<ForgottenPin>, scope: kotlinx.coroutines.CoroutineScope) {
    app.forgottenSeen = l.map { it.key }.toSet()
    app.sessions.adminPin()?.let { by -> scope.launch { l.filter { it.by == null }.forEach { f -> app.cerbo.command(by.first, by.second) { put("actie", "oppakken"); put("id", f.id) } } } }
    app.openSection = "Accounts"; app.goTo = "set"
}

/** Balk bovenaan elke pagina zolang iemand op een nieuwe pincode wacht. */
@Composable
fun ForgottenBar(app: VictronApp) {
    val l = forgotten(app)
    if (l.isEmpty()) return
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().background(VC.Sun.copy(alpha = 0.15f)).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Pincode vergeten: ${l.joinToString { it.name }}", Modifier.weight(1f), color = VC.Sun, style = MaterialTheme.typography.bodySmall)
        TextButton({ toAccounts(app, l, scope) }) { Text("Naar accounts", color = VC.Sun) }
    }
}

/** Eén keer een pop-up voor een beheerder als er een nieuwe melding is. */
@Composable
fun ForgottenNotice(app: VictronApp) {
    val l = forgotten(app)
    val scope = rememberCoroutineScope()
    val new = l.filter { it.key !in app.forgottenSeen }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (app.sessions.session.value == null) app.forgottenSeen = emptySet() } }
    if (new.isEmpty() || app.moduleOpen || app.pendingImport != null) return
    val later = { app.forgottenSeen = l.map { it.key }.toSet() }
    AlertDialog(
        onDismissRequest = later,
        title = { Text("Pincode vergeten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(new.joinToString { it.name }, fontWeight = FontWeight.Bold)
                Text("De pincode en de herstelgegevens zijn vergeten.")
                Text("Maak bij Accounts een tijdelijke pincode en geef die zelf door.")
            }
        },
        confirmButton = { TextButton({ toAccounts(app, l, scope) }) { Text("Naar accounts") } },
        dismissButton = { TextButton(later) { Text("Later") } },
    )
}

/** De tijdelijke pincode, alleen nu te zien. */
@Composable
internal fun TempPinDialog(t: TempPin, onDone: () -> Unit) = AlertDialog(
    onDismissRequest = {},
    title = { Text("Tijdelijke pincode · ${t.name}") },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t.pin.take(3) + " " + t.pin.drop(3), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = VC.Green, modifier = Modifier.align(Alignment.CenterHorizontally))
            Text("Geef deze pincode zelf door, persoonlijk of telefonisch.")
            Text("Hij werkt tot de gebruiker een eigen pincode heeft gekozen, en hooguit 24 uur. Je ziet hem alleen nu.", style = MaterialTheme.typography.bodySmall)
        }
    },
    confirmButton = { TextButton(onDone) { Text("Klaar") } },
)
