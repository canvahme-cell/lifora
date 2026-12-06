package com.lifora.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.data.lock.AppLockManager
import com.lifora.core.data.lock.LockState
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.rememberAppFormatter
import com.lifora.feature.inbox.FloatingCapture
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The floating capture over other apps: text selection menu ("Add to Lifora"), Share, the Quick Settings tile and the
 * widget's note button. Lifora itself does not open; the user returns to where they were.
 */
@AndroidEntryPoint
class QuickCaptureActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var lock: AppLockManager

    /** Text copied in another app a moment ago, put into an empty sheet (ক). */
    private val pasted = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    private var openedEmpty = false
    private var checkedClip = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android lets an app read the clipboard only while it has focus, so this waits for it.
        if (hasFocus && openedEmpty && !checkedClip) {
            checkedClip = true
            pasted.value = com.lifora.core.data.capture.ClipOffer.recentForSheet(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        val initial = textFrom(intent)
        openedEmpty = initial.isEmpty()
        setContent {
            val clip by pasted.collectAsStateWithLifecycle()
            val s by settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val lockState by lock.state.collectAsStateWithLifecycle()
            val userSettings = s ?: return@setContent
            val dark = when (userSettings.themeMode) {
                com.lifora.core.model.ThemeMode.SYSTEM -> isSystemInDarkTheme()
                com.lifora.core.model.ThemeMode.LIGHT -> false
                com.lifora.core.model.ThemeMode.DARK -> true
            }
            LiforaTheme(darkTheme = dark, dynamicColor = userSettings.dynamicColor, reduceMotion = userSettings.reduceMotion) {
                CompositionLocalProvider(LocalAppFormatter provides rememberAppFormatter(userSettings)) {
                    FloatingCapture(
                        initialText = initial,
                        pastedText = clip,
                        // Filing straight into money or tasks needs the app unlocked; the Inbox does not.
                        canAddNow = lockState == LockState.UNLOCKED,
                        onOpenApp = {
                            startActivity(
                                Intent(this, MainActivity::class.java).setAction(com.lifora.app.widget.QUICK_ACTION)
                                    .setData(android.net.Uri.parse("lifora://quick/inbox")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                            finish()
                        },
                        onDone = { finish() },
                        onOpenLinks = {
                            startActivity(
                                Intent(this, MainActivity::class.java).setAction(com.lifora.app.widget.QUICK_ACTION)
                                    .setData(android.net.Uri.parse("lifora://quick/links")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                            finish()
                        },
                    )
                }
            }
        }
    }

    private fun textFrom(i: Intent?): String = when (i?.action) {
        Intent.ACTION_PROCESS_TEXT -> i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty()
        Intent.ACTION_SEND -> listOfNotNull(i.getStringExtra(Intent.EXTRA_SUBJECT), i.getStringExtra(Intent.EXTRA_TEXT)).filter { it.isNotBlank() }.distinct().joinToString("\n")
        else -> ""
    }.trim().take(5000)
}
