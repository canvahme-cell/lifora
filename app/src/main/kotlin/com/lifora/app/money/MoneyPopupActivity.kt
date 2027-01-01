package com.lifora.app.money

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import com.lifora.app.MainActivity
import com.lifora.app.R
import com.lifora.app.widget.QUICK_ACTION
import com.lifora.core.data.capture.MoneyCapture
import com.lifora.core.data.capture.MoneyReconciler
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.model.ThemeMode
import com.lifora.core.model.finance.MoneyMessage
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.rememberAppFormatter
import dagger.hilt.android.EntryPointAccessors

/** Launches the on-screen capture pop-up when "Display over other apps" is granted; otherwise the caller falls back to a notification. */
object MoneyPopup {
    /**
     * Tells of money that was just read. New: the pop-up, or a heads-up notification where it may not open. Perhaps the
     * same as one before: only a silent notification, never the pop-up again. The same: nothing.
     */
    fun announce(context: Context, m: MoneyMessage, r: MoneyReconciler.Result?) {
        val id = r?.inboxId ?: return
        if (r.merged || !r.flagged && show(context, id)) return
        val amount = java.math.BigDecimal.valueOf(m.amountMinor).movePointLeft(2).stripTrailingZeros().toPlainString()
        val title = context.getString(if (m.incoming) R.string.a11y_money_in else R.string.a11y_money_out, if (m.provider == com.lifora.core.model.finance.AccountType.OTHER) m.payee else m.provider.name.lowercase().replaceFirstChar { it.uppercase() }, amount)
        MoneyNotify.post(context, id, title, context.getString(if (r.flagged) R.string.money_popup_dup else R.string.a11y_money_text), quiet = r.flagged)
    }

    fun show(context: Context, inboxId: String): Boolean {
        if (!MoneyCapture.isPopupEnabled(context) || !Settings.canDrawOverlays(context)) return false
        return runCatching {
            context.startActivity(
                Intent(context, MoneyPopupActivity::class.java)
                    .putExtra("inboxId", inboxId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            )
        }.isSuccess
    }
}

/**
 * A card that appears over whatever is on screen the moment money is captured: what it was, from where to where, and one
 * button to add it to Finance, without opening the Inbox. Shown only when the person has allowed "Display over other apps"
 * (which also lets it launch from the background). Money caught while it is open waits behind it.
 */
class MoneyPopupActivity : ComponentActivity() {
    /** Inbox ids to show, one after the other. */
    private val waiting = mutableStateListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getStringArrayList("waiting")?.let(waiting::addAll) ?: take(intent)
        if (waiting.isEmpty()) { finish(); return }
        // Show over the lock screen and wake the screen when money arrives while locked.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) { setShowWhenLocked(true); setTurnScreenOn(true) }
        // Never dismiss on an outside tap: it stays until the person takes an action or chooses "Later".
        setFinishOnTouchOutside(false)
        val entry = EntryPointAccessors.fromApplication(applicationContext, MoneyCaptureEntry::class.java)
        setContent {
            val settings by remember { entry.settings().settings }.collectAsState(initial = null)
            val s = settings ?: return@setContent
            val dark = when (s.themeMode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
            LiforaTheme(darkTheme = dark, dynamicColor = s.dynamicColor, reduceMotion = s.reduceMotion) {
                CompositionLocalProvider(LocalAppFormatter provides rememberAppFormatter(s)) {
                    val id = waiting.firstOrNull() ?: return@CompositionLocalProvider
                    // Back goes to the notification (Later), it does not silently drop the capture.
                    val later = { title: String -> MoneyNotify.post(this, id, title, getString(R.string.a11y_money_text)); next(id) }
                    key(id) {
                        MoneyPopupCard(
                            inboxId = id, entry = entry, more = waiting.size - 1,
                            onOpenInbox = ::openInbox,
                            onDone = { MoneyNotify.cancel(this, id); next(id) },
                            onLater = later,
                        )
                    }
                    BackHandler { later(getString(R.string.money_popup_title)) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("waiting", ArrayList(waiting))
    }

    private fun take(i: Intent?) {
        i?.getStringExtra("inboxId")?.takeIf { it.isNotBlank() && it !in waiting }?.let(waiting::add)
    }

    private fun next(done: String) {
        waiting.remove(done)
        if (waiting.isEmpty()) finish()
    }

    private fun openInbox() {
        waiting.forEach { MoneyNotify.cancel(this, it) }
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).setAction(QUICK_ACTION)
                    .setData(Uri.parse("lifora://quick/inbox")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        finish()
    }
}
