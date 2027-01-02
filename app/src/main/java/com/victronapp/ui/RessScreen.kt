package com.victronapp.ui

import androidx.compose.ui.graphics.drawscope.clipRect
import android.graphics.Paint
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import com.victronapp.victron.planLines
import com.victronapp.victron.RessDevice
import com.victronapp.victron.RessManual
import com.victronapp.victron.RessQuarter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.victron.RessCycle
import com.victronapp.victron.RessData
import com.victronapp.victron.RessDay
import com.victronapp.victron.RessLink
import com.victronapp.victron.RessStatus
import com.victronapp.victron.sentence
import com.victronapp.ui.theme.VC
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val rZone = ZoneId.of("Europe/Amsterdam")
private val rNl = Locale("nl", "NL")
private val BlueDim = Color(0xFF1E3350)
private val RedSoft = Color(0xFFF08A84)

private data class RessTab(val label: String, val icon: ImageVector)

private val ressTabs = listOf(
    RessTab("Status", Icons.Default.Speed),
    RessTab("Bediening", Icons.Default.Tune),
    RessTab("Planning", Icons.Default.CalendarMonth),
    RessTab("Analyse", Icons.Default.MonitorHeart),
)

/** Sleutels in de handleiding: de tabbladen in volgorde, en als laatste de instellingen. */
val RESS_PAGES = listOf("rstatus", "rbed", "rplan", "rana", "rset")

/** Het RESS-deel: eigen bovenbalk met Exit en eigen tabbladen. */
@Composable
fun RessScreen(app: VictronApp, isAdmin: Boolean, onExit: () -> Unit) {
    val data by app.ress.data.collectAsState()
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = app.lastRessTab.coerceIn(0, ressTabs.size - 1)) { ressTabs.size }
    val tab = pager.currentPage
    LaunchedEffect(tab) { app.lastRessTab = tab }
    // Rood getal bij Analyse: alleen voor waarschuwingen die nog niet gezien zijn; 2 s na openen van Analyse gewist.
    val seen by app.ress.seenWarnings.collectAsState()
    val warnSig = data.status?.let { st -> if (st.warnings > 0) "${st.warnings}|${st.warningText}" else "" } ?: ""
    val off = rememberRessOff(app)
    val unseen = if (off == null && warnSig.isNotEmpty() && warnSig != seen) data.status?.warnings ?: 0 else 0
    LaunchedEffect(tab, warnSig) { if (tab == 3 && warnSig.isNotEmpty() && warnSig != seen) { delay(2000); app.ress.markWarningsSeen(warnSig) } }
    val scope = rememberCoroutineScope()
    val goTo: (Int) -> Unit = { i -> scope.launch { pager.animateScrollToPage(i) } }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<RefreshNote?>(null) }
    val conn by app.connection.state.collectAsState()
    app.ress.restart.step.collectAsState().value // tijdens een herstart is RESS even weg
    val link = app.ress.link(now)
    val restarting = app.ress.restarting
    var showSettings by remember { mutableStateOf(app.stayInSettings) }
    LaunchedEffect(Unit) { app.stayInSettings = false }
    // Link in de handleiding naar een andere pagina van RESS
    LaunchedEffect(app.goTo) {
        val page = app.goTo?.takeIf { it in RESS_PAGES } ?: return@LaunchedEffect
        showSettings = page == "rset"
        if (page != "rplan") app.courseDay = null
        if (page != "rset") scope.launch { pager.scrollToPage(RESS_PAGES.indexOf(page)) }
        app.goTo = null
    }
    ReportPage(app, if (showSettings) "instellingen" else when (tab) { 2 -> "ress"; 3 -> "analyse"; else -> "energie" })
    // Terug naar ESS sluit Verloop
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { app.courseDay = null } }
    val courseDay = app.courseDay.takeIf { !showSettings && off == null }
    var courseRefresh by remember { mutableIntStateOf(0) }
    BackHandler { if (showSettings) showSettings = false else onExit() }
    // Verversen: opnieuw verbinden, de flow om alles vragen en wachten op een nieuwe status.
    val ververs: () -> Unit = {
        busy = true
        scope.launch {
            val start = System.currentTimeMillis()
            val ok = app.connection.reconnectNow()
            if (ok) app.ress.send("ververs")
            var live = false
            if (ok && app.connection.mqtt.isLocal) {
                repeat(16) {
                    if (!live) { delay(500); live = (app.ress.data.value.status?.heartbeat ?: 0) >= start - 1000 }
                }
            }
            kotlinx.coroutines.delay((800 - (System.currentTimeMillis() - start)).coerceAtLeast(0))
            now = System.currentTimeMillis()
            busy = false
            courseRefresh++
            note = when {
                app.repo.isDemo || live -> RefreshNote("Bijgewerkt ${rhm(now)}", true)
                ok && !app.connection.mqtt.isLocal -> RefreshNote("Via VRM: RESS alleen thuis of via VPN", false)
                else -> RefreshNote("Cerbo niet bereikbaar", false)
            }
        }
    }

    val recalc by app.ress.recalc.state.collectAsState()
    recalc?.takeIf { it.open }?.let { RecalcDialog(it) { app.ress.recalc.close() } }

    HoldToLock({ app.sessions.lock() }) {
    androidx.compose.runtime.CompositionLocalProvider(LocalRestarting provides restarting) {
    Column(Modifier.fillMaxSize().background(VC.Bg)) {
        // Bovenbalk: links RESS (het deel waar je in zit, tik = terug naar ESS), tag in het midden tussen de knoppen, rechts het tandwiel.
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PartButton(ress = true) { app.stayInSettings = showSettings; onExit() }
            val (chip, chipColor) = if (app.repo.isDemo && !busy) "● DEMO" to DemoOrange else if (busy) "Verbinden…" to VC.Muted else when (link) {
                RessLink.LIVE -> (if ((conn as? com.victronapp.victron.ConnState.Connected)?.via == com.victronapp.victron.ConnectionManager.VPN) "● VPN" else "● Lokaal") to VC.Text
                RessLink.VRM -> "● VRM" to VC.Muted
                RessLink.UNREACHABLE -> if (restarting) "● Herstart…" to VC.Sun else "● Geen flow" to VC.Red
                RessLink.OFFLINE -> "Offline" to VC.Muted
                RessLink.RESTORING -> "● ${(conn as? com.victronapp.victron.ConnState.Restoring)?.via ?: "Verbinden…"}" to VC.Muted
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                ConnTag(chip, chipColor) { app.connection.reconnect() }
            }
            SettingsGear(showSettings) { showSettings = !showSettings }
            ManualButton { app.manual = if (showSettings) "rset" else RESS_PAGES[tab] }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(VC.Sun))
        if (app.repo.isDemo) DemoBar(app)
        ForgottenBar(app)

        // Zijwaarts swipen tussen de tabbladen, net als in de hoofdapp.
        PullRefresh(busy, ververs, Modifier.weight(1f)) {
        Box(Modifier.fillMaxSize()) {
            if (off != null) RScroll {
                // De bewaarde planning, waarden en instellingen gelden niet meer zolang RESS uit staat
                RessOffCard(off, isAdmin, listOf("Status, planning en bediening komen terug ${off.until}. Statistieken in ESS lopen gewoon door.", "Laden met de laadpaal kan nu niet starten, stoppen wel."), ressReceived(app))
                if (showSettings) LockAndBuild(app)
            }
            else if (showSettings) RessSettingsTab(app, data, link, isAdmin)
            else if (courseDay != null) CourseScreen(app, courseDay, courseRefresh)
            else androidx.compose.foundation.pager.HorizontalPager(state = pager, beyondViewportPageCount = 0, modifier = Modifier.fillMaxSize()) { page ->
                when (page) {
                    0 -> RessStatusTab(app, data, link) { goTo(3) }
                    1 -> RessControlTab(app, data, link)
                    2 -> RessPlanningTab(app, data, now, link)
                    else -> RessAnalyseTab(data)
                }
            }
            RefreshPill(note, { note = null }, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
        }
        }

        NavigationBar(containerColor = VC.Nav) {
            ressTabs.forEachIndexed { i, t ->
                NavigationBarItem(
                    selected = !showSettings && tab == i,
                    onClick = { showSettings = false; app.courseDay = null; goTo(i) },
                    icon = {
                        val n = unseen
                        if (i == 3 && n > 0) BadgedBox(badge = { Badge(containerColor = VC.Red) { Text("$n") } }) { Icon(t.icon, null) }
                        else Icon(t.icon, null)
                    },
                    label = { Text(t.label, maxLines = 1, softWrap = false, style = ts(11.sp).copy(letterSpacing = (-0.2).sp, color = Color.Unspecified)) },
                    alwaysShowLabel = true,
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = VC.Sun, selectedTextColor = VC.Sun, indicatorColor = VC.OrangeDim,
                        unselectedIconColor = VC.Muted, unselectedTextColor = VC.Muted,
                    ),
                )
            }
        }
    }
    }
    }
}

// ---------- bouwstenen ----------

@Composable
private fun RCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().background(VC.Card, RoundedCornerShape(18.dp)).border(1.dp, VC.Border, RoundedCornerShape(18.dp)).padding(14.dp),
        content = content,
    )
}

@Composable
private fun RTitle(text: String) = Text(text, style = ts(16.sp, 20.sp, FontWeight.SemiBold), modifier = Modifier.padding(bottom = 6.dp))

@Composable
private fun RRow(label: String, value: String, color: Color = VC.Text, bold: Boolean = true, divider: Boolean = true, pad: androidx.compose.ui.unit.Dp = 9.dp) {
    if (divider) HorizontalDivider(color = VC.Border)
    Row(Modifier.fillMaxWidth().padding(vertical = pad), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = ts(14.sp, color = VC.Muted), modifier = Modifier.padding(end = 10.dp))
        Text(value, style = ts(14.sp, weight = if (bold) FontWeight.SemiBold else FontWeight.Normal, color = color), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun RScroll(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

/** Node-RED herstart nu, dus RESS antwoordt even niet. */
private val LocalRestarting = androidx.compose.runtime.compositionLocalOf { false }

@Composable
private fun LinkNote(link: RessLink) {
    val t = when (link) {
        RessLink.LIVE, RessLink.RESTORING -> return
        RessLink.VRM -> "Onderweg (VRM): laatst bekende RESS-gegevens. Bedienen kan alleen thuis via wifi of via VPN. Ben je thuis, tik dan bovenin op VRM."
        RessLink.UNREACHABLE -> if (LocalRestarting.current) "Node-RED herstart nu. Dat duurt ongeveer 1 tot 2 minuten. Je ziet de laatst bekende gegevens." else "De RESS-flow op de Cerbo antwoordt niet. Je ziet de laatst bekende gegevens."
        RessLink.OFFLINE -> "Geen verbinding. Je ziet de laatst bekende gegevens."
    }
    Text(t, style = ts(12.sp, 16.sp, color = if (link == RessLink.UNREACHABLE) VC.Red else VC.Muted), modifier = Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun NoData(text: String = "Nog geen RESS-gegevens ontvangen.\nDe RESS-flow op de Cerbo publiceert ze; de app leest ze thuis via wifi of via VPN.") {
    RCard { Text(text, style = ts(14.sp, 20.sp, color = VC.Muted)) }
}

private fun reur(v: Double?, d: Int = 3) = v?.let { "€" + String.format(rNl, "%.${d}f", it) } ?: "-"
private fun rnl(v: Double?, d: Int = 0) = v?.let { String.format(rNl, "%.${d}f", it) } ?: "-"
private fun rhm(ms: Long) = Instant.ofEpochMilli(ms).atZone(rZone).format(DateTimeFormatter.ofPattern("HH:mm"))

private fun modeLabel(m: String) = when (m.lowercase()) {
    "laden" -> "Laden"; "ontladen" -> "Ontladen"; "wacht" -> "Wachtstand"; "handmatig" -> "Handmatig"; else -> m.replaceFirstChar { it.uppercase() }
}

private fun modeColor(m: String) = when (m.lowercase()) {
    "laden" -> VC.Blue; "ontladen" -> VC.Green; else -> VC.Sun
}

// ---------- Status ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RessStatusTab(app: VictronApp, data: RessData, link: RessLink, openAnalyse: () -> Unit) = RScroll {
    val s = data.status ?: run { NoData(); return@RScroll }
    var showBlocks by remember { mutableStateOf(false) }
    if (showBlocks) BlocksDialog(data) { showBlocks = false }
    LinkNote(link)
    WarningCards(app)
    RCard {
        Box(Modifier.fillMaxWidth().height(170.dp), contentAlignment = Alignment.Center) {
            SocGauge(s.soc, Modifier.size(230.dp, 170.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 40.dp)) {
                Text(s.soc?.let { rnl(it, 1) + "%" } ?: "-", style = ts(40.sp, 46.sp, FontWeight.Bold))
                // Inhoud van de gemeten capaciteit, bijvoorbeeld "6,1 van 30,5 kWh".
                val inhoud = s.kwhMeasured?.let { cap -> s.soc?.let { soc -> "${rnl(soc / 100 * cap, 1)} van ${rnl(cap, 1)} kWh" } }
                Text(inhoud ?: "SoC", style = ts(13.sp, color = VC.Muted))
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            if (s.mode.isNotBlank()) Text(
                modeLabel(s.mode).uppercase(), style = ts(13.sp, weight = FontWeight.Bold, color = VC.Sun),
                modifier = Modifier.background(VC.OrangeDim, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
            )
            Text(
                if (s.dess) "DESS aan · VRM regelt" else "DESS uit · eigen blokken", style = ts(13.sp),
                modifier = Modifier.background(VC.Chip, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
    RCard {
        RTitle("Actieve modus")
        s.devices.forEach { DeviceRow(it) }
        // Halve regelafstand
        RRow("Modus", s.modeText.ifBlank { modeLabel(s.mode) }, pad = 4.5.dp)
        RRow("Grid setpoint", s.setpoint?.let { rnl(it) + " W" } ?: "-", pad = 4.5.dp)
        RRow("Min SoC", s.minSoc?.let { rnl(it) + "%" } ?: "-", pad = 4.5.dp)
        s.usageNow?.takeIf { it.notable }?.let { RRow("Verbruik nu", it.text, VC.Sun, pad = 4.5.dp) }
        RRow("Zonuren", s.sunHours.ifBlank { "-" }, pad = 4.5.dp)
        RRow("Zonnebonus", if (s.sunBonus) "Aan" else "Uit", if (s.sunBonus) VC.Green else VC.Muted, pad = 4.5.dp)
        s.bonusMax?.let { RRow("Zonnebonus dit jaar", it.short, if (it.reached) VC.Sun else VC.Text, pad = 4.5.dp) }
    }
    s.next?.let { n ->
        // Tikken: pop-up met alle laad- en ontlaadblokken van vandaag en morgen.
        RCard(Modifier.clip(RoundedCornerShape(18.dp)).clickable { showBlocks = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(VC.GreenDim, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.FlashOn, null, tint = VC.Green)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Volgende actie", style = ts(12.sp, color = VC.Muted))
                    Text(n.title, style = ts(16.sp, 20.sp, FontWeight.SemiBold))
                    if (n.text.isNotBlank()) Text(n.text, style = ts(12.sp, 16.sp, color = VC.Muted))
                }
                Spacer(Modifier.weight(1f))
                Text("›", style = ts(22.sp, weight = FontWeight.SemiBold, color = Color(0xFF8AB4F8)))
            }
        }
    }
}

/** Regel per apparaat bij Actieve modus, met een kleurstreep links zoals op het dashboard. */
@Composable
private fun DeviceRow(d: RessDevice) {
    val color = when (d.state) {
        "laadt" -> VC.Green; "ontlaadt" -> VC.Red; "levert" -> VC.Sun; "gepland" -> VC.Blue; else -> VC.Muted
    }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp).height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)).background(VC.Bg),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(color))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(d.name, style = ts(14.sp, 18.sp, FontWeight.SemiBold), modifier = Modifier.padding(end = 10.dp))
                Text(d.text, style = ts(14.sp, 18.sp, FontWeight.SemiBold, color), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            }
            if (d.sub.isNotBlank()) Text(d.sub, style = ts(12.sp, 16.sp, color = VC.Muted))
        }
    }
}

private data class PlanBlock(val from: Long, val to: Long, val mode: String, val kwh: Double, val price: Double?)

/** Aaneengesloten kwartieren met dezelfde stand (laden of ontladen) als één blok. */
private fun planBlocks(qs: List<RessQuarter>): List<PlanBlock> {
    val out = mutableListOf<PlanBlock>()
    var cur = mutableListOf<RessQuarter>()
    fun flush() {
        if (cur.isEmpty()) return
        val m = cur.first().mode
        val prices = cur.mapNotNull { if (m == "laden") it.buy else it.sell }
        out += PlanBlock(cur.first().start, cur.last().start + 900_000L, m, cur.sumOf { kotlin.math.abs(it.kwh) }, prices.takeIf { it.isNotEmpty() }?.average())
        cur = mutableListOf()
    }
    qs.sortedBy { it.start }.forEach { q ->
        val m = q.mode.lowercase()
        if (m != "laden" && m != "ontladen") { flush(); return@forEach }
        val last = cur.lastOrNull()
        if (last != null && (last.mode.lowercase() != m || q.start != last.start + 900_000L)) flush()
        cur += q
    }
    flush()
    return out
}

@Composable
private fun BlocksDialog(data: RessData, onClose: () -> Unit) {
    val now = System.currentTimeMillis()
    val today = LocalDate.now(rZone)
    val f = DateTimeFormatter.ofPattern("dd-MM")
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { androidx.compose.material3.TextButton(onClose) { Text("Sluiten") } },
        title = { Text("Laad- en ontlaadblokken") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                var any = false
                listOf(today to "Vandaag", today.plusDays(1) to "Morgen").forEach { (date, name) ->
                    val blocks = planBlocks(data.days.find { it.date == date }?.quarters.orEmpty())
                    if (blocks.isEmpty()) return@forEach
                    any = true
                    Text("$name ${date.format(f)}", style = ts(12.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                    blocks.forEach { b ->
                        val c = if (b.mode.lowercase() == "laden") VC.Red else VC.Green
                        Row(Modifier.fillMaxWidth().alpha(if (b.to <= now) 0.5f else 1f).padding(vertical = 5.dp)) {
                            Text("${rhm(b.from)}–${rhm(b.to)}", style = ts(13.sp), modifier = Modifier.weight(1.25f))
                            Text(modeLabel(b.mode), style = ts(13.sp, weight = FontWeight.SemiBold, color = c), modifier = Modifier.weight(1f))
                            // Reserve: ontlaadblok zonder verwachte energie (accu te leeg voor alle geplande kwartieren)
                            val reserve = b.mode.lowercase() == "ontladen" && b.kwh < RessDay.MIN_BLOCK_KWH
                            Text(
                                if (reserve) "reserve" else rnl(b.kwh, 1) + " kWh",
                                style = ts(13.sp, color = if (reserve) VC.Sun else VC.Text), textAlign = TextAlign.End, modifier = Modifier.weight(1f),
                            )
                            Text(reur(b.price, 2), style = ts(13.sp), textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                        }
                        HorizontalDivider(color = VC.Border)
                    }
                }
                Text(
                    if (any) "Voorbije blokken gedimd. Prijs = gemiddelde inkoopprijs (laden) of verkoopprijs (ontladen). Reserve = gepland, maar er is nu geen energie voor over."
                    else "Geen laad- of ontlaadblokken gepland.",
                    style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
    )
}

@Composable
private fun SocGauge(soc: Double?, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = 14.dp.toPx()
        val d = minOf(size.width, size.height * 1.25f) - stroke
        val topLeft = Offset((size.width - d) / 2, stroke / 2 + 4.dp.toPx())
        val start = 160f; val sweep = 220f
        drawArc(VC.Border, start, sweep, false, topLeft, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
        val f = ((soc ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
        if (f > 0f) drawArc(VC.Green, start, sweep * f, false, topLeft, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

// ---------- Bediening ----------

@Composable
private fun RessControlTab(app: VictronApp, data: RessData, link: RessLink) = RScroll {
    val context = LocalContext.current
    val s = data.status ?: run { NoData(); return@RScroll }
    val live = link == RessLink.LIVE
    val step = (data.settings["stap"] as? Number)?.toInt() ?: 15
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    fun send(cmd: String, extra: JSONObject.() -> Unit = {}) {
        if (!app.ress.send(cmd, extra)) Toast.makeText(context, app.ress.refusal(), Toast.LENGTH_LONG).show()
    }
    LinkNote(link)
    GuestNote()
    // Compact: Dynamic ESS en Zonnebonus naast elkaar (was twee regels onder elkaar, ±157 dp hoog).
    val bonus = ((data.settings["zonFactor"] as? Number)?.toDouble() ?: 1.1).let { ((it - 1) * 100).toInt() }
    ControlLock { Row(
        Modifier.fillMaxWidth().alpha(if (live) 1f else 0.5f).background(VC.Card, RoundedCornerShape(18.dp))
            .border(1.dp, VC.Border, RoundedCornerShape(18.dp)).height(IntrinsicSize.Min).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompactSwitch("Dynamic ESS", if (s.dess) "Aan · VRM regelt" else "Uit · eigen blokken", s.dess, live, Modifier.weight(1f)) { on ->
            confirm = (if (on) "DESS aanzetten? VRM neemt de sturing over." else "DESS uitzetten? RESS stuurt dan met eigen blokken.") to { send("dess") { put("aan", on) } }
        }
        Box(Modifier.padding(horizontal = 10.dp).width(1.dp).fillMaxHeight().background(VC.Border))
        CompactSwitch("Zonnebonus", "+$bonus% verkoop", s.sunBonus, live, Modifier.weight(1f)) { on -> send("zonnebonus") { put("aan", on) } }
    } }
    RCard(Modifier.alpha(if (live) 1f else 0.5f)) {
        RTitle("Handmatige stand")
        val m = s.manual
        if (m == null) app.manualStart = null
        if (m == null) Text("Geen handmatige stand actief. Standaardduur ${s.defaultDuration} min.", style = ts(13.sp, 18.sp, color = VC.Muted))
        else {
            ManualCountdown(app, m, s.defaultDuration)
            ManualCost(app, data, m)
        }
        Spacer(Modifier.height(10.dp))
        ControlLock { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Laden", Icons.Default.Power, VC.Blue, BlueDim, live, s.manual?.stand == "laden") { send("handmatig") { put("stand", "laden") } }
            BigButton("Ontladen", Icons.Default.FlashOn, VC.Green, VC.GreenDim, live, s.manual?.stand == "ontladen") { send("handmatig") { put("stand", "ontladen") } }
            BigButton("Wachtstand", Icons.Default.PauseCircle, VC.Sun, VC.OrangeDim, live, s.manual?.stand == "wacht") { send("handmatig") { put("stand", "wacht") } }
        } }
    }
    val manualOn = live && s.manual != null
    RCard(Modifier.alpha(if (live) 1f else 0.5f)) {
        RTitle("Tijd aanpassen")
        ControlLock { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("+$step min", Icons.Default.Timer, VC.Text, VC.Chip, manualOn) { send("tijd") { put("min", step) } }
            BigButton("-$step min", Icons.Default.TimerOff, VC.Text, VC.Chip, manualOn) { send("tijd") { put("min", -step) } }
        } }
        Spacer(Modifier.height(8.dp))
        ControlLock { Row { BigButton("Stop handmatig", Icons.Default.StopCircle, RedSoft, VC.RedDim, manualOn) { confirm = "Handmatige stand stoppen?" to { send("stop") } } } }
    }
    confirm?.let { (text, action) -> ConfirmDialog("Bevestigen", text, { confirm = null }, action) }
}

@Composable
private fun CompactSwitch(title: String, sub: String, checked: Boolean, enabled: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = ts(15.sp, 19.sp, FontWeight.SemiBold), maxLines = 1)
            Text(sub, style = ts(12.sp, 16.sp, color = VC.Muted), maxLines = 1)
        }
        Switch(checked, onChange, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = VC.Blue))
    }
}

/**
 * Aftelklok bij een handmatige stand: resterende tijd (mm:ss) en een ring die leegloopt in de kleur van de stand.
 * De flow geeft alleen de eindtijd; de begintijd onthoudt de app (eerste keer: eindtijd min de standaardduur, niet later dan nu).
 */
@Composable
private fun ManualCountdown(app: VictronApp, m: RessManual, defaultMin: Int) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(m.until) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val key = m.stand
    if (app.manualStart?.first != key) app.manualStart = key to minOf(m.until - defaultMin * 60_000L, now)
    val start = app.manualStart!!.second
    val total = (m.until - start).coerceAtLeast(1L)
    val left = (m.until - now).coerceAtLeast(0L)
    val frac = (left.toFloat() / total).coerceIn(0f, 1f)
    val c = modeColor(m.stand)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(74.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val st = 7.dp.toPx()
                val d = size.minDimension - st
                val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
                drawArc(VC.Border, 0f, 360f, false, tl, Size(d, d), style = Stroke(st))
                if (frac > 0f) drawArc(c, -90f, 360f * frac, false, tl, Size(d, d), style = Stroke(st, cap = StrokeCap.Round))
            }
            Text("${(frac * 100).toInt()}%", style = ts(15.sp, weight = FontWeight.Bold))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text("${modeLabel(m.stand)} · nog", style = ts(12.sp, color = VC.Muted))
            val sec = left / 1000
            val txt = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%02d:%02d".format(sec / 60, sec % 60)
            Text(txt, style = ts(34.sp, 38.sp, FontWeight.Bold))
            Text("tot ${rhm(m.until)} · gestart ${rhm(start)}", style = ts(13.sp, color = VC.Muted))
        }
    }
}

/** Handmatig laden of ontladen: duur, geschatte kWh en bedrag, met de knop Per kwartier (zoals bij de Laadpaal). Loopt mee met +/- tijd. */
@Composable
private fun ManualCost(app: VictronApp, data: RessData, m: RessManual) {
    var open by remember(m.stand) { mutableStateOf(false) }
    val start = app.manualStart?.second ?: return
    val discharge = m.stand == "ontladen"
    val reached = data.status?.reached ?: com.victronapp.victron.ReachedPower()
    val cost = remember(data.days, data.settings, m, start, reached) { manualPlan(data.days, data.settings, m.stand, start, m.until, reached) }
    if (cost.quarters.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${dur(cost.to - cost.from)} · ca. ${num(cost.kwh, 1)} kWh" + (if (cost.complete) " / ${eur(cost.cost)}" else ""), style = ts(12.sp, 16.sp, color = VC.Muted))
            if (cost.complete) Text("Gem. ${eur(cost.avg, 3)} · min/max ${eur(cost.min, 3)}/${num(cost.max, 3)}", style = ts(12.sp, 16.sp, color = VC.Muted))
        }
        OrangeButton("Per kwartier", Icons.Outlined.Timer, enabled = cost.quarters.any { it.price != null }) { open = true }
    }
    cost.reachedText()?.let { Text(it, style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 6.dp)) }
    if (open) PerQuarterDialog(cost, discharge, if (discharge) "verkoopprijs" else "inkoopprijs") { open = false }
}

@Composable
private fun RowScope.BigButton(label: String, icon: ImageVector, fg: Color, bg: Color, enabled: Boolean, selected: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).height(72.dp).alpha(if (enabled) 1f else 0.45f)
            .background(bg, RoundedCornerShape(14.dp))
            .then(if (selected) Modifier.border(2.dp, fg, RoundedCornerShape(14.dp)) else Modifier)
            .clickable(enabled = enabled) { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = ts(14.sp, weight = FontWeight.SemiBold, color = fg), maxLines = 1)
    }
}

// ---------- Planning ----------

/** Herberekenen: eerst bezig, daarna de uitkomst van RESS. */
@Composable
fun RecalcDialog(r: com.victronapp.victron.Recalc, onClose: () -> Unit) {
    var slow by remember(r.since) { mutableStateOf(false) }
    LaunchedEffect(r.since, r.busy) { if (r.busy) { delay((r.since + 30_000 - System.currentTimeMillis()).coerceAtLeast(0)); slow = true } }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { androidx.compose.material3.TextButton(onClose) { Text("Sluiten") } },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (r.busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), color = VC.Blue, strokeWidth = 3.dp)
                else Icon(if (r.ok) Icons.Default.CheckCircle else Icons.Default.Info, null, tint = if (r.ok) VC.Green else VC.Sun)
                Text(if (r.busy) "Bezig met herberekenen…" else r.title, style = ts(18.sp, 23.sp, FontWeight.SemiBold))
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val lines = if (!r.busy) r.lines else if (slow) listOf("Dit duurt langer dan normaal. RESS gaat op de achtergrond door.") else listOf("RESS haalt de prijzen op en maakt een nieuwe planning.")
                lines.forEach { Text(it, style = ts(14.sp, 20.sp)) }
            }
        },
    )
}

@Composable
private fun RessPlanningTab(app: VictronApp, data: RessData, now: Long, link: RessLink) = RScroll {
    val context = LocalContext.current
    val recalc by app.ress.recalc.state.collectAsState()
    val herbereken = @Composable {
        ControlLock { OutlinedButton(
            onClick = { app.ress.recalc.start()?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } },
            enabled = link == RessLink.LIVE, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(44.dp), shape = RoundedCornerShape(14.dp),
        ) {
            if (recalc?.busy == true) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = VC.Blue, strokeWidth = 2.dp)
            else Icon(Icons.Default.Refresh, null, tint = VC.Text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (recalc?.busy == true) "Bezig met herberekenen…" else "Prijzen & blokken herberekenen", style = ts(14.sp, weight = FontWeight.SemiBold))
        } }
    }
    val today = LocalDate.now(rZone)
    val verloop = @Composable {
        val warned = openWarnings(app).firstOrNull { it.planning }
        CourseButton(app, warned != null) { app.courseDay = warned?.day ?: today }
    }
    var day by rememberSaveable { mutableIntStateOf(0) }
    val dates = listOf(today, today.plusDays(1))
    val f = DateTimeFormatter.ofPattern("dd-MM")
    PeriodPills(listOf("Vandaag ${dates[0].format(f)}", "Morgen ${dates[1].format(f)}"), day) { day = it }
    val measured by app.ress.stats.collectAsState()
    val gaps = rememberPriceGaps(app)
    val d = data.days.find { it.date == dates[day] }?.let { plan ->
        // Stuurt RESS de zon naar de accu nog niet mee, dan voor de voorbije kwartieren uit de eigen metingen van de Cerbo.
        remember(plan, measured) {
            if (plan.quarters.any { it.solarToBattery != null }) plan
            else {
                val sun = measured.quarters.associate { it.start to it.pb }
                plan.copy(quarters = plan.quarters.map { q -> sun[q.start]?.let { q.copy(solarToBattery = it) } ?: q })
            }
        }
    }
    // Zonder accucapaciteit is er geen planning; RESS zegt wat je kunt doen
    gaps?.battery?.let { g ->
        Column(Modifier.fillMaxWidth().background(VC.OrangeDim, RoundedCornerShape(18.dp)).border(1.dp, VC.Sun, RoundedCornerShape(18.dp)).padding(14.dp)) {
            Text(g.head.ifBlank { "Geen planning" }, style = ts(16.sp, 20.sp, FontWeight.SemiBold))
            // RESS noemt de plek op het dashboard; in de app heet die anders
            Text(g.copy(head = "").text.replace("Instellingen > 4", "Instellingen > $BATTERY"), style = ts(14.sp, 20.sp), modifier = Modifier.padding(top = 4.dp))
        }
    }
    if (d == null || d.quarters.isEmpty()) {
        RCard {
            RTitle(if (day == 0) "Vandaag" else "Morgen")
            val gap = if (day == 0) gaps?.today else gaps?.tomorrow
            Text(gap?.text ?: d?.message ?: "Nog geen planning ontvangen.", style = ts(14.sp, 20.sp, color = if (gap != null && !gap.early) VC.Text else VC.Muted))
            if (day == 0) verloop()
            herbereken()
        }
        Provisional(data, now)
        return@RScroll
    }
    RCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Tijdlijn", style = ts(16.sp, 20.sp, FontWeight.SemiBold), modifier = Modifier.weight(1f).padding(bottom = 6.dp))
            d.generated?.let { g ->
                Text("Gegenereerd " + Instant.ofEpochMilli(g).atZone(rZone).format(DateTimeFormatter.ofPattern("dd-MM HH:mm")), style = ts(12.sp, color = VC.Muted), modifier = Modifier.padding(bottom = 6.dp))
            }
        }
        var sel by remember(d) { mutableStateOf<Int?>(null) }
        val dayStart = dates[day].atStartOfDay(rZone).toInstant().toEpochMilli()
        val nowQ = if (day == 0) ((now - dayStart) / 900_000.0).toFloat().takeIf { it in 0f..96f } else null
        Timeline(d, dayStart, nowQ, sel, data.status?.minSoc) { sel = it }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Legend(VC.Blue, "Laden"); Legend(VC.Green, "Ontladen"); Legend(VC.Sun, "Wachtstand")
            nowQ?.let { Legend(VC.Red, "Nu ${rhm(now)}") }
        }
        val sunny = d.quarters.any { it.sunCharge }; val car = d.quarters.any { it.car != null }
        if (sunny || car) {
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { if (sunny) Legend(SunYellow, "Zon naar de accu"); if (car) Legend(CarPink, "Auto laden") }
        }
        Spacer(Modifier.height(8.dp))
        val q = sel?.let { i -> d.quarters.find { ((it.start - dayStart) / 900_000L).toInt() == i } }
        Text(
            q?.let {
                "${rhm(it.start)}–${rhm(it.start + 900_000)} · ${modeLabel(it.mode)} · inkoop ${reur(it.buy)} · verkoop ${reur(it.sell)}" +
                    (it.measured?.let { s -> " · SoC ${rnl(s)}%" } ?: it.forecast?.let { s -> " · verwacht ${rnl(s)}%" } ?: "") +
                    (it.soc?.let { s -> if (it.mode == "laden" || it.mode == "ontladen") " · doel ${rnl(s)}%" else " · min ${rnl(s)}%" } ?: "") +
                    (if (it.sunCharge) " · zon naar de accu ${rnl(it.solarToBattery, 1)} kWh" + (if (it.start + 900_000 > now) " (verwacht)" else "") else "") +
                    (it.car?.let { c -> " · auto laden ${rnl(c, 1)} kWh" + (if (it.carPlanned) " (gepland)" else "") } ?: "")
            } ?: "Tik op een kwartier voor prijs, SoC en doel.",
            style = ts(13.sp, 18.sp, color = if (q != null) VC.Text else VC.Muted),
            modifier = Modifier.fillMaxWidth().background(VC.Bg, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
        )
        if (day == 0) verloop()
        // Zonder zonverwachting klopt de planning minder goed
        gaps?.sun?.let { Text(it.text, style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp)) }
        (if (day == 0) gaps?.today else gaps?.tomorrow)?.let { Text(it.text, style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp)) }
        herbereken()
    }
    if (d.cycles.isNotEmpty()) {
        var ci by remember(d.date, d.cycles.size) { mutableIntStateOf(0) }
        val i = ci.coerceIn(0, d.cycles.size - 1)
        CycleCard(d.cycles[i], i, d.cycles.size) { ci = it }
    }
    if (d.cycles.isEmpty() && d.message != null && gaps?.battery == null) RCard { Text(d.message, style = ts(14.sp, 20.sp, color = VC.Muted)) }
    Provisional(data, now)
}

/** Wat RESS van plan is na de laatste bekende prijs; niets als er dan niet geladen wordt. */
@Composable
private fun Provisional(data: RessData, now: Long) {
    data.provisional.sentence(now)?.let { RCard { Text(it, style = ts(14.sp, 20.sp, color = VC.Muted)) } }
}

@Composable
private fun Legend(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp).background(c, RoundedCornerShape(2.dp)))
    Spacer(Modifier.width(5.dp))
    Text(t, style = ts(12.sp, color = VC.Muted), maxLines = 1)
}

/** Zon naar de accu: hetzelfde geel als op het dashboard, lichter dan het oranje van de wachtstand. */
private val SunYellow = Color(0xFFFFD60A)

/** Auto laden, dezelfde kleur als op het dashboard; gepland is gearceerd op donkerroze. */
private val CarPink = Color(0xFFEC4899)
private val CarPinkDim = Color(0xFF831843)

@Composable
private fun Timeline(d: RessDay, dayStart: Long, nowQ: Float?, sel: Int?, minSoc: Double?, onSelect: (Int) -> Unit) {
    val byQ = d.quarters.associateBy { ((it.start - dayStart) / 900_000L).toInt() }
    Canvas(
        Modifier.fillMaxWidth().height(150.dp).pointerInput(d) {
            detectTapGestures { p -> onSelect((p.x / size.width * 96).toInt().coerceIn(0, 95)) }
        }
    ) {
        val barTop = size.height - 44.dp.toPx(); val barH = 16.dp.toPx()
        val lineTop = 6.dp.toPx(); val lineBottom = barTop - 8.dp.toPx()
        val w = size.width / 96
        // SoC-lijn: gemeten doorgetrokken, prognose gestreept. Oudere flow zonder die velden: geen lijn (doelen zijn geen SoC-verloop).
        val nieuw = d.quarters.any { it.measured != null || it.forecast != null }
        val yOf = { v: Double -> lineBottom - (lineBottom - lineTop) * (v.coerceIn(0.0, 100.0) / 100.0).toFloat() }
        fun lijn(waarde: (Int) -> Double?, dashed: Boolean, start: Offset? = null): Offset? {
            val path = Path(); var open = false; var last: Offset? = null
            start?.let { path.moveTo(it.x, it.y); open = true }
            for (i in 0 until 96) {
                val v = waarde(i)
                if (v == null) { if (open && last != null) open = false; continue }
                val pt = Offset(i * w + w / 2, yOf(v))
                if (!open) { path.moveTo(pt.x, pt.y); open = true } else path.lineTo(pt.x, pt.y)
                last = pt
            }
            drawPath(path, VC.Blue, style = Stroke(2.dp.toPx(), pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null))
            return last
        }
        if (nieuw) minSoc?.let { m ->
            drawLine(VC.Sun.copy(alpha = 0.7f), Offset(0f, yOf(m)), Offset(size.width, yOf(m)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
        }
        if (nieuw) {
            val eind = lijn({ byQ[it]?.measured }, false)
            lijn({ byQ[it]?.let { q -> if (q.measured == null) q.forecast else null } }, true, eind)
        }
        // Blokbalk
        for (i in 0 until 96) {
            val q = byQ[i] ?: continue
            drawRect(modeColor(q.mode), Offset(i * w, barTop), Size(w + 0.5f, barH))
            if (q.sunCharge) drawRect(SunYellow, Offset(i * w, barTop), Size(w + 0.5f, barH / 2))
        }
        // Auto laden: onderin de balk
        val carH = barH * 0.45f; val carTop = barTop + barH - carH
        for (i in 0 until 96) byQ[i]?.takeIf { it.car != null }?.let { q ->
            if (!q.carPlanned) drawRect(CarPink, Offset(i * w, carTop), Size(w + 0.5f, carH))
            else {
                drawRect(CarPinkDim, Offset(i * w, carTop), Size(w + 0.5f, carH))
                clipRect(i * w, carTop, (i + 1) * w + 0.5f, carTop + carH) {
                    // Strepen op vaste plekken, zodat ze over de kwartieren doorlopen
                    val gap = 3.6.dp.toPx(); var x = ((i * w - carH) / gap).toInt() * gap
                    while (x < (i + 1) * w) { drawLine(CarPink, Offset(x, carTop + carH), Offset(x + carH, carTop), 1.6.dp.toPx()); x += gap }
                }
            }
        }
        sel?.let { drawRect(Color.White.copy(alpha = 0.35f), Offset(it * w, lineTop), Size(w, barTop + barH - lineTop)) }
        nowQ?.let { drawLine(VC.Red, Offset(it * w, lineTop), Offset(it * w, barTop + barH), 2.dp.toPx()) }
        val p = Paint().apply { isAntiAlias = true; textSize = 11.sp.toPx(); color = VC.Muted.toArgb() }
        drawIntoCanvas { c ->
            listOf(0, 24, 48, 72, 96).forEach { i ->
                p.textAlign = when (i) { 0 -> Paint.Align.LEFT; 96 -> Paint.Align.RIGHT; else -> Paint.Align.CENTER }
                c.nativeCanvas.drawText("%02d:00".format(i / 4), i * w, barTop + barH + 20.dp.toPx(), p)
            }
        }
    }
}

@Composable
private fun CycleCard(c: RessCycle, index: Int, count: Int, onIndex: (Int) -> Unit) = RCard {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        // Meer cycli: bladeren met pijltjes naast de titel
        if (count > 1) Icon(Icons.Default.ChevronLeft, "Vorige cyclus", tint = if (index > 0) VC.Text else VC.Border,
            modifier = Modifier.size(26.dp).clickable(enabled = index > 0) { onIndex(index - 1) })
        Text(if (count > 1) "Cyclus ${c.nr} van $count" else "Cyclus ${c.nr}", style = ts(16.sp, weight = FontWeight.SemiBold))
        if (count > 1) Icon(Icons.Default.ChevronRight, "Volgende cyclus", tint = if (index < count - 1) VC.Text else VC.Border,
            modifier = Modifier.size(26.dp).clickable(enabled = index < count - 1) { onIndex(index + 1) })
        Spacer(Modifier.weight(1f))
        c.margin?.let { Text("marge ${reur(it)}", style = ts(15.sp, weight = FontWeight.SemiBold, color = VC.Green)) }
    }
    c.charge?.let { RRow("Laden", "${it.from}–${it.to}" + (it.value?.let { v -> " · doel ${rnl(v)}%" } ?: ""), VC.Blue) }
    c.wait?.let { RRow("Wachtstand", "${it.from}–${it.to}" + (it.value?.let { v -> " · min ${rnl(v)}%" } ?: ""), VC.Sun, bold = false) }
    c.discharge?.let { RRow("Ontladen", "${it.from}–${it.to}" + (it.value?.let { v -> " · ${rnl(v)} kwartieren" } ?: ""), VC.Green) }
    if (c.low != null || c.peak != null) {
        HorizontalDivider(color = VC.Border)
        Row(Modifier.fillMaxWidth().padding(top = 9.dp)) {
            Text("Dal ${reur(c.low)}", style = ts(13.sp, color = VC.Muted), modifier = Modifier.weight(1f))
            Text("Piek ${reur(c.peak)}", style = ts(13.sp, color = VC.Muted))
        }
    }
}

// ---------- Analyse ----------

@Composable
private fun RessAnalyseTab(data: RessData) = RScroll {
    val a = data.analysis
    if (a == null && data.notices.isEmpty()) { NoData(); return@RScroll }
    if (a != null && a.checks.isNotEmpty()) RCard {
        RTitle("Accu-analyse")
        a.checks.forEach { RRow(it.label, it.value, levelColor(it.level), bold = it.level != "ok") }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = System.currentTimeMillis() } }
    val lines = remember(data, now / 60_000) { data.planLines(now) }
    if (lines.isNotEmpty() || a?.planText?.isNotBlank() == true) RCard {
        RTitle("(Ont)laadplan (live)")
        a?.planText?.takeIf { it.isNotBlank() }?.let { Text(it, style = ts(13.sp, 18.sp, color = VC.Muted), modifier = Modifier.padding(bottom = 8.dp)) }
        // Eerste 5 kwartieren; de hele lijst, met elk wachtkwartier op een eigen regel, in een pop-up
        PlanTable(lines.take(5), now)
        if (lines.size > 5) {
            var more by remember { mutableStateOf(false) }
            TextButton(onClick = { more = true }, modifier = Modifier.align(Alignment.End)) { Text("Toon alle kwartieren (${lines.size})") }
            if (more) androidx.compose.material3.AlertDialog(
                onDismissRequest = { more = false },
                title = { Text("(Ont)laadplan (live)") },
                text = { Column(Modifier.verticalScroll(rememberScrollState())) { PlanTable(lines, now, 12.sp) } },
                confirmButton = { TextButton(onClick = { more = false }) { Text("Sluiten") } },
            )
        }
    }
    if (data.notices.isNotEmpty()) {
        var all by remember { mutableStateOf(false) }
        // Alleen een knop; de meldingen zelf (laatste 25) staan in de pop-up.
        androidx.compose.material3.OutlinedButton(
            onClick = { all = true },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, VC.Border),
        ) {
            Icon(Icons.Default.Notifications, null, tint = VC.Sun)
            Spacer(Modifier.width(8.dp))
            Text("Meldingen (${minOf(25, data.notices.size)})", style = ts(15.sp, weight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
            Text("›", style = ts(18.sp, weight = FontWeight.SemiBold, color = Color(0xFF8AB4F8)))
        }
        if (all) androidx.compose.material3.AlertDialog(
            onDismissRequest = { all = false },
            title = { Text("Meldingen") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Laatste ${minOf(25, data.notices.size)}, nieuwste eerst", style = ts(12.sp, color = VC.Muted))
                    data.notices.take(25).forEach { NoticeItem(it) }
                }
            },
            confirmButton = { TextButton(onClick = { all = false }) { Text("Sluiten") } },
        )
    }
}

@Composable
fun PlanTable(lines: List<com.victronapp.victron.PlanLine>, now: Long, size: TextUnit = 13.sp) {
    if (lines.isEmpty()) return
    val widths = listOf(1.05f, 1.3f, 1.05f, 1.2f, 0.7f)
    @Composable
    fun Line(cells: List<String>, color: Color, mode: Color = color, bold: Boolean = false, head: Boolean = false) = Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        cells.forEachIndexed { i, t ->
            Text(t, style = ts(if (head) 11.sp else size, weight = if (bold) FontWeight.SemiBold else FontWeight.Normal, color = if (i == 1) mode else color), maxLines = 1, softWrap = false,
                textAlign = if (i < 2) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(widths[i]))
        }
    }
    Line(listOf("Kwartier", "Stand", "Prijs", "Vermogen", "SoC"), VC.Muted, head = true)
    var date = Instant.ofEpochMilli(now).atZone(rZone).toLocalDate()
    lines.forEach { l ->
        val day = Instant.ofEpochMilli(l.start).atZone(rZone).toLocalDate()
        if (day != date) { date = day; Text("Morgen", style = ts(12.sp, weight = FontWeight.SemiBold, color = VC.Muted), modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)) }
        HorizontalDivider(color = VC.Border)
        val idle = l.mode != "laden" && l.mode != "ontladen"
        Line(
            listOf(rhm(l.start), if (idle) "Wacht" else modeLabel(l.mode), reur(l.price), rnl(l.watt) + " W", l.soc?.let { rnl(Math.round(it).toDouble()) + "%" } ?: "-"),
            if (idle) VC.Muted else VC.Text, modeColor(l.mode).copy(alpha = if (idle) 0.75f else 1f), bold = l.start <= now,
        )
    }
}

@Composable
private fun NoticeItem(n: com.victronapp.victron.RessNotice) {
    val warn = n.level == "warn" || n.level == "err"
    Row(Modifier.fillMaxWidth().background(if (warn) VC.OrangeDim else VC.Chip, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).background(if (n.level == "err") VC.Red else if (warn) VC.Sun else VC.Muted, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(n.text, style = ts(14.sp, 19.sp))
            if (n.time > 0) Text(Instant.ofEpochMilli(n.time).atZone(rZone).format(DateTimeFormatter.ofPattern("dd-MM, HH:mm")), style = ts(12.sp, color = VC.Muted))
        }
    }
}

private fun levelColor(l: String) = when (l) { "ok" -> VC.Green; "warn" -> VC.Sun; "err" -> RedSoft; else -> VC.Text }

// ---------- Instellingen ----------

private sealed interface SField
/** [range]: wat RESS aanneemt; de app zegt het al vóór het opslaan. */
private data class NumF(val key: String, val label: String, val def: String, val hint: String? = null, val range: IntRange? = null) : SField {
    /** Buiten het bereik van RESS, of leeg terwijl dat niet mag. */
    fun wrong(text: String?) = range != null && !(key == BONUS_MAX && text.isNullOrBlank()) && text?.toDoubleOrNull()?.let { it >= range.first && it <= range.last } != true
}
private data class TextF(val key: String, val label: String, val def: String, val hint: String? = null, val secret: Boolean = false) : SField
private data class ChipsF(val key: String, val label: String, val options: List<Int>, val def: Int) : SField
private data class SwitchF(val key: String, val label: String, val def: Boolean) : SField
private data class HeadF(val label: String) : SField
private data class InfoF(val text: String) : SField
private data class ActionF(val id: String, val label: String) : SField
// Alleen-lezen rekenveld (zoals op het dashboard): id bepaalt de berekening
private data class CalcF(val id: String, val label: String) : SField
// Twee velden naast elkaar
private data class PairF(val left: SField, val right: SField) : SField
/** [need]: alleen in beeld als RESS deze instelling stuurt. */
private data class NoteF(val text: String, val need: String? = null) : SField
/** Wat RESS meet of adviseert ([key]); alleen in beeld als de schakelaar [auto] uit staat. */
private data class MeasuredF(val key: String, val auto: String, val label: String, val unit: String) : SField

/** Alleen in beeld als RESS ze stuurt: de eerste vier vanaf RESS build 75, dan drie tot en met build 76, dan een vanaf build 78 een vanaf build 81 en de laatste vanaf build 83. */
private val optional = setOf("nachtverbruikAuto", "naladenVanaf", "naladenAuto", "autoDoorladenMax", "minBlok", "maxOntlaadKwartieren", "maxLaadKwartieren", BONUS_MAX, "wisselVoordeel", "verbruikLaatsteUren")

/** Meet RESS elke ochtend zelf; alleen meesturen als de gebruiker het heeft aangepast. */
private const val NIGHT = "nachtverbruikKw"
/** RESS neemt voor een minimum SoC niets onder 5% aan: daaronder beschermt de accu zichzelf. */
private val MIN_SOC = 5..100
/** Mag leeg zijn: dan is er geen maximum. */
private const val BONUS_MAX = "zonMaxKwh"

private const val SOLAR = "Zonnepanelen"
private const val INVERTERS = "Omvormers"
private const val LAYOUT = "Jouw opstelling"
private const val VRM = "VRM"
private const val TARIFFS = "Tarieven en formules"
private const val BATTERY = "Accu en veiligheid"
private const val NEXT_FORMULAS = "Formules vanaf een datum"
private const val REPAIR = "Bedragen herstellen"
private const val WEEKLY = "Wekelijks vol laden"
internal const val LOGBOOK = "Logboek"
private const val DEVICES = "Externe apparaten"

private data class SBlock(val title: String, val sub: String, val fields: List<SField>)

private val ressBlocks = listOf(
    SBlock("Omvormer en SoC", "Setpoints, minimum SoC, dag en nacht, aansluitlimiet", listOf(
        HeadF("Minimum SoC"),
        NumF("dessMinSoc", "DESS minimum SoC (%)", "10", range = MIN_SOC), NumF("ladenMinSoc", "Laden minimum SoC (%)", "10", range = MIN_SOC),
        NumF("ontladenMinSoc", "Ontladen minimum SoC (%)", "35", range = MIN_SOC), NumF("wachtMinSoc", "Wacht minimum SoC (%)", "10", range = MIN_SOC),
        HeadF("Dag- en nachttarief"),
        TextF("dagStart", "Start dagmodus (UU:MM)", "06:00"), TextF("nachtStart", "Start nachtmodus (UU:MM)", "21:00"),
        HeadF("Omvormervermogens"),
        NumF("ladenDag", "Laden dag max (W, omvormer)", "13500"), NumF("ontladenDag", "Ontladen dag max (W, omvormer)", "-13500"),
        NumF("ladenNacht", "Laden nacht max (W, omvormer)", "6000"), NumF("ontladenNacht", "Ontladen nacht max (W, omvormer)", "-6000"),
        NumF("wachtSetpoint", "Wacht grid setpoint (W)", "-50"),
        HeadF("Laadpaal laden in de nacht"),
        PairF(NumF("aansluitlimietNet", "Aansluitlimiet net in (kW)", "13.75"), CalcF("ampere", "Aansluitlimiet net (A)")),
        PairF(NumF(NIGHT, "Nachtverbruik (kW/uur)", ""), CalcF("lpmax", "Laadpaal max (kW)")),
        SwitchF("nachtverbruikAuto", "Nachtverbruik automatisch bijstellen", true),
        MeasuredF("nachtverbruikGemetenKw", "nachtverbruikAuto", "Gemeten nachtverbruik", "kW"),
        NoteF("Laadpaal max komt van RESS en telt je opstelling en de zekering van de laadpaal mee.", "laadpaalMaxKw"),
        NoteF("Nachtverbruik: elke dag bij start dagmodus gemeten over de afgelopen nacht; je kunt het zelf aanpassen. Laadpaal max wordt rood onder 4,14 kW."),
        HeadF("Genoeg bewaren voor het huis"),
        NumF("huisMarge", "Marge huisverbruik (%)", "10", "Extra bovenop het verwachte verbruik na het ontladen (0 tot 50)"),
        SwitchF("altijdHuisBewaren", "Altijd genoeg bewaren voor het huis", false),
        NoteF("Aan: het ontladen naar het net stopt zodra de accu nog net genoeg heeft voor het huis tot het volgende laadblok."),
        SwitchF("verbruikLaatsteUren", "Verbruik van de laatste uren meewegen", true),
        NoteF("Aan: verbruikt je huis de laatste 4 uur meer of minder dan normaal, dan rekent de planning daar de komende uren mee. Uit: alleen het gemiddelde van de laatste 7 dagen telt.", "verbruikLaatsteUren"),
    )),
    SBlock("Cyclusmarges", "Slijtagekosten en minimaal verschil", listOf(
        NumF("slijtage", "Accu slijtagekosten (€/kWh)", "0.03"), NumF("minCyclus", "Minimaal cyclusverschil (€/kWh)", "0.05"),
        NumF("wisselVoordeel", "Starttijd aanpassen vanaf (€ in totaal)", "0.02", "Zoveel moet een andere starttijd over de hele planning opleveren. 0 = altijd aanpassen", 0..5),
        NumF("minBlok", "Minimaal blokverschil (€/kWh)", "0.02"), NumF("maxOntlaadKwartieren", "Max ontlaadkwartieren per cyclus", "8", "0 = geen grens"),
        NumF("maxLaadKwartieren", "Max laadkwartieren per cyclus", "0", "0 = geen grens"),
    )),
    SBlock(TARIFFS, "Btw, belasting, opslagen en zonnebonus", listOf(
        NumF("btw", "Btw (%)", "21"), NumF("energiebelasting", "Energiebelasting (€/kWh)", "0.1065"),
        NumF("inkoopOpslag", "Inkoopopslag leverancier (€/kWh, incl. btw)", "0.02"), NumF("terugOpslag", "Terugleveropslag (€/kWh, incl. btw)", "0.02"),
        NumF("zonFactor", "Zonnebonus factor", "1.1"),
        NumF(BONUS_MAX, "Maximum zonnebonus per jaar (kWh)", "", "Leeg = geen maximum, anders 100 tot en met 1.000.000", 100..1_000_000),
        ActionF("formules", "Formules opnieuw opbouwen uit btw, belasting en opslagen"),
        TextF("formuleInkoop", "Formule inkoop", "p*1.21+0.02+0.1065"), TextF("formuleVerkoop", "Formule verkoop (zonder zon)", "p"),
        TextF("formuleVerkoopZon", "Formule verkoop (met zonnebonus)", "(p+0.02)*1.10"),
    )),
    SBlock("Locatie", "Adres, GPS en tijdzone", listOf(
        TextF("adres", "Adres (straat, huisnummer, plaats)", ""), ActionF("gps", "Zoek GPS-locatie"),
        NumF("lat", "Breedtegraad", ""), NumF("lon", "Lengtegraad", ""),
        InfoF("tijdzone"),
    )),
    SBlock(VRM, "Site-id en token", listOf(
        TextF("vrmSite", "VRM site-id", ""), TextF("vrmToken", "VRM access token", "", "Opgeslagen token: alleen de laatste 4 tekens worden getoond.", secret = true),
        NoteF("Het verkoopschema gaat altijd naar VRM."),
    )),
    SBlock(BATTERY, "Max SoC, naladen, capaciteit en veilige stand", listOf(
        PairF(NumF("maxSoc", "Max. SoC bij laden (%)", "100"), CalcF("cvl", "Accu vol bij (V, JK-BMS)")),
        NumF("naladenMax", "Max. laadduur op 100% SoC (min)", "60", "0 = niet naladen. Verlengt zichzelf als de accu niet vol komt (max 240)."),
        NumF("naladenVanaf", "Doorladen vanaf SoC (%)", "100", "80 tot en met 100"),
        SwitchF("naladenAuto", "Laadduur automatisch bijstellen", true),
        MeasuredF("naladenAdviesMin", "naladenAuto", "Advies van RESS voor de laadduur", "min"),
        NumF("autoDoorladenMax", "Auto doorladen na 100% (min)", "60", "Hoogstens zo lang laadt de auto door om de cellen gelijk te trekken. 0 tot en met 240, 0 = niet doorladen"),
        NumF("capaciteit", "Accucapaciteit (kWh)", "32", "1 tot en met 1000. Zonder capaciteit maakt RESS geen planning", 1..1000),
        NumF("rendement", "Rendement laden en ontladen (%)", "100"),
        HeadF("Limieten en veilige stand"),
        NumF("maxWachtSetpoint", "Max wachtsetpoint (± W)", "2000"),
        NumF("veiligSetpoint", "Veilig setpoint bij fout (W)", "-50"), NumF("veiligMinSoc", "Veilige minimum SoC bij fout (%)", "10", range = MIN_SOC),
        NumF("neutraalSetpoint", "Neutraal setpoint bij overschakelen naar DESS (W)", "-50"),
    )),
    SBlock("Handmatige stand", "Duur, minimum, maximum en stap", listOf(
        NumF("standaardDuur", "Duur (min)", "60", "Daarna te verlengen of te verkorten"),
        NumF("minDuur", "Minimale duur (min)", "15"), NumF("maxDuur", "Maximale duur (min)", "240"),
        ChipsF("stap", "Stap verlengen/verkorten", listOf(5, 10, 15, 30), 15),
    )),
    SBlock("Prijsbron en GX-limieten", "EnergyZero en limieten op de GX", listOf(
        TextF("prijsUrl", "Prijsbron URL ({datum} = dd-mm-jjjj)", ""),
        HeadF("GX-limieten"),
        NumF("gxMaxLaad", "GX plafond laden (W)", "", "Buiten laad-/ontlaadblokken. -1 = geen limiet"),
        NumF("gxMaxOmvormer", "GX plafond omvormer (W)", "", "Buiten laad-/ontlaadblokken. -1 = geen limiet"),
        NumF("gxMaxTerug", "Max teruglevering (W)", "", "-1 = geen limiet, leeg = niet wijzigen"),
    )),
)

private fun settingKey(f: SField): String? = when (f) { is NumF -> f.key; is TextF -> f.key; is ChipsF -> f.key; is SwitchF -> f.key; else -> null }
private fun settingDefault(f: SField): String = when (f) { is NumF -> f.def; is TextF -> if (f.secret) "" else f.def; is ChipsF -> f.def.toString(); is SwitchF -> f.def.toString(); else -> "" }

private fun settingText(v: Any?): String? = when (v) {
    null -> null
    is Number -> if (v.toDouble() % 1.0 == 0.0) v.toLong().toString() else v.toString()
    else -> v.toString()
}

@Composable
private fun RessSettingsTab(app: VictronApp, data: RessData, link: RessLink, isAdmin: Boolean) {
    if (!isAdmin) {
        RScroll { NoData("De RESS-instellingen zijn alleen voor een admin."); LockAndBuild(app) }
        return
    }
    var quick by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(app.openSection?.takeIf { it == LOGBOOK }) }
    if (quick) { QuickSetupScreen(app, data.settings, link == RessLink.LIVE) { quick = false }; return }
    LaunchedEffect(app.openSection) { app.openSection?.takeIf { it == LOGBOOK }?.let { open = it; app.openSection = null } }
    val scroll = rememberScrollState()
    val positions = remember { mutableMapOf<String, Float>() }
    LaunchedEffect(open) {
        val t = open ?: return@LaunchedEffect
        delay(320)
        positions[t]?.let { scroll.animateScrollTo(it.toInt()) }
    }
    val devices by app.ress.devices.data.collectAsState()
    val vrmFetch = app.ress.stats.collectAsState().value.vrmFetch
    val acc = Accordion(open, { t -> open = if (open == t) null else t }, positions, ressBlocks.associate { it.title to it.sub } + (NEXT_FORMULAS to "Nieuwe tarieven vooraf invullen") + (REPAIR to "Statistieken opnieuw berekenen") + (WEEKLY to "Cellen gelijk trekken, voorkeursdag") + (SOLAR to "Systeemrendement") + (DEVICES to devices?.summary.orEmpty()) + (LOGBOOK to "Wat RESS plande en deed, per dag") + (INVERTERS to if (com.victronapp.victron.Layout.known(data.settings)) "Type, zekeringen en accu's, Snel instellen" else "Gekozen op het dashboard") + (LAYOUT to layoutSummary(data.settings)) + (if (vrmFetch != null) mapOf(VRM to "Site-id, token en laatst opgehaald") else emptyMap()))
    androidx.compose.runtime.CompositionLocalProvider(LocalAccordion provides acc) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LinkNote(link)
            val received by app.ress.settingsReceived.collectAsState(false)
            val ready = link == RessLink.LIVE && received
            val waiting = link == RessLink.LIVE && !received
            // Zonder gegevens geen velden: anders staan er standaardwaarden in die niet van deze Cerbo zijn
            if (data.settings.isEmpty()) { NoData("Nog geen instellingen ontvangen van RESS."); LockAndBuild(app); return@Column }
            ressBlocks.forEach { b -> SectionCard(b.title) { ControlLock { SettingsBlock(app, b, data.settings, ready, waiting) } }
                // Vanaf RESS build 74 en 75
                if (b.title == TARIFFS) {
                    com.victronapp.victron.NextFormulas.of(data.settings)?.let { n -> SectionCard(NEXT_FORMULAS) { ControlLock { NextFormulasBlock(app, n, data.settings, ready) } } }
                    com.victronapp.victron.PriceRepair.of(data.settings)?.let { h -> SectionCard(REPAIR) { ControlLock { PriceRepairBlock(app, h, ready) } } }
                }
                if (b.title == BATTERY) com.victronapp.victron.WeeklyFull.of(data.settings)?.let { w -> SectionCard(WEEKLY) { ControlLock { WeeklyFullBlock(app, w, ready) } } }
            }
            // Vanaf RESS build 70
            com.victronapp.victron.SolarEfficiency.of(data.settings)?.let { e -> SectionCard(SOLAR) { ControlLock { SolarBlock(app, e, ready, waiting) } } }
            // Vanaf RESS build 74, alleen met een SD-kaart in de Cerbo
            if (data.status?.card?.log != null) SectionCard(LOGBOOK) { LogbookBlock(app, data.status.card) }
            if ("omvormers" in data.settings) SectionCard(INVERTERS) {
                val rows = com.victronapp.victron.inverterChoices(data.settings)
                // Vanaf RESS build 82 kan het in de app
                if (com.victronapp.victron.Layout.known(data.settings)) ControlLock { InverterBlock(rows) { quick = true } } else InverterBlock(rows)
            }
            if (com.victronapp.victron.Layout.known(data.settings)) SectionCard(LAYOUT) { ControlLock { LayoutBlock(app, data.settings, link == RessLink.LIVE) } }
            // Vanaf RESS build 78; deze pagina is er alleen voor een beheerder
            devices?.let { d -> SectionCard(DEVICES) { DevicesBlock(app, d, link == RessLink.LIVE, com.victronapp.victron.Layout.known(data.settings)) } }
            Text(
                "Instellingen worden op de Cerbo opgeslagen (Node-RED)", style = ts(12.sp, color = VC.Muted),
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
            LockAndBuild(app)
            Spacer(Modifier.height(if (open != null) 560.dp else 16.dp))
        }
    }
}

@Composable
private fun WaitForSettings() = Text("Instellingen ophalen van de Cerbo. Opslaan kan zodra ze binnen zijn.", style = ts(12.sp, 16.sp, color = VC.Sun))



/** Systeemrendement van de zonnepanelen: zelf invullen of RESS elke nacht laten bijstellen. */
@Composable
fun SolarBlock(app: VictronApp, e: com.victronapp.victron.SolarEfficiency, live: Boolean, waiting: Boolean = false) {
    val scope = rememberCoroutineScope()
    var text by remember(e.percent) { mutableStateOf(e.percent.toString()) }
    var auto by remember(e.auto) { mutableStateOf(e.auto) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            text, { v -> if (v.length <= 3 && v.all { it.isDigit() }) { text = v; result = null } }, label = { Text("Systeemrendement (%)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = { Text("Welk deel van de zon je panelen omzetten in stroom (50 tot 100)") },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Automatisch bijstellen", Modifier.weight(1f), style = ts(15.sp, 19.sp))
            Switch(auto, { auto = it; result = null }, colors = SwitchDefaults.colors(checkedTrackColor = VC.Blue))
        }
        Text(e.explain, style = ts(12.sp, 16.sp, color = VC.Muted))
        if (waiting) WaitForSettings()
        PillButton(
            if (busy) "Bezig…" else "Opslaan", enabled = live && !busy, modifier = Modifier.padding(top = 6.dp),
            onClick = {
                val p = text.toIntOrNull()
                val percent = p?.takeIf { it != e.percent }; val change = auto.takeIf { it != e.auto }
                if (p == null || p !in com.victronapp.victron.SolarEfficiency.RANGE) result = "Vul een getal in van 50 tot en met 100." to false
                else if (percent == null && change == null) result = "Er is niets gewijzigd." to true
                else {
                    busy = true; result = null
                    scope.launch {
                        val error = app.ress.saveEfficiency(percent, change).error
                        busy = false
                        result = (error ?: "Opgeslagen op de Cerbo.") to (error == null)
                    }
                }
            },
        )
        result?.let { (t, ok) -> Text(t, style = ts(13.sp, 18.sp, color = if (ok) VC.Green else RedSoft)) }
    }
}

/** De omvormers en de aansluiting. Zonder [onSetup] (RESS vóór build 82) alleen om te bekijken. */
@Composable
fun InverterBlock(rows: List<Pair<String, String>>, onSetup: (() -> Unit)? = null) = Column {
    rows.forEach { (l, v) -> RRow(l, v, pad = 5.dp) }
    if (onSetup != null) {
        PillButton("Snel instellen", onSetup, Modifier.padding(top = 12.dp))
        Text("Kies je omvormers, zekeringen en accu's. RESS rekent de vermogens uit.", style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 8.dp))
    } else Text(
        if (rows.isEmpty()) "Er zijn nog geen omvormers gekozen. Dat doe je op het dashboard: Instellingen, kolom 1, Snel instellen."
        else "Wijzigen doe je op het dashboard: Instellingen, kolom 1, Snel instellen.",
        style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 6.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsBlock(app: VictronApp, b: SBlock, settings: Map<String, Any?>, live: Boolean, waiting: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shown = b.fields.filterNot { f -> if (f is NoteF) f.need != null && f.need !in settings else settingKey(f)?.let { it in optional && it !in settings } ?: false }
    val fields = shown.flatMap { if (it is PairF) listOf(it.left, it.right) else listOf(it) }
    // Opnieuw invullen alleen als er in dit blok iets wijzigt: elk ander bericht van RESS laat staan wat je aan het typen bent
    val values = remember(fields.map { f -> settingKey(f)?.let { settings[it] } }) {
        mutableStateMapOf<String, String>().apply {
            fields.forEach { f ->
                when (f) {
                    is NumF -> put(f.key, settingText(settings[f.key]) ?: f.def)
                    is TextF -> put(f.key, if (f.secret) "" else settingText(settings[f.key]) ?: f.def)
                    is ChipsF -> put(f.key, settingText(settings[f.key]) ?: f.def.toString())
                    is SwitchF -> put(f.key, ((settings[f.key] as? Boolean) ?: f.def).toString())
                    else -> {}
                }
            }
        }
    }
    var busy by remember { mutableStateOf(false) }
    // Uitkomst van opslaan: tekst en of het gelukt is
    var result by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable
        fun Field(f: SField, mod: Modifier) {
            when (f) {
                is PairF -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(f.left, Modifier.weight(1f)); Field(f.right, Modifier.weight(1f))
                }
                is MeasuredF -> (settings[f.key] as? Number)?.takeIf { values[f.auto] == "false" }?.let {
                    Text("${f.label}: ${settingText(it)?.replace('.', ',')} ${f.unit}", style = ts(13.sp, 18.sp, color = VC.Muted))
                }
                is NoteF -> Text(f.text, style = ts(12.sp, 16.sp, color = VC.Muted))
                is CalcF -> {
                    val (txt, red) = calcValue(f.id, values, settings)
                    OutlinedTextField(
                        txt, {}, readOnly = true, label = { Text(f.label) }, singleLine = true, modifier = mod,
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = VC.Muted.copy(alpha = 0.35f), focusedBorderColor = VC.Muted.copy(alpha = 0.35f),
                            unfocusedTextColor = if (red) VC.Red else VC.Muted, focusedTextColor = if (red) VC.Red else VC.Muted,
                        ),
                    )
                }
                is HeadF -> Text(f.label, style = ts(13.sp, weight = FontWeight.SemiBold, color = VC.Muted), modifier = Modifier.padding(top = 6.dp))
                is InfoF -> Text(
                    "Tijdzone (automatisch uit de locatie): ${settings["tijdzone"] ?: "Europe/Amsterdam"}",
                    style = ts(12.sp, 16.sp, color = VC.Muted),
                )
                is NumF -> OutlinedTextField(
                    values[f.key] ?: "", { v -> if (v.all { it.isDigit() || it == '.' || it == '-' || it == ',' }) values[f.key] = v.replace(',', '.') },
                    label = { Text(f.label) }, singleLine = true, modifier = mod,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = f.wrong(values[f.key]), supportingText = if (f.wrong(values[f.key])) { { Text("Van ${f.range?.first} tot en met ${f.range?.last}") } } else f.hint?.let { { Text(it) } },
                )
                is TextF -> OutlinedTextField(
                    values[f.key] ?: "", { values[f.key] = it }, label = { Text(f.label) }, singleLine = true, modifier = mod,
                    visualTransformation = if (f.secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                    placeholder = if (f.secret) settingText(settings[f.key])?.takeLast(4)?.let { { Text("••••$it") } } else null,
                    supportingText = f.hint?.let { { Text(it) } },
                )
                is ChipsF -> {
                    Text(f.label, style = ts(13.sp, color = VC.Muted), modifier = Modifier.padding(top = 4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        f.options.forEach { o ->
                            FilterChip(values[f.key] == o.toString(), { values[f.key] = o.toString() }, label = { Text("$o min") })
                        }
                    }
                }
                is SwitchF -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(f.label, Modifier.weight(1f), style = ts(15.sp, 19.sp))
                    Switch(values[f.key] == "true", { values[f.key] = it.toString() }, colors = SwitchDefaults.colors(checkedTrackColor = VC.Blue))
                }
                is ActionF -> TextButton(enabled = !busy, onClick = {
                    when (f.id) {
                        "formules" -> {
                            fun d(k: String, def: Double) = values[k]?.toDoubleOrNull() ?: def
                            // De verkoop hangt af van de datum: tot en met 2026 met btw en energiebelasting, daarna de kale prijs
                            val day = LocalDate.now(rZone)
                            val p = com.victronapp.victron.Formulas.build(day, d("btw", 21.0), d("energiebelasting", com.victronapp.victron.Formulas.TAX_2026), d("inkoopOpslag", 0.02), d("terugOpslag", 0.02), d("zonFactor", 1.1))
                            values["energiebelasting"] = p.tax.toBigDecimal().stripTrailingZeros().toPlainString()
                            values["formuleInkoop"] = p.buy; values["formuleVerkoop"] = p.sell; values["formuleVerkoopZon"] = p.sellSun
                            result = p.explain(day) + " Sla het op als het klopt." to true
                        }
                        "gps" -> {
                            val addr = values["adres"].orEmpty()
                            if (addr.isBlank()) { Toast.makeText(context, "Vul eerst een adres in", Toast.LENGTH_SHORT).show(); return@TextButton }
                            busy = true
                            scope.launch {
                                val r = withContext(Dispatchers.IO) {
                                    runCatching {
                                        @Suppress("DEPRECATION")
                                        android.location.Geocoder(context, rNl).getFromLocationName(addr, 1)?.firstOrNull()
                                    }.getOrNull()
                                }
                                busy = false
                                if (r == null) Toast.makeText(context, "Adres niet gevonden", Toast.LENGTH_SHORT).show()
                                else { values["lat"] = "%.4f".format(Locale.US, r.latitude); values["lon"] = "%.4f".format(Locale.US, r.longitude) }
                            }
                        }
                    }
                }) { Text(f.label) }
            }
        }
        shown.forEach {
            Field(it, Modifier.fillMaxWidth())
            if (it is NumF && it.key == BONUS_MAX) app.ress.data.collectAsState().value.status?.bonusMax?.let { b -> Text(b.explain, style = ts(12.sp, 16.sp, color = VC.Muted)) }
            if (it is NoteF && b.title == VRM) app.ress.stats.collectAsState().value.vrmFetch?.let { v -> VrmFetchTile(v) }
        }
        if (waiting) WaitForSettings()
        PillButton(
            if (busy) "Bezig…" else "Opslaan",
            enabled = live && !busy,
            onClick = {
                fields.filterIsInstance<NumF>().firstOrNull { it.wrong(values[it.key]) }?.let { f ->
                    result = "${f.label.substringBefore(" (")}: vul een getal in van ${f.range?.first} tot en met ${f.range?.last}." to false
                    return@PillButton
                }
                val out = JSONObject()
                // Een veld dat RESS niet stuurde en dat niet is aangepast gaat niet mee: anders bewaart de Cerbo een standaardwaarde van de app
                fields.filterNot { f -> settingKey(f)?.let { it !in settings && values[it] == settingDefault(f) } ?: true }.forEach { f ->
                    when (f) {
                        is NumF -> values[f.key]?.takeIf { f.key != NIGHT || it.isNotBlank() && it != settingText(settings[NIGHT]) }?.let { v -> out.put(f.key, if (v.isBlank()) JSONObject.NULL else v.toDoubleOrNull() ?: v) }
                        is TextF -> values[f.key]?.let { v -> if (!(f.secret && v.isBlank())) out.put(f.key, v) }
                        is ChipsF -> values[f.key]?.toIntOrNull()?.let { out.put(f.key, it) }
                        is SwitchF -> out.put(f.key, values[f.key] == "true")
                        else -> {}
                    }
                }
                busy = true; result = null
                scope.launch {
                    val error = app.ress.saveSettings(b.title, out).error
                    busy = false
                    result = (error ?: "Opgeslagen op de Cerbo.") to (error == null)
                }
            },
            modifier = Modifier.padding(top = 6.dp),
        )
        result?.let { (text, ok) -> Text(text, style = ts(13.sp, 18.sp, color = if (ok) VC.Green else RedSoft)) }
    }
}

/** Wanneer RESS voor het laatst geschiedenis uit VRM haalde, en welke dagen. */
@Composable
private fun VrmFetchTile(v: com.victronapp.victron.VrmFetch) = Column(Modifier.fillMaxWidth().background(VC.Bg, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
    val day = DateTimeFormatter.ofPattern("dd-MM-yyyy")
    Text("Geschiedenis uit VRM", style = ts(14.sp, 18.sp, FontWeight.SemiBold), modifier = Modifier.padding(bottom = 4.dp))
    RRow("Laatst opgehaald", Instant.ofEpochMilli(v.at).atZone(rZone).format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm")), divider = false, pad = 3.dp)
    RRow("Aantal dagen", if (v.chosen > 0) "${v.days} van de ${v.chosen}" else "${v.days}", divider = false, pad = 3.dp)
    if (v.from != null && v.to != null) RRow("Periode", "${v.from.format(day)} t/m ${v.to.format(day)}", divider = false, pad = 3.dp)
    if (v.days < v.chosen) Text("Dagen met volledige eigen metingen slaat RESS over.", style = ts(12.sp, 16.sp, color = VC.Muted), modifier = Modifier.padding(top = 4.dp))
}

// Rekenvelden zoals op het dashboard (Instellingen > 1 en 4). Geeft tekst en "rood".
private fun calcValue(id: String, values: Map<String, String>, settings: Map<String, Any?>): Pair<String, Boolean> {
    fun nl(x: Double) = "%.2f".format(Locale.US, x).replace('.', ',')
    fun num(v: Any?) = (v as? Number)?.toDouble() ?: v?.toString()?.replace(',', '.')?.toDoubleOrNull()
    val kw = num(values["aansluitlimietNet"])
    val nacht = num(values[NIGHT]) ?: num(settings[NIGHT])
    return when (id) {
        "ampere" -> (kw?.let { nl(it * 1000 / (230 * 3)) } ?: "-") to false
        "lpmax" -> {
            val ln = num(values["ladenNacht"]) ?: num(settings["ladenNacht"]) ?: 0.0
            val lp = com.victronapp.victron.evMaxKw(settings, kw, ln, nacht)
            (lp?.let { nl(it) } ?: "-") to (lp != null && lp < 4.14)
        }
        "cvl" -> (num(settings["cvlBulk"])?.takeIf { it > 0 }?.let { nl(it) } ?: "-") to false
        else -> "-" to false
    }
}
