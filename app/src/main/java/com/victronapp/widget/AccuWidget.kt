package com.victronapp.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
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
import com.victronapp.VictronApp
import com.victronapp.ui.MainActivity
import com.victronapp.victron.VictronState
import java.util.Locale

/** 2x2-accuwidget zonder labels: lading met mini-balk, vermogen (W), spanning (V) en stroom (A, rood/groen/wit). */
class AccuWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as VictronApp
        val s = VictronState(app.snapshots.load())
        provideContent { GlanceTheme { Content(s) } }
    }

    @Composable
    private fun Content(s: VictronState) {
        val nl = Locale("nl", "NL")
        fun f(v: Double?, d: Int) = v?.let { String.format(nl, "%.${d}f", it) } ?: "-"
        val white = Color.White
        // Stroom: negatief (ontladen) rood, positief (laden) groen, 0 wit.
        val amps = s.batteryCurrent?.let { Math.round(it * 10) / 10.0 }
        val ampColor = when { amps == null || amps == 0.0 -> white; amps < 0 -> Color(0xFFE5534B); else -> Color(0xFF34C759) }
        val open = actionStartActivity<MainActivity>()
        Column(
            modifier = GlanceModifier.fillMaxSize().background(ColorProvider(Color(0xFF14284B))).cornerRadius(22.dp).padding(6.dp).clickable(open),
        ) {
            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                SocTile(GlanceModifier.defaultWeight(), s.soc)
                Spacer(GlanceModifier.width(6.dp))
                Tile(GlanceModifier.defaultWeight(), s.batteryPower?.let { Math.round(it).toString() } ?: "-", "W", white)
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                Tile(GlanceModifier.defaultWeight(), f(s.batteryVoltage, 1), "V", white)
                Spacer(GlanceModifier.width(6.dp))
                Tile(GlanceModifier.defaultWeight(), f(amps, 1), "A", ampColor)
            }
        }
    }

    @Composable
    private fun Tile(modifier: GlanceModifier, value: String, unit: String, color: Color) {
        Box(modifier.fillMaxHeight().background(ColorProvider(Color(0xFF1F3A66))).cornerRadius(14.dp).padding(4.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, style = TextStyle(color = ColorProvider(color), fontSize = 16.sp, fontWeight = FontWeight.Bold))
                Text(unit, style = TextStyle(color = ColorProvider(color), fontSize = 13.sp, fontWeight = FontWeight.Bold))
            }
        }
    }

    /** Lading met een balkje van 10 segmenten: rood, oranje, groen. */
    @Composable
    private fun SocTile(modifier: GlanceModifier, soc: Double?) {
        val filled = soc?.let { Math.round(it / 10).toInt().coerceIn(0, 10) } ?: 0
        Box(modifier.fillMaxHeight().background(ColorProvider(Color(0xFF1F3A66))).cornerRadius(14.dp).padding(4.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(soc?.let { "${Math.round(it)}%" } ?: "-", style = TextStyle(color = ColorProvider(Color.White), fontSize = 16.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.height(3.dp))
                Row {
                    for (i in 0 until 10) {
                        val on = i < filled
                        val c = when {
                            !on -> Color(0xFF1E4A30)
                            i < 2 -> Color(0xFFE5534B)
                            i < 4 -> Color(0xFFF5A623)
                            else -> Color(0xFF34C759)
                        }
                        Box(GlanceModifier.width(5.dp).height(8.dp).background(ColorProvider(c)).cornerRadius(1.dp)) {}
                        if (i < 9) Spacer(GlanceModifier.width(1.dp))
                    }
                }
            }
        }
    }
}

class AccuWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = AccuWidget()
}
