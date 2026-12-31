package com.victronapp.ui

import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.VictronApp
import com.victronapp.ui.theme.VC
import com.victronapp.victron.JkBms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlin.math.abs
import kotlin.math.roundToInt

// Kleuren van de JK-app, zoals op de pagina JK-BMS van het RESS-dashboard.
private val JkGreen = Color(0xFF33E46A)
private val JkRed = Color(0xFFFF5252)
private val JkOrange = Color(0xFFFB8C00)
private val JkGrey = Color(0xFF9AA4AD)
private val JkLabel = Color(0xFFBBBBBB)
private val JkLine = Color(0xFF1F2A30)

private val JK_PAGES = listOf("JK-BMS", "Accugezondheid")

private data class JkRow(val label: String, val value: String, val color: Color = JkGreen)

/** Tabblad JK-BMS (ESS): alles wat de Cerbo van de accu doorgeeft (alleen kijken) en, als RESS die stuurt, Accugezondheid. */
@Composable
fun JkBmsScreen(app: VictronApp, isAdmin: Boolean) {
    val healthData by app.ress.health.data.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = System.currentTimeMillis() } }
    val health = app.ress.health.current(healthData, now)
    // RESS uit of nog niet ingesteld: in plaats van oude gegevens staat er bij Accugezondheid waarom die er niet zijn
    val off = rememberRessOff(app)?.takeIf { healthData != null }
    val hasHealth = health != null || off != null
    var page by rememberSaveable { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(app.openHealth) { app.openHealth?.let { page = if (it) 1 else 0; app.openHealth = null } }
    androidx.compose.runtime.LaunchedEffect(hasHealth && page == 1) { app.healthOpen = hasHealth && page == 1 }
    if (hasHealth && page == 1) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PeriodPills(JK_PAGES, 1) { page = it }
            if (off != null) RessOffCard(off, isAdmin, listOf("De accugezondheid en de leersessies komen terug ${off.until}. De gegevens van de accu zelf staan bij JK-BMS."), ressReceived(app), who = false)
            else if (health != null) HealthPage(app, health, isAdmin)
        }
        return
    }
    // Alleen opnieuw tekenen als er iets aan de accu verandert (de Cerbo stuurt honderden andere waarden).
    val battery by remember {
        app.connection.values.map { v -> v.filterKeys { it.startsWith("battery/") } }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }.collectAsState(null)
    val values = battery ?: return
    val b = remember(values) { JkBms.from(values) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (hasHealth) PeriodPills(JK_PAGES, 0) { page = it }
        if (b == null) {
            Column(Modifier.fillMaxWidth().padding(top = 120.dp, start = 16.dp, end = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Geen accu gevonden. Staat de JK BMS in de apparatenlijst van de Cerbo?",
                    style = ts(14.sp, 20.sp, color = JkLabel), textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedButton(onClick = { app.connection.reconnect() }, modifier = Modifier.fillMaxWidth()) { Text("Opnieuw proberen") }
            }
            return@Column
        }
        Overview(b)
        JkCard("Cellen en limieten", limits(b))
        JkCard("Laadsturing en status", control(b, fullVoltage(app, b)))
        if (b.cells.isNotEmpty()) Cells(b)
        if (b.alarms.isNotEmpty()) Alarms(b)
        val history = history(b)
        val device = device(b)
        if (history.isNotEmpty() || device.isNotEmpty()) {
            var more by remember { mutableStateOf(false) }
            val short = history.filter { it.label in SHORT_HISTORY }.ifEmpty { history.take(3) }
            JkCard("Historie", short, action = "Meer…") { more = true }
            if (more) AlertDialog(
                onDismissRequest = { more = false },
                confirmButton = { TextButton(onClick = { more = false }) { Text("Sluiten") } },
                title = { Text("Historie en apparaat") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Rows(history)
                        if (history.isNotEmpty() && device.isNotEmpty()) Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(VC.Border))
                        Rows(device)
                    }
                },
                containerColor = VC.Card,
            )
        }
    }
}

/** Laadspanning in bulk of absorptie ("accu vol bij"); in float de laatst gemeten waarde, bewaard op de telefoon. */
@Composable
private fun fullVoltage(app: VictronApp, b: JkBms): Double? {
    val prefs = remember { app.getSharedPreferences("jk_bms", android.content.Context.MODE_PRIVATE) }
    var last by remember { mutableStateOf(prefs.getFloat("cvl_bulk", 0f).toDouble().takeIf { it > 0 }) }
    val live = b.cvl.takeIf { b.cvlIsFull && !app.repo.isDemo }
    LaunchedEffect(live) { if (live != null) { last = live; prefs.edit().putFloat("cvl_bulk", live.toFloat()).apply() } }
    return if (app.repo.isDemo) b.cvl else live ?: last
}

@Composable
private fun Overview(b: JkBms) = JkFrame("Overzicht", b.name) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val soc = b.soc
        Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 9.dp.toPx()
                val tl = Offset(w / 2, w / 2)
                val sz = Size(size.width - w, size.height - w)
                drawArc(Color(0xFF1E2A24), 0f, 360f, false, tl, sz, style = Stroke(w))
                if (soc != null) drawArc(JkGreen, -90f, (soc.coerceIn(0.0, 100.0) * 3.6).toFloat(), false, tl, sz, style = Stroke(w))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(soc?.let { "${it.roundToInt()}%" } ?: "–", style = ts(25.sp, 28.sp, FontWeight.Bold, JkGreen))
                if (b.remaining != null) {
                    Text(num(b.remaining, 1), style = ts(10.sp, 12.sp, color = JkLabel))
                    Text(b.installed?.let { "van ${num(it, 0)} Ah" } ?: "Ah", style = ts(10.sp, 12.sp, color = JkLabel))
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        val rows = listOfNotNull(
            row("Spanning", b.volt, 2, "V"), row("Stroom", b.current, 2, "A"), row("Vermogen", b.power, 0, "W"),
            b.status?.let { JkRow("Status", it) },
            b.timeToGo?.let { s -> JkRow("Resterend", "%d:%02d u".format((s / 3600).toInt(), ((s % 3600) / 60).toInt())) },
            b.cellCount?.let { JkRow("Cellen", "$it") },
        )
        Column(Modifier.weight(1f)) { Rows(rows) }
    }
    val flags = listOf("Charge" to b.chargeAllowed, "Discharge" to b.dischargeAllowed, "Balance" to (b.balancing ?: b.balanceAllowed))
        .mapNotNull { (l, v) -> v?.let { l to it } }
    if (flags.isNotEmpty()) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        flags.forEach { (l, on) ->
            val c = if (on) JkGreen else Color(0xFF888888)
            Text(
                "$l ${if (on) "AAN" else "UIT"}", style = ts(11.sp, 14.sp, color = c), textAlign = TextAlign.Center, maxLines = 1,
                modifier = Modifier.weight(1f).border(1.dp, c, RoundedCornerShape(12.dp)).padding(vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun Cells(b: JkBms) = JkFrame("Cellen (V)") {
    b.cells.chunked(2).forEach { pair ->
        Row(Modifier.padding(vertical = 2.dp)) {
            pair.forEach { c ->
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "%02d".format(c.nr), style = ts(10.sp, 14.sp, color = Color(0xFFCCFFEE)), textAlign = TextAlign.Center,
                        modifier = Modifier.width(24.dp).background(Color(0xFF16495C), RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(8.dp))
                    val color = when { c == b.minCell -> JkRed; c == b.maxCell -> JkGrey; else -> JkGreen }
                    Text(num(c.volt, 3), style = ts(13.sp, 17.sp, color = color))
                    if (c.balancing) Text(" ⇄", style = ts(13.sp, 17.sp, color = JkOrange))
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    Text(
        "Rood = laagste cel, grijs = hoogste cel, ⇄ = cel wordt gebalanceerd.",
        style = ts(11.sp, 14.sp, color = VC.Muted), modifier = Modifier.padding(top = 5.dp),
    )
}

@Composable
private fun Alarms(b: JkBms) = JkFrame("Alarmen") {
    b.alarms.chunked(2).forEachIndexed { i, pair ->
        Row(Modifier.padding(top = if (i == 0) 0.dp else 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            pair.forEach { a ->
                val c = when { a.level == 2 -> VC.Red; a.level == 1 -> JkOrange; else -> JkGreen }
                Column(Modifier.weight(1f).border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text(a.label, style = ts(11.sp, 14.sp, color = JkLabel), maxLines = 1)
                    Text(listOf("OK", "Waarschuwing", "Alarm")[a.level], style = ts(13.sp, 16.sp, color = c))
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

private fun row(label: String, v: Double?, digits: Int, unit: String, color: Color = JkGreen) =
    v?.let { JkRow(label, (num(it, digits) + " " + unit).trim(), color) }

private fun pair(label: String, a: Double?, b: Double?, digits: Int, unit: String) =
    if (a == null && b == null) null else JkRow(label, "${a?.let { num(it, digits) } ?: "-"} / ${b?.let { num(it, digits) } ?: "-"} $unit".trim())

private fun limits(b: JkBms) = listOfNotNull(
    b.maxVolt?.let { JkRow("Hoogste cel", "${num(it, 3)} V" + (b.maxCellName?.let { n -> " ($n)" } ?: "")) },
    b.minVolt?.let { JkRow("Laagste cel", "${num(it, 3)} V" + (b.minCellName?.let { n -> " ($n)" } ?: ""), JkRed) },
    row("Spanningsverschil", b.diff, 3, "V"),
    pair("Hoogste / laagste temp.", b.num("System/MaxCellTemperature"), b.num("System/MinCellTemperature"), 1, "°C"),
    row("Laadspanning (CVL)", b.cvl, 2, "V"),
    row("Laadstroom (CCL)", b.ccl, 0, "A"),
    row("Ontlaadstroom (DCL)", b.dcl, 0, "A"),
    row("Onderspanning", b.num("Info/BatteryLowVoltage"), 2, "V"),
    row("Gezondheid (SoH)", b.num("Soh"), 0, "%"),
)

private fun yes(label: String, v: Boolean?, on: String = "AAN", off: String = "UIT") = v?.let { JkRow(label, if (it) on else off, if (it) JkGreen else JkGrey) }

private fun control(b: JkBms, full: Double?): List<JkRow> {
    val balancing = b.cells.filter { it.balancing }.joinToString(", ") { "${it.nr}" }
    return listOfNotNull(
        b.chargeMode?.let { JkRow("Laadmodus", it) },
        row("Accu vol bij (laatste bulk)", full, 2, "V"),
        b.text("Info/ChargeLimitation")?.let { JkRow("Laden beperkt door", it) },
        b.text("Info/DischargeLimitation")?.let { JkRow("Ontladen beperkt door", it) },
        b.num("History/TimeSinceLastFullCharge")?.let { s ->
            val h = (s / 3600).toInt(); val m = ((s % 3600) / 60).toInt()
            JkRow("Laatst volledig geladen", (if (h > 0) "$h u " else "") + "$m min geleden")
        },
        yes("Laden toegestaan", b.chargeAllowed),
        yes("Ontladen toegestaan", b.dischargeAllowed),
        yes("Balanceren toegestaan", b.balanceAllowed),
        b.balancing?.let { on -> JkRow("Balanceert nu", if (!on) "Nee" else "Ja" + if (balancing.isEmpty()) "" else " (cel $balancing)", if (on) JkOrange else JkGrey) },
        yes("Verwarming", b.heating),
        row("Verwarmingsstroom", b.num("Info/HeatingCurrent"), 1, "A"),
        b.num("System/NrOfModulesOnline")?.let { JkRow("Modules online / offline", "${it.toInt()} / ${b.num("System/NrOfModulesOffline")?.toInt() ?: "-"}") },
        b.num("Connected")?.let { JkRow("Verbonden", if (it == 1.0) "Ja" else "Nee", if (it == 1.0) JkGreen else JkRed) },
    )
}

private val SHORT_HISTORY = setOf("Laadcycli", "Energie geladen / ontladen", "Min. / max. celspanning")

private fun history(b: JkBms): List<JkRow> {
    fun h(k: String) = b.num("History/$k")
    return listOfNotNull(
        row("Laadcycli", h("ChargeCycles"), 0, ""),
        pair("Energie geladen / ontladen", h("ChargedEnergy"), h("DischargedEnergy"), 0, "kWh"),
        pair("Min. / max. celspanning", h("MinimumCellVoltage"), h("MaximumCellVoltage"), 3, "V"),
        pair("Min. / max. spanning", h("MinimumVoltage"), h("MaximumVoltage"), 1, "V"),
        pair("Min. / max. temperatuur", h("MinimumTemperature"), h("MaximumTemperature"), 1, "°C"),
        row("Totaal ontladen", h("TotalAhDrawn")?.let { abs(it) }, 0, "Ah"),
        row("Volledige ontladingen", h("FullDischarges"), 0, ""),
        row("Diepste ontlading", h("DeepestDischarge"), 1, "Ah"),
        row("Laatste ontlading", h("LastDischarge"), 1, "Ah"),
        row("Gemiddelde ontlading", h("AverageDischarge"), 1, "Ah"),
        row("Onderspanningsalarmen", h("LowVoltageAlarms"), 0, ""),
        row("Overspanningsalarmen", h("HighVoltageAlarms"), 0, ""),
    )
}

private fun device(b: JkBms) = listOfNotNull(
    b.text("ProductName")?.let { JkRow("Product", it) },
    b.text("Serial")?.let { JkRow("Serienummer", it) },
    b.text("FirmwareVersion")?.let { JkRow("Firmware", it) },
    b.text("HardwareVersion")?.let { JkRow("Hardware", it) },
    b.text("Mgmt/Connection")?.let { JkRow("Aansluiting", it) },
    row("Nominale capaciteit", b.installed, 0, "Ah"),
    JkRow("Instance", b.instance),
)

@Composable
private fun JkCard(title: String, rows: List<JkRow>, action: String? = null, onAction: () -> Unit = {}) {
    if (rows.isEmpty() && action == null) return
    JkFrame(title, action, if (action != null) onAction else null) { Rows(rows) }
}

@Composable
private fun Rows(rows: List<JkRow>) = rows.forEach { r ->
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(r.label, style = ts(13.sp, 18.sp, color = JkLabel), modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(r.value, style = ts(13.sp, 18.sp, color = r.color), textAlign = TextAlign.End)
    }
}

/** Zwarte kaart met groene stip, zoals in de JK-app; rechts een naam of (met [onSide]) een tikbare tekst. */
@Composable
private fun JkFrame(title: String, side: String? = null, onSide: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Color.Black, RoundedCornerShape(14.dp)).border(1.dp, JkLine, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Row(Modifier.padding(bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(JkGreen, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(title, style = ts(15.sp, 19.sp), modifier = Modifier.weight(1f))
            if (side != null) Text(
                side, style = ts(12.sp, 16.sp, color = if (onSide != null) VC.Blue else VC.Muted), maxLines = 1,
                modifier = if (onSide != null) Modifier.clickable(onClick = onSide).padding(horizontal = 6.dp, vertical = 4.dp) else Modifier,
            )
        }
        content()
    }
}
