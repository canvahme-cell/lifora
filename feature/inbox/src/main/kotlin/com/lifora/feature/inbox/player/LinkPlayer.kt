package com.lifora.feature.inbox.player

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.MutableContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.lifora.core.ai.LinkRepository
import com.lifora.core.ai.LinkStream
import com.lifora.core.common.ApplicationScope
import com.lifora.core.model.records.LinkTools
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.feature.inbox.R
import com.lifora.feature.inbox.youTubePage
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What is playing: a site's player (web) or a media file (Lifora's own player); not [ready] while that is being found out. */
data class NowPlaying(val linkId: String, val title: String, val url: String, val file: Boolean, val audio: Boolean, val ready: Boolean = true)

/**
 * The one player of the app. A video keeps playing when you leave its page: it moves to a small player above the
 * bottom bar, and into picture-in-picture when you leave Lifora while it plays. A site's player is one web view
 * (YouTube through its player API: errors, position, speed); a media file (mp4, mp3, m3u8) plays in ExoPlayer with
 * notification controls (and keeps playing in the background), and so does a Facebook video when its page names its
 * file (Facebook's own embed player often shows only a login page). YouTube is never played with the screen off: its
 * page pauses when Lifora is hidden (picture-in-picture excepted), as YouTube's terms ask.
 */
@SuppressLint("StaticFieldLeak")
object PlayerHost {
    val now = MutableStateFlow<NowPlaying?>(null)
    val playing = MutableStateFlow(false)
    val inPip = MutableStateFlow(false)
    /** The link whose page is on screen (its page shows the player; elsewhere the mini player does). */
    val onDetail = MutableStateFlow<String?>(null)
    /** The link that could not play inside Lifora (open it in its own app). */
    val failed = MutableStateFlow<String?>(null)
    /** The site player's own full-screen view (its ⛶ button). */
    val full = MutableStateFlow<Pair<View, WebChromeClient.CustomViewCallback>?>(null)
    val loading = MutableStateFlow(false)

    private var web: WebView? = null
    private var webContext: MutableContextWrapper? = null
    private var exo: ExoPlayer? = null
    private var controller: MediaController? = null
    private var ticker: Job? = null
    private var api = false

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Access {
        fun links(): LinkRepository
        @ApplicationScope fun scope(): CoroutineScope
    }

    private fun access(c: Context) = EntryPointAccessors.fromApplication(c.applicationContext, Access::class.java)

    /** Which place shows the picture now: "pip", "detail" or "mini". */
    fun slot(pip: Boolean, detail: String?, n: NowPlaying?): String = when {
        pip -> "pip"
        n != null && detail == n.linkId -> "detail"
        else -> "mini"
    }

    /** Plays [url] of link [id] (or keeps playing it when it already is), from [startAt] seconds. */
    fun play(context: Context, id: String, title: String, url: String, startAt: Long) {
        if (now.value?.linkId == id) return
        close(context)
        failed.value = null
        val file = LinkTools.isDirectMedia(url)
        val facebook = LinkTools.isFacebook(url)
        now.value = NowPlaying(id, title, url, file, file && LinkTools.isAudio(url), ready = !facebook)
        when {
            file -> playFile(context, url, title, startAt)
            facebook -> playFacebook(context.applicationContext, id, url, title, startAt)
            else -> playWeb(context, id, url, startAt)
        }
    }

    /** A Facebook video: its own file in Lifora's player; without one, or when that fails, Facebook's embed player. */
    private fun playFacebook(app: Context, id: String, url: String, title: String, startAt: Long) {
        loading.value = true
        ticker = access(app).scope().launch(Dispatchers.Main) {
            val s = withTimeoutOrNull(20_000) { access(app).links().facebookStream(url) } ?: LinkStream(url)
            if (now.value?.linkId != id) return@launch
            val embed = {
                playWeb(app, id, s.page, startAt)
                now.value = now.value?.copy(file = false, ready = true)
            }
            if (s.file.isNotBlank()) {
                playFile(app, s.file, title, startAt) {
                    // Not inside the player's own callback, which it is still running.
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        if (now.value?.linkId == id) { now.value = now.value?.copy(ready = false); stopFile(app); embed() }
                    }
                }
                now.value = now.value?.copy(file = true, ready = true)
            } else embed()
        }
    }

    fun toggle() {
        exo?.let { if (it.isPlaying) it.pause() else it.play(); return }
        web?.evaluateJavascript(if (playing.value) "lifora('pause',0)" else "lifora('play',0)", null)
    }

    fun command(js: String) { web?.evaluateJavascript(js, null) }
    fun seekBy(seconds: Int) { exo?.let { it.seekTo((it.currentPosition + seconds * 1000L).coerceAtLeast(0)) } ?: command("lifora('seek',$seconds)") }
    fun speed(rate: Float) { exo?.setPlaybackSpeed(rate) ?: command("lifora('rate',$rate)") }

    fun close(context: Context) {
        ticker?.cancel(); ticker = null
        web?.let { w -> (w.parent as? ViewGroup)?.removeView(w); w.stopLoading(); w.destroy() }
        web = null; webContext = null; api = false
        stopFile(context)
        now.value = null; full.value = null; loading.value = false
    }

    private fun stopFile(context: Context) {
        ticker?.cancel(); ticker = null
        controller?.release(); controller = null
        exo?.release(); exo = null
        playing.value = false
        runCatching { context.stopService(Intent(context, LinkMediaService::class.java)) }
    }

    /** Lifora went to the background (not in picture-in-picture): a site's player stops, a media file plays on. */
    fun onHidden() { if (!inPip.value) web?.onPause() }
    fun onShown() { web?.onResume() }

    /** Whether leaving Lifora now should go to picture-in-picture (a video is playing). */
    fun wantsPip(): Boolean = now.value?.let { !it.audio } == true && playing.value

    // ------------------------------------------------------------ media files

    @OptIn(UnstableApi::class)
    private fun playFile(context: Context, url: String, title: String, startAt: Long, onError: () -> Unit = { failed.value = now.value?.linkId }) {
        val app = context.applicationContext
        val p = ExoPlayer.Builder(app).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setHandleAudioBecomingNoisy(true)
            setMediaItem(MediaItem.Builder().setUri(url).setMediaMetadata(MediaMetadata.Builder().setTitle(title).build()).build())
            if (startAt > 0) seekTo(startAt * 1000)
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { playing.value = isPlaying; if (!isPlaying) report(app) }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) { onError() }
                override fun onPlaybackStateChanged(state: Int) { loading.value = state == Player.STATE_BUFFERING; if (state == Player.STATE_ENDED) report(app) }
            })
            prepare(); play()
        }
        exo = p
        // The notification controls (and playing on in the background) come from the media session service.
        MediaController.Builder(app, SessionToken(app, ComponentName(app, LinkMediaService::class.java))).buildAsync().let { f ->
            f.addListener({ controller = runCatching { f.get() }.getOrNull() }, androidx.core.content.ContextCompat.getMainExecutor(app))
        }
        ticker = access(app).scope().launch {
            while (isActive) { delay(5_000); if (playing.value) report(app) }
        }
    }

    internal fun player(): ExoPlayer? = exo

    private fun report(c: Context) {
        val p = exo ?: return
        val id = now.value?.linkId ?: return
        val pos = p.currentPosition / 1000
        val dur = if (p.duration > 0) p.duration / 1000 else 0
        access(c).scope().launch { runCatching { access(c).links().played(id, pos, dur) } }
    }

    // ------------------------------------------------------------ site players

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun playWeb(context: Context, id: String, url: String, startAt: Long) {
        val app = context.applicationContext
        val origin = "https://" + app.packageName
        val player = LinkTools.playerUrl(url, origin) ?: run { failed.value = id; return }
        val key = LinkTools.normalize(url)
        val ytId = key.takeIf { LinkTools.isYouTube(url) && it.startsWith("youtube.com/watch?v=") }?.substringAfter("v=")
        val ytList = if (LinkTools.isYouTube(url)) Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1) else null
        api = ytId != null || ytList != null
        loading.value = true
        val ctx = MutableContextWrapper(context)
        webContext = ctx
        web = WebView(ctx).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View, callback: CustomViewCallback) { full.value = view to callback }
                override fun onHideCustomView() { full.value = null }
                override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
                override fun onProgressChanged(view: WebView, p: Int) { if (p >= 80 && !api) { loading.value = false; playing.value = true } }
            }
            webViewClient = object : WebViewClient() {
                // Taps on the site's logo or "Watch on …" leave the player: open those in the site's app.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    val to = request.url.toString()
                    if (to.startsWith(player.substringBefore('?')) || to.startsWith(origin) || to.contains("/embed") || to.contains("/plugins/") || to.contains("/preview")) return false
                    runCatching { view.context.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    return true
                }
                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) { loading.value = false; failed.value = id }
                }
            }
            if (api) {
                // Only Lifora's own page may talk to the app: YouTube's frame inside it gets no bridge.
                val bridge = Bridge(app, id)
                if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    androidx.webkit.WebViewCompat.addWebMessageListener(this, "LiforaPlayer", setOf(origin)) { _, message, _, isMainFrame, _ ->
                        if (isMainFrame) message.data?.let(bridge::postMessage)
                    }
                } else addJavascriptInterface(bridge, "LiforaPlayer")
                loadDataWithBaseURL("$origin/", youTubePage(ytId, ytList, startAt), "text/html", "utf-8", null)
            } else loadUrl(player, mapOf("Referer" to "$origin/"))
        }
        // A page that has not loaded after 15 seconds will not: offer the site's own app instead.
        ticker = access(app).scope().launch {
            delay(15_000)
            if (loading.value && now.value?.linkId == id) { loading.value = false; failed.value = id }
        }
    }

    /** Puts the web view (or nothing) into [parent], with the activity it now shows in. */
    internal fun attachWeb(parent: ViewGroup, context: Context): Boolean {
        val w = web ?: return false
        webContext?.baseContext = context
        (w.parent as? ViewGroup)?.takeIf { it !== parent }?.removeView(w)
        if (w.parent == null) parent.addView(w, ViewGroup.LayoutParams(-1, -1))
        return true
    }

    internal fun detachWeb(parent: ViewGroup) {
        web?.let { w -> if (w.parent === parent) parent.removeView(w) }
    }

    /**
     * What the YouTube page tells Lifora, as "kind|a|b" (ready, error, state, progress). Only these words and numbers
     * are understood; nothing is run on Lifora's side.
     */
    private class Bridge(val app: Context, val id: String) {
        private val main = android.os.Handler(android.os.Looper.getMainLooper())
        @android.webkit.JavascriptInterface fun postMessage(message: String) {
            val p = message.take(100).split('|')
            when (p.getOrNull(0)) {
                "ready" -> main.post { loading.value = false }
                "error" -> main.post { loading.value = false; failed.value = id }
                "state" -> p.getOrNull(1)?.toIntOrNull()?.let { s -> main.post { playing.value = s == 1 } }
                "progress" -> {
                    val t = p.getOrNull(1)?.toDoubleOrNull() ?: return
                    val d = p.getOrNull(2)?.toDoubleOrNull() ?: return
                    if (t.isNaN() || d.isNaN() || t < 0 || d < 0 || d > 24 * 3600) return
                    PlayerHost.access(app).scope().launch { runCatching { PlayerHost.access(app).links().played(id, t.toLong(), d.toLong()) } }
                }
            }
        }
    }
}

/**
 * The player's picture in one place of the screen ([slot]: "detail", "mini" or "pip"). Only the place
 * [PlayerHost.slot] names shows it; the others show black.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerSlot(slot: String, modifier: Modifier = Modifier) {
    val n by PlayerHost.now.collectAsStateWithLifecycle()
    val pip by PlayerHost.inPip.collectAsStateWithLifecycle()
    val detail by PlayerHost.onDetail.collectAsStateWithLifecycle()
    val np = n ?: return
    val active = PlayerHost.slot(pip, detail, np) == slot
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (!active || !np.ready) return@Box
        if (np.file) {
            if (np.audio) Icon(Icons.Outlined.MusicNote, null, tint = Color.White, modifier = Modifier.size(40.dp))
            else AndroidView(
                factory = { ctx -> PlayerView(ctx).apply { useController = slot == "detail"; player = PlayerHost.player() } },
                update = { it.player = PlayerHost.player() },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AndroidView(
                factory = { ctx -> android.widget.FrameLayout(ctx).also { PlayerHost.attachWeb(it, ctx.findActivityContext()) } },
                update = { PlayerHost.attachWeb(it, it.context.findActivityContext()) },
                onRelease = { PlayerHost.detachWeb(it) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private tailrec fun Context.findActivityContext(): Context = when (this) {
    is android.app.Activity -> this
    is ContextWrapper -> if (baseContext === this) this else baseContext.findActivityContext()
    else -> this
}

/**
 * The small player above the bottom bar while a video plays elsewhere in the app: its picture, title, pause / play
 * and close; tapping it opens the link again.
 */
@Composable
fun MiniPlayer(onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val n by PlayerHost.now.collectAsStateWithLifecycle()
    val pip by PlayerHost.inPip.collectAsStateWithLifecycle()
    val detail by PlayerHost.onDetail.collectAsStateWithLifecycle()
    val playing by PlayerHost.playing.collectAsStateWithLifecycle()
    val np = n ?: return
    if (PlayerHost.slot(pip, detail, np) != "mini") return
    val context = LocalContext.current
    GlassCard(modifier.fillMaxWidth().padding(horizontal = 12.dp), strong = true, contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp), onClick = { onOpen(np.linkId) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlayerSlot("mini", Modifier.width(112.dp).size(width = 112.dp, height = 63.dp).clip(RoundedCornerShape(10.dp)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(np.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.ln_mini_playing), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            com.lifora.core.designsystem.component.ActionIcon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, stringResource(if (playing) R.string.ln_pause else R.string.ln_play), PlayerHost::toggle)
            com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.Close, stringResource(R.string.ln_close_player), { PlayerHost.close(context) })
        }
    }
}

/** Picture-in-picture: only the player, filling the small window. */
@Composable
fun PipPlayer() {
    val pip by PlayerHost.inPip.collectAsStateWithLifecycle()
    if (!pip || PlayerHost.now.value == null) return
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(enabled = false) {}) { PlayerSlot("pip", Modifier.fillMaxSize()) }
}

/** Keeps a media file playing in the background with notification and lock-screen controls. */
class LinkMediaService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val p = PlayerHost.player() ?: return null
        if (session?.player !== p) {
            session?.release()
            session = MediaSession.Builder(this, p).build()
        }
        return session
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }
}
