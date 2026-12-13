package com.lifora.app

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lifora.core.designsystem.component.LiforaBackground
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.model.ThemeMode
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.rememberAppFormatter
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { viewModel.uiState.value is MainUiState.Loading }
        if (savedInstanceState == null) SharedIntake.accept(intent)

        // Hide content from the app switcher and screenshots when the user wants that.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiState.collect { state ->
                    val secure = (state as? MainUiState.Ready)?.settings?.secureScreen ?: true
                    if (secure) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
            }
        }

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val ready = state as? MainUiState.Ready ?: return@setContent
            val settings = ready.settings
            androidx.compose.runtime.LaunchedEffect(ready.locked, settings.onboardingDone) { askNotificationsOnce(ready) }
            val dark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose {}
            }
            LiforaTheme(darkTheme = dark, dynamicColor = settings.dynamicColor, reduceMotion = settings.reduceMotion) {
                CompositionLocalProvider(LocalAppFormatter provides rememberAppFormatter(settings)) {
                  LiforaBackground {
                    LiforaApp(
                        showWelcome = !settings.onboardingDone,
                        locked = ready.locked,
                    )
                    if (!ready.locked) {
                        CrashReportDialog()
                    }
                  }
                }
            }
        }
    }

    private val notifyPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}

    /**
     * Android 13+ shows nothing until the user allows notifications: ask once, after the welcome screens and when
     * unlocked. Later, Settings → Notifications shows the status and an Allow button.
     */
    private fun askNotificationsOnce(ready: MainUiState.Ready) {
        if (android.os.Build.VERSION.SDK_INT < 33 || ready.locked || !ready.settings.onboardingDone) return
        val p = getSharedPreferences("notify_center", MODE_PRIVATE)
        if (p.getBoolean("asked_post", false)) return
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) return
        p.edit().putBoolean("asked_post", true).apply()
        notifyPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android lets an app read the clipboard only while it has focus.
        if (hasFocus) {
            // A new copy from another app goes into the clipboard history (or Lifora asks, in "ask first" mode).
            com.lifora.core.data.capture.ClipboardHub.captureIfNew(this)
            SharedIntake.checkClipboard(this)
        }
    }

    /** Leaving Lifora while a video plays: it goes on in a small picture-in-picture window. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (com.lifora.feature.inbox.player.PlayerHost.wantsPip()) {
            runCatching { enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build()) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.lifora.feature.inbox.player.PlayerHost.inPip.value = isInPictureInPictureMode
        // Closing the picture-in-picture window stops a site's player too.
        if (!isInPictureInPictureMode && lifecycle.currentState < Lifecycle.State.STARTED) com.lifora.feature.inbox.player.PlayerHost.onHidden()
    }

    override fun onStart() {
        super.onStart()
        com.lifora.feature.inbox.player.PlayerHost.onShown()
    }

    override fun onStop() {
        super.onStop()
        // A site's player (YouTube…) does not play with Lifora hidden; picture-in-picture keeps it.
        if (!isInPictureInPictureMode) com.lifora.feature.inbox.player.PlayerHost.onHidden()
        // Copies made after this moment come from other apps (offer them); earlier ones were made in Lifora.
        com.lifora.core.data.capture.ClipOffer.leftApp(this)
        // Keep the home-screen "Today" widget in step with what was just added.
        com.lifora.app.widget.TodayWidget.refresh(this)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        SharedIntake.accept(intent)
    }

    private companion object {
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
