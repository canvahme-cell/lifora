package com.lifora.app.money

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lifora.app.MainActivity
import com.lifora.app.widget.QUICK_ACTION
import com.lifora.core.data.capture.MoneyCapture
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.model.InboxItem
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.MoneyCaptureRecord
import com.lifora.core.model.smart.SmartKind
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal

/** Launches the on-screen capture pop-up when "Display over other apps" is granted; otherwise the caller falls back to a notification. */
object MoneyPopup {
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
 * A card that appears over whatever is on screen the moment money is captured, so it can be added to Finance in one tap
 * without opening the Inbox. Shown only when the person has allowed "Display over other apps" (which also lets it launch
 * from the background). It reads the structured capture by Inbox id and acts through the same reconciler / smart inbox.
 */
class MoneyPopupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val inboxId = intent.getStringExtra("inboxId")
        if (inboxId.isNullOrBlank()) { finish(); return }
        // Show over the lock screen and wake the screen when money arrives while locked.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) { setShowWhenLocked(true); setTurnScreenOn(true) }
        // Never dismiss on an outside tap — it stays until the person takes an action or chooses "Later".
        setFinishOnTouchOutside(false)
        val entry = EntryPointAccessors.fromApplication(applicationContext, MoneyCaptureEntry::class.java)
        setContent {
            LiforaTheme {
                MoneyPopupContent(
                    inboxId = inboxId,
                    entry = entry,
                    onOpenInbox = {
                        MoneyNotify.cancel(this, inboxId)
                        runCatching {
                            startActivity(
                                Intent(this, MainActivity::class.java).setAction(QUICK_ACTION)
                                    .setData(Uri.parse("lifora://quick/inbox")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                        finish()
                    },
                    onDone = { MoneyNotify.cancel(this, inboxId); finish() },
                    onLater = { title, text -> MoneyNotify.post(this, inboxId, title, text); finish() },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyPopupContent(
    inboxId: String,
    entry: MoneyCaptureEntry,
    onOpenInbox: () -> Unit,
    onDone: () -> Unit,
    onLater: (title: String, text: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var item by remember { mutableStateOf<InboxItem?>(null) }
    var record by remember { mutableStateOf<MoneyCaptureRecord?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(inboxId) {
        withContext(Dispatchers.IO) {
            val it0 = runCatching { entry.inbox().items.first() }.getOrNull()?.firstOrNull { it.id == inboxId }
            val rec = entry.moneyReconciler().lookup(inboxId)
            item = it0
            record = rec
        }
    }

    fun add(kind: SmartKind) {
        val it0 = item ?: return
        if (busy) return
        busy = true
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val base = entry.smart().analyzeItem(it0)
                    entry.smart().accept(it0, base.copy(kind = kind), corrected = true)
                }
            }
            onDone()
        }
    }

    val r = record
    val title = when {
        r == null -> item?.text?.lineSequence()?.firstOrNull().orEmpty().ifBlank { "💳" }
        r.transferTo != null -> "🔁 " + amount(r.amountMinor) + " · " + brand(r.provider) + " → " + brand(r.transferTo!!)
        else -> "💳 " + brand(r.provider) + " · " + (if (r.incoming) "IN" else "OUT") + " · " + amount(r.amountMinor)
    }
    val text = stringResource(com.lifora.app.R.string.a11y_money_text)
    val isTransfer = r?.transferTo != null
    // Back goes to the notification (Later), it does not silently drop the capture.
    androidx.activity.compose.BackHandler { onLater(title, text) }

    Box(
        // No click here: an outside tap must not dismiss the modal.
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center,
    ) {
        GlassCard(Modifier.padding(24.dp).fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(com.lifora.app.R.string.money_popup_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isTransfer) {
                        GradientButton(stringResource(com.lifora.app.R.string.money_act_expense), { add(SmartKind.EXPENSE) })
                        GradientButton(stringResource(com.lifora.app.R.string.money_act_income), { add(SmartKind.INCOME) })
                    }
                    TextButton(onClick = onOpenInbox) { Text(stringResource(com.lifora.app.R.string.money_popup_move)) }
                    TextButton(onClick = onOpenInbox) { Text(stringResource(com.lifora.app.R.string.money_popup_edit)) }
                    TextButton(onClick = { onLater(title, text) }) { Text(stringResource(com.lifora.app.R.string.money_popup_later)) }
                }
            }
        }
    }
}

private fun amount(minor: Long) = "৳" + BigDecimal.valueOf(minor).movePointLeft(2).stripTrailingZeros().toPlainString()

private fun brand(p: AccountType) = when (p) {
    AccountType.BKASH -> "বিকাশ"
    AccountType.NAGAD -> "নগদ"
    AccountType.ROCKET -> "Rocket"
    AccountType.BANK -> "ব্যাংক"
    else -> "Cash"
}
