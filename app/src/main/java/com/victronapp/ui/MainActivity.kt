package com.victronapp.ui

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.lifecycleScope
import com.victronapp.VictronApp
import com.victronapp.data.WidgetAction
import com.victronapp.ui.theme.VictronTheme
import com.victronapp.widget.VictronWidget
import com.victronapp.widget.WidgetExecutor
import com.victronapp.widget.widgetMayRun
import com.victronapp.widget.widgetAction
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val app get() = application as VictronApp

    /** Actie vanaf de widget die nog bevestigd moet worden. */
    private var pendingWidgetAction by mutableStateOf<WidgetAction?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        lifecycleScope.launch {
            app.repo.config.collect { applyScreenshotBlock(it.options.blockScreenshots) }
        }
        setContent {
            VictronTheme {
                val session by app.sessions.session.collectAsState()
                val scope = rememberCoroutineScope()

                LaunchedEffect(session) {
                    val demo = session?.demo == true
                    // Direct bij het starten verbinden en gegevens ophalen, al tijdens het logo en het inlogscherm,
                    // zodat alles klaarstaat zodra je bent ingelogd. Vergrendelen verbreekt de verbinding niet meer.
                    if (!demo) { app.connection.start(); app.stats.start() }
                }

                // Bij het starten van de app eerst het bedrijfslogo; een tik gaat naar het inlogscherm.
                var logo by androidx.compose.runtime.remember { mutableStateOf(!app.logoShown) }
                when {
                    logo -> LogoScreen { app.logoShown = true; logo = false }
                    session == null -> LockScreen(app, ::biometric)
                    session?.let { !it.demo && it.account.defaultPin } == true ->
                        MustChangePinScreen(app)
                    else -> {
                        MainScreen(app, ::biometric)
                        // Een knop van de widget hoort niet bij de demo: die wacht tot er is ingelogd
                        pendingWidgetAction?.takeIf { session?.demo != true }?.let { action ->
                            WidgetActionDialog(
                                app = app,
                                action = action,
                                biometric = ::biometric,
                                onDone = { pendingWidgetAction = null },
                                run = {
                                    scope.launch {
                                        val result = WidgetExecutor.run(app, action)
                                        VictronWidget().updateAll(this@MainActivity)
                                        Toast.makeText(
                                            this@MainActivity,
                                            if (result == "ok") "${action.label} uitgevoerd" else result,
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val action = intent?.widgetAction() ?: return
        intent.removeExtra("action")
        if (action == WidgetAction.OPEN_APP) return
        if (app.repo.own.widgetMayRun(action)) pendingWidgetAction = action
    }

    override fun onStart() {
        super.onStart()
        app.sessions.onForeground()
        app.connection.onForeground()
        app.stats.visible = true
        app.ress.openPage.visible.value = true
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean {
        app.sessions.activity()
        return super.dispatchTouchEvent(ev)
    }

    override fun onStop() {
        super.onStop()
        app.sessions.onBackground()
        app.connection.onBackground()
        app.stats.visible = false
        app.ress.openPage.visible.value = false
    }

    private fun applyScreenshotBlock(block: Boolean) {
        if (block) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun biometricAvailable(): Boolean =
        BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /** Toont de prompt voor vingerafdruk of gezicht (Android kiest); null als biometrie niet beschikbaar is. */
    fun biometric(title: String, onSuccess: () -> Unit) {
        if (!biometricAvailable()) {
            Toast.makeText(this, "Geen vingerafdruk of gezicht ingesteld op dit toestel", Toast.LENGTH_LONG).show()
            return
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setNegativeButtonText("Pincode gebruiken")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .build()
        )
    }
}

typealias Biometric = (title: String, onSuccess: () -> Unit) -> Unit
