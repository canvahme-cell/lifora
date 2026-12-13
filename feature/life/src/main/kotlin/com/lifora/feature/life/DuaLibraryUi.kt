package com.lifora.feature.life

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.ui.FormSheet
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.model.records.AlertStyle
import com.lifora.core.model.records.Dua
import com.lifora.core.model.records.DuaGroups
import com.lifora.core.model.records.DuaLibrary
import com.lifora.core.model.records.DuaRefs
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.lifora.core.ui.R as UiR

/**
 * Which duas the user has checked against their references (id → when), kept on the phone. Nothing in the library is
 * marked checked until a person has read the reference and confirmed it.
 */
internal object DuaChecks {
    private val state = MutableStateFlow<Map<String, Long>?>(null)
    private fun prefs(c: Context) = c.getSharedPreferences("dua_checks", Context.MODE_PRIVATE)

    fun all(c: Context): StateFlow<Map<String, Long>?> {
        if (state.value == null) state.value = prefs(c).all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()
        return state
    }

    fun set(c: Context, id: String, checked: Boolean) {
        val now = System.currentTimeMillis()
        prefs(c).edit().apply { if (checked) putLong(id, now) else remove(id) }.apply()
        state.value = (state.value ?: emptyMap()).let { if (checked) it + (id to now) else it - id }
    }
}

/**
 * A dua in full: the Arabic of each part (🔊 to hear it), how to say it, its meaning, its virtue, and its references —
 * each opens the hadith or ayah in a page inside Lifora, plus a search on sunnah.com by its own Arabic words — with
 * "I checked it" to mark it checked after reading the reference.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DuaBody(d: Dua, bn: Boolean) {
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    val checks by DuaChecks.all(context).collectAsState()
    var page by remember { mutableStateOf<Pair<String, String>?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        d.steps.forEach { s ->
            Text(
                s.arabic, fontSize = 22.sp, lineHeight = 40.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End,
                style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Rtl),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.say + if (s.count > 1) "  ×" + f.number(s.count.toLong()) else "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                TextButton(onClick = { ArabicVoice.speak(context, s.arabic) }) { Text("🔊") }
            }
        }
        Text("📖 " + (if (bn) d.meaningBn else d.meaningEn), style = MaterialTheme.typography.bodyMedium)
        val virtue = if (bn) d.virtueBn else d.virtueEn
        if (virtue.isNotBlank()) {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f), RoundedCornerShape(14.dp)).padding(12.dp),
            ) {
                Text("✨ " + stringResource(R.string.dua_virtue), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(virtue, style = MaterialTheme.typography.bodyMedium)
            }
        }
        // The references: each opens its hadith / ayah; the search finds the text itself.
        Text("📚 " + stringResource(R.string.dua_refs), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DuaRefs.parse(d.source).forEach { r -> AssistChip(onClick = { page = r.label to r.url }, label = { Text(r.label + "  ↗") }) }
            AssistChip(onClick = { page = context.getString(R.string.dua_search_title) to DuaRefs.searchUrl(d.steps.first().arabic) }, label = { Text("🔎 " + stringResource(R.string.dua_search)) })
        }
        Text(d.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val checkedAt = checks?.get(d.id)
        if (checkedAt != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("✅ " + stringResource(R.string.dua_checked_on, f.date(checkedAt)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                TextButton(onClick = { DuaChecks.set(context, d.id, false) }) { Text(stringResource(R.string.dua_uncheck)) }
            }
        } else {
            com.lifora.core.designsystem.component.GlassButton("☑️ " + stringResource(R.string.dua_check), { DuaChecks.set(context, d.id, true) }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.dua_check_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    page?.let { (title, url) -> WebPageDialog(title, url) { page = null } }
}

/** A web page inside Lifora (a hadith on sunnah.com, an ayah on quran.com), with a button to open it in the browser. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WebPageDialog(title: String, url: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Icons.Outlined.Close, stringResource(UiR.string.action_close), onDismiss)
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(Uri.parse(url).host.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ActionIcon(Icons.Outlined.OpenInBrowser, stringResource(R.string.dua_open_browser), {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                })
            }
            if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        webChromeClient = object : android.webkit.WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
                        }
                        loadUrl(url)
                    }
                },
                modifier = Modifier.fillMaxSize(),
                onRelease = { it.destroy() },
            )
        }
    }
}

/**
 * The dua and zikr library: search (title, meaning, source), groups, "checked / not checked yet", and how many are
 * checked; open one to read it, check its references, or make it a habit with its own times and reminder type.
 */
@Composable
internal fun DuaLibraryDialog(onMake: (Dua, Boolean, List<String>, String) -> Unit, onDismiss: () -> Unit) {
    val bn = isBangla()
    val context = LocalContext.current
    val f = LocalAppFormatter.current
    val checks by DuaChecks.all(context).collectAsState()
    var group by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var onlyUnchecked by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var made by remember { mutableStateOf(setOf<String>()) }
    var making by remember { mutableStateOf<Dua?>(null) }
    var session by remember { mutableStateOf<List<Dua>?>(null) }
    session?.let { list -> AdhkarSession(list, bn) { session = null } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Icons.Outlined.Close, stringResource(UiR.string.action_back), onDismiss)
                Column(Modifier.weight(1f)) {
                    Text("📿 " + stringResource(R.string.hb_library), style = MaterialTheme.typography.titleLarge)
                    val checked = DuaLibrary.all.count { checks?.containsKey(it.id) == true }
                    Text(
                        stringResource(R.string.dua_count, f.number(DuaLibrary.all.size.toLong()), f.number(checked.toLong())),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // Say the morning / evening adhkar one after another, with a counter for each.
            GradientButton("🌅 " + stringResource(R.string.hb_adhkar_start), { session = DuaLibrary.all.filter { it.group == DuaGroups.MORNING_EVENING } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
            LiforaTextField(query, { query = it }, stringResource(R.string.dua_search_field), modifier = Modifier.padding(horizontal = 12.dp), leading = Icons.Outlined.Search)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(onlyUnchecked, { onlyUnchecked = !onlyUnchecked }, label = { Text("☑️ " + stringResource(R.string.dua_unchecked)) })
                FilterChip(group.isEmpty(), { group = "" }, label = { Text(stringResource(R.string.hb_all)) })
                DuaGroups.all.forEach { g ->
                    val n = DuaLibrary.all.count { it.group == g }
                    if (n > 0) FilterChip(group == g, { group = if (group == g) "" else g }, label = { Text(groupName(g, bn) + " · " + f.number(n.toLong())) })
                }
            }
            val q = query.trim().lowercase()
            val shown = DuaLibrary.all
                .filter { group.isEmpty() || it.group == group }
                .filter { !onlyUnchecked || checks?.containsKey(it.id) != true }
                .filter { d -> q.isEmpty() || listOf(d.titleBn, d.titleEn, d.meaningBn, d.meaningEn, d.source, d.virtueBn, d.steps.first().say).any { it.lowercase().contains(q) } }
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(stringResource(R.string.hb_library_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (shown.isEmpty()) item { Text(stringResource(R.string.dua_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(shown, key = { it.id }) { d ->
                    val isChecked = checks?.containsKey(d.id) == true
                    GlassCard(Modifier.fillMaxWidth(), onClick = { open = if (open == d.id) null else d.id }, contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (bn) d.titleBn else d.titleEn, style = MaterialTheme.typography.titleMedium)
                                Text(groupName(d.group, bn) + " · " + d.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                if ((if (bn) d.virtueBn else d.virtueEn).isNotBlank()) Text("✨ " + stringResource(R.string.dua_virtue), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                if (d.total > 1) Text("×" + f.number(d.total.toLong()), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    if (isChecked) "✅ " + stringResource(R.string.dua_checked) else stringResource(R.string.dua_not_checked),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (open == d.id) {
                            Spacer(Modifier.height(8.dp))
                            DuaBody(d, bn)
                            Spacer(Modifier.height(6.dp))
                            GradientButton(
                                if (d.id in made) "✓ " + stringResource(R.string.hb_made) else "📿 " + stringResource(R.string.hb_make_habit),
                                { making = d }, enabled = d.id !in made, modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
    making?.let { d ->
        DuaHabitSetup(d, bn, onDismiss = { making = null }) { times, alert ->
            onMake(d, bn, times, alert)
            made = made + d.id
            making = null
        }
    }
}

/** Making a habit from a dua: its times (its own suggestions ready) and how its reminders ring. */
@Composable
private fun DuaHabitSetup(d: Dua, bn: Boolean, onDismiss: () -> Unit, onConfirm: (List<String>, String) -> Unit) {
    var times by remember(d.id) { mutableStateOf(d.times) }
    var alert by remember(d.id) { mutableStateOf("") }
    val presets = d.times.map { t -> runCatching { java.time.LocalTime.parse(t) }.getOrNull() }.filterNotNull().map { com.lifora.core.ui.TimePreset(it, "📿") }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(if (bn) d.titleBn else d.titleEn) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                com.lifora.core.ui.TimesEditor(stringResource(R.string.hb_reminders), times, { times = it }, presets = presets.ifEmpty { null })
                if (times.isEmpty()) Text(stringResource(R.string.dua_no_reminder), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else AlertChoice(AlertStyle.entries.firstOrNull { it.name == alert }) { alert = it?.name.orEmpty() }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(times, alert) }) { Text("📿 " + stringResource(R.string.hb_make_habit)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}
