package com.lifora.feature.inbox

import android.annotation.SuppressLint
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.clickable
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
import kotlinx.coroutines.flow.stateIn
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

    private fun load() = viewModelScope.launch {
        repo.link(id)?.let { repo.markOpened(it) }
        // Shown as it is saved: the title and picture appear when the page has been read, without opening it again.
        launch { runCatching { repo.fillIfNeeded(id) } }
        repo.observe(id).collect { record.value = it }
    }

    fun save(title: String, description: String) = viewModelScope.launch { repo.edit(id, title, description) }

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

    /** The player's position: kept so the video goes on from there next time. */
    fun played(positionSec: Long, durationSec: Long) = viewModelScope.launch { repo.played(id, positionSec, durationSec) }

    fun reread() = viewModelScope.launch { state.value = "read"; runCatching { repo.fill(id) }; record.value = repo.link(id); state.value = "" }

    fun delete() = viewModelScope.launch { repo.delete(id); closed.value = true }
    fun rate(stars: Int) = viewModelScope.launch { repo.setRating(id, stars); record.value = repo.link(id) }
    fun pin(on: Boolean) = viewModelScope.launch { repo.setPinned(id, on); record.value = repo.link(id) }

    /** Reader mode: the page's text ("" while reading it, null when it has none). */
    val reading = MutableStateFlow<String?>(null)
    val readerOpen = MutableStateFlow(false)
    fun openReader() = viewModelScope.launch {
        readerOpen.value = true
        reading.value = ""
        reading.value = runCatching { repo.reader(id) }.getOrNull()
        record.value = repo.link(id)
    }

    /** Folders, and the one your AI suggests ("" while asking, null for none). */
    val folders = repo.folders.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000), emptyList())
    val suggested = MutableStateFlow<String?>(null)
    val asking = MutableStateFlow(false)
    fun suggestFolder() = viewModelScope.launch {
        asking.value = true
        suggested.value = runCatching { repo.suggestFolder(id) }.getOrNull()
        asking.value = false
    }
    fun moveTo(folder: String?) = viewModelScope.launch { repo.move(listOf(id), folder); suggested.value = null; record.value = repo.link(id) }

    /** The next link in the watch-later queue. */
    fun next(go: (String) -> Unit) = viewModelScope.launch { repo.nextInQueue(id)?.let(go) }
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
fun LinkDetailScreen(onBack: () -> Unit, onOpenLink: (String) -> Unit = {}, viewModel: LinkDetailViewModel = hiltViewModel()) {
    val r by viewModel.record.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(closed) { if (closed) onBack() }
    val rec = r
    val d = rec?.let { runCatching { it.typed<LinkData>() }.getOrNull() }
    // Kept while you type: the record also changes as the video plays (its position).
    var title by rememberSaveable(rec?.title) { mutableStateOf(rec?.title.orEmpty()) }
    var desc by rememberSaveable(rec?.body) { mutableStateOf(rec?.body.orEmpty()) }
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
            val openSite = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; Unit }
            if (LinkTools.playable(d) && !failed) {
                // Goes on from where it was left; the place is kept as it plays, and 90% counts as watched.
                VideoPlayer(rec.id, rec.title, d, startAt = d.positionSec) { failed = true }
                Text(stringResource(R.string.ln_player_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                // Not playing here (a post, a page, or a video that may not): at least its picture.
                val openIn = stringResource(R.string.ln_open_in_site, d.site.ifBlank { LinkTools.siteName(d.url) })
                LinkPicture(d, openIn, openSite)
                if (failed) {
                    Text(stringResource(if (LinkTools.isYouTube(d.url)) R.string.ln_player_yt_failed else R.string.ln_player_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    androidx.compose.material3.TextButton(onClick = openSite) { Text(openIn) }
                }
            }
            Text(d.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 2)
            // Stars, pin, reading the page offline, and the next one in the watch-later queue.
            Row(verticalAlignment = Alignment.CenterVertically) {
                (1..5).forEach { n ->
                    Text(if (n <= d.rating) "★" else "☆", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.ln_rate, n)) { viewModel.rate(if (d.rating == n) 0 else n) }.padding(horizontal = 2.dp))
                }
                Spacer(Modifier.weight(1f))
                androidx.compose.material3.FilterChip(d.pinned, { viewModel.pin(!d.pinned) }, label = { Text("📌 " + stringResource(if (d.pinned) R.string.ln_unpin else R.string.ln_pin)) })
            }
            // Its folder; your AI can suggest one of your folders.
            val folders by viewModel.folders.collectAsStateWithLifecycle()
            val suggested by viewModel.suggested.collectAsStateWithLifecycle()
            val asking by viewModel.asking.collectAsStateWithLifecycle()
            if (folders.isNotEmpty()) Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("📁", style = MaterialTheme.typography.titleMedium)
                folders.sortedBy { it.title.lowercase() }.forEach { fr ->
                    androidx.compose.material3.FilterChip(rec.parentId == fr.id, { viewModel.moveTo(if (rec.parentId == fr.id) null else fr.id) }, label = { Text(fr.title) })
                }
                if (asking) CircularProgressIndicator(Modifier.padding(4.dp))
                else androidx.compose.material3.AssistChip(viewModel::suggestFolder, { Text("✨ " + stringResource(R.string.ln_suggest_folder)) })
            }
            suggested?.let { sid -> folders.firstOrNull { it.id == sid } }?.takeIf { it.id != rec.parentId }?.let { fr ->
                androidx.compose.material3.AssistChip({ viewModel.moveTo(fr.id) }, { Text(stringResource(R.string.ln_move_to_suggested, fr.title)) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!d.video) androidx.compose.material3.AssistChip(viewModel::openReader, { Text("📖 " + stringResource(R.string.ln_reader)) })
                if (d.later) androidx.compose.material3.AssistChip({ viewModel.next(onOpenLink) }, { Text("⏭ " + stringResource(R.string.ln_play_next)) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.ln_copy), {
                    com.lifora.core.data.capture.ClipboardHub.copy(context, "link", d.url)
                })
                ActionIcon(Icons.Outlined.Share, stringResource(R.string.ln_share), {
                    com.lifora.core.data.capture.ClipboardHub.share(context, rec.title + "\n" + d.url + (rec.body.takeIf { it.isNotBlank() }?.let { "\n\n" + it } ?: ""), rec.title)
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
            var tagText by rememberSaveable(rec.tags.joinToString()) { mutableStateOf(rec.tags.joinToString(", ")) }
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
    // Reader mode: the page's own words, kept for reading offline.
    val readerOpen by viewModel.readerOpen.collectAsStateWithLifecycle()
    val reading by viewModel.reading.collectAsStateWithLifecycle()
    if (readerOpen) {
        Dialog(onDismissRequest = { viewModel.readerOpen.value = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(rec?.title.orEmpty(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        androidx.compose.material3.TextButton(onClick = { viewModel.readerOpen.value = false }) { Text(stringResource(R.string.ln_reader_close)) }
                    }
                    when (val t = reading) {
                        "" -> CircularProgressIndicator(Modifier.padding(24.dp))
                        null -> Text(stringResource(R.string.ln_reader_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        else -> Text(t, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.3f), modifier = Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp))
                    }
                }
            }
        }
    }
}

/**
 * The link's player on its page. Playback belongs to [com.lifora.feature.inbox.player.PlayerHost], so it keeps going
 * in the small player when you leave the page and in picture-in-picture when you leave Lifora. YouTube runs through
 * its player API (speed, skip, next in a playlist, where you were); a media file plays in Lifora's own player.
 */
@Composable
private fun VideoPlayer(id: String, title: String, d: LinkData, startAt: Long, onFail: () -> Unit) {
    val url = d.url
    val context = LocalContext.current
    val host = com.lifora.feature.inbox.player.PlayerHost
    LaunchedEffect(id) { host.play(context, id, title, url, startAt) }
    DisposableEffect(id) {
        host.onDetail.value = id
        onDispose { if (host.onDetail.value == id) host.onDetail.value = null }
    }
    val failed by host.failed.collectAsStateWithLifecycle()
    val loading by host.loading.collectAsStateWithLifecycle()
    LaunchedEffect(failed) { if (failed == id) onFail() }
    val audio = LinkTools.isAudio(url)
    Box(Modifier.fillMaxWidth().aspectRatio(if (audio) 4f else 16f / 9f).clip(RoundedCornerShape(16.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
        com.lifora.feature.inbox.player.PlayerSlot("detail", Modifier.fillMaxSize())
        if (loading) {
            // The video's picture until it can play.
            rememberLinkPicture(d.image, d.url, maxPx = 900)?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
            CircularProgressIndicator(color = Color.White)
        }
    }
    var speed by remember { mutableStateOf(1f) }
    val ytList = remember(url) { if (LinkTools.isYouTube(url)) Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1) else null }
    val now by host.now.collectAsStateWithLifecycle()
    if (LinkTools.isYouTube(url) || now?.file == true) {
        // Speed, 10 seconds back / forward, next in a playlist.
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.TextButton(onClick = { host.seekBy(-10) }) { Text("⏪ 10s") }
            androidx.compose.material3.TextButton(onClick = { host.seekBy(10) }) { Text("10s ⏩") }
            listOf(0.5f, 1f, 1.25f, 1.5f, 2f).forEach { r ->
                androidx.compose.material3.FilterChip(speed == r, { speed = r; host.speed(r) }, label = { Text("${r}x".replace(".0x", "x")) })
            }
            if (ytList != null) androidx.compose.material3.TextButton(onClick = { host.command("lifora('next',0)") }) { Text(stringResource(R.string.ln_next_video)) }
        }
    }
    // The site's ⛶ button: full screen, turned sideways.
    val fullView by host.full.collectAsStateWithLifecycle()
    fullView?.let { (view, callback) ->
        val activity = context.findActivity()
        DisposableEffect(view) {
            val before = activity?.requestedOrientation
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose { activity?.requestedOrientation = before ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
        Dialog(
            onDismissRequest = { callback.onCustomViewHidden(); host.full.value = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            AndroidView(
                factory = { (view.parent as? ViewGroup)?.removeView(view); FrameLayout(it).apply { setBackgroundColor(android.graphics.Color.BLACK); addView(view, FrameLayout.LayoutParams(-1, -1)) } },
                modifier = Modifier.fillMaxSize().background(Color.Black),
            )
        }
    }
}

/**
 * The page the YouTube player runs in: YouTube's IFrame Player API, so Lifora knows when a video cannot play here
 * (errors 2, 5, 100, 101, 150, 153), where it is (kept every 5 seconds and on pause) and can change speed and skip.
 */
internal fun youTubePage(videoId: String?, list: String?, start: Long): String {
    val target = when {
        videoId != null -> "videoId:'$videoId',"
        list != null -> ""
        else -> ""
    }
    val listVars = if (videoId == null && list != null) "listType:'playlist',list:'$list'," else ""
    return """<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;background:#000;height:100%;overflow:hidden}#p{position:absolute;inset:0;width:100%;height:100%}</style></head>
<body><div id="p"></div><script src="https://www.youtube.com/iframe_api"></script><script>
var player;
function send(k,a,b){try{LiforaPlayer.postMessage(k+'|'+(a==null?'':a)+'|'+(b==null?'':b))}catch(e){}}
function report(){try{if(player&&player.getCurrentTime){send('progress',player.getCurrentTime(),player.getDuration()||0)}}catch(e){}}
function onYouTubeIframeAPIReady(){player=new YT.Player('p',{$target playerVars:{playsinline:1,rel:0,modestbranding:1,start:$start,$listVars},
events:{onReady:function(){send('ready')},onError:function(e){send('error',e.data)},onStateChange:function(e){send('state',e.data);if(e.data==2||e.data==0){report()}}}});
setInterval(function(){if(player&&player.getPlayerState&&player.getPlayerState()==1){report()}},5000);}
function lifora(cmd,v){if(!player)return;if(cmd=='rate')player.setPlaybackRate(v);if(cmd=='seek')player.seekTo(Math.max(0,player.getCurrentTime()+v),true);if(cmd=='next')player.nextVideo();if(cmd=='pause')player.pauseVideo();if(cmd=='play')player.playVideo();}
</script></body></html>"""
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
