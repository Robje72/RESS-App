package com.victronapp.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.AdminPanelSettings
import kotlinx.coroutines.launch
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.sp
import com.victronapp.ui.theme.VC
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/** Instellingen als uitklapbare blokken: er staat er steeds hooguit één open. */
class Accordion(val open: String?, val toggle: (String) -> Unit, val positions: MutableMap<String, Float>, val subtitles: Map<String, String>)

val LocalAccordion = androidx.compose.runtime.staticCompositionLocalOf<Accordion?> { null }

@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val acc = LocalAccordion.current
    if (acc != null && title in acc.subtitles) {
        val isOpen = acc.open == title
        Box(
            modifier.fillMaxWidth()
                .onGloballyPositioned { acc.positions[title] = it.positionInParent().y }
                .background(VC.Card, RoundedCornerShape(14.dp))
                .border(1.dp, VC.Border, RoundedCornerShape(14.dp))
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { acc.toggle(title) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = ts(14.sp, 18.sp, FontWeight.SemiBold))
                        Text(acc.subtitles.getValue(title), style = ts(11.sp, 14.sp, color = VC.Muted))
                    }
                    Icon(
                        if (isOpen) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (isOpen) "Inklappen" else "Uitklappen",
                        tint = VC.Muted,
                    )
                }
                AnimatedVisibility(isOpen) {
                    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)) { content() }
                }
            }
        }
        return
    }
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
fun ValueTile(icon: ImageVector, label: String, value: String, modifier: Modifier = Modifier, sub: String? = null) {
    Card(modifier = modifier.height(108.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(sub ?: "", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

/** Vermogen leesbaar; waarden onder 5 W zijn meetruis en tonen als 0 W. */
fun watts(v: Double?) = v?.let {
    when {
        kotlin.math.abs(it) < 5 -> "0 W"
        kotlin.math.abs(it) >= 1000 -> "%.1f kW".format(it / 1000)
        else -> "${it.toInt()} W"
    }
} ?: "-"
fun fmt(v: Double?, unit: String, digits: Int = 1) = v?.let { "%.${digits}f $unit".format(it) } ?: "-"

/**
 * Geheim veld met oogje. Het oogje blijft aan bij wisselen van veld en gaat weer uit
 * zodra het veld uit beeld gaat (andere pagina of instelling dichtgeklapt).
 * Met [matchWith] is het een herhaalveld: rood omlijnd zolang het afwijkt, groen als het gelijk is.
 */
@Composable
private fun SecretField(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier,
    keyboard: KeyboardType, matchWith: String?, what: String,
) {
    var shown by remember { mutableStateOf(false) }
    val state = when {
        matchWith == null || value.isEmpty() -> null
        value == matchWith -> true
        else -> false
    }
    val c = when (state) { true -> VC.Green; false -> VC.Red; null -> null }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        trailingIcon = {
            IconButton(onClick = { shown = !shown }) {
                Icon(
                    if (shown) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = if (shown) "Verbergen" else "Tonen",
                    tint = if (shown) VC.Text else VC.Muted,
                )
            }
        },
        supportingText = state?.let { ok ->
            { Text(if (ok) "Gelijk aan de eerste $what" else "Wijkt af van de eerste $what", color = c!!) }
        },
        colors = if (c != null) OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c, unfocusedBorderColor = c, focusedLabelColor = c,
        ) else OutlinedTextFieldDefaults.colors(),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun PinField(value: String, onChange: (String) -> Unit, label: String = "Pincode", modifier: Modifier = Modifier, matchWith: String? = null) =
    SecretField(value, { new -> if (new.length <= 8 && new.all { it.isDigit() }) onChange(new) }, label, modifier,
        KeyboardType.NumberPassword, matchWith, "pincode")

@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, label: String = "Wachtwoord", modifier: Modifier = Modifier, matchWith: String? = null) =
    SecretField(value, onChange, label, modifier, KeyboardType.Password, matchWith, "wachtwoord")

/** Bevestigingsdialoog met pincode, voor ingrijpende acties. */
@Composable
fun PinConfirmDialog(
    title: String,
    text: String,
    onDismiss: () -> Unit,
    onBiometric: (() -> Unit)?,
    verify: (String) -> Boolean,
    onConfirmed: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(text)
                Spacer(Modifier.height(8.dp))
                PinField(pin, { pin = it; error = null })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (onBiometric != null) TextButton(onClick = onBiometric) { Text("Vingerafdruk of gezicht") }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (verify(pin)) onConfirmed() else error = "Onjuiste pincode" }) { Text("Bevestigen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text("Ja") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

/** Brede, afgeronde knop in omgekeerde kleuren: zwart met wit in licht thema, wit met zwart in donker thema. */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    androidx.compose.material3.Button(
        onClick = onClick,
        enabled = enabled,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50),
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onBackground,
            contentColor = MaterialTheme.colorScheme.background,
        ),
        modifier = modifier.fillMaxWidth().height(56.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}


/** Uitkomst van verversen: korte melding onderin. */
data class RefreshNote(val text: String, val ok: Boolean)

/** Ververs-knop die oranje draait zolang er ververst wordt. */
@Composable
fun SpinningRefresh(busy: Boolean, onClick: () -> Unit) {
    val spin = androidx.compose.animation.core.rememberInfiniteTransition(label = "ververs")
    val angle by spin.animateFloat(
        0f, 360f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween<Float>(900, easing = androidx.compose.animation.core.LinearEasing)),
        label = "hoek",
    )
    androidx.compose.material3.IconButton(onClick = onClick, enabled = !busy) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Default.Refresh, "Verversen",
            tint = if (busy) com.victronapp.ui.theme.VC.Sun else com.victronapp.ui.theme.VC.Text,
            modifier = if (busy) Modifier.graphicsLayer { rotationZ = angle } else Modifier,
        )
    }
}

/** Groene of rode pil met de uitkomst; verdwijnt na 3 seconden. */
@Composable
fun RefreshPill(note: RefreshNote?, onGone: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.runtime.LaunchedEffect(note) { if (note != null) { kotlinx.coroutines.delay(3000); onGone() } }
    if (note == null) return
    val vc = com.victronapp.ui.theme.VC
    Text(
        (if (note.ok) "✓ " else "") + note.text,
        style = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = if (note.ok) vc.Green else vc.Red),
        modifier = modifier
            .background(if (note.ok) vc.GreenDim else vc.RedDim, androidx.compose.foundation.shape.RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** Knop linksboven: toont in welk deel je zit (ESS groen, RESS oranje); tik = naar het andere deel. */
@Composable
fun PartButton(ress: Boolean, onClick: () -> Unit) {
    val vc = com.victronapp.ui.theme.VC
    val c = if (ress) vc.Sun else vc.Green
    androidx.compose.material3.OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        border = androidx.compose.foundation.BorderStroke(1.dp, c),
        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = if (ress) vc.OrangeDim else vc.GreenDim),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
    ) {
        Icon(Icons.Default.FlashOn, null, tint = c, modifier = Modifier.padding(end = 6.dp))
        // ESS even breed als RESS (onzichtbaar "RESS" bepaalt de breedte); tekst begint op dezelfde plek
        Box(contentAlignment = Alignment.CenterStart) {
            Text("RESS", color = Color.Transparent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(if (ress) "RESS" else "ESS", color = c, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
    }
}

/** Tandwiel rechtsboven; blauw zolang de instellingen open staan. */
@Composable
fun SettingsGear(open: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.IconButton(onClick = onClick) {
        Icon(Icons.Default.Settings, "Instellingen", tint = if (open) com.victronapp.ui.theme.VC.Blue else com.victronapp.ui.theme.VC.Text)
    }
}

/**
 * Een onderdeel dat zelf op slepen of vasthouden reageert (het geselecteerde laadblok) zet [skip] bij het neerzetten van de vinger:
 * dan vergrendelt stil vasthouden niet. Geldt voor één aanraking; alleen vanaf de main thread.
 */
object HoldGuard {
    var skip = false
    /** Voortgang (0..1) van 5 seconden vasthouden (Afmelden of het inlogscherm); -1 = geen ring. HoldToLock of het inlogscherm tekent hem. */
    var admin by androidx.compose.runtime.mutableFloatStateOf(-1f)
}

/** [long] = de vinger lag langer dan een tik op de knop: loslaten telt dan niet als tikken. */
class HoldState { var long = false }

/**
 * Knop (of het inlogscherm) 5 seconden vasthouden: 3 seconden zonder iets te tonen, daarna 2 seconden de ring. Loslaten, bewegen of een tweede vinger annuleert.
 * Het gewone vergrendelen door vasthouden geldt niet zolang de vinger op deze knop begon. Na lang vasthouden telt loslaten nergens
 * als tikken, ook niet op een knop eronder. [enabled] = false: gewoon doorlaten.
 * [quiet] = vanaf hoeveel ms loslaten geen tik meer is; [move] = zoveel mag de vinger verschuiven (null = twee keer de gewone grens).
 */
@Composable
fun Modifier.holdForAdmin(
    state: HoldState, enabled: Boolean = true, quiet: Long = 500, move: androidx.compose.ui.unit.Dp? = null, onHeld: () -> Unit,
): Modifier {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val held by androidx.compose.runtime.rememberUpdatedState(onHeld)
    val on by androidx.compose.runtime.rememberUpdatedState(enabled)
    val tap by androidx.compose.runtime.rememberUpdatedState(quiet)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { HoldGuard.admin = -1f } }
    return pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            state.long = false
            if (!on) return@awaitEachGesture
            HoldGuard.skip = true
            val slop = move?.toPx() ?: (viewConfiguration.touchSlop * 2)
            val job = scope.launch {
                kotlinx.coroutines.delay(tap)
                state.long = true
                kotlinx.coroutines.delay(3000 - tap)
                val start = System.currentTimeMillis()
                while (true) {
                    val p = (System.currentTimeMillis() - start) / 2000f
                    HoldGuard.admin = p.coerceAtMost(1f)
                    if (p >= 1f) break
                    kotlinx.coroutines.delay(16)
                }
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                HoldGuard.admin = -1f
                held()
            }
            try {
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed && state.long) { c.consume(); state.long = false }
                    if (!c.pressed || ev.changes.count { it.pressed } > 1 || (c.position - down.position).getDistance() > slop) break
                }
            } finally {
                job.cancel(); HoldGuard.admin = -1f
            }
        }
    }
}

/**
 * Vergrendelen door ergens op het scherm 2 seconden vast te houden. Na een halve seconde verschijnt een slotje
 * met een ring die vol loopt; loslaten, bewegen of een tweede vinger annuleert. Tikken, scrollen en swipen werken gewoon.
 */
@Composable
fun HoldToLock(onLock: () -> Unit, content: @Composable () -> Unit) {
    var progress by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(-1f) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val lock by androidx.compose.runtime.rememberUpdatedState(onLock)
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val slop = viewConfiguration.touchSlop
                HoldGuard.skip = false
                val job = scope.launch {
                    kotlinx.coroutines.delay(500)
                    if (HoldGuard.skip) return@launch
                    val start = System.currentTimeMillis()
                    while (true) {
                        val p = (System.currentTimeMillis() - start) / 1500f
                        progress = p.coerceAtMost(1f)
                        if (p >= 1f) break
                        kotlinx.coroutines.delay(16)
                    }
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    progress = -1f
                    lock()
                }
                try {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed || ev.changes.count { it.pressed } > 1 || (c.position - down.position).getDistance() > slop) break
                    }
                } finally {
                    job.cancel(); progress = -1f
                }
            }
        },
    ) {
        content()
        if (progress >= 0f) HoldRing(progress, Icons.Default.Lock, "Vasthouden om te vergrendelen")
        else if (HoldGuard.admin >= 0f) HoldRing(HoldGuard.admin, Icons.Default.AdminPanelSettings, "Vasthouden voor adminrechten")
    }
}

/** Gedimd scherm met een icoon in een ring die vol loopt (vergrendelen, adminrechten en verborgen namen op het inlogscherm). */
@Composable
internal fun HoldRing(progress: Float, icon: ImageVector, text: String) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(64.dp).background(VC.Card, CircleShape), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(
                    progress = { progress }, modifier = Modifier.size(58.dp), strokeWidth = 4.dp, color = VC.Blue, trackColor = VC.Border,
                )
                Icon(icon, null, tint = VC.Text)
            }
            Spacer(Modifier.height(10.dp))
            Text(text, style = ts(14.sp, weight = FontWeight.SemiBold))
        }
    }
}

/**
 * Kolom die precies het scherm vult (weight werkt) maar wel scrollbaar is, zodat omlaag trekken (verversen) ook werkt
 * op schermen zonder eigen scroll (Statistieken, DESS/RESS-grafieken).
 */
@Composable
fun FillColumn(modifier: Modifier = Modifier, verticalArrangement: androidx.compose.foundation.layout.Arrangement.Vertical, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val h = maxHeight
        androidx.compose.foundation.layout.Column(
            Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).height(h).then(modifier),
            verticalArrangement = verticalArrangement, content = content,
        )
    }
}

/** Omlaag trekken = verversen. Tijdens verversen een half doorzichtige laag met de draaiende animatie in het midden. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PullRefresh(busy: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val state = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    // Ook als verversen meteen klaar is (Demo): het getrokken rondje altijd weer laten verdwijnen
    androidx.compose.runtime.LaunchedEffect(busy) { if (!busy) state.animateToHidden() }
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = busy, onRefresh = onRefresh, modifier = modifier, state = state,
        indicator = {
            if (!busy) androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = state, isRefreshing = false, modifier = Modifier.align(Alignment.TopCenter),
                containerColor = com.victronapp.ui.theme.VC.Card, color = com.victronapp.ui.theme.VC.Blue,
            )
        },
    ) {
        content()
        if (busy) Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(64.dp).background(com.victronapp.ui.theme.VC.Card, CircleShape), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(34.dp), color = com.victronapp.ui.theme.VC.Blue, strokeWidth = 3.dp)
            }
        }
    }
}

/** Verbindingstag in het midden van de bovenbalk: in ESS en RESS precies dezelfde maat. */
@Composable
fun ConnTag(text: String, color: Color = Color.Unspecified, onClick: () -> Unit) {
    androidx.compose.material3.AssistChip(onClick = onClick, label = { Text(text, color = color) })
}
