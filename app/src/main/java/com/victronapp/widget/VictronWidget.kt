package com.victronapp.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.victronapp.VictronApp
import com.victronapp.data.AppConfig
import com.victronapp.data.WidgetAction
import com.victronapp.ui.MainActivity
import com.victronapp.victron.ConnectionManager
import com.victronapp.victron.VictronCommands
import com.victronapp.victron.VictronMqtt
import com.victronapp.victron.VictronState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Welke widget-acties het gekoppelde account mag uitvoeren. Een Gast kan alleen de app openen. */
fun AppConfig.allowedWidgetActions(): List<WidgetAction> {
    val account = accounts.find { it.id == widget.accountId } ?: return emptyList()
    return widget.actions.filter { it == WidgetAction.OPEN_APP || account.role.canControl }
}

/** Mag de widget deze actie uitvoeren (knoppenlijst, of start/stop in de laadpaalweergave)? */
fun AppConfig.widgetMayRun(action: WidgetAction): Boolean {
    if (widget.layout == "charger" && (action == WidgetAction.EV_START || action == WidgetAction.EV_STOP))
        return accounts.find { it.id == widget.accountId }?.role?.canControl == true
    return action in allowedWidgetActions()
}

/** Een actie vraagt eerst om pincode als ze kritiek is of als de admin dat zo instelt. */
fun AppConfig.needsConfirmation(action: WidgetAction) =
    action != WidgetAction.OPEN_APP && (widget.confirmActions || (action.critical && options.confirmCritical))

val ActionKey = ActionParameters.Key<String>("action")

class VictronWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as VictronApp
        val config = app.repo.own
        val state = VictronState(app.snapshots.load())
        val time = app.snapshots.time()
        val actions = config.allowedWidgetActions()
        provideContent {
            GlanceTheme {
                if (config.widget.layout == "charger") ChargerContent(config, state, time)
                else WidgetContent(config, state, time, actions)
            }
        }
    }

    /** 2x2-laadpaalwidget: vier vakjes met start/stop, vermogen, laadtijd en geladen energie. */
    @Composable
    private fun ChargerContent(config: AppConfig, state: VictronState, time: Long) {
        val tileBg = ColorProvider(Color(0xFF1F3A66))
        val charging = state.evStatus == 2
        val action = if (charging) WidgetAction.EV_STOP else WidgetAction.EV_START
        val allowed = config.widgetMayRun(action)
        // Een Gast ziet de status, maar heeft geen knop
        val linked = config.accounts.any { it.id == config.widget.accountId }
        val params = actionParametersOf(ActionKey to action.name)
        val click = when {
            !allowed -> actionStartActivity<MainActivity>()
            config.needsConfirmation(action) -> actionStartActivity<MainActivity>(params)
            else -> actionRunCallback<WidgetActionCallback>(params)
        }
        // Getal en eenheid apart: het getal groot, de eenheid klein eronder.
        val power = state.evPower?.let {
            if (kotlin.math.abs(it) < 5) "0" to "W"
            else if (it >= 1000) "%.1f".format(it / 1000) to "kW"
            else "${it.toInt()}" to "W"
        } ?: ("-" to "kW")
        val duration = state.evChargingTime?.let { "%d:%02d".format((it / 3600).toInt(), ((it % 3600) / 60).toInt()) } ?: "-"
        val energy = state.evEnergy?.let { "%.1f".format(it) } ?: "-"

        val openApp = actionStartActivity<MainActivity>()
        Column(
            modifier = GlanceModifier.fillMaxSize().background(ColorProvider(Color(0xFF14284B))).cornerRadius(22.dp).padding(6.dp),
        ) {
            Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                Tile(
                    GlanceModifier.defaultWeight(),
                    label = if (linked) VictronState.evStatusText(state.evStatus) else "Geen account",
                    value = if (linked && !allowed) "Kijken" else if (charging) "Stop" else "Start",
                    bg = ColorProvider(if (!allowed) Color(0xFF4A5872) else if (charging) Color(0xFFE8590C) else Color(0xFF2F6FD6)),
                    onClick = click,
                )
                Spacer(GlanceModifier.width(6.dp))
                ValueTile(GlanceModifier.defaultWeight(), power.first, power.second, tileBg, openApp)
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                ValueTile(GlanceModifier.defaultWeight(), duration, "uur", tileBg, openApp)
                Spacer(GlanceModifier.width(6.dp))
                ValueTile(GlanceModifier.defaultWeight(), energy, "kWh", tileBg, openApp)
            }
        }
    }

    @Composable
    private fun Tile(modifier: GlanceModifier, label: String, value: String, bg: ColorProvider, onClick: androidx.glance.action.Action) {
        Box(
            modifier = modifier.fillMaxHeight().background(bg).cornerRadius(14.dp).padding(4.dp).clickable(onClick),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, style = TextStyle(color = ColorProvider(Color.White), fontSize = 17.sp, fontWeight = FontWeight.Bold))
                // Status woord voor woord onder elkaar (nooit midden in een woord afbreken), iets kleiner
                Text(label.trim().replace(" ", "\n"), style = TextStyle(color = ColorProvider(Color(0xFFC9D4E5)), fontSize = 10.sp, textAlign = androidx.glance.text.TextAlign.Center))
            }
        }
    }

    /** Waardevakje: getal groot, eenheid klein eronder, geen label. */
    @Composable
    private fun ValueTile(modifier: GlanceModifier, number: String, unit: String, bg: ColorProvider, onClick: androidx.glance.action.Action) {
        Box(
            modifier = modifier.fillMaxHeight().background(bg).cornerRadius(14.dp).padding(4.dp).clickable(onClick),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(number, maxLines = 1, style = TextStyle(color = ColorProvider(Color.White), fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Text(unit, maxLines = 1, style = TextStyle(color = ColorProvider(Color(0xFFC9D4E5)), fontSize = 10.sp))
            }
        }
    }

    @Composable
    private fun WidgetContent(config: AppConfig, state: VictronState, time: Long, actions: List<WidgetAction>) {
        val bg = ColorProvider(Color(0xFF14284B))
        val fg = ColorProvider(Color.White)
        val btn = ColorProvider(Color(0xFF2F6FD6))
        Column(
            modifier = GlanceModifier.fillMaxSize().background(bg).cornerRadius(16.dp).padding(10.dp),
        ) {
            // RESSS-woordmerk met de originele R op een witte ovaal
            Box(GlanceModifier.background(ColorProvider(Color.White)).cornerRadius(10.dp).padding(horizontal = 7.dp, vertical = 3.dp)) {
                androidx.glance.Image(
                    provider = androidx.glance.ImageProvider(com.victronapp.R.drawable.resss_woord), contentDescription = "RESSS",
                    modifier = GlanceModifier.height(14.dp),
                )
            }
            if (config.widget.showStatus) {
                val soc = state.soc?.let { "${it.toInt()}%" } ?: "-"
                val pv = state.pvPower?.let { "${it.toInt()} W" } ?: "-"
                val ev = VictronState.evStatusText(state.evStatus)
                Text("Accu $soc · PV $pv", style = TextStyle(color = fg, fontSize = 12.sp))
                Text("Laadpaal: $ev", style = TextStyle(color = fg, fontSize = 12.sp))
                if (time > 0) {
                    val t = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(time))
                    Text("Bijgewerkt $t", style = TextStyle(color = ColorProvider(Color(0xFFB0BEC5)), fontSize = 10.sp))
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            if (actions.isEmpty()) {
                Text(
                    "Geen knoppen. Stel de widget in via Instellingen → Widget.",
                    style = TextStyle(color = fg, fontSize = 11.sp),
                    modifier = GlanceModifier.clickable(actionStartActivity<MainActivity>()),
                )
            }
            actions.chunked(2).forEach { row ->
                Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    row.forEachIndexed { i, action ->
                        if (i > 0) Spacer(GlanceModifier.width(6.dp))
                        val params = actionParametersOf(ActionKey to action.name)
                        val click = if (action == WidgetAction.OPEN_APP || config.needsConfirmation(action))
                            actionStartActivity<MainActivity>(params)
                        else actionRunCallback<WidgetActionCallback>(params)
                        Box(
                            modifier = GlanceModifier.defaultWeight().height(36.dp).background(btn)
                                .cornerRadius(10.dp).clickable(click),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(action.label, style = TextStyle(color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium))
                        }
                    }
                }
            }
        }
    }
}

class VictronWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VictronWidget()
}

/** Voert een widget-actie uit zonder de app te openen. */
class WidgetActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val name = parameters[ActionKey] ?: return
        val action = runCatching { WidgetAction.valueOf(name) }.getOrNull() ?: return
        val app = context.applicationContext as VictronApp
        val config = app.repo.own
        // Rechten opnieuw controleren: de admin kan ze intussen gewijzigd hebben.
        if (!config.widgetMayRun(action) || config.needsConfirmation(action)) return
        WidgetExecutor.run(app, action)
        VictronWidget().updateAll(context)
        AccuWidget().updateAll(context)
    }
}

object WidgetExecutor {
    /** Maakt een kortstondige verbinding, voert de actie uit en bewaart een verse momentopname. */
    suspend fun run(app: VictronApp, action: WidgetAction): String {
        if (action == WidgetAction.OPEN_APP) return "ok"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val mqtt = VictronMqtt(scope)
        val cfg = app.repo.own.connection
        try {
            var lastError: Throwable? = null
            for (target in ConnectionManager.targets(cfg)) {
                try {
                    mqtt.connect(target, cfg.portalId); lastError = null; break
                } catch (e: Throwable) {
                    lastError = e; runCatching { mqtt.disconnect() }
                }
            }
            if (!mqtt.isConnected()) return "Geen verbinding: ${lastError?.message ?: "niet ingesteld"}"
            // Wachten tot de instanties van laadpaal en inverter bekend zijn.
            var state = VictronState(mqtt.values.value)
            repeat(20) {
                if (state.ev != null && state.vebus != null) return@repeat
                delay(250); state = VictronState(mqtt.values.value)
            }
            // Leersessie van de accu: geen bediening, dan klopt de meting niet
            if (app.ress.learning(status = mqtt.extra.value[com.victronapp.victron.RessStore.STATUS]) != null) return com.victronapp.victron.RessStore.LEARNING
            // RESS staat uit of is nog niet ingesteld: laden begint niet meer, een lopende laadsessie stoppen kan wel
            val command = commandFor(action, state) ?: return "Apparaat niet gevonden"
            val off = app.ress.off(status = mqtt.extra.value[com.victronapp.victron.RessStore.STATUS])
            if (off != null && VictronCommands.startsCharging(command.first, command.second)) return off.refusal
            // Slim laden: RESS bedient de laadpaal, dan schrijft de app er niet zelf naar
            if (off == null && (action == WidgetAction.EV_START || action == WidgetAction.EV_STOP)) {
                val smart = mqtt.extra.value[com.victronapp.victron.SmartStore.TOPIC]?.let { com.victronapp.victron.SmartCharge.parse(it) } ?: app.ress.smart.current()
                // Geen net op de omvormers: laden kan dan alleen uit de accu, en dat vraagt een keuze
                if (action == WidgetAction.EV_START && smart?.gridGone != null) return "Er is geen net. Laden uit de accu kan op de laadpaalpagina."
                if (action == WidgetAction.EV_STOP && smart?.gridGone?.phase != null) return "De auto laadt zonder net. Stop dat op de laadpaalpagina."
                if (smart?.on == true) return "Slim laden staat aan. Bedien de laadpaal op de laadpaalpagina."
            }
            mqtt.write(command.first, command.second)
            delay(1500)
            app.snapshots.save(mqtt.values.value, force = true)
            return "ok"
        } finally {
            mqtt.disconnect()
            scope.cancel()
        }
    }

    fun commandFor(action: WidgetAction, s: VictronState): Pair<String, Any>? = when (action) {
        WidgetAction.EV_START -> s.ev?.let { VictronCommands.evStartStop(it, true) }
        WidgetAction.EV_STOP -> s.ev?.let { VictronCommands.evStartStop(it, false) }
        WidgetAction.EV_MODE_AUTO -> s.ev?.let { VictronCommands.evMode(it, 1) }
        WidgetAction.EV_MODE_MANUAL -> s.ev?.let { VictronCommands.evMode(it, 0) }
        WidgetAction.INVERTER_ON -> s.vebus?.let { VictronCommands.inverterMode(it, 3) }
        WidgetAction.INVERTER_CHARGER_ONLY -> s.vebus?.let { VictronCommands.inverterMode(it, 1) }
        WidgetAction.INVERTER_OFF -> s.vebus?.let { VictronCommands.inverterMode(it, 4) }
        WidgetAction.OPEN_APP -> null
    }
}

/** Ververst de widget ongeveer elk kwartier (het minimum dat Android toestaat). */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as VictronApp
        // Geen widget op het startscherm: niets te verversen. Een gekoppeld account is alleen nodig om te bedienen
        val placed = GlanceAppWidgetManager(applicationContext).let { it.getGlanceIds(VictronWidget::class.java).isNotEmpty() || it.getGlanceIds(AccuWidget::class.java).isNotEmpty() }
        if (!placed) return Result.success()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val mqtt = VictronMqtt(scope)
        val cfg = app.repo.own.connection
        try {
            for (target in ConnectionManager.targets(cfg)) {
                try {
                    mqtt.connect(target, cfg.portalId); break
                } catch (e: Throwable) {
                    runCatching { mqtt.disconnect() }
                }
            }
            if (mqtt.isConnected()) {
                delay(4000)
                app.snapshots.save(mqtt.values.value, force = true)
            }
        } finally {
            mqtt.disconnect()
            scope.cancel()
        }
        VictronWidget().updateAll(applicationContext)
        AccuWidget().updateAll(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("widget-refresh", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

/** Intent-extra waarmee de widget een actie aan de app doorgeeft (na pincode). */
fun Intent.widgetAction(): WidgetAction? =
    getStringExtra("action")?.let { runCatching { WidgetAction.valueOf(it) }.getOrNull() }
