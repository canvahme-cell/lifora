package com.lifora.feature.inbox

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ContentPasteGo
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.smart.AcceptResult
import com.lifora.core.data.smart.SmartInboxRepository
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.InboxItem
import com.lifora.core.model.finance.Category
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.ui.label
import androidx.compose.foundation.horizontalScroll
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where a capture is in its short life. */
sealed interface CapturePhase {
    data object Editing : CapturePhase
    data object Saving : CapturePhase
    data class Saved(val item: InboxItem, val proposal: SmartProposal) : CapturePhase
    data class Added(val kind: SmartKind) : CapturePhase
    /** Several messages pasted at once were saved as [added] items; [skipped] were already in Lifora. */
    data class Many(val added: Int, val skipped: Int) : CapturePhase
    /** Just a link: kept in the Links section with its title (not the Inbox). */
    data class LinkSaved(val title: String, val again: Boolean = false) : CapturePhase
}

/** One capture: live suggestion while typing, save to Inbox, or add it straight away. Used by every way in. */
@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class CaptureFlowViewModel @Inject constructor(
    private val inbox: InboxRepository,
    private val smart: SmartInboxRepository,
    finance: FinanceRepository,
    records: com.lifora.core.data.records.RecordRepository,
    private val links: com.lifora.core.ai.LinkRepository,
    private val sorter: com.lifora.core.ai.InboxSorter,
    private val secrets: com.lifora.core.data.secrets.SecretsRepository,
    private val assistant: com.lifora.core.ai.AssistantRepository,
) : ViewModel() {
    val text = MutableStateFlow("")
    /** The text came from the microphone (a voice command): the result can be said aloud. */
    var fromVoice = false

    /** An AI account is set up, so "✨ Arrange with AI" can be offered. */
    val aiReady: StateFlow<Boolean> = assistant.settings.map { it.ready }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    /** The AI's reading of a text (only used while the text is unchanged). */
    private val ai = MutableStateFlow<Pair<String, SmartProposal>?>(null)
    val aiBusy = MutableStateFlow(false)
    /** [com.lifora.core.ai.AiException.Kind] name when the AI could not answer. */
    val aiError = MutableStateFlow<String?>(null)
    /** A recording is being turned into text by the AI (cloud dictation). */
    val cloudBusy = MutableStateFlow(false)
    /** Projects, for "put it straight into a project". */
    val projects: StateFlow<List<com.lifora.core.model.records.Record>> = records.observeKind(com.lifora.core.model.records.RecordKind.PROJECT)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    /** The place the user picked in "Where to?" (null = Lifora's suggestion). */
    val chosen = MutableStateFlow<com.lifora.core.model.smart.Destination?>(null)
    private val records2 = records
    val phase = MutableStateFlow<CapturePhase>(CapturePhase.Editing)
    val categories: StateFlow<Map<String, Category>> = finance.catalog.map { it.categoryById }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    val people: StateFlow<List<String>> = finance.catalog.map { c -> c.people.map { it.name }.filter { it.isNotBlank() } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    /** Active accounts and businesses, so the money confirm can let the user pick where it lands (no silent default). */
    val accounts: StateFlow<List<com.lifora.core.model.finance.Account>> =
        finance.catalog.map { c -> c.accounts.map { it.account }.filter { !it.archived } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val businesses: StateFlow<List<com.lifora.core.model.finance.BusinessUnit>> =
        finance.catalog.map { c -> c.businessUnits.filter { !it.archived } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** What Lifora would suggest for the text so far (on the phone, no AI). */
    val suggestion: StateFlow<SmartProposal?> = kotlinx.coroutines.flow.combine(text.debounce(250), ai) { t, a -> t to a }
        .mapLatest { (t, a) -> if (t.isBlank()) null else if (a != null && a.first == t.trim()) a.second else runCatching { smart.analyze(t) }.getOrNull() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What the text becomes when filed: the AI's reading if the user asked for it (same text), else Lifora's own. */
    private suspend fun proposalFor(t: String): SmartProposal = ai.value?.takeIf { it.first == t.trim() }?.second ?: smart.analyze(t)

    /** True when an AI account that can turn speech into text (Voice route, or a Gemini/OpenAI key) is set up. */
    suspend fun canCloudTranscribe(): Boolean = runCatching { assistant.canTranscribe() }.getOrDefault(false)

    /** Sends a recording to the AI and puts the text it hears into the field. [mime] e.g. "audio/aac". */
    fun dictate(audio: ByteArray, mime: String) {
        if (cloudBusy.value) return
        cloudBusy.value = true
        aiError.value = null
        viewModelScope.launch {
            runCatching { assistant.transcribe(audio, mime, "Bangla") }.fold(
                onSuccess = { heard ->
                    val clean = heard.trim()
                    if (clean.isNotEmpty()) {
                        fromVoice = true
                        text.value = (text.value.trim() + " " + clean).trim()
                    }
                    cloudBusy.value = false
                },
                onFailure = { e ->
                    aiError.value = (e as? com.lifora.core.ai.AiException)?.kind?.name ?: "SERVER"
                    cloudBusy.value = false
                },
            )
        }
    }

    /**
     * ✨ — asks the AI what the text is (for sentences Lifora's own rules are unsure of). Shown as the suggestion;
     * nothing is saved until the user confirms.
     */
    fun arrangeWithAi() {
        val t = text.value.trim().ifEmpty { return }
        if (aiBusy.value) return
        aiBusy.value = true
        aiError.value = null
        viewModelScope.launch {
            val cats = categories.value.values.filter { !it.archived }
            val names = cats.mapNotNull { it.name ?: it.systemKey }.distinct()
            runCatching { sorter.propose(t, categories = names) }.fold(
                onSuccess = { a ->
                    val base = runCatching { smart.analyze(t) }.getOrNull()
                    val kind = runCatching { SmartKind.valueOf(a.kind) }.getOrDefault(SmartKind.NOTE)
                    val secret = if (kind == SmartKind.SECRET) a.toSecretDraft() else null
                    ai.value = t to SmartProposal(
                        kind = kind, confidence = 0.9, title = a.title.ifBlank { secret?.title ?: t.lines().first() }, body = if (kind == SmartKind.SECRET) "" else a.body,
                        amountMinor = a.amount?.let { java.math.BigDecimal.valueOf(it).movePointRight(2).toLong() } ?: base?.amountMinor,
                        date = a.dueDate ?: base?.date, time = base?.time, categoryKey = base?.categoryKey,
                        categoryId = a.category?.let { n -> cats.firstOrNull { (it.name ?: it.systemKey).equals(n.trim(), ignoreCase = true) }?.id } ?: base?.categoryId,
                        accountType = base?.accountType, incoming = base?.incoming, person = a.person ?: base?.person,
                        secret = secret,
                        reasons = listOf(com.lifora.core.model.smart.Reason(com.lifora.core.model.smart.ReasonCode.AI)),
                        alternatives = listOfNotNull(base?.kind).filter { it != kind },
                    )
                },
                onFailure = { e -> aiError.value = (e as? com.lifora.core.ai.AiException)?.kind?.name ?: com.lifora.core.ai.AiException.Kind.NETWORK.name },
            )
            aiBusy.value = false
        }
    }

    /** Lifora's own idea of where it goes: a learned habit ("Idea → LifOra"), else the suggested kind. */
    val place: StateFlow<com.lifora.core.model.smart.Destination?> = suggestion.mapLatest { p ->
        p?.let {
            runCatching { smart.suggestPlace(text.value, it) }.getOrNull()
                // A health tip (shared or copied): keep it in the medicine guide.
                ?: com.lifora.core.model.smart.Destination.GUIDE.takeIf { _ -> (it.kind == SmartKind.NOTE || it.kind == SmartKind.IDEA) && com.lifora.core.model.smart.HealthTipWords.looksLikeTip(text.value) }
                ?: com.lifora.core.model.smart.Destination.of(it.kind)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Saves straight to [dest] (after the user confirmed): a project, the medicine list, the price book or a kind. */
    fun saveTo(dest: com.lifora.core.model.smart.Destination, medicinesTitle: String) {
        if (dest.type == com.lifora.core.model.smart.Destination.Type.INBOX) return save()
        val t = text.value.trim().ifEmpty { return }
        phase.value = CapturePhase.Saving
        viewModelScope.launch {
            val id = inbox.capture(t) ?: run { phase.value = CapturePhase.Editing; return@launch }
            val now = System.currentTimeMillis()
            val item = InboxItem(id, t, now, now)
            val p = proposalFor(t)
            phase.value = when (smart.fileTo(item, dest, p, medicinesTitle)) {
                AcceptResult.SAVED -> CapturePhase.Added(dest.kind ?: p.kind)
                AcceptResult.NEEDS_EDITOR -> CapturePhase.Saved(item, p.copy(kind = dest.kind ?: p.kind))
            }
            chosen.value = null
        }
    }

    fun setText(t: String) { text.value = t }

    /**
     * The current capture is a login / key → stage its parsed fields in memory for the Vault editor. Returns true when
     * there is one. The raw text is never written to the Inbox in the clear for a secret.
     */
    fun stageSecret(): Boolean {
        val draft = suggestion.value?.secret ?: return false
        secrets.stageDraft(draft)
        return true
    }

    /** One sentence with several things in it, as separate parts (voice diary). Empty when it is one thing. */
    val parts: StateFlow<List<String>> = text.debounce(300).mapLatest { t -> com.lifora.core.model.smart.Diary.split(t).takeIf { it.size > 1 }.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Saves each part as its own Inbox item, where Lifora suggests a kind for each. */
    fun saveParts(list: List<String>) {
        if (list.isEmpty() || phase.value != CapturePhase.Editing) return
        phase.value = CapturePhase.Saving
        viewModelScope.launch {
            val n = list.count { inbox.capture(it) != null }
            phase.value = CapturePhase.Many(n, 0)
        }
    }

    fun start(initial: String) {
        if (phase.value == CapturePhase.Editing && text.value.isEmpty()) text.value = initial
    }

    /** Saves to the Inbox and shows the result with the suggestion. */
    fun save() {
        val t = text.value.trim()
        if (t.isEmpty() || phase.value != CapturePhase.Editing) return
        phase.value = CapturePhase.Saving
        val gen = gate.current
        viewModelScope.launch {
            // Only a link (copied, shared or typed): it goes to Links at once; its title is read in the background.
            com.lifora.core.model.records.LinkTools.onlyLink(t)?.let { (url, hint) ->
                val (id, again) = links.saveWithStatus(url, hint)
                show(gen, CapturePhase.LinkSaved(records2.get(id)?.title ?: url, again))
                return@launch
            }
            if (com.lifora.core.model.smart.Batch.split(t).size > 1 || com.lifora.core.model.smart.Batch.trxId(t) != null) {
                val r = inbox.captureMany(t)
                if (r.ids.size != 1 || r.skipped > 0) {
                    show(gen, CapturePhase.Many(r.ids.size, r.skipped))
                    return@launch
                }
                val id = r.ids.single()
                val now = System.currentTimeMillis()
                show(gen, CapturePhase.Saved(InboxItem(id, t, now, now), proposalFor(t)))
                return@launch
            }
            val id = inbox.capture(t)
            if (id == null) {
                show(gen, CapturePhase.Editing)
                return@launch
            }
            val now = System.currentTimeMillis()
            show(gen, CapturePhase.Saved(InboxItem(id, t, now, now), proposalFor(t)))
        }
    }

    /** Files it straight away as suggested (after the user confirmed). Returns false when it needs the editor. */
    /** The account / business / category the user picked on the confirm card win here, so money never lands by guesswork. */
    fun addNow(accountId: String? = null, businessUnitId: String? = null, categoryId: String? = null) {
        viewModelScope.launch {
            val saved = when (val p = phase.value) {
                is CapturePhase.Saved -> p
                CapturePhase.Editing -> {
                    val t = text.value.trim().ifEmpty { return@launch }
                    val id = inbox.capture(t) ?: return@launch
                    val now = System.currentTimeMillis()
                    CapturePhase.Saved(InboxItem(id, t, now, now), proposalFor(t))
                }
                else -> return@launch
            }
            val picked = accountId != null || businessUnitId != null || categoryId != null
            val prop = saved.proposal.copy(
                accountId = accountId ?: saved.proposal.accountId,
                businessUnitId = businessUnitId ?: saved.proposal.businessUnitId,
                categoryId = categoryId ?: saved.proposal.categoryId,
            )
            phase.value = when (smart.accept(saved.item, prop, corrected = picked)) {
                AcceptResult.SAVED -> CapturePhase.Added(prop.kind)
                AcceptResult.NEEDS_EDITOR -> saved
            }
        }
    }

    /**
     * "Write more", or new text shared while the sheet was still open in the background: a fresh capture with [initial].
     * A save still running for the earlier text finishes, but its result is no longer shown.
     */
    fun reset(initial: String = "") {
        gate.next()
        chosen.value = null
        ai.value = null
        aiError.value = null
        fromVoice = false
        text.value = initial
        phase.value = CapturePhase.Editing
    }

    /** Bumped by [reset]: a save started before it does not show its result over the new capture. */
    private val gate = CaptureGate()

    private fun show(gen: Int, p: CapturePhase) {
        if (gate.owns(gen)) phase.value = p
    }
}

/** A short confirming buzz (Android's own "confirm" pattern where available). */
@Composable
internal fun rememberConfirmHaptic(): () -> Unit {
    val view = LocalView.current
    return remember(view) {
        { view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY) }
    }
}

/**
 * A tap-to-record pill shown under the capture box when "Cloud transcription" is on and an audio-capable AI account is
 * set up. Records the mic, sends it to the Voice route (Gemini/OpenAI), and drops the text it hears into the field —
 * far better than the phone's own engine for mixed Bangla + English.
 */
@Composable
private fun CloudDictationBar(vm: CaptureFlowViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (!com.lifora.core.ui.VoicePrefs.cloudTranscribe(context)) return
    var available by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { available = vm.canCloudTranscribe() }
    if (!available) return

    val busy by vm.cloudBusy.collectAsStateWithLifecycle()
    val recorder = remember { AudioRecorder(context) }
    var recording by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }

    fun begin() { if (recorder.start()) { seconds = 0; recording = true } }
    fun stopAndSend() {
        if (!recording) return
        recording = false
        recorder.stop()?.let { vm.dictate(it, recorder.mimeType) }
    }
    val permLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) begin() }

    LaunchedEffect(recording) {
        while (recording) {
            delay(1000)
            seconds++
            if (seconds >= 90) { stopAndSend(); break } // safety cap on very long takes
        }
    }
    DisposableEffect(Unit) { onDispose { recorder.cancel() } }

    val active = recording || busy
    Surface(
        onClick = {
            when {
                busy -> {}
                recording -> stopAndSend()
                else -> {
                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (granted) begin() else permLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                }
            }
        },
        shape = RoundedCornerShape(14.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(if (recording) Icons.Outlined.Stop else Icons.Outlined.Mic, null, tint = MaterialTheme.colorScheme.primary)
            Text(
                when {
                    busy -> stringResource(R.string.cap_cloud_working)
                    recording -> stringResource(R.string.cap_cloud_listening, seconds)
                    else -> stringResource(R.string.cap_cloud_dictate)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Typing hints for the last word: categories, people and the short commands (/খ …). A tap finishes the word.
 */
@Composable
internal fun CompletionChips(text: String, categories: Map<String, Category>, people: List<String>, onText: (String) -> Unit) {
    val last = text.takeLastWhile { !it.isWhitespace() }
    val labels = categories.values.map { it.label() }
    val options = remember(last, labels, people) {
        if (last.length < 2 && last != "/") return@remember emptyList()
        val pool = if (last.startsWith("/")) com.lifora.core.model.smart.SmartRules.commandWords else (labels + people)
        pool.distinct().filter { it.startsWith(last, ignoreCase = true) && !it.equals(last, ignoreCase = true) }.take(6)
    }
    androidx.compose.animation.AnimatedVisibility(options.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { o ->
                androidx.compose.material3.SuggestionChip(onClick = { onText(text.dropLast(last.length) + o + " ") }, label = { Text(o) })
            }
        }
    }
}

/** "A link — it will be kept in Links with its title." */
@Composable
internal fun LinkHint(text: String) {
    val link = remember(text) { com.lifora.core.model.records.LinkTools.onlyLink(text) }
    androidx.compose.animation.AnimatedVisibility(link != null) {
        Text(
            stringResource(if (link?.first?.let { com.lifora.core.model.records.LinkTools.isVideo(it) } == true) R.string.cap_link_video_hint else R.string.cap_link_hint),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** "This is 2 entries: … · Save separately" — for a sentence with several things in it. */
@Composable
internal fun SplitHint(parts: List<String>, onSplit: () -> Unit) {
    androidx.compose.animation.AnimatedVisibility(parts.size > 1) {
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.cap_split_title, parts.size), style = MaterialTheme.typography.titleSmall)
            parts.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            androidx.compose.material3.TextButton(onClick = onSplit) { Text(stringResource(R.string.cap_split_save, parts.size)) }
        }
    }
}

/** "Suggestion: Expense · ৳850 · Groceries" under the text while typing. */
@Composable
internal fun LiveSuggestion(p: SmartProposal?, categories: Map<String, Category>) {
    AnimatedContent(targetState = p, transitionSpec = { fadeIn().togetherWith(fadeOut()) }, label = "suggest") { s ->
        if (s == null) {
            Spacer(Modifier.height(22.dp))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                Icon(kindIcon(s.kind), null, tint = kindColors(s.kind).first(), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.cap_suggest, (listOf(kindLabel(s.kind)) + detailsOf(s, s.categoryId?.let { categories[it] }?.label()).map { it.second }).joinToString(" · ")),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Animated tick in a soft green circle. */
@Composable
private fun SuccessTick() {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val scale by animateFloatAsState(if (shown) 1f else 0.3f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "tick")
    val ext = LiforaThemeExtras.colors
    Box(Modifier.size(56.dp).scale(scale).background(ext.incomeContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Check, null, tint = ext.income, modifier = Modifier.size(30.dp))
    }
}

/**
 * The result after saving: "Saved to Inbox", what Lifora suggests, and Add now / View Inbox / Write more.
 * Closes by itself after a few seconds unless the user does something.
 */
@Composable
internal fun CaptureResult(
    phase: CapturePhase,
    categories: Map<String, Category>,
    canAddNow: Boolean,
    onAddNow: (InboxCardState?) -> Unit,
    onOpenInbox: (() -> Unit)?,
    onMore: () -> Unit,
    onDone: () -> Unit,
    onOpenLinks: (() -> Unit)? = null,
    speak: Boolean = false,
    accounts: List<com.lifora.core.model.finance.Account> = emptyList(),
    businesses: List<com.lifora.core.model.finance.BusinessUnit> = emptyList(),
) {
    var touched by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    val haptic = rememberConfirmHaptic()
    val context = androidx.compose.ui.platform.LocalContext.current
    val spoken = (phase as? CapturePhase.Added)?.let { stringResource(R.string.inbox_saved_as, kindLabel(it.kind)) }
    LaunchedEffect(phase) {
        haptic()
        if (speak && spoken != null && com.lifora.core.ui.VoicePrefs.readBack(context)) com.lifora.core.ui.VoiceSpeaker.say(context, spoken)
        delay(if (phase is CapturePhase.Added) 1_400 else 4_500)
        if (!touched && !confirming) onDone()
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SuccessTick()
        when (phase) {
            is CapturePhase.Added -> Text(stringResource(R.string.inbox_saved_as, kindLabel(phase.kind)), style = MaterialTheme.typography.titleMedium)
            is CapturePhase.LinkSaved -> {
                Text(stringResource(if (phase.again) R.string.ln_saved_again else R.string.cap_link_saved), style = MaterialTheme.typography.titleMedium)
                Text(phase.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (onOpenLinks != null) GlassButton(stringResource(R.string.cap_view_links), { touched = true; onOpenLinks() })
            }
            is CapturePhase.Many -> {
                Text(stringResource(R.string.cap_many_saved, phase.added), style = MaterialTheme.typography.titleMedium)
                if (phase.skipped > 0) {
                    Text(stringResource(R.string.cap_many_skipped, phase.skipped), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (onOpenInbox != null) GlassButton(stringResource(R.string.cap_view_inbox), { touched = true; onOpenInbox() })
            }
            is CapturePhase.Saved -> {
                Text(stringResource(R.string.capture_saved), style = MaterialTheme.typography.titleMedium)
                val p = phase.proposal
                androidx.compose.animation.AnimatedVisibility(true, enter = fadeIn() + slideInVertically { it / 3 }) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(12.dp),
                    ) {
                        GradientIcon(kindIcon(p.kind), kindColors(p.kind), size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(11.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.inbox_suggest_title), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                (listOf(kindLabel(p.kind)) + detailsOf(p, p.categoryId?.let { categories[it] }?.label()).map { it.second }).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.EditNote, stringResource(R.string.cap_more), { touched = true; onMore() })
                    Spacer(Modifier.weight(1f))
                    if (onOpenInbox != null) GlassButton(stringResource(R.string.cap_view_inbox), { touched = true; onOpenInbox() })
                    if (canAddNow && p.kind != SmartKind.TRANSFER) {
                        GradientButton(stringResource(R.string.cap_add_now), { touched = true; confirming = true }, icon = Icons.Outlined.Check)
                    }
                }
                if (confirming) {
                    ConfirmDialog(
                        Confirm.Add(InboxCardState(phase.item, p)), categories, accounts, businesses,
                        onDismiss = { confirming = false },
                        onConfirm = { edited -> confirming = false; onAddNow(edited) },
                    )
                }
            }
            else -> Unit
        }
    }
}

/**
 * The whole capture for the floating sheet and the clipboard offer: editable text with a live suggestion, then
 * "Save to Inbox" or "Add now" (confirmed), then the animated result.
 */
@Composable
internal fun CaptureReview(
    vm: CaptureFlowViewModel,
    canAddNow: Boolean,
    lockedHint: Boolean,
    onOpenApp: (() -> Unit)?,
    onDone: () -> Unit,
    onOpenLinks: (() -> Unit)? = null,
    onOpenVault: (() -> Unit)? = null,
) {
    val text by vm.text.collectAsStateWithLifecycle()
    val phase by vm.phase.collectAsStateWithLifecycle()
    val suggestion by vm.suggestion.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val businesses by vm.businesses.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }
    AnimatedContent(
        targetState = phase is CapturePhase.Saved || phase is CapturePhase.Added || phase is CapturePhase.Many || phase is CapturePhase.LinkSaved,
        transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.96f)).togetherWith(fadeOut()) },
        label = "review",
    ) { done ->
        if (done) {
            CaptureResult(
                phase, categories, canAddNow,
                onAddNow = { e -> vm.addNow(e?.proposal?.accountId, e?.proposal?.businessUnitId, e?.proposal?.categoryId) },
                onOpenInbox = onOpenApp, onMore = vm::reset, onDone = onDone, onOpenLinks = onOpenLinks, speak = vm.fromVoice,
                accounts = accounts, businesses = businesses,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedTextField(
                    value = text, onValueChange = vm::setText,
                    placeholder = { Text(stringResource(R.string.capture_hint)) },
                    modifier = Modifier.fillMaxWidth().height(130.dp),
                    shape = RoundedCornerShape(20.dp),
                )
                CloudDictationBar(vm)
                val people by vm.people.collectAsStateWithLifecycle()
                CompletionChips(text, categories, people, vm::setText)
                val parts by vm.parts.collectAsStateWithLifecycle()
                SplitHint(parts) { vm.saveParts(parts) }
                LinkHint(text)
                LiveSuggestion(suggestion, categories)
                AiHelp(vm, text, suggestion)
                val projects by vm.projects.collectAsStateWithLifecycle()
                val chosen by vm.chosen.collectAsStateWithLifecycle()
                val place by vm.place.collectAsStateWithLifecycle()
                if (canAddNow && text.isNotBlank() && com.lifora.core.model.records.LinkTools.onlyLink(text) == null) PlaceChip(chosen ?: place, projects) { vm.chosen.value = it }
                if (lockedHint) Text(stringResource(R.string.cap_locked_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val isSecret = suggestion?.kind == SmartKind.SECRET
                if (isSecret) Text(stringResource(R.string.cap_vault_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onOpenApp != null) com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.Inbox, stringResource(R.string.cap_open_app), onOpenApp)
                    Spacer(Modifier.weight(1f))
                    if (phase == CapturePhase.Saving) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    val isLink = remember(text) { com.lifora.core.model.records.LinkTools.onlyLink(text) != null }
                    // A login / key goes to the encrypted Vault, never saved to the Inbox in the clear.
                    if (isSecret) {
                        GradientButton(stringResource(R.string.cap_save_vault), { if (vm.stageSecret()) onOpenVault?.invoke() }, enabled = text.isNotBlank(), icon = Icons.Outlined.Lock)
                    } else {
                        GlassButton(stringResource(if (isLink) R.string.cap_save_link else R.string.cap_keep_inbox), { vm.save() })
                    }
                    val s = suggestion
                    val target = vm.chosen.collectAsStateWithLifecycle().value ?: vm.place.collectAsStateWithLifecycle().value
                    val direct = target != null && target.type != com.lifora.core.model.smart.Destination.Type.KIND
                    if (!isSecret && !isLink && canAddNow && s != null && (direct || s.kind != SmartKind.TRANSFER) && target?.type != com.lifora.core.model.smart.Destination.Type.INBOX) {
                        GradientButton(stringResource(R.string.cap_add_now), { confirming = true }, enabled = text.isNotBlank(), icon = Icons.Outlined.Check)
                    }
                    if (confirming && direct) {
                        val projects by vm.projects.collectAsStateWithLifecycle()
                        val medicines = stringResource(R.string.place_medicines_title)
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { confirming = false },
                            title = { Text(stringResource(R.string.place_confirm_title)) },
                            text = { Text(placeLabel(target!!, projects) + "\n\n" + text.take(300)) },
                            confirmButton = { androidx.compose.material3.TextButton(onClick = { confirming = false; vm.saveTo(target!!, medicines) }) { Text(stringResource(R.string.cap_add_now)) } },
                            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.place_cancel)) } },
                        )
                    }
                }
                val s = suggestion
                val target = vm.chosen.collectAsStateWithLifecycle().value ?: vm.place.collectAsStateWithLifecycle().value
                if (confirming && s != null && (target == null || target.type == com.lifora.core.model.smart.Destination.Type.KIND)) {
                    val now = System.currentTimeMillis()
                    val kind = target?.kind ?: s.kind
                    ConfirmDialog(
                        Confirm.Add(InboxCardState(InboxItem("", text, now, now), s.copy(kind = kind))), categories, accounts, businesses,
                        onDismiss = { confirming = false },
                        onConfirm = { edited -> confirming = false; if (kind == s.kind) vm.addNow(edited?.proposal?.accountId, edited?.proposal?.businessUnitId, edited?.proposal?.categoryId) else vm.saveTo(com.lifora.core.model.smart.Destination.of(kind), "") },
                    )
                }
            }
        }
    }
}




/** Bottom sheet that reviews text from the clipboard before it goes to the Inbox. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CaptureReviewSheet(
    initialText: String,
    onDismiss: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenLinks: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    fromVoice: Boolean = false,
) {
    val vm: CaptureFlowViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(key = if (fromVoice) "voice" else "review")
    LaunchedEffect(initialText) {
        vm.reset()
        vm.fromVoice = fromVoice
        vm.setText(initialText)
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (fromVoice) {
                    GradientIcon(Icons.Outlined.Mic, listOf(Color(0xFFEC4899), Color(0xFF8B5CF6)), size = 32.dp, iconSize = 16.dp, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Text(stringResource(if (fromVoice) R.string.cap_voice_title else R.string.cap_clip_title), style = MaterialTheme.typography.headlineSmall)
            }
            Spacer(Modifier.height(12.dp))
            CaptureReview(vm, canAddNow = true, lockedHint = false, onOpenApp = { onOpenInbox(); onDismiss() }, onDone = onDismiss, onOpenLinks = { onOpenLinks(); onDismiss() }, onOpenVault = { onOpenVault(); onDismiss() })
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * The floating capture shown over other apps (text selection menu, Share, Quick Settings tile, widget):
 * Lifora does not open; after saving the user is back where they were.
 */
@Composable
fun FloatingCapture(
    initialText: String,
    canAddNow: Boolean,
    onOpenApp: () -> Unit,
    onDone: () -> Unit,
    pastedText: String? = null,
    onOpenLinks: (() -> Unit)? = null,
    onOpenVault: (() -> Unit)? = null,
    fromVoice: Boolean = false,
    /** The newest clips of the clipboard history: one tap puts one in the empty sheet. */
    recentClips: List<String> = emptyList(),
) {
    val vm: CaptureFlowViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    LaunchedEffect(Unit) { vm.fromVoice = fromVoice; vm.start(initialText) }
    // Copied text is put in only while the sheet is still empty; a chip says so and can take it out again.
    var pastedShown by remember { mutableStateOf(false) }
    LaunchedEffect(pastedText) {
        if (!pastedText.isNullOrBlank() && vm.text.value.isEmpty()) {
            vm.setText(pastedText)
            pastedShown = true
        }
    }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDone),
        contentAlignment = Alignment.BottomCenter,
    ) {
        androidx.compose.animation.AnimatedVisibility(shown, enter = slideInVertically { it } + fadeIn()) {
            Column(
                Modifier.fillMaxWidth()
                    .background(LiforaThemeExtras.colors.glassFillStrong.copy(alpha = 1f).compositeOver(MaterialTheme.colorScheme.surface), RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(horizontal = 20.dp, vertical = 18.dp)
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GradientIcon(Icons.Outlined.Inbox, LiforaThemeExtras.colors.accentGradient, size = 32.dp, iconSize = 16.dp, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.cap_floating_title), style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(12.dp))
                val current by vm.text.collectAsStateWithLifecycle()
                if (pastedShown && current == pastedText) {
                    androidx.compose.material3.AssistChip(
                        onClick = { vm.setText(""); pastedShown = false },
                        label = { Text(stringResource(R.string.cap_pasted_chip)) },
                        leadingIcon = { Icon(Icons.Outlined.ContentPasteGo, null, Modifier.size(18.dp)) },
                        trailingIcon = { Icon(Icons.Outlined.Close, stringResource(R.string.cap_pasted_remove), Modifier.size(18.dp)) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
                val phaseNow by vm.phase.collectAsStateWithLifecycle()
                if (current.isEmpty() && recentClips.isNotEmpty() && phaseNow == CapturePhase.Editing) {
                    Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                        recentClips.forEach { t ->
                            androidx.compose.material3.AssistChip(
                                onClick = { vm.setText(t) },
                                label = { Text("📋 " + t.replace('\n', ' ').take(28), maxLines = 1) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                CaptureReview(vm, canAddNow = canAddNow, lockedHint = !canAddNow, onOpenApp = onOpenApp, onDone = onDone, onOpenLinks = onOpenLinks, onOpenVault = onOpenVault)
            }
        }
    }
}


/** Slides in from the top: "Copied text found — add it to the Inbox?" with No / Add. Hides by itself after a while. */
@Composable
fun ClipOfferBanner(visible: Boolean, onNo: () -> Unit, onYes: () -> Unit) {
    LaunchedEffect(visible) {
        if (visible) {
            delay(10_000)
            onNo()
        }
    }
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        androidx.compose.animation.AnimatedVisibility(
            visible,
            enter = slideInVertically { -it } + fadeIn(),
            exit = androidx.compose.animation.slideOutVertically { -it } + fadeOut(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth()
                    .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(20.dp))
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Icon(Icons.Outlined.ContentPasteGo, null, tint = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.cap_clip_found), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.inverseOnSurface)
                    Text(stringResource(R.string.cap_clip_ask), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f))
                }
                TextButton(onClick = onNo) { Text(stringResource(R.string.cap_clip_no), color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f)) }
                TextButton(onClick = onYes) { Text(stringResource(R.string.cap_clip_yes), color = MaterialTheme.colorScheme.inversePrimary) }
            }
        }
    }
}



/**
 * "✨ Arrange with AI" under the suggestion, for sentences Lifora's own rules are unsure of. Only when an AI account is
 * set up. For a voice command it can run by itself when the user turned that on (Settings → Voice).
 */
@Composable
internal fun AiHelp(vm: CaptureFlowViewModel, text: String, suggestion: SmartProposal?) {
    val ready by vm.aiReady.collectAsStateWithLifecycle()
    val busy by vm.aiBusy.collectAsStateWithLifecycle()
    val error by vm.aiError.collectAsStateWithLifecycle()
    if (!ready || text.isBlank() || com.lifora.core.model.records.LinkTools.onlyLink(text) != null) return
    val fromAi = suggestion?.reasons?.any { it.code == com.lifora.core.model.smart.ReasonCode.AI } == true
    val context = androidx.compose.ui.platform.LocalContext.current
    // A voice command Lifora is unsure of: ask the AI once by itself (when allowed).
    LaunchedEffect(suggestion?.confident, vm.fromVoice) {
        if (vm.fromVoice && suggestion != null && !suggestion.confident && !fromAi && com.lifora.core.ui.VoicePrefs.aiAuto(context)) {
            delay(400)
            vm.arrangeWithAi()
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.cap_ai_busy), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (fromAi) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.cap_ai_done), style = MaterialTheme.typography.labelLarge, color = Color(0xFF8B5CF6))
        } else {
            androidx.compose.material3.AssistChip(
                onClick = vm::arrangeWithAi,
                label = { Text(stringResource(R.string.inbox_act_ai)) },
                leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(18.dp)) },
            )
        }
    }
    error?.let {
        Text(
            stringResource(if (it == com.lifora.core.ai.AiException.Kind.NO_KEY.name) R.string.inbox_ai_no_key else R.string.inbox_ai_failed),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
        )
    }
}

/**
 * What Lifora will make of the words while they are still being spoken ("Suggestion: Expense · ৳50 · Transport"),
 * for the voice sheet.
 */
@OptIn(FlowPreview::class)
@Composable
fun VoiceCommandPreview(text: String) {
    val vm: CaptureFlowViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(key = "voicePreview")
    LaunchedEffect(text) { vm.setText(text) }
    val suggestion by vm.suggestion.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    LiveSuggestion(suggestion, categories)
}
