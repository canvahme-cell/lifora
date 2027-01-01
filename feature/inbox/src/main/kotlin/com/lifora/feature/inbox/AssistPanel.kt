package com.lifora.feature.inbox

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.LinkTools
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.VoiceEngine
import com.lifora.core.ui.VoicePhase
import com.lifora.core.ui.VoicePrefs
import com.lifora.core.ui.VoiceWave
import com.lifora.core.ui.label
import com.lifora.core.ui.rememberGoogleVoicePopup

/** Where the assistant's window can lead to. */
class AssistWays(
    /** A form of its own in the app. */
    val add: (QuickAdd) -> Unit,
    /** The whole assistant, at a talk or (null) at its beginning. */
    val talk: (String?) -> Unit,
    val inbox: () -> Unit, val links: () -> Unit, val vault: () -> Unit,
    /** One of the things there are, by its id: its page, or the form that changes it. */
    val open: (what: QuickAdd, id: String, edit: Boolean) -> Unit,
)

/** The assistant's window inside Lifora. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistSheet(ways: AssistWays, onHide: () -> Unit, session: AssistSession = rememberAssist()) {
    ModalBottomSheet(
        onDismissRequest = onHide,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong.copy(alpha = 1f).compositeOver(MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 16.dp, bottom = 12.dp).navigationBarsPadding().imePadding()) {
            ClosingOpener(onHide) { AssistPanel(session, ways, onHide) }
        }
    }
}

/** The assistant's window over other apps. [arrival] counts how often its button was pressed. */
@Composable
fun FloatingAssist(ways: AssistWays, onHide: () -> Unit, locked: Boolean, onUnlock: (() -> Unit)?, arrival: Int = 0, session: AssistSession = rememberAssist()) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onHide),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth().statusBarsPadding()
                .background(LiforaThemeExtras.colors.glassFillStrong.copy(alpha = 1f).compositeOver(MaterialTheme.colorScheme.surface), RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(horizontal = 18.dp).padding(top = 16.dp, bottom = 12.dp).navigationBarsPadding().imePadding(),
        ) { AssistPanel(session, ways, onHide, locked, onUnlock, arrival) }
    }
}

/**
 * The assistant in one window: speak or type; "+" adds anything by hand; the clock shows what was done before. What the AI is
 * sure of is saved at once and shown with Undo and Edit. Closing it in any way loses nothing ([AssistSession]).
 */
@Composable
internal fun AssistPanel(session: AssistSession, ways: AssistWays, onHide: () -> Unit, locked: Boolean = false, onUnlock: (() -> Unit)? = null, arrival: Int = 0) {
    val vm = session.vm
    val context = LocalContext.current
    session.locked = locked
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, session) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START) session.show()
            if (e == Lifecycle.Event.ON_STOP) session.hide()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); session.hide() }
    }

    // Listening: the permission is asked for once; a phone that cannot listen inside apps opens Google's own window.
    val popup = rememberGoogleVoicePopup { session.say(it) }
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> refused = !ok; if (ok) session.listen() }
    fun may() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun speak(start: () -> Unit = session::listen) {
        when {
            !VoiceEngine.canListen(context) -> popup()
            may() -> { refused = false; start() }
            else -> ask.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    LaunchedEffect(session, arrival) {
        session.ready.join()
        // Work that waits is shown first, in silence.
        if (!session.unfinished && session.page == AssistSession.Page.TALK && VoicePrefs.listenAtOnce(context) && may() && VoiceEngine.canListen(context)) session.listen()
    }

    val talk by vm.talk.collectAsStateWithLifecycle()
    val busy by vm.aiBusy.collectAsStateWithLifecycle()
    val ai by vm.aiKnown.collectAsStateWithLifecycle()
    val phase by vm.phase.collectAsStateWithLifecycle()
    val text by vm.text.collectAsStateWithLifecycle()
    val log by vm.log.collectAsStateWithLifecycle()
    val editing by vm.editing.collectAsStateWithLifecycle()
    // What was typed or worked out while Lifora was open is not shown while it is locked.
    // Never remember behind an && or ||: the compiler gives it no place of its own, and all after it shift when that changes.
    val before = remember(locked, arrival) { vm.unfinished }
    val sealed = locked && (before || talk.started)

    // Said while it was locked: it goes on once the fingerprint has opened it.
    val given by vm.given.collectAsStateWithLifecycle()
    LaunchedEffect(locked, ai) { if (!locked && ai == true && given != null && vm.fromVoice && VoicePrefs.aiAuto(context)) vm.send() }

    // Done, and nobody touches it: the window goes by itself.
    var touched by remember(session.fresh) { mutableStateOf(false) }
    val reader = remember { context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
    val leaving = !assistStays && session.fresh != null && !touched && !reader && !busy && !session.listening && editing == null && !vm.unfinished
    val left = remember { Animatable(1f) }
    val hide by rememberUpdatedState(onHide)
    LaunchedEffect(leaving, session.fresh) {
        left.snapTo(1f)
        if (leaving) { left.animateTo(0f, tween(LEAVES_MS, easing = LinearEasing)); hide() }
    }

    /** An empty card here, or the form in the app. */
    fun begin(a: QuickAdd) { if (a.kind != null) session.add(a.kind) else { session.page = AssistSession.Page.TALK; onHide(); ways.add(a) } }

    Column(
        Modifier.animateContentSize().pointerInput(session.fresh) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); touched = true } },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Header(session, talk.started, locked, busy || session.listening, onHide)
        Box(Modifier.weight(1f, fill = false)) {
            when {
                sealed -> LockedTalk(onUnlock, ways.inbox)
                session.page == AssistSession.Page.ADD && !locked -> AddMenu({ a ->
                    QuickAdd.used(context, a)
                    if (a.asksFirst) session.choose(a) else begin(a)
                })
                session.page == AssistSession.Page.CHOOSE && !locked -> session.choosing.let { a ->
                    ExistingPage(
                        vm, a, onBack = { session.page = AssistSession.Page.ADD }, onNew = { begin(a) },
                        onInside = { kind, h -> if (a == QuickAdd.PROJECT) session.add(kind, projectId = h.id) else session.add(kind, person = h.title) },
                        onOpen = { h, edit -> session.page = AssistSession.Page.TALK; onHide(); ways.open(a, h.id, edit) },
                    )
                }
                session.page == AssistSession.Page.HISTORY && !locked -> HistoryList(session, log) { onHide(); ways.talk(it) }
                phase != CapturePhase.Editing && phase != CapturePhase.Saving -> CaptureResult(
                    phase, emptyMap(), canAddNow = false, onAddNow = {}, onOpenInbox = { onHide(); ways.inbox() }, onMore = vm::shownResult, onDone = vm::shownResult, onOpenLinks = { onHide(); ways.links() },
                )
                talk.started || talk.cards.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f, fill = false)) {
                        TalkScreen(vm, { onHide(); ways.vault() }, after = {
                            val new = log.filter { it.batch == session.fresh }
                            if (new.isNotEmpty()) SuccessCard(vm, new, left.value.takeIf { leaving })
                            val own = talk.cards.singleOrNull()?.p?.takeIf { !it.fromAi && it.title.isBlank() && it.projectId == null && it.person == null }
                            val form = QuickAdd.entries.firstOrNull { it.kind == own?.kind }
                            if (own != null && form != null) TextButton(onClick = { vm.removeCard(talk.cards.single().id); onHide(); ways.add(form) }) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp)); Text(" " + stringResource(R.string.aw_full_form))
                            }
                            if (own != null && form != null && form.hasEarlier) TextButton(onClick = { vm.removeCard(talk.cards.single().id); session.choose(form) }) {
                                Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp)); Text(" " + stringResource(R.string.ex_earlier))
                            }
                        }, composer = {})
                    }
                    if (busy && !session.listening) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = { speak(session::sayMore) }, label = { Text(stringResource(R.string.aw_say_more)) }, leadingIcon = { Icon(Icons.Outlined.Mic, null, Modifier.size(18.dp)) })
                        AssistChip(onClick = session::correctWords, label = { Text(stringResource(R.string.aw_fix_words)) }, leadingIcon = { Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp)) })
                    }
                }
                else -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val new = log.filter { it.batch == session.fresh }
                    if (new.isNotEmpty()) SuccessCard(vm, new, left.value.takeIf { leaving })
                    else if (!session.listening && !locked) Beginning(vm, log)
                    if (locked && text.isNotBlank()) LockedTalk(onUnlock, null)
                }
            }
        }
        if (!sealed) {
            if (session.listening) Listening(session)
            else {
                Trouble(session, refused, popup)
                Bar(session, locked, ai == true, busy, talk, onSpeak = { speak() })
            }
        }
    }
}

private const val LEAVES_MS = 7_000

/** For tests, where the clock runs ahead: the window stays after a save. */
@androidx.annotation.VisibleForTesting
var assistStays = false

@Composable
private fun Header(session: AssistSession, started: Boolean, locked: Boolean, busy: Boolean, onHide: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Orb(38.dp, busy)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(stringResource(when (session.page) { AssistSession.Page.ADD -> R.string.aw_add; AssistSession.Page.CHOOSE -> session.choosing.label; AssistSession.Page.HISTORY -> R.string.aw_history; else -> R.string.talk_hello }), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!locked) {
            if (started && session.page == AssistSession.Page.TALK && !session.vm.hasLogin) ActionIcon(Icons.Outlined.AddComment, stringResource(R.string.aw_new), session::startNew)
            val shown = session.page == AssistSession.Page.HISTORY
            ActionIcon(if (shown) Icons.AutoMirrored.Outlined.Chat else Icons.Outlined.History, stringResource(if (shown) R.string.aw_back else R.string.aw_history), {
                session.page = if (shown) AssistSession.Page.TALK else AssistSession.Page.HISTORY
            })
        }
        ActionIcon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.aw_hide), onHide)
    }
}

/** Before the first words: a talk left open elsewhere, what was just added, and what could be asked. */
@Composable
private fun Beginning(vm: CaptureFlowViewModel, log: List<Kept>) {
    val left by vm.left.collectAsStateWithLifecycle()
    val skills by vm.skills.collectAsStateWithLifecycle()
    val ai by vm.aiKnown.collectAsStateWithLifecycle()
    left?.let { t -> AssistChip(onClick = vm::goOn, label = { Text(stringResource(R.string.talk_go_on, t.cards.first().p.title.take(28))) }) }
    if (log.isNotEmpty()) {
        Text(stringResource(R.string.aw_just_added), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        log.take(3).forEach { key(it.id) { SavedRow(vm, it) } }
    }
    if (ai == true) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        skills.take(4).forEach { s -> AssistChip(onClick = { vm.runSkill(s) }, label = { Text(s.name) }, leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, null, tint = Violet, modifier = Modifier.size(18.dp)) }) }
        listOf(R.string.chat_s1, R.string.chat_s2, R.string.chat_s3).forEach { id -> stringResource(id).let { t -> AssistChip(onClick = { vm.send(t) }, label = { Text(t) }) } }
    }
}

// ---------------------------------------------------------------- what was saved

/** "Added", with everything it added; each can be put right or taken back. [left]: how much of its time is left, 1 to 0. */
@Composable
private fun SuccessCard(vm: CaptureFlowViewModel, items: List<Kept>, left: Float?) {
    val ok = LiforaThemeExtras.colors.income
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(ok.copy(alpha = 0.16f), Violet.copy(alpha = 0.08f)))).border(1.dp, ok.copy(alpha = 0.35f), shape)
            .semantics { liveRegion = LiveRegionMode.Polite }.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val open = items.filter { !it.undone }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(ok), contentAlignment = Alignment.Center) {
                Icon(if (open.isEmpty()) Icons.AutoMirrored.Outlined.Undo else Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(
                if (open.isEmpty()) stringResource(R.string.aw_taken_back) else stringResource(R.string.aw_added, LocalAppFormatter.current.digits(open.size.toString())),
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
            )
            if (open.size > 1) TextButton(onClick = { open.forEach(vm::undo) }) { Text(stringResource(R.string.aw_undo_all)) }
        }
        items.forEach { key(it.id) { SavedRow(vm, it) } }
        if (left != null) Box(Modifier.fillMaxWidth(left).height(3.dp).clip(CircleShape).background(ok.copy(alpha = 0.6f)))
    }
}

/** One saved entry with Edit and Undo; being edited, it is the whole card. */
@Composable
private fun SavedRow(vm: CaptureFlowViewModel, k: Kept) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val editing by vm.editing.collectAsStateWithLifecycle()
    val now = editing?.takeIf { it.first == k.id }?.second
    if (now != null) {
        val businesses by vm.businesses.collectAsStateWithLifecycle()
        val projects by vm.projects.collectAsStateWithLifecycle()
        val place by vm.place.collectAsStateWithLifecycle()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            UnderstoodCard(now, categories, accounts, businesses, place, onChange = vm::editTo, onRemove = null, lists = remember(projects) { CardLists(projects.associate { it.id to it.title }) }, startOpen = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(stringResource(R.string.place_cancel), { vm.edit(null) })
                GradientButton(stringResource(R.string.aw_save_edit), vm::saveEdit, icon = Icons.Outlined.Check, enabled = now.missing == null, modifier = Modifier.weight(1f))
            }
        }
        return
    }
    val p = k.card.p
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f), RoundedCornerShape(18.dp)).padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientIcon(kindIcon(p.kind), kindColors(p.kind), size = 36.dp, iconSize = 18.dp, shape = RoundedCornerShape(11.dp))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            val line = if (k.undone) TextDecoration.LineThrough else null
            Text(p.title.ifBlank { kindLabel(p.kind) }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textDecoration = line)
            val account = accounts.firstOrNull { it.id == p.accountId }?.label()
            val to = accounts.firstOrNull { it.id == p.toAccountId }?.label()
            Text(
                if (k.undone) stringResource(R.string.aw_taken_back) else if (k.card.kept) stringResource(R.string.aw_in_inbox)
                else (listOfNotNull(kindLabel(p.kind), p.person?.ifBlank { null }) + detailsOf(p.copy(accountType = null), p.categoryId?.let { categories[it] }?.label()).map { it.second } +
                    listOfNotNull(if (to != null) "$account → $to" else account, p.items.joinToString(", ") { (it.name + " " + it.quantity).trim() }.ifBlank { null })).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
        }
        if (!k.undone && k.card.made.isNotEmpty()) {
            ActionIcon(Icons.Outlined.Edit, stringResource(R.string.aw_edit), { vm.edit(k) })
            ActionIcon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.aw_undo), { vm.undo(k) })
        }
    }
}

/** What was done before: the last entries from here, then every talk. */
@Composable
private fun HistoryList(session: AssistSession, log: List<Kept>, onOpen: (String?) -> Unit) {
    val vm = session.vm
    val threads by vm.threads.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (log.isNotEmpty()) {
            Text(stringResource(R.string.aw_just_added), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            log.take(6).forEach { key(it.id) { SavedRow(vm, it) } }
        }
        Text(stringResource(R.string.aw_talks), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Another talk would take the place of a password that waits.
        val login = vm.hasLogin
        if (login) Text(stringResource(R.string.aw_login_first), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        if (threads.isEmpty()) Text(stringResource(R.string.aw_no_talks), style = MaterialTheme.typography.bodyMedium)
        threads.take(12).forEach { t ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)).clickable(enabled = !login) { session.openTalk(t.id) }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t.title.ifBlank { stringResource(R.string.talk_history) }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(f.date(t.at), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
            }
        }
        GlassButton(stringResource(R.string.aw_all_talks), { onOpen(null) }, modifier = Modifier.fillMaxWidth())
    }
}

// ---------------------------------------------------------------- the line at the bottom

/** Why the microphone did not work, and what can be done. */
@Composable
private fun Trouble(session: AssistSession, refused: Boolean, popup: () -> Boolean) {
    val ear = session.ear
    val problem = if (refused) com.lifora.core.ui.R.string.voice_err_permission else ear.error ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(problem), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
        if (ear.canRetry) TextButton(onClick = ear::retry) { Text(stringResource(R.string.cap_ai_again)) }
        else if (ear.phase == VoicePhase.ERROR && !refused) TextButton(onClick = { popup() }) { Text(stringResource(com.lifora.core.ui.R.string.voice_google)) }
    }
}

/** "+", the text, and the microphone or Send. */
@Composable
private fun Bar(session: AssistSession, locked: Boolean, ai: Boolean, busy: Boolean, talk: Talk, onSpeak: () -> Unit) {
    val vm = session.vm
    val text by vm.text.collectAsStateWithLifecycle()
    val secret by vm.looksSecret.collectAsStateWithLifecycle()
    val adding = session.page == AssistSession.Page.ADD
    val hint = stringResource(if (talk.cards.isNotEmpty() || talk.asks.isNotEmpty()) R.string.talk_hint else R.string.aw_hint)
    val shape = RoundedCornerShape(26.dp)
    val link = LinkTools.onlyLink(text) != null
    // Without the AI (none is set up, or locked) the words go to the Inbox; a login never does.
    val asks = ai && !locked && !link
    fun go() { if (text.isBlank() || busy) return; session.page = AssistSession.Page.TALK; if (asks) vm.send() else if (!secret) vm.save() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (secret) Text(stringResource(if (asks) R.string.cap_ai_secret else R.string.cap_vault_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else if (!asks && text.isNotBlank()) Text(stringResource(if (link) R.string.cap_link_hint else R.string.aw_to_inbox), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!locked) {
                val turn by animateFloatAsState(if (adding) 45f else 0f, label = "plus")
                val fill by animateColorAsState(if (adding) Violet else MaterialTheme.colorScheme.surfaceVariant, label = "plusFill")
                val label = stringResource(R.string.aw_add)
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(fill).clickable { session.page = if (adding) AssistSession.Page.TALK else AssistSession.Page.ADD }.semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Add, null, tint = if (adding) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp).rotate(turn)) }
            }
            Row(
                Modifier.weight(1f).background(MaterialTheme.colorScheme.surface, shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape).padding(start = 16.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(session.typing) { if (session.typing) { session.typing = false; runCatching { focus.requestFocus() } } }
                Box(Modifier.weight(1f).heightIn(min = 44.dp, max = 140.dp), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicTextField(
                        text, { vm.fromVoice = false; vm.setText(it) }, modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = hint },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(Violet), maxLines = 5,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { go() }),
                    )
                }
                if (text.isBlank()) Round(Icons.Outlined.Mic, stringResource(R.string.capture_voice), listOf(Pink, Violet), !busy, onSpeak)
                else {
                    ActionIcon(Icons.Outlined.Mic, stringResource(R.string.aw_say_more), onSpeak)
                    Round(if (asks) Icons.AutoMirrored.Outlined.Send else Icons.Outlined.Check, stringResource(if (asks) R.string.talk_send else R.string.cap_keep_inbox), listOf(Violet, Indigo), !busy && (asks || !secret), ::go)
                }
            }
        }
    }
}

/** Listening, in the place of the text line: the words as they come, and it ends by itself at a pause. */
@Composable
private fun Listening(session: AssistSession) {
    val ear = session.ear
    val context = LocalContext.current
    val before by session.vm.text.collectAsStateWithLifecycle()
    val writing = ear.phase == VoicePhase.WRITING
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(Pink.copy(alpha = 0.12f), Violet.copy(alpha = 0.14f)))).border(1.5.dp, Brush.linearGradient(listOf(Pink, Violet)), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val words = listOf(before, ear.live).filter { it.isNotBlank() }.joinToString(" ")
        Text(
            words.ifBlank { stringResource(if (ear.phase == VoicePhase.STARTING) com.lifora.core.ui.R.string.voice_starting else if (writing) com.lifora.core.ui.R.string.voice_ai_writing else R.string.aw_listening) },
            style = MaterialTheme.typography.titleMedium, maxLines = 5, overflow = TextOverflow.StartEllipsis,
            color = if (words.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (writing) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            if (words.isNotBlank()) Text(stringResource(com.lifora.core.ui.R.string.voice_ai_writing), style = MaterialTheme.typography.bodySmall)
        } else {
            VoiceWave(ear)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ActionIcon(Icons.Outlined.Close, stringResource(R.string.aw_cancel_voice), session::cancelListening)
                ActionIcon(Icons.Outlined.Keyboard, stringResource(R.string.aw_type), { session.typing = true; session.typeInstead() })
                Text(
                    stringResource(if (VoicePrefs.pause(context) > 0) R.string.aw_ends_itself else R.string.aw_ends_tap),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                AssistChip(onClick = { ear.switchLanguage(if (ear.lang == "en") "bn" else "en") }, label = { Text(if (ear.lang == "en") "EN" else if (ear.lang == "auto") "বাং+EN" else "বাং") })
                Round(Icons.Outlined.Check, stringResource(R.string.aw_done_voice), listOf(Pink, Violet), true, session::done)
            }
        }
    }
    Spacer(Modifier.height(2.dp))
}
