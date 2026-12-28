package com.lifora.app.voice

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.service.quicksettings.TileService
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.lifora.app.MainActivity
import com.lifora.app.QuickCaptureActivity
import com.lifora.app.R
import com.lifora.app.VOICE_ACTION
import com.lifora.core.ui.VoicePrefs
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Opens the assistant's window over whatever is on screen (widget, tile, shortcut, bubble). */
internal fun voiceIntent(c: Context): Intent =
    Intent(c, QuickCaptureActivity::class.java).setAction(VOICE_ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/** Starts or stops the bubble; it is shown only when "Display over other apps" is allowed. */
object VoiceBubble {
    fun canShow(c: Context): Boolean = Settings.canDrawOverlays(c)

    fun apply(c: Context, on: Boolean) {
        val i = Intent(c, VoiceBubbleService::class.java)
        if (on && canShow(c)) {
            // Started only from the foreground (the app or its settings); Android refuses it from the background.
            runCatching { androidx.core.content.ContextCompat.startForegroundService(c, i) }
        } else {
            runCatching { c.stopService(i) }
        }
    }

    /**
     * Hides the over-other-apps bubble while Lifora itself is in front (its own in-app microphone is shown there, so the
     * two would otherwise clash), and shows it again when Lifora goes to the background. Sent only to the running service.
     */
    fun setHidden(c: Context, hidden: Boolean) {
        VoiceBubbleService.appForeground = hidden
        if (!VoicePrefs.bubble(c) || !canShow(c)) return
        val i = Intent(c, VoiceBubbleService::class.java).setAction(if (hidden) VoiceBubbleService.ACTION_HIDE else VoiceBubbleService.ACTION_SHOW)
        runCatching { c.startService(i) }
    }
}

/**
 * The assistant's button over other apps, at the side of the screen. Tap it to speak or type (its window opens over the app
 * you are in); drag it to move it. A dot says that something is unfinished there. It is turned off in Lifora's settings or
 * from its notification. It never listens by itself: the microphone is used only after a tap, inside that window.
 */
class VoiceBubbleService : Service() {
    private var windows: WindowManager? = null
    private var bubble: View? = null
    private var dot: View? = null
    private val scope = kotlinx.coroutines.MainScope()

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            com.lifora.feature.inbox.AssistHost.from(this@VoiceBubbleService).waits.collect { on ->
                dot?.visibility = if (on) View.VISIBLE else View.GONE
                bubble?.contentDescription = getString(if (on) com.lifora.core.ui.R.string.assist_fab_waits else R.string.vb_title)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_OFF -> {
                VoicePrefs.setBubble(this, false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_HIDE -> { appForeground = true; bubble?.visibility = View.GONE; return START_STICKY }
            ACTION_SHOW -> {
                appForeground = false
                if (bubble == null && Settings.canDrawOverlays(this)) show() else bubble?.visibility = View.VISIBLE
                return START_STICKY
            }
        }
        startInForeground()
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (bubble == null) show()
        return START_STICKY
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.vb_channel), NotificationManager.IMPORTANCE_MIN))
        val speak = PendingIntent.getActivity(this, 41, voiceIntent(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val off = PendingIntent.getService(this, 42, Intent(this, VoiceBubbleService::class.java).setAction(ACTION_OFF), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 43, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile_assist)
            .setContentTitle(getString(R.string.vb_title))
            .setContentText(getString(R.string.vb_text))
            .setOngoing(true).setSilent(true).setContentIntent(open)
            .addAction(0, getString(R.string.vb_speak), speak)
            .addAction(0, getString(R.string.vb_off), off)
            .build()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, n, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun show() {
        val wm = getSystemService(WindowManager::class.java) ?: return
        val d = resources.displayMetrics.density
        val size = (52 * d).toInt()
        val view = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFFEC4899.toInt(), 0xFF8B5CF6.toInt(), 0xFF6366F1.toInt())).apply { shape = GradientDrawable.OVAL }
            elevation = 8 * d
            alpha = 0.92f
            contentDescription = getString(R.string.vb_title)
            addView(
                ImageView(context).apply { setImageResource(R.drawable.ic_tile_assist) },
                FrameLayout.LayoutParams((28 * d).toInt(), (28 * d).toInt(), Gravity.CENTER),
            )
            dot = View(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFF59E0B.toInt()); setStroke((2 * d).toInt(), android.graphics.Color.WHITE) }
                visibility = if (com.lifora.feature.inbox.AssistHost.from(context).waits.value) View.VISIBLE else View.GONE
            }
            addView(dot, FrameLayout.LayoutParams((14 * d).toInt(), (14 * d).toInt(), Gravity.TOP or Gravity.END))
        }
        val (side, y) = VoicePrefs.micSpot(this)
        val screenH = resources.displayMetrics.heightPixels
        val screenW = resources.displayMetrics.widthPixels
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (side < 0.5f) 0 else screenW - size
            this.y = (y * screenH).toInt().coerceIn(0, screenH - size)
        }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false; v.alpha = 1f; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (moved || abs(dx) > slop || abs(dy) > slop) {
                        moved = true
                        lp.x = (startX + dx).toInt().coerceIn(0, screenW - size)
                        lp.y = (startY + dy).toInt().coerceIn(0, screenH - size)
                        runCatching { wm.updateViewLayout(v, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.alpha = 0.92f
                    if (moved) {
                        // Settle at the nearer side and remember it (shared with the in-app microphone).
                        val right = lp.x + size / 2 > screenW / 2
                        lp.x = if (right) screenW - size else 0
                        runCatching { wm.updateViewLayout(v, lp) }
                        VoicePrefs.setMicSpot(this, if (right) 1f else 0f, lp.y.toFloat() / screenH)
                    } else if (e.eventTime - e.downTime >= ViewConfiguration.getLongPressTimeout()) {
                        // Long press: save what is copied into the clipboard history.
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        runCatching { startActivity(com.lifora.core.data.capture.ClipNotification.grabIntent(this, "bubble")) }
                    } else {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        runCatching { startActivity(voiceIntent(this)) }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> { v.alpha = 0.92f; true }
                else -> false
            }
        }
        // Start hidden if Lifora is in front (its own in-app microphone is shown there).
        view.visibility = if (appForeground) View.GONE else View.VISIBLE
        runCatching { wm.addView(view, lp) }.onSuccess { windows = wm; bubble = view }.onFailure { stopSelf() }
    }

    override fun onDestroy() {
        bubble?.let { b -> runCatching { windows?.removeView(b) } }
        bubble = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "voice_bubble"
        private const val NOTIFICATION_ID = 4302
        private const val ACTION_OFF = "com.lifora.app.voice.BUBBLE_OFF"
        const val ACTION_HIDE = "com.lifora.app.voice.BUBBLE_HIDE"
        const val ACTION_SHOW = "com.lifora.app.voice.BUBBLE_SHOW"

        /** True while Lifora is in front: a freshly shown bubble starts hidden. */
        @Volatile var appForeground = false
    }
}

/** Quick Settings tile "Lifora voice": speak a command from anywhere, without opening Lifora. */
class VoiceTileService : TileService() {
    // The Intent form is only used below Android 14, where it is the only one available.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 12, voiceIntent(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(voiceIntent(this))
        }
    }
}
