package com.lifora.feature.inbox

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.ai.LinkRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.records.LinkData
import com.lifora.core.model.records.LinkTools
import com.lifora.core.model.records.Record
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LiforaTextField
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable data class LinkDetailRoute(val id: String)

@HiltViewModel
class LinkDetailViewModel @Inject constructor(savedState: SavedStateHandle, private val repo: LinkRepository) : ViewModel() {
    private val id: String = savedState.get<String>("id").orEmpty()
    val record = MutableStateFlow<Record?>(null)
    /** "" idle, "ai" summarizing, "read" reading the page, "none" the AI found nothing, "fail" no AI / offline. */
    val state = MutableStateFlow("")
    val closed = MutableStateFlow(false)

    init { load() }

    private fun load() = viewModelScope.launch { record.value = repo.link(id)?.also { repo.markOpened(it) } }

    fun save(title: String, description: String) = viewModelScope.launch { repo.edit(id, title, description); load() }

    fun summarize() = viewModelScope.launch {
        state.value = "ai"
        val r = runCatching { repo.summarize(id) }
        state.value = when {
            r.isFailure -> "fail"
            r.getOrNull() == null -> "none"
            else -> ""
        }
        record.value = repo.link(id)
    }

    fun reread() = viewModelScope.launch { state.value = "read"; runCatching { repo.fill(id) }; record.value = repo.link(id); state.value = "" }

    fun delete() = viewModelScope.launch { repo.delete(id); closed.value = true }
    fun later(on: Boolean) = viewModelScope.launch { repo.setLater(id, on); record.value = repo.link(id) }
    fun parts(total: Int, done: Int) = viewModelScope.launch { repo.setParts(id, total, done); record.value = repo.link(id) }
    fun tags(text: String) = viewModelScope.launch { repo.setTags(id, text.split(',', ' ')); record.value = repo.link(id) }
    fun watched(on: Boolean) = viewModelScope.launch { repo.setWatched(id, on); record.value = repo.link(id) }
    val reminded = MutableStateFlow<Long?>(null)
    fun tonight(title: String) = viewModelScope.launch { reminded.value = repo.remindTonight(id, title); record.value = repo.link(id) }
}

/**
 * One saved link: watch the video right here (YouTube, Facebook, Vimeo), edit the title and description,
 * or ask the AI for a very short summary of the page's real text.
 */
@Composable
fun LinkDetailScreen(onBack: () -> Unit, viewModel: LinkDetailViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(closed) { if (closed) onBack() }
    val rec = r
    val d = rec?.let { runCatching { it.typed<LinkData>() }.getOrNull() }
    var title by rememberSaveable(rec?.updatedAt) { mutableStateOf(rec?.title.orEmpty()) }
    var desc by rememberSaveable(rec?.updatedAt) { mutableStateOf(rec?.body.orEmpty()) }
    var deleting by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.ln_detail), onBack = onBack, backDescription = stringResource(R.string.ln_back), actions = {
            if (d != null) {
                ActionIcon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.ln_open_app), {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
                ActionIcon(Icons.Outlined.Delete, stringResource(R.string.ln_delete), { deleting = true })
            }
        })
        if (rec == null || d == null) return@Column
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var failed by rememberSaveable(d.url) { mutableStateOf(false) }
            if (LinkTools.embedUrl(d.url) != null && !failed) {
                VideoPlayer(d.url) { failed = true }
                Text(stringResource(R.string.ln_player_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (failed) {
                Text(stringResource(R.string.ln_player_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Text(d.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.ln_copy), {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("link", d.url))
                })
                ActionIcon(Icons.Outlined.Share, stringResource(R.string.ln_share), {
                    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, rec.title + "\n" + d.url), null)) }
                })
                ActionIcon(Icons.Outlined.Refresh, stringResource(R.string.ln_refresh), viewModel::reread, enabled = state.isEmpty())
            }
            if (d.video) {
                val rem by viewModel.reminded.collectAsStateWithLifecycle()
                val fmt = com.lifora.core.ui.LocalAppFormatter.current
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("🎬 " + stringResource(R.string.ln_later) + if (d.seconds > 0) " · ⏱ " + LinkTools.clock(d.seconds) else "", style = MaterialTheme.typography.titleSmall)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.FilterChip(d.later, { viewModel.later(!d.later) }, label = { Text(stringResource(R.string.ln_later_on)) })
                        androidx.compose.material3.FilterChip(d.taskId.isNotEmpty(), { viewModel.tonight(context.getString(R.string.ln_watch_task, rec.title.take(60))) }, label = { Text(stringResource(R.string.ln_tonight)) })
                        androidx.compose.material3.FilterChip(d.watched, { viewModel.watched(!d.watched) }, label = { Text(stringResource(R.string.ln_watched)) })
                    }
                    rem?.let { Text(stringResource(R.string.ln_reminder_set, fmt.dateTime(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                }
            }
            // A course or series (e.g. a YouTube playlist): parts watched of all.
            GlassCard(Modifier.fillMaxWidth()) {
                val fmt = com.lifora.core.ui.LocalAppFormatter.current
                Text("📚 " + stringResource(R.string.ln_course), style = MaterialTheme.typography.titleSmall)
                if (d.parts > 0) {
                    androidx.compose.material3.LinearProgressIndicator(progress = { d.partsDone.toFloat() / d.parts }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                    Text(stringResource(R.string.ln_parts, fmt.number(d.partsDone.toLong()), fmt.number(d.parts.toLong())), style = MaterialTheme.typography.bodyMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.TextButton(onClick = { viewModel.parts(d.parts, d.partsDone - 1) }, enabled = d.partsDone > 0) { Text("−1") }
                    androidx.compose.material3.TextButton(onClick = { viewModel.parts(d.parts, d.partsDone + 1) }, enabled = d.partsDone < d.parts) { Text("+1 " + stringResource(R.string.ln_part_watched)) }
                    Spacer(Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = { viewModel.parts(d.parts + 1, d.partsDone) }) { Text("+ " + stringResource(R.string.ln_add_part)) }
                }
            }
            var tagText by rememberSaveable(rec.updatedAt) { mutableStateOf(rec.tags.joinToString(", ")) }
            LiforaTextField(tagText, { tagText = it }, stringResource(R.string.ln_tags), supporting = stringResource(R.string.ln_tags_hint),
                trailing = { if (tagText != rec.tags.joinToString(", ")) androidx.compose.material3.TextButton(onClick = { viewModel.tags(tagText) }) { Text(stringResource(R.string.ln_save)) } })
            LiforaTextField(title, { title = it }, stringResource(R.string.ln_f_title), singleLine = false)
            LiforaTextField(desc, { desc = it }, stringResource(R.string.ln_f_desc), singleLine = false, minLines = 3,
                supporting = when (d.source) {
                    "ai" -> stringResource(R.string.ln_src_ai)
                    "page" -> stringResource(R.string.ln_src_page)
                    "you" -> stringResource(R.string.ln_src_you)
                    else -> if (desc.isBlank()) stringResource(R.string.ln_src_none) else null
                })
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ln_ai_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(when (state) { "none" -> R.string.ln_ai_none; "fail" -> R.string.ln_ai_fail; else -> R.string.ln_ai_hint }),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state == "none" || state == "fail") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state == "ai" || state == "read") CircularProgressIndicator(Modifier.padding(8.dp))
                    else OutlinedButton(onClick = viewModel::summarize) {
                        androidx.compose.material3.Icon(Icons.Outlined.AutoAwesome, null)
                        Text(" " + stringResource(R.string.ln_ai_btn))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            GradientButton(stringResource(R.string.ln_save), { viewModel.save(title, desc) }, modifier = Modifier.fillMaxWidth(),
                enabled = title != rec.title || desc != rec.body)
        }
    }
    if (deleting) ConfirmDialog(stringResource(R.string.ln_delete_q), rec?.title.orEmpty(), stringResource(R.string.ln_delete), viewModel::delete, { deleting = false })
}

/**
 * The site's own player in a web view (needs the internet; nothing is downloaded). YouTube only plays embeds that say
 * which app they are in, so the page is loaded with the app as its referrer and origin. The player's full-screen
 * button opens the video full screen (turned sideways); playback pauses when the app goes to the background.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun VideoPlayer(url: String, onFail: () -> Unit) {
    val context = LocalContext.current
    val origin = "https://" + context.packageName
    val player = remember(url) { LinkTools.playerUrl(url, origin) } ?: return
    var full by remember { mutableStateOf<Pair<View, WebChromeClient.CustomViewCallback>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner, web) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> web?.onPause()
                Lifecycle.Event.ON_RESUME -> web?.onResume()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = object : WebChromeClient() {
                        override fun onShowCustomView(view: View, callback: CustomViewCallback) { full = view to callback }
                        override fun onHideCustomView() { full = null }
                        // No grey play-button poster before the video starts.
                        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
                        override fun onProgressChanged(view: WebView, p: Int) { if (p >= 80) loading = false }
                    }
                    webViewClient = object : WebViewClient() {
                        // Taps on the site's logo or "Watch on …" leave the player: open those in the site's app.
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (!request.isForMainFrame) return false
                            val to = request.url.toString()
                            if (to.startsWith(player.substringBefore('?')) || to.contains("/embed") || to.contains("/plugins/") || to.contains("/preview")) return false
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            return true
                        }
                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) { loading = false; onFail() }
                        }
                    }
                    loadUrl(player, mapOf("Referer" to "$origin/"))
                    web = this
                }
            },
            onRelease = { it.stopLoading(); it.destroy(); web = null },
            modifier = Modifier.fillMaxSize(),
        )
        if (loading) CircularProgressIndicator(color = Color.White)
    }
    full?.let { (view, callback) ->
        val activity = context.findActivity()
        DisposableEffect(view) {
            val before = activity?.requestedOrientation
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose { activity?.requestedOrientation = before ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
        Dialog(
            onDismissRequest = { callback.onCustomViewHidden(); full = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            AndroidView(
                factory = { (view.parent as? ViewGroup)?.removeView(view); FrameLayout(it).apply { setBackgroundColor(android.graphics.Color.BLACK); addView(view, FrameLayout.LayoutParams(-1, -1)) } },
                modifier = Modifier.fillMaxSize().background(Color.Black),
            )
        }
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
