package com.lifora.feature.inbox

import androidx.compose.foundation.horizontalScroll
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.ai.LinkRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.records.LinkData
import com.lifora.core.model.records.LinkTools
import com.lifora.core.model.records.Record
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable data object LinksRoute

@HiltViewModel
class LinksViewModel @Inject constructor(val repo: LinkRepository) : ViewModel() {
    val links: StateFlow<List<Record>> = repo.links.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val busy = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())

    fun refresh(id: String) = viewModelScope.launch {
        busy.value = busy.value + id
        try { runCatching { repo.fill(id) } } finally { busy.value = busy.value - id }
    }

    fun add(text: String) = viewModelScope.launch { LinkTools.onlyLink(text)?.let { (u, h) -> repo.save(u, h) } }
    fun opened(r: Record) = viewModelScope.launch { repo.markOpened(r) }
    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }
    fun later(id: String, on: Boolean) = viewModelScope.launch { repo.setLater(id, on) }
}

/**
 * Saved links and videos (copied or shared from WhatsApp, YouTube, Facebook…): title, site and a short description.
 * Tap to open; copy, share, read the details again, or delete.
 */
@Composable
fun LinksScreen(onBack: () -> Unit, onOpen: (String) -> Unit = {}, viewModel: LinksViewModel = hiltViewModel()) {
    val all by viewModel.links.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(0) } // 0 all, 1 videos, 2 web, 3 watch later
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Record?>(null) }
    var tag by rememberSaveable { mutableStateOf("") }
    val tags = all.flatMap { it.tags }.distinct().sorted()
    val rows = all.filter { tag.isEmpty() || tag in it.tags }.map { it to (runCatching { it.typed<LinkData>() }.getOrNull() ?: LinkData("")) }
        .filter { (_, d) -> when (filter) { 0 -> true; 1 -> d.video; 2 -> !d.video; else -> d.later && !d.watched } }
        .filter { (r, d) -> query.isBlank() || listOf(r.title, r.body, d.url, d.site).any { it.contains(query, ignoreCase = true) } }
        .sortedByDescending { it.first.createdAt }
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.ln_title), onBack = onBack, backDescription = stringResource(R.string.ln_back), actions = {
            InfoTip(stringResource(R.string.ln_title), stringResource(R.string.ln_info))
        })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(query, { query = it }, placeholder = { Text(stringResource(R.string.ln_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.ln_all, R.string.ln_videos, R.string.ln_sites, R.string.ln_later).forEachIndexed { i, l -> FilterChip(filter == i, { filter = i }, label = { Text(stringResource(l)) }) }
            }
            // Folders: the tags given to links.
            if (tags.isNotEmpty()) Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { t -> FilterChip(tag == t, { tag = if (tag == t) "" else t }, label = { Text("📁 $t") }) }
            }
        }
        Box(Modifier.weight(1f)) {
            if (rows.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { EmptyState(Icons.Outlined.Link, stringResource(R.string.ln_empty_title), stringResource(R.string.ln_empty_msg)) }
            } else {
                LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(rows, key = { it.first.id }) { (r, d) ->
                        GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(r.id) }) {
                            Row(verticalAlignment = Alignment.Top) {
                                GradientIcon(
                                    if (d.video) Icons.Outlined.PlayCircle else Icons.Outlined.Language,
                                    if (d.video) listOf(Color(0xFFEF4444), Color(0xFFF97316)) else listOf(Color(0xFF0EA5E9), Color(0xFF6366F1)),
                                    size = 40.dp, iconSize = 22.dp, shape = RoundedCornerShape(12.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (r.body.isNotBlank()) Text(r.body, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOfNotNull(d.site.ifBlank { null }, f.date(r.createdAt), if (d.parts > 0) "📚 " + f.number(d.partsDone.toLong()) + "/" + f.number(d.parts.toLong()) else null, if (d.source == "ai") stringResource(R.string.ln_by_ai) else null, if (d.seconds > 0) "⏱ " + LinkTools.clock(d.seconds) else null, if (d.watched) "✓ " + stringResource(R.string.ln_watched) else null, if (!d.opened) stringResource(R.string.ln_new) else null).joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                ActionIcon(
                                    if (d.later && !d.watched) Icons.Outlined.WatchLater else Icons.Outlined.Schedule,
                                    stringResource(if (d.later) R.string.ln_later_off else R.string.ln_later_on),
                                    { viewModel.later(r.id, !d.later) },
                                    tint = if (d.later && !d.watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                ActionIcon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.ln_open_app), {
                                    viewModel.opened(r)
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                })
                                ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.ln_copy), {
                                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("link", d.url))
                                })
                                ActionIcon(Icons.Outlined.Share, stringResource(R.string.ln_share), {
                                    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, r.title + "\n" + d.url), null)) }
                                })
                                ActionIcon(Icons.Outlined.Refresh, stringResource(R.string.ln_refresh), { viewModel.refresh(r.id) }, enabled = r.id !in busy)
                                ActionIcon(Icons.Outlined.Delete, stringResource(R.string.ln_delete), { deleting = r })
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(16.dp)) { GradientButton(stringResource(R.string.ln_add), { adding = true }, icon = Icons.Outlined.Link, modifier = Modifier.fillMaxWidth()) }
    }
    if (adding) {
        var text by remember {
            mutableStateOf(context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.takeIf { LinkTools.onlyLink(it) != null }.orEmpty())
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.ln_add)) },
            text = { OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.ln_paste)) }) },
            confirmButton = { androidx.compose.material3.TextButton(enabled = LinkTools.onlyLink(text) != null, onClick = { viewModel.add(text); adding = false }) { Text(stringResource(R.string.ln_save)) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { adding = false }) { Text(stringResource(R.string.place_cancel)) } },
        )
    }
    deleting?.let { r -> ConfirmDialog(stringResource(R.string.ln_delete_q), r.title, stringResource(R.string.ln_delete), { viewModel.delete(r.id) }, { deleting = null }) }
}
