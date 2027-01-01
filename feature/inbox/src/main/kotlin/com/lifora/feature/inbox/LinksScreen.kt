package com.lifora.feature.inbox

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.ai.LinkRepository
import com.lifora.core.data.capture.ClipboardHub
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.records.LinkData
import com.lifora.core.model.records.LinkFolderData
import com.lifora.core.model.records.LinkKind
import com.lifora.core.model.records.LinkTools
import com.lifora.core.model.records.Record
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
class LinksViewModel @Inject constructor(val repo: LinkRepository, private val records: com.lifora.core.data.records.RecordRepository) : ViewModel() {
    val links: StateFlow<List<Record>> = repo.links.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val folders: StateFlow<List<Record>> = repo.folders.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val busy = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())

    init {
        viewModelScope.launch {
            runCatching { repo.ensureKeys() }
            // Links saved offline, or before Lifora could read Facebook, get their title and picture now.
            runCatching { repo.fillMissing() }
        }
    }

    fun refresh(id: String) = viewModelScope.launch {
        busy.value = busy.value + id
        try { runCatching { repo.fill(id) } } finally { busy.value = busy.value - id }
    }

    /** One link or many pasted together: each is saved once. Returns how many were new through [done]. */
    fun add(text: String, done: (Int) -> Unit = {}) = viewModelScope.launch {
        val all = LinkTools.allLinks(text)
        val n = if (all.size == 1) { LinkTools.onlyLink(text)?.let { (u, h) -> if (repo.saveWithStatus(u, h).second) 0 else 1 } ?: repo.saveAll(all.map { it to "" }) } else repo.saveAll(all.map { it to "" })
        done(n)
    }
    fun importBookmarks(html: String, done: (Int) -> Unit) = viewModelScope.launch { done(repo.saveAll(LinkTools.bookmarks(html))) }
    fun opened(r: Record) = viewModelScope.launch { repo.markOpened(r) }
    fun delete(ids: Collection<String>) = viewModelScope.launch { ids.forEach { repo.delete(it) } }
    fun restore(ids: Collection<String>) = viewModelScope.launch { ids.forEach { records.restore(it) } }
    fun later(id: String, on: Boolean) = viewModelScope.launch { repo.setLater(id, on) }
    fun pin(id: String, on: Boolean) = viewModelScope.launch { repo.setPinned(id, on) }
    fun move(ids: Collection<String>, folder: String?, always: String?) = viewModelScope.launch {
        repo.move(ids, folder)
        if (always != null && folder != null) repo.alwaysTo(always, folder)
    }
    fun saveFolder(id: String, title: String, icon: String, color: Long, parent: String?) = viewModelScope.launch { repo.saveFolder(id, title, icon, color, parent) }
    /** Moves a link one place up or down in the watch-later queue ([order] is the queue as shown). */
    fun moveInQueue(order: List<String>, id: String, delta: Int) = viewModelScope.launch {
        val l = order.toMutableList()
        val i = l.indexOf(id)
        val j = i + delta
        if (i < 0 || j !in l.indices) return@launch
        l.add(j, l.removeAt(i))
        repo.setQueue(l)
    }
    fun deleteFolder(id: String) = viewModelScope.launch { repo.deleteFolder(id) }
}

/** How the list is ordered. */
private enum class LinkSort { NEW, OLD, TITLE, SITE, UNWATCHED }

/**
 * Saved links and videos (copied or shared from WhatsApp, YouTube, Facebook…): folders on top (with rules: "this
 * site always here"), kinds worked out from the address (YouTube, Facebook, articles, PDF, shops, code, documents,
 * news), order, pictures, how much of a video was watched. Swipe right = watch later, left = delete (Undo);
 * long-press to choose several and move, share or delete them.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LinksScreen(onBack: () -> Unit, onOpen: (String) -> Unit = {}, viewModel: LinksViewModel = hiltViewModel()) {
    val all by viewModel.links.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var query by rememberSaveable { mutableStateOf("") }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(LinkSort.NEW) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<Record?>(null) }
    var newFolder by rememberSaveable { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Set<String>?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val deletedMsg = stringResource(R.string.ln_deleted)
    val undo = stringResource(R.string.cb_undo)
    val addedMsg = stringResource(R.string.ln_added_n)
    val bookmarks = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { u ->
            val html = runCatching { context.contentResolver.openInputStream(u)?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty()
            viewModel.importBookmarks(html) { n -> scope.launch { snackbar.showSnackbar(addedMsg.format(n)) } }
        }
    }
    // Export: every link as a bookmarks file any browser can import, by folder.
    val exportedMsg = stringResource(R.string.ln_exported)
    val exportTo = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/html")) { uri ->
        uri?.let { u ->
            val names = folders.associate { it.id to it.title }
            val html = LinkTools.toBookmarks(all.map { r -> Triple(r.title, runCatching { r.typed<LinkData>().url }.getOrDefault(""), r.parentId?.let { names[it] }.orEmpty()) }.filter { it.second.isNotBlank() })
            val ok = runCatching { context.contentResolver.openOutputStream(u)?.use { it.write(html.toByteArray()) } != null }.getOrDefault(false)
            if (ok) scope.launch { snackbar.showSnackbar(exportedMsg.format(all.size)) }
        }
    }
    fun delete(ids: Set<String>) {
        viewModel.delete(ids)
        selected = emptySet()
        scope.launch { if (snackbar.showSnackbar(deletedMsg.format(ids.size), actionLabel = undo, withDismissAction = true) == SnackbarResult.ActionPerformed) viewModel.restore(ids) }
    }

    val data = all.associate { it.id to (runCatching { it.typed<LinkData>() }.getOrNull() ?: LinkData("")) }
    val kinds = all.groupBy { LinkTools.kind(data[it.id]?.url.orEmpty()) }
    val parentOf = folders.associate { it.id to it.parentId?.takeIf { p -> folders.any { f -> f.id == p } } }
    val inFolder = folder?.let { com.lifora.core.model.records.LinkFolders.withChildren(it, parentOf) }
    val rows = all.filter { inFolder == null || it.parentId in inFolder }
        .filter { r ->
            val d = data.getValue(r.id)
            when (kind) {
                null -> true
                "LATER" -> d.later && !d.watched
                "VIDEO_ANY" -> d.video
                else -> LinkTools.kind(d.url).name == kind
            }
        }
        .filter { r -> val d = data.getValue(r.id); query.isBlank() || listOf(r.title, r.body, d.url, d.site).any { it.contains(query, ignoreCase = true) } || r.tags.any { it.contains(query, ignoreCase = true) } }
        .let { l ->
            val added = { r: Record -> maxOf(r.createdAt, data.getValue(r.id).addedAt) }
            val sorted = when (sort) {
                LinkSort.NEW -> l.sortedByDescending(added)
                LinkSort.OLD -> l.sortedBy(added)
                LinkSort.TITLE -> l.sortedBy { it.title.lowercase() }
                LinkSort.SITE -> l.sortedBy { data.getValue(it.id).site.lowercase() }
                LinkSort.UNWATCHED -> l.sortedWith(compareBy<Record> { data.getValue(it.id).watched || data.getValue(it.id).opened }.thenByDescending(added))
            }
            // The watch-later list follows the queue's own order.
            if (kind == "LATER") l.sortedWith(compareBy<Record> { data.getValue(it.id).queue.takeIf { q -> q > 0 } ?: Int.MAX_VALUE }.thenBy(added))
            else sorted.sortedByDescending { data.getValue(it.id).pinned }
        }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selected.isEmpty()) {
                LiforaTopBar(stringResource(R.string.ln_title), onBack = onBack, backDescription = stringResource(R.string.ln_back), actions = {
                    ActionIcon(Icons.Outlined.UploadFile, stringResource(R.string.ln_import), { bookmarks.launch(arrayOf("text/html", "*/*")) })
                    ActionIcon(Icons.Outlined.Download, stringResource(R.string.ln_export), { exportTo.launch("lifora-links.html") })
                    InfoTip(stringResource(R.string.ln_title), stringResource(R.string.ln_info))
                })
            } else {
                val chosen = all.filter { it.id in selected }
                LiforaTopBar(stringResource(R.string.cb_selected, selected.size), onBack = { selected = emptySet() }, backDescription = stringResource(R.string.cb_clear_selection), actions = {
                    ActionIcon(Icons.Outlined.DriveFileMove, stringResource(R.string.ln_move), { moving = selected })
                    ActionIcon(Icons.Outlined.Share, stringResource(R.string.ln_share), { ClipboardHub.share(context, chosen.joinToString("\n\n") { it.title + "\n" + data.getValue(it.id).url }); selected = emptySet() })
                    ActionIcon(Icons.Outlined.Delete, stringResource(R.string.ln_delete), { delete(selected) })
                })
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(query, { query = it }, placeholder = { Text(stringResource(R.string.ln_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                // Folders, then kinds and order.
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(folder == null, { folder = null }, label = { Text(stringResource(R.string.ln_all_folders)) })
                    // Top-level folders; a chosen folder's own folders show in the row below.
                    folders.filter { parentOf[it.id] == null }.sortedBy { it.title.lowercase() }.forEach { fr ->
                        FolderChip(fr, folder, all.count { l -> l.parentId in com.lifora.core.model.records.LinkFolders.withChildren(fr.id, parentOf) }, f) { folder = if (folder == fr.id) null else fr.id }
                    }
                    ActionIcon(Icons.Outlined.CreateNewFolder, stringResource(R.string.ln_new_folder), { newFolder = true })
                    folder?.let { id -> folders.firstOrNull { it.id == id }?.let { fr -> TextButton(onClick = { editingFolder = fr }) { Text(stringResource(R.string.ln_edit_folder)) } } }
                }
                val chosen = folders.firstOrNull { it.id == folder }
                val subs = chosen?.let { c -> folders.filter { parentOf[it.id] == c.id || (parentOf[c.id] != null && parentOf[it.id] == parentOf[c.id]) } }.orEmpty()
                if (subs.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    chosen?.let { c -> parentOf[c.id]?.let { p -> TextButton(onClick = { folder = p }) { Text("↑ " + folders.firstOrNull { it.id == p }?.title.orEmpty()) } } }
                    subs.sortedBy { it.title.lowercase() }.forEach { fr ->
                        FolderChip(fr, folder, all.count { l -> l.parentId in com.lifora.core.model.records.LinkFolders.withChildren(fr.id, parentOf) }, f) { folder = fr.id }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(kind == null, { kind = null }, label = { Text(stringResource(R.string.ln_all)) })
                    FilterChip(kind == "LATER", { kind = if (kind == "LATER") null else "LATER" }, label = { Text(stringResource(R.string.ln_later)) })
                    FilterChip(kind == "VIDEO_ANY", { kind = if (kind == "VIDEO_ANY") null else "VIDEO_ANY" }, label = { Text(stringResource(R.string.ln_videos)) })
                    LinkKind.entries.filter { it != LinkKind.OTHER && kinds.containsKey(it) }.forEach { k ->
                        FilterChip(kind == k.name, { kind = if (kind == k.name) null else k.name }, label = { Text(kindName(k)) })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinkSort.entries.forEach { s -> FilterChip(sort == s, { sort = s }, label = { Text(sortName(s)) }) }
                }
            }
            Box(Modifier.weight(1f)) {
                if (rows.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { EmptyState(Icons.Outlined.Link, stringResource(R.string.ln_empty_title), stringResource(R.string.ln_empty_msg)) }
                } else {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(rows, key = { it.id }) { r ->
                            val d = data.getValue(r.id)
                            LinkRow(
                                r, d, f, chosen = r.id in selected, selecting = selected.isNotEmpty(), busy = r.id in busy,
                                onTap = { if (selected.isNotEmpty()) selected = if (r.id in selected) selected - r.id else selected + r.id else onOpen(r.id) },
                                onLong = { selected = if (r.id in selected) selected - r.id else selected + r.id },
                                onLater = { viewModel.later(r.id, !d.later) },
                                onDelete = { delete(setOf(r.id)) },
                                onPin = { viewModel.pin(r.id, !d.pinned) },
                                onPlay = if (d.video || LinkTools.playable(d)) ({ com.lifora.feature.inbox.player.PlayerHost.play(context, r.id, r.title, d.url, d.positionSec) }) else null,
                                onOpenApp = { viewModel.opened(r); runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                                onCopy = { ClipboardHub.copy(context, "link", d.url) },
                                onShare = { ClipboardHub.share(context, r.title + "\n" + d.url + (r.body.takeIf { it.isNotBlank() }?.let { "\n\n" + it } ?: ""), r.title) },
                                onRefresh = { viewModel.refresh(r.id) },
                                onQueue = if (kind == "LATER") ({ delta -> viewModel.moveInQueue(rows.map { it.id }, r.id, delta) }) else null,
                            )
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(16.dp)) { GradientButton(stringResource(R.string.ln_add), { adding = true }, icon = Icons.Outlined.Link, modifier = Modifier.fillMaxWidth()) }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
    }
    if (adding) {
        var text by remember {
            mutableStateOf(context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.takeIf { LinkTools.allLinks(it).isNotEmpty() }.orEmpty())
        }
        val n = LinkTools.allLinks(text).size
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.ln_add)) },
            text = {
                Column {
                    OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.ln_paste)) }, maxLines = 8)
                    if (n > 1) Text(stringResource(R.string.ln_many, n), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(enabled = n > 0, onClick = { viewModel.add(text) { k -> if (n > 1) scope.launch { snackbar.showSnackbar(addedMsg.format(k)) } }; adding = false }) { Text(stringResource(R.string.ln_save)) } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.place_cancel)) } },
        )
    }
    if (newFolder || editingFolder != null) {
        val fr = editingFolder
        val fd = fr?.let { runCatching { it.typed<LinkFolderData>() }.getOrNull() } ?: LinkFolderData()
        var name by remember(fr?.id) { mutableStateOf(fr?.title.orEmpty()) }
        var icon by remember(fr?.id) { mutableStateOf(fd.icon) }
        var color by remember(fr?.id) { mutableStateOf(fd.color) }
        var parent by remember(fr?.id) { mutableStateOf(fr?.parentId ?: folder.takeIf { fr == null }) }
        // A folder cannot go inside itself or one of its own folders.
        val notInside = fr?.let { com.lifora.core.model.records.LinkFolders.withChildren(it.id, parentOf) }.orEmpty()
        AlertDialog(
            onDismissRequest = { newFolder = false; editingFolder = null },
            title = { Text(stringResource(if (fr == null) R.string.ln_new_folder else R.string.ln_edit_folder)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.ln_folder_name)) }, singleLine = true)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("📁", "🎬", "📚", "🍳", "🕌", "💻", "🛒", "🎓", "💼", "⭐", "🎵", "🏥").forEach { e ->
                            FilterChip(icon == e, { icon = e }, label = { Text(e) })
                        }
                    }
                    Text(stringResource(R.string.ln_folder_color), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0xFF6366F1, 0xFF0EA5E9, 0xFF10B981, 0xFFF59E0B, 0xFFEF4444, 0xFFEC4899, 0xFF8B5CF6, 0xFF64748B).forEach { c ->
                            Box(
                                Modifier.size(28.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(c))
                                    .then(if (color == c) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, androidx.compose.foundation.shape.CircleShape) else Modifier)
                                    .clickable(onClickLabel = stringResource(R.string.ln_folder_color)) { color = c },
                            )
                        }
                    }
                    Text(stringResource(R.string.ln_parent_folder), style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(parent == null, { parent = null }, label = { Text(stringResource(R.string.ln_top_level)) })
                        folders.filter { it.id !in notInside }.forEach { p -> FilterChip(parent == p.id, { parent = p.id }, label = { Text(p.title) }) }
                    }
                    if (fr != null) TextButton(onClick = { viewModel.deleteFolder(fr.id); if (folder == fr.id) folder = null; editingFolder = null }) {
                        Text(stringResource(R.string.ln_delete_folder), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { viewModel.saveFolder(fr?.id.orEmpty(), name, icon, color, parent); newFolder = false; editingFolder = null }) { Text(stringResource(R.string.ln_save)) } },
            dismissButton = { TextButton(onClick = { newFolder = false; editingFolder = null }) { Text(stringResource(R.string.place_cancel)) } },
        )
    }
    moving?.let { ids ->
        // One site among the chosen links: offer "always put this site's links here".
        val hosts = ids.mapNotNull { data[it]?.url }.map { LinkTools.host(it) }.distinct()
        var always by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { moving = null },
            title = { Text(stringResource(R.string.ln_move)) },
            text = {
                Column {
                    TextButton(onClick = { viewModel.move(ids, null, null); moving = null; selected = emptySet() }) { Text(stringResource(R.string.ln_no_folder)) }
                    folders.sortedBy { it.title.lowercase() }.forEach { fr ->
                        val fd = runCatching { fr.typed<LinkFolderData>() }.getOrNull() ?: LinkFolderData()
                        TextButton(onClick = { viewModel.move(ids, fr.id, if (always) hosts.singleOrNull() else null); moving = null; selected = emptySet() }) { Text(fd.icon + " " + fr.title) }
                    }
                    if (hosts.size == 1 && hosts.single().isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(always, { always = it })
                        Text(stringResource(R.string.ln_always_site, hosts.single()), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { moving = null }) { Text(stringResource(R.string.place_cancel)) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun LinkRow(
    r: Record, d: LinkData, f: com.lifora.core.ui.AppFormatter, chosen: Boolean, selecting: Boolean, busy: Boolean,
    onTap: () -> Unit, onLong: () -> Unit, onLater: () -> Unit, onDelete: () -> Unit, onPin: () -> Unit,
    onOpenApp: () -> Unit, onCopy: () -> Unit, onShare: () -> Unit, onRefresh: () -> Unit,
    onQueue: ((Int) -> Unit)? = null,
    onPlay: (() -> Unit)? = null,
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            when (v) {
                SwipeToDismissBoxValue.EndToStart -> { onDelete(); true }
                SwipeToDismissBoxValue.StartToEnd -> { onLater(); false }
                SwipeToDismissBoxValue.Settled -> false
            }
        },
    )
    SwipeToDismissBox(
        state, enableDismissFromStartToEnd = !selecting, enableDismissFromEndToStart = !selecting,
        backgroundContent = {
            // Only while swiping: the label would show through the translucent card.
            if (state.dismissDirection == SwipeToDismissBoxValue.Settled) return@SwipeToDismissBox
            val left = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            Row(
                Modifier.fillMaxSize().background(if (left) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(24.dp)).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (left) Arrangement.End else Arrangement.Start,
            ) {
                Icon(if (left) Icons.Outlined.Delete else Icons.Outlined.WatchLater, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (left) R.string.ln_delete else if (d.later) R.string.ln_later_off else R.string.ln_later_on))
            }
        },
    ) {
        GlassCard(
            Modifier.fillMaxWidth().combinedClickable(onClick = onTap, onLongClick = onLong, role = Role.Button, onLongClickLabel = stringResource(R.string.cb_choose)),
            strong = chosen,
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Thumb(d)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text((if (d.pinned) "📌 " else "") + r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (r.body.isNotBlank()) Text(r.body, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(
                            d.site.ifBlank { null }, f.date(maxOf(r.createdAt, d.addedAt)),
                            if (d.parts > 0) "📚 " + f.number(d.partsDone.toLong()) + "/" + f.number(d.parts.toLong()) else null,
                            if (d.seconds > 0) "⏱ " + LinkTools.clock(d.seconds) else null,
                            if (d.rating > 0) "⭐".repeat(d.rating) else null,
                            if (d.watched) "✓ " + stringResource(R.string.ln_watched) else null,
                            if (!d.opened) stringResource(R.string.ln_new) else null,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // How much of the video was watched.
                    if (d.video && d.seconds > 0 && d.positionSec > 0) {
                        LinearProgressIndicator(progress = { (d.positionSec.toFloat() / d.seconds).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp))
                    }
                }
            }
            if (!selecting) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    onQueue?.let { q ->
                        ActionIcon(Icons.Outlined.ArrowUpward, stringResource(R.string.ln_queue_up), { q(-1) })
                        ActionIcon(Icons.Outlined.ArrowDownward, stringResource(R.string.ln_queue_down), { q(1) })
                    }
                    // ▶ plays right here in the small player, without opening the link.
                    onPlay?.let { ActionIcon(Icons.Outlined.PlayCircle, stringResource(R.string.ln_play), it, tint = MaterialTheme.colorScheme.primary) }
                    ActionIcon(Icons.Outlined.PushPin, stringResource(if (d.pinned) R.string.ln_unpin else R.string.ln_pin), onPin, tint = if (d.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    ActionIcon(
                        if (d.later && !d.watched) Icons.Outlined.WatchLater else Icons.Outlined.Schedule,
                        stringResource(if (d.later) R.string.ln_later_off else R.string.ln_later_on), onLater,
                        tint = if (d.later && !d.watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ActionIcon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.ln_open_app), onOpenApp)
                    ActionIcon(Icons.Outlined.ContentCopy, stringResource(R.string.ln_copy), onCopy)
                    ActionIcon(Icons.Outlined.Share, stringResource(R.string.ln_share), onShare)
                    ActionIcon(Icons.Outlined.Refresh, stringResource(R.string.ln_refresh), onRefresh, enabled = !busy)
                }
            }
        }
    }
}

/** The link's picture (page image or a video's thumbnail), or its kind's icon. */
@Composable
private fun Thumb(d: LinkData) {
    val b = rememberLinkPicture(d.image, d.url)
    if (b != null) {
        Box(contentAlignment = Alignment.Center) {
            Image(b.asImageBitmap(), null, Modifier.size(width = 72.dp, height = 48.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
            if (d.video) Icon(Icons.Outlined.PlayCircle, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    } else {
        GradientIcon(
            if (d.video) Icons.Outlined.PlayCircle else Icons.Outlined.Language,
            if (d.video) listOf(Color(0xFFEF4444), Color(0xFFF97316)) else listOf(Color(0xFF0EA5E9), Color(0xFF6366F1)),
            size = 40.dp, iconSize = 22.dp, shape = RoundedCornerShape(12.dp),
        )
    }
}

@Composable
private fun kindName(k: LinkKind): String = stringResource(
    when (k) {
        LinkKind.YOUTUBE -> R.string.lk_youtube
        LinkKind.FACEBOOK -> R.string.lk_facebook
        LinkKind.VIDEO -> R.string.lk_video
        LinkKind.ARTICLE -> R.string.lk_article
        LinkKind.PDF -> R.string.lk_pdf
        LinkKind.SHOPPING -> R.string.lk_shopping
        LinkKind.CODE -> R.string.lk_code
        LinkKind.DOCUMENT -> R.string.lk_document
        LinkKind.NEWS -> R.string.lk_news
        LinkKind.OTHER -> R.string.lk_other
    },
)

@Composable
private fun sortName(s: LinkSort): String = stringResource(
    when (s) {
        LinkSort.NEW -> R.string.ls_new
        LinkSort.OLD -> R.string.ls_old
        LinkSort.TITLE -> R.string.ls_title
        LinkSort.SITE -> R.string.ls_site
        LinkSort.UNWATCHED -> R.string.ls_unwatched
    },
)

/** A folder as a chip: its colour, emoji, name and how many links it holds (with its own folders). */
@Composable
private fun FolderChip(fr: Record, selected: String?, count: Int, f: com.lifora.core.ui.AppFormatter, onClick: () -> Unit) {
    val fd = runCatching { fr.typed<LinkFolderData>() }.getOrNull() ?: LinkFolderData()
    FilterChip(
        selected == fr.id, onClick,
        label = { Text(fd.icon + " " + fr.title + " · " + f.number(count.toLong())) },
        leadingIcon = { Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(fd.color))) },
    )
}
