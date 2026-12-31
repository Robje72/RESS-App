package com.victronapp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.victronapp.R

/**
 * Startschermen: eerst het bedrijfslogo (RoboSoftNL) 2 s vast, niet over te slaan; daarna het app-logo (RESS).
 * Na 1 s verschijnt "Tik om verder te gaan" en brengt een tik je naar het inlogscherm.
 */
@Composable
fun LogoScreen(onContinue: () -> Unit) {
    var step by remember { mutableIntStateOf(0) } // 0 bedrijfslogo, 1 app-logo, 2 app-logo + verder
    LaunchedEffect(Unit) { delay(2000); step = 1; delay(1000); step = 2 }
    // Achtergrond gelijk aan die van het logo: bedrijfslogo lichtgrijs, app-logo wit.
    val bg = if (step == 0) Color(0xFFEEF2F5) else Color.White
    Box(
        Modifier.fillMaxSize().background(bg)
            .clickable(enabled = step == 2, interactionSource = remember { MutableInteractionSource() }, indication = null) { onContinue() },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(step == 0, animationSpec = tween(400), label = "logo") { company ->
            Image(
                painterResource(if (company) R.drawable.robosoft_logo else R.drawable.ress_logo),
                contentDescription = if (company) "RoboSoftNL" else "RESS",
                contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        if (step == 2) Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 32.dp)) {
            Text("Tik om verder te gaan", fontSize = 14.sp, color = Color(0xFF5A6675), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}
