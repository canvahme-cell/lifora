package com.lifora.app.access

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lifora.app.MainActivity
import com.lifora.app.widget.QUICK_ACTION
import com.lifora.core.model.finance.MoneyMessage
import com.lifora.core.model.finance.MoneyMessages
import com.lifora.core.model.secrets.AutofillMatch
import com.lifora.core.model.secrets.SecretItem
import android.content.ClipData
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import com.lifora.core.data.accessibility.AppTimeRules
import com.lifora.core.data.accessibility.AppTimeStore
import com.lifora.core.data.reminders.PhoneModeRunner
import com.lifora.core.model.prayer.ModeSpan
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.withContext
import java.time.LocalDate
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.lifora.app.ClipGrabActivity
import com.lifora.app.R
import com.lifora.app.focus.FocusBlockActivity
import com.lifora.app.focus.FocusGuardService
import com.lifora.app.focus.FocusPrefs
import com.lifora.core.data.accessibility.A11yFeature
import com.lifora.core.data.accessibility.A11yRules
import com.lifora.core.data.accessibility.A11ySettings
import com.lifora.core.data.capture.ClipHistoryRepository
import com.lifora.core.data.capture.ClipboardHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lifora's Accessibility service. Off until the user turns it on in Android's settings, and then it does only what is
 * switched on in Settings → Accessibility (each feature off by default):
 *  - CLIPS: a copy made in any app (a "Copy" button, Android's "Text copied") goes into the clipboard history.
 *  - PASTE: a small 📋 button by the field you are typing in opens the clips; a tap puts the clip in at the cursor.
 *  - SHORTCUT: Android's Accessibility button opens Lifora's quick sheet (capture, voice, save this page, clips).
 *  - FOCUS: a blocked app is covered the moment it opens during a focus session.
 *  - PRAYER: apps chosen are closed (or only reminded about) during the prayer (jamaat) windows.
 *  - MONEY: a bKash / Nagad success screen goes to the Inbox once, with "Add as expense?".
 *  - AI: the shortcut sheet can summarize or translate the screen's text with your AI (only when tapped).
 *  - VAULT: a 🔐 button by password fields fills a login from the vault (only while it is unlocked).
 *  - HABITS: time in an app linked to a habit ("Quran app, 10 min") ticks the habit; only those apps are timed.
 * It never reads password fields or Lifora itself, keeps nothing it reads, and sends nothing anywhere (except the
 * screen text the user asks their own AI about).
 */
class LiforaAccessibilityService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wm: WindowManager? = null
    private var systemCopy: String? = null
    private var keyboards: Set<String> = emptySet()

    private var lastCopy = 0L
    private var lastBlock = 0L
    private var front = ""

    /** The field the 📋 button belongs to. */
    private var field: AccessibilityNodeInfo? = null
    private var bubble: View? = null
    private var panel: View? = null
    private var panelOwner: ComposeOwner? = null

    private val buttonCallback = if (Build.VERSION.SDK_INT >= 26) object : AccessibilityButtonController.AccessibilityButtonCallback() {
        override fun onClicked(controller: AccessibilityButtonController) = openShortcut()
    } else null

    private val track = object : Runnable {
        override fun run() {
            if (bubble == null) return
            val n = field
            if (n == null || !n.refresh() || !n.isFocused || !n.isVisibleToUser || !on(if (vault) A11yFeature.VAULT else A11yFeature.PASTE)) { if (panel == null) hideBubble(); return }
            placeBubble(n)
            main.postDelayed(this, 900)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WindowManager::class.java)
        systemCopy = runCatching { Resources.getSystem().getString(android.R.string.copy) }.getOrNull()
        keyboards = runCatching { getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.map { it.packageName }?.toSet() }.getOrNull().orEmpty()
        if (Build.VERSION.SDK_INT >= 26) runCatching { accessibilityButtonController.registerAccessibilityButtonCallback(buttonCallback!!) }
        runCatching {
            val f = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_ON) }
            ContextCompat.registerReceiver(this, screen, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        scope.launch {
            A11ySettings.flow(this@LiforaAccessibilityService).collect { m ->
                if (m == null) return@collect
                applyInfo(m)
                if (m[if (vault) A11yFeature.VAULT else A11yFeature.PASTE] != true) { hidePanel(); hideBubble() }
            }
        }
    }

    private fun on(f: A11yFeature) = A11ySettings.on(this, f)

    /**
     * Asks Android for the Accessibility button only while the shortcut is switched on, and for screen changes inside
     * a window only while bKash / Nagad reading is on.
     */
    private fun applyInfo(m: Map<A11yFeature, Boolean>) {
        val info = serviceInfo ?: return
        var changed = false
        if (Build.VERSION.SDK_INT >= 26) {
            val flag = AccessibilityServiceInfo.FLAG_REQUEST_ACCESSIBILITY_BUTTON
            val want = m[A11yFeature.SHORTCUT] == true
            if (want != (info.flags and flag != 0)) { info.flags = if (want) info.flags or flag else info.flags and flag.inv(); changed = true }
        }
        val content = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        val wantContent = m[A11yFeature.MONEY] == true
        if (wantContent != (info.eventTypes and content != 0)) { info.eventTypes = if (wantContent) info.eventTypes or content else info.eventTypes and content.inv(); changed = true }
        if (changed) runCatching { serviceInfo = info }
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        e ?: return
        val pkg = e.packageName?.toString() ?: return
        runCatching {
            when (e.eventType) {
                AccessibilityEvent.TYPE_ANNOUNCEMENT ->
                    if (pkg == SYSTEM_UI && on(A11yFeature.CLIPS) && e.text.any { A11yRules.isCopiedNotice(it) }) copied()
                AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED ->
                    if (pkg != packageName && e.className?.contains("Toast") == true && on(A11yFeature.CLIPS) && e.text.any { A11yRules.isCopiedNotice(it) }) copied()
                AccessibilityEvent.TYPE_VIEW_CLICKED ->
                    if (pkg != packageName && on(A11yFeature.CLIPS) && A11yRules.isCopy(e.text + e.contentDescription, systemCopy)) copied()
                AccessibilityEvent.TYPE_VIEW_FOCUSED -> focused(pkg, e.source)
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                    // Lifora's own 📋 / 🔐 windows are not an app coming to the front; its screens are.
                    if (pkg == packageName && e.className?.endsWith("Activity") != true) return@runCatching
                    windowChanged(pkg)
                    moneyEvent(pkg)
                }
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> moneyEvent(pkg)
            }
        }
    }

    // ---------- clipboard auto-save ----------

    /** Something was copied: in a moment (the app sets the clipboard right after the click) Lifora takes it. */
    private fun copied() {
        val now = System.currentTimeMillis()
        if (now - lastCopy < 1_500) return
        lastCopy = now
        main.postDelayed({
            // Android lets an app read the clipboard only while it is in front: a see-through screen opens for a moment.
            runCatching {
                startActivity(
                    Intent(this, ClipGrabActivity::class.java).putExtra("source", ClipGrabActivity.AUTO)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS),
                )
            }
        }, 350)
    }

    // ---------- the app in front ----------

    private fun windowChanged(pkg: String) {
        if (pkg == SYSTEM_UI || pkg in keyboards) return
        val now = System.currentTimeMillis()
        if (pkg != front) {
            countTime(now)
            front = pkg
            if (panel == null) hideBubble()
            main.removeCallbacks(habitTick)
            if (on(A11yFeature.HABITS) && AppTimeStore.links(this).values.any { it.pkg == pkg }) main.postDelayed(habitTick, 60_000)
        }
        if (pkg == packageName) return
        if (on(A11yFeature.FOCUS)) blockIfFocusing(pkg)
        if (on(A11yFeature.PRAYER)) prayerCheck(pkg, now)
    }

    // ---------- habits done by app time ----------

    private val entry by lazy { EntryPointAccessors.fromApplication(applicationContext, A11yEntry::class.java) }
    private var since = System.currentTimeMillis()

    /** While an app that ticks a habit is in front, its time is counted every minute (not only when leaving it). */
    private val habitTick = object : Runnable {
        override fun run() {
            countTime(System.currentTimeMillis())
            if (on(A11yFeature.HABITS)) main.postDelayed(this, 60_000)
        }
    }

    /** Adds the time since the last count to the app in front, and ticks the habits it completes. */
    private fun countTime(now: Long) {
        val app = front
        val spent = now - since
        since = now
        if (app.isEmpty() || app == packageName || !on(A11yFeature.HABITS)) return
        val links = AppTimeStore.links(this)
        if (links.values.none { it.pkg == app }) return
        val today = LocalDate.now().toEpochDay()
        val day = AppTimeRules.add(AppTimeStore.day(this), today, app, spent)
        AppTimeStore.saveDay(this, day)
        val due = AppTimeRules.due(links, day, today, AppTimeStore.ticked(this, today))
        if (due.isEmpty()) return
        due.forEach { AppTimeStore.markTicked(this, today, it) }
        scope.launch {
            val ticked = withContext(Dispatchers.IO) {
                runCatching { val h = entry.habits(); due.count { id -> if (h.isDone(id)) false else { h.toggle(id); true } } }.getOrDefault(0)
            }
            if (ticked > 0) Toast.makeText(this@LiforaAccessibilityService, getString(R.string.a11y_habit_done, label(app)), Toast.LENGTH_SHORT).show()
        }
    }

    private fun label(pkg: String): String =
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    /** The screen went off: the app in front stops counting; on again: the app in front starts again. */
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val now = System.currentTimeMillis()
            if (i.action == Intent.ACTION_SCREEN_OFF) {
                countTime(now)
                front = ""
                main.removeCallbacks(habitTick)
                hidePanel(); hideBubble()
            } else {
                since = now
                runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()?.let { windowChanged(it) }
            }
        }
    }

    // ---------- prayer time ----------

    private var spans: List<ModeSpan> = emptyList()
    private var spansAt = 0L
    private var lastPrayer = 0L
    private val reminded = mutableSetOf<String>()

    /** During a prayer (jamaat) window the apps chosen are closed, or only reminded about once, as chosen. */
    private fun prayerCheck(pkg: String, now: Long) {
        if (pkg !in A11ySettings.prayerApps(this)) return
        if (now - spansAt > 10 * 60_000L) {
            spans = runCatching { val p = entry.prayers(); if (p.config.value.enabled) PhoneModeRunner.spans(p, now) else emptyList() }.getOrDefault(emptyList())
            spansAt = now
        }
        val w = spans.firstOrNull { now >= it.start && now < it.end } ?: return
        val until = DateFormat.getTimeFormat(this).format(java.util.Date(w.end))
        if (A11ySettings.prayerClose(this)) {
            if (now - lastPrayer < 1_500) return
            lastPrayer = now
            performGlobalAction(GLOBAL_ACTION_HOME)
            Toast.makeText(this, getString(R.string.a11y_prayer_closed, label(pkg), until), Toast.LENGTH_LONG).show()
        } else if (reminded.add(w.id + "|" + pkg)) {
            Toast.makeText(this, getString(R.string.a11y_prayer_remind, label(pkg), until), Toast.LENGTH_LONG).show()
        }
    }

    /** During a focus session with "Block apps" on, a blocked app is covered as soon as it opens. */
    private fun blockIfFocusing(pkg: String) {
        val now = System.currentTimeMillis()
        if (!FocusPrefs.blockOn(this) || FocusPrefs.focusingUntil(this) <= now || pkg !in FocusPrefs.blocked(this) || now - lastBlock < 1_500) return
        lastBlock = now
        runCatching {
            startActivity(Intent(this, FocusBlockActivity::class.java).putExtra(FocusGuardService.EXTRA_APP, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }
    }

    // ---------- 📋 paste button / 🔐 vault button ----------

    /** Whether the button belongs to a password field (vault) rather than a text field (clips). */
    private var vault = false

    private fun focused(pkg: String, n: AccessibilityNodeInfo?) {
        if (n == null || pkg == packageName || pkg in keyboards || pkg == SYSTEM_UI) return
        if (!n.isEditable) {
            if (panel == null) hideBubble()
            return
        }
        val wantVault = n.isPassword
        if (!on(if (wantVault) A11yFeature.VAULT else A11yFeature.PASTE)) { hidePanel(); hideBubble(); return }
        if (bubble != null && vault != wantVault) { hidePanel(); hideBubble() }
        vault = wantVault
        field = n
        showBubble(n)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun overlayParams(w: Int, h: Int, flags: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun showBubble(n: AccessibilityNodeInfo) {
        val w = wm ?: return
        if (bubble == null) {
            val v = TextView(this).apply {
                text = if (vault) "🔐" else "📋"
                textSize = 18f
                gravity = Gravity.CENTER
                contentDescription = getString(if (vault) R.string.a11y_vault_button else R.string.a11y_paste_button)
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (vault) 0xEE0F766E.toInt() else 0xEE6366F1.toInt()) }
                elevation = dp(4).toFloat()
                setOnClickListener {
                    when {
                        panel != null -> hidePanel()
                        vault -> showVault()
                        else -> showClips()
                    }
                }
            }
            val size = dp(BUBBLE_DP)
            if (runCatching { w.addView(v, overlayParams(size, size, 0)) }.isFailure) return
            bubble = v
        }
        placeBubble(n)
        main.removeCallbacks(track)
        main.postDelayed(track, 900)
    }

    private fun placeBubble(n: AccessibilityNodeInfo) {
        val v = bubble ?: return
        val r = Rect().also { n.getBoundsInScreen(it) }
        if (r.isEmpty) return
        val size = dp(BUBBLE_DP)
        val screen = resources.displayMetrics
        val p = v.layoutParams as? WindowManager.LayoutParams ?: return
        // Just above the field's right end (where it covers nothing of the field); below it when there is no room.
        val x = (r.right - size - dp(4)).coerceIn(0, screen.widthPixels - size)
        val y = if (r.top - size - dp(2) > dp(24)) r.top - size - dp(2) else r.bottom + dp(2)
        if (p.x == x && p.y == y) return
        p.x = x; p.y = y
        runCatching { wm?.updateViewLayout(v, p) }
    }

    private fun hideBubble() {
        main.removeCallbacks(track)
        bubble?.let { runCatching { wm?.removeView(it) } }
        bubble = null
        field = null
    }

    private fun showClips() = showPanel { close ->
        PastePanel(
            clips = ClipHistoryRepository.from(this).clips,
            onPick = { c ->
                close()
                if (put(c.text)) scope.launch { runCatching { ClipHistoryRepository.from(this@LiforaAccessibilityService).used(c.id) } }
                else Toast.makeText(this, R.string.a11y_paste_failed, Toast.LENGTH_SHORT).show()
            },
            onClose = close,
        )
    }

    /** A small window by the field (not taking the keyboard away); a touch outside closes it. */
    private fun showPanel(content: @Composable (close: () -> Unit) -> Unit) {
        val w = wm ?: return
        val n = field ?: return
        hidePanel()
        val r = Rect().also { n.getBoundsInScreen(it) }
        val screen = resources.displayMetrics
        val height = dp(PANEL_DP)
        val owner = ComposeOwner()
        val root = OutsideFrame(this) { hidePanel() }
        val compose = ComposeView(this).apply { setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow) }
        root.addView(compose)
        owner.start(root)
        compose.setContent { content { hidePanel() } }
        // Under the field when it is in the top part of the screen, otherwise above it.
        val y = if (r.centerY() < screen.heightPixels * 0.45f) r.bottom + dp(8) else (r.top - height - dp(8)).coerceAtLeast(dp(28))
        val p = overlayParams(screen.widthPixels - dp(24), WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
        p.x = dp(12); p.y = y
        if (runCatching { w.addView(root, p) }.isFailure) { owner.destroy(); return }
        panel = root
        panelOwner = owner
    }

    private fun hidePanel() {
        panel?.let { runCatching { wm?.removeView(it) } }
        panel = null
        panelOwner?.destroy()
        panelOwner = null
    }

    /** Puts [text] into the field at its cursor (over its selection); falls back to Android's paste. */
    private fun put(text: String): Boolean {
        val n = field ?: return false
        if (!n.refresh()) return false
        val showingHint = Build.VERSION.SDK_INT >= 26 && n.isShowingHintText
        val shown = if (showingHint) "" else n.text?.toString().orEmpty()
        val (value, cursor) = A11yRules.insert(shown, n.textSelectionStart, n.textSelectionEnd, text)
        if (setText(n, value)) {
            n.performAction(
                AccessibilityNodeInfo.ACTION_SET_SELECTION,
                Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
                },
            )
            return true
        }
        val cm = getSystemService(ClipboardManager::class.java) ?: return false
        if (runCatching { cm.setPrimaryClip(ClipData.newPlainText(ClipboardHub.OWN + "paste", text)) }.isFailure) return false
        return n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    private fun setText(n: AccessibilityNodeInfo, value: String): Boolean =
        n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) })

    // ---------- 🔐 vault fill ----------

    /** Logins for the app (or the site in a browser) in front; a locked vault opens Lifora to unlock it first. */
    private fun showVault() {
        val n = field ?: return
        val app = n.packageName?.toString()
        scope.launch {
            val secrets = runCatching { entry.secrets() }.getOrNull() ?: return@launch
            if (!secrets.isUnlocked()) {
                Toast.makeText(this@LiforaAccessibilityService, R.string.a11y_vault_unlock, Toast.LENGTH_LONG).show()
                openLifora("secrets")
                return@launch
            }
            val domain = pageUrl(runCatching { rootInActiveWindow }.getOrNull())?.let { runCatching { Uri.parse(it).host }.getOrNull() }
            val items = withContext(Dispatchers.IO) { runCatching { secrets.autofillMatches(app, domain) }.getOrDefault(emptyList()) }
            showPanel { close ->
                VaultPanel(items, onPick = { item -> close(); if (!fill(item)) Toast.makeText(this@LiforaAccessibilityService, R.string.a11y_paste_failed, Toast.LENGTH_SHORT).show() },
                    onOpenVault = { close(); openLifora("secrets") }, onClose = close)
            }
        }
    }

    /** Puts the login's password into the password field and its username into the field before it. */
    private fun fill(item: SecretItem): Boolean {
        val pass = field ?: return false
        if (!pass.refresh()) return false
        val password = AutofillMatch.password(item)
        val user = AutofillMatch.username(item)
        var ok = password != null && setText(pass, password)
        if (user != null) {
            val fields = editableNodes(runCatching { rootInActiveWindow }.getOrNull())
            val i = fields.indexOf(pass)
            A11yRules.usernameIndex(fields.map { it.isPassword }, i)?.let { ok = setText(fields[it], user) || ok }
        }
        return ok
    }

    /** The fields you can type in on a screen, in screen order. */
    private fun editableNodes(root: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 40 || out.size > 40) return
            if (n.isEditable) out += n
            for (i in 0 until n.childCount) walk(runCatching { n.getChild(i) }.getOrNull(), depth + 1)
        }
        walk(root, 0)
        return out
    }

    private fun openLifora(quick: String) = runCatching {
        startActivity(
            Intent(this, MainActivity::class.java).setAction(QUICK_ACTION).setData(Uri.parse("lifora://quick/$quick"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    // ---------- bKash / Nagad ----------

    private var moneyPkg = ""
    private val moneyCheck = Runnable { readMoney() }

    /** Something changed on a bKash / Nagad screen: read it when it has settled. */
    private fun moneyEvent(pkg: String) {
        if (pkg !in A11yRules.MONEY_APPS || !on(A11yFeature.MONEY)) return
        moneyPkg = pkg
        main.removeCallbacks(moneyCheck)
        main.postDelayed(moneyCheck, 700)
    }

    /** A success screen with an amount goes to the Inbox once, with a notification to add it to Finance. */
    private fun readMoney() {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        if (root.packageName?.toString() != moneyPkg) return
        val text = A11yRules.screenText(screenTexts(root), 1_500)
        if (!A11yRules.isSuccess(text)) return
        val m = MoneyMessages.parse(moneyPkg, text) ?: return
        scope.launch {
            // The reconciler reconciles this with any SMS for the same transaction; notify only for a new entry.
            val res = withContext(Dispatchers.IO) { runCatching { entry.moneyReconciler().ingest(m, text) }.getOrNull() } ?: return@launch
            val id = res.inboxId
            if (id != null && !res.merged && !com.lifora.app.money.MoneyPopup.show(this@LiforaAccessibilityService, id)) notifyMoney(m, id)
        }
    }

    private fun notifyMoney(m: MoneyMessage, id: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(MONEY_CHANNEL, getString(R.string.a11y_money_channel), NotificationManager.IMPORTANCE_HIGH))
        val amount = java.math.BigDecimal.valueOf(m.amountMinor).movePointLeft(2).stripTrailingZeros().toPlainString()
        val open = PendingIntent.getActivity(
            this, id.hashCode(),
            Intent(this, MainActivity::class.java).setAction(QUICK_ACTION).setData(Uri.parse("lifora://quick/inbox")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, MONEY_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(if (m.incoming) R.string.a11y_money_in else R.string.a11y_money_out, m.provider.name.lowercase().replaceFirstChar { it.uppercase() }, amount))
            .setContentText(getString(R.string.a11y_money_text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .addAction(com.lifora.app.money.MoneyNotify.action(this, id, "EXPENSE", getString(R.string.money_act_expense)))
            .addAction(com.lifora.app.money.MoneyNotify.action(this, id, "INCOME", getString(R.string.money_act_income)))
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { NotificationManagerCompat.from(this).notify(id.hashCode(), n) }
    }

    // ---------- the screen's text ----------

    /** The text a person sees on the screen, never from password fields, at most a few hundred views. */
    private fun screenTexts(root: AccessibilityNodeInfo?): List<CharSequence?> {
        val out = mutableListOf<CharSequence?>()
        var seen = 0
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 40 || seen++ > 600) return
            if (n.isPassword) return
            if (n.isVisibleToUser) { out += n.text; if (n.text.isNullOrBlank()) out += n.contentDescription }
            for (i in 0 until n.childCount) walk(runCatching { n.getChild(i) }.getOrNull(), depth + 1)
        }
        walk(root, 0)
        return out
    }

    private fun pageUrl(root: AccessibilityNodeInfo?): String? = root?.let { r ->
        A11yRules.URL_BARS.asSequence().mapNotNull { id -> runCatching { r.findAccessibilityNodeInfosByViewId(id) }.getOrNull()?.firstOrNull() }
            .firstNotNullOfOrNull { A11yRules.urlFromBar(it.text?.toString()) }
    }

    // ---------- Accessibility button ----------

    /** The Accessibility button was pressed: Lifora's quick sheet, knowing the page and (for AI) the screen's text. */
    private fun openShortcut() {
        if (!on(A11yFeature.SHORTCUT)) return
        val root = runCatching { rootInActiveWindow }.getOrNull()
        val app = root?.packageName?.toString().orEmpty()
        val mine = app == packageName
        val url = if (mine) null else pageUrl(root)
        // The screen's text is read only now, only with "AI on the screen" on, and only handed to the sheet.
        val text = if (!mine && on(A11yFeature.AI)) A11yRules.screenText(screenTexts(root), 6_000).takeIf { it.length >= 40 } else null
        runCatching {
            startActivity(
                Intent(this, A11yShortcutActivity::class.java)
                    .putExtra(A11yShortcutActivity.EXTRA_URL, url).putExtra(A11yShortcutActivity.EXTRA_APP, app.takeIf { !mine })
                    .putExtra(A11yShortcutActivity.EXTRA_TEXT, text)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            )
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        hidePanel(); hideBubble()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        hidePanel(); hideBubble()
        main.removeCallbacks(habitTick)
        main.removeCallbacks(moneyCheck)
        runCatching { unregisterReceiver(screen) }
        if (Build.VERSION.SDK_INT >= 26) runCatching { accessibilityButtonController.unregisterAccessibilityButtonCallback(buttonCallback!!) }
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        const val BUBBLE_DP = 40
        const val PANEL_DP = 320
        const val MONEY_CHANNEL = "money_heads_up"
    }
}

/** A window root that closes its window when the user touches outside it. */
private class OutsideFrame(c: Context, private val onOutside: () -> Unit) : FrameLayout(c) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_OUTSIDE) { onOutside(); return true }
        return super.dispatchTouchEvent(ev)
    }
}
