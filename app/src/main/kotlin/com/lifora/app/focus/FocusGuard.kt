package com.lifora.app.focus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.lifora.app.MainActivity
import com.lifora.app.R
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.theme.LiforaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The focus session as the Focus screen keeps it (shared preferences "focus"). */
internal object FocusPrefs {
    fun prefs(c: Context) = c.getSharedPreferences("focus", Context.MODE_PRIVATE)
    fun focusingUntil(c: Context): Long {
        val p = prefs(c)
        return if (p.getString("phase", "FOCUS") == "FOCUS") p.getLong("until", 0) else 0
    }
    fun active(c: Context): Boolean = prefs(c).let { it.getLong("until", 0) > System.currentTimeMillis() || it.getLong("paused", 0) > 0 }
    /** The apps on the block list (the Focus screen's first ten suggestions until the user changes it). */
    fun blocked(c: Context): Set<String> = prefs(c).getStringSet("blocked", null) ?: DEFAULT_BLOCKED
    /** Whether "Block apps" is on in the Focus screen. */
    fun blockOn(c: Context): Boolean = prefs(c).getBoolean("block_on", false)
    private val DEFAULT_BLOCKED = setOf(
        "com.facebook.katana", "com.facebook.orca", "com.instagram.android", "com.google.android.youtube", "com.zhiliaoapp.musically",
        "com.whatsapp", "com.twitter.android", "com.snapchat.android", "org.telegram.messenger", "com.imo.android.imoim",
    )
    fun what(c: Context): String = prefs(c).getString("what", "").orEmpty()
}

/**
 * While a focus session runs: watches which app comes to the front (Usage access) and, when it is one on the block
 * list, puts the "focus time" screen over it (allowed by Display over other apps). Stops by itself when the session
 * ends. Nothing is recorded or sent anywhere; only the package name of the front app is looked at.
 */
class FocusGuardService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var lastShown = 0L
    private var front = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        if (job?.isActive != true) job = scope.launch { watch() }
        return START_STICKY
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm?.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.fg_channel), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.fg_running))
            .setContentText(getString(R.string.fg_running_text, FocusPrefs.blocked(this).size))
            .setOngoing(true).setContentIntent(open).setSilent(true).build()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, n, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
    }

    private suspend fun watch() {
        val usage = getSystemService(UsageStatsManager::class.java)
        while (scope.isActive) {
            if (!FocusPrefs.active(this)) { stopSelf(); return }
            val now = System.currentTimeMillis()
            runCatching {
                val events = usage?.queryEvents(now - 10_000, now) ?: return@runCatching
                val e = UsageEvents.Event()
                while (events.hasNextEvent()) {
                    events.getNextEvent(e)
                    val resumed = if (Build.VERSION.SDK_INT >= 29) e.eventType == UsageEvents.Event.ACTIVITY_RESUMED else e.eventType == 1
                    if (resumed) front = e.packageName
                }
            }
            val focusing = FocusPrefs.focusingUntil(this) > now
            if (focusing && front.isNotEmpty() && front != packageName && front in FocusPrefs.blocked(this) && now - lastShown > 1_500) {
                lastShown = now
                runCatching {
                    startActivity(Intent(this, FocusBlockActivity::class.java).putExtra(EXTRA_APP, front).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                }
            }
            delay(700)
        }
    }

    override fun onDestroy() {
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "focus_guard"
        private const val NOTIFICATION_ID = 4301
        const val EXTRA_APP = "app"
    }
}

/** The screen shown over a blocked app during focus: time left, what you are focusing on, back to Lifora or home. */
class FocusBlockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = intent.getStringExtra(FocusGuardService.EXTRA_APP).orEmpty()
        val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(app, 0)).toString() }.getOrDefault(app)
        setContent {
            LiforaTheme(darkTheme = true) {
                BackHandler { goHome() }
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis(); if (FocusPrefs.focusingUntil(this@FocusBlockActivity) <= now) finish() } }
                val left = ((FocusPrefs.focusingUntil(this) - now) / 1000).coerceAtLeast(0)
                Column(
                    Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF312E81), Color(0xFF0F172A)))).padding(28.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("🎯", fontSize = 64.sp)
                    Text(stringResource(R.string.fg_title), color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.fg_blocked, label), color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center)
                    val what = FocusPrefs.what(this@FocusBlockActivity)
                    if (what.isNotBlank()) Text("“$what”", color = Color(0xFFFDE68A), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                    Spacer(Modifier.height(16.dp))
                    Text("%02d:%02d".format(left / 60, left % 60), color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(24.dp))
                    GradientButton(stringResource(R.string.fg_back), {
                        startActivity(Intent(this@FocusBlockActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { goHome() }) { Text(stringResource(R.string.fg_home), color = Color.White) }
                }
            }
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
