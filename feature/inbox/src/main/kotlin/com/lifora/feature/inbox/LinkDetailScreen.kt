package com.lifora.feature.inbox

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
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
            LinkTools.embedUrl(d.url)?.let { embed -> VideoPlayer(embed) }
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

/** The site's own embedded player in a small web view (needs the internet; nothing is downloaded). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun VideoPlayer(embed: String) {
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = true
                webChromeClient = WebChromeClient()
                loadDataWithBaseURL(
                    "https://lifora.app/",
                    """<html><body style="margin:0;background:#000"><iframe src="$embed" style="border:0;width:100%;height:100%;position:absolute;inset:0"
                       allow="autoplay; encrypted-media; picture-in-picture; fullscreen" allowfullscreen></iframe></body></html>""",
                    "text/html", "utf-8", null,
                )
            }
        },
        onRelease = { it.destroy() },
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)),
    )
}
