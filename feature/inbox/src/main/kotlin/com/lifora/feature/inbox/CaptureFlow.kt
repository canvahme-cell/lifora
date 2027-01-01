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
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ContentPasteGo
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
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
import com.lifora.core.ai.TalkEvent
import com.lifora.core.model.smart.withName
import com.lifora.core.model.smart.SmartProposal
import com.lifora.core.ui.label
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/** Where a capture is in its short life. */
sealed interface CapturePhase {
    data object Editing : CapturePhase
    data object Saving : CapturePhase
    data class Saved(val item: InboxItem, val proposal: SmartProposal) : CapturePhase
    data class Added(val kind: SmartKind, /** That transaction was in Finance before; nothing was added. */ val already: Boolean = false) : CapturePhase
    /** Several messages pasted at once were saved as [added] items; [skipped] were already in Lifora. */
    data class Many(val added: Int, val skipped: Int) : CapturePhase
    /** Everything the AI understood was filed: [saved] entries; [kept] wait in the Inbox because they need the editor. */
    data class AddedAll(val saved: Int, val kept: Int) : CapturePhase
    /** Just a link: kept in the Links section with its title (not the Inbox). */
    data class LinkSaved(val id: String, val title: String, val again: Boolean = false) : CapturePhase
}

/** One thing the AI understood, being checked by the user. */
data class Understood(val id: Int, val p: SmartProposal, /** As the AI gave it, to learn from the changes. */ val read: SmartProposal = p)

/** Something saved from the assistant's window, which can still be undone or put right. Those of one [batch] were saved together. */
data class Kept(val id: Int, val card: com.lifora.core.data.smart.SavedCard, val batch: Long, val byItself: Boolean, val undone: Boolean = false)

/** One capture: live suggestion while typing, save to Inbox, or add it straight away. Used by every way in. */
@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class CaptureFlowViewModel @Inject constructor(
    private val inbox: InboxRepository,
    private val smart: SmartInboxRepository,
    finance: FinanceRepository,
    records: com.lifora.core.data.records.RecordRepository,
    private val links: com.lifora.core.ai.LinkRepository,
    private val understanding: com.lifora.core.ai.Understanding,
    private val secrets: com.lifora.core.data.secrets.SecretsRepository,
    private val memory: TalkMemory,
    private val store: com.lifora.core.ai.TalkStore,
    private val agent: com.lifora.core.ai.AgentRepository,
    private val found: com.lifora.core.ai.FoundItems,
    /** What the user already has, for the "+". */
    internal val things: ExistingThings,
    assistant: com.lifora.core.ai.AssistantRepository,
) : ViewModel() {
    val text = MutableStateFlow("")
    /** The text came from the microphone (a voice command): the result can be said aloud. */
    var fromVoice = false

    /** An AI account is set up, so it decides what the text is. */
    val aiReady: StateFlow<Boolean> = assistant.settings.map { it.ready }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    /** The same, null until it is known. */
    val aiKnown: StateFlow<Boolean?> = assistant.settings.map<_, Boolean?> { it.ready }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** The talk with the AI, with the user's own changes to the cards. */
    val talk = MutableStateFlow(Talk())
    /** Words handed in whole (spoken, shared, copied): these are sent without a tap. */
    val given = MutableStateFlow<String?>(null)
    /** A talk that was closed before anything was saved. */
    val left = MutableStateFlow<Talk?>(null)
    /** Names in the Vault, to show where a login will go and to choose from. */
    val vault = MutableStateFlow<com.lifora.core.model.secrets.VaultOutline?>(null)
    val aiBusy = MutableStateFlow(false)
    /** [com.lifora.core.ai.AiException.Kind] name when the AI could not answer. */
    val aiError = MutableStateFlow<String?>(null)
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

    /**
     * What the phone itself recognises in the text so far: everything when no AI is set up; with an AI only the user's
     * own rules, a bank's message and a login. Null while nobody has decided.
     */
    val suggestion: StateFlow<SmartProposal?> = text.debounce(250)
        .mapLatest { t -> if (t.isBlank()) null else runCatching { smart.analyze(t) }.getOrNull()?.takeIf { !it.undecided } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The cards of the talk; null when there are none. */
    val cards: StateFlow<List<Understood>?> = talk.map { t -> t.cards.ifEmpty { null } }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The text has a password or key in it: that part never leaves the phone, and the text is never kept in the clear. */
    val looksSecret: StateFlow<Boolean> = text.map { com.lifora.core.model.smart.SecretDetect.detect(it) != null }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** What the text becomes when filed: what came of the talk, else what the phone recognises. */
    private suspend fun proposalFor(t: String): SmartProposal = talk.value.cards.singleOrNull()?.p ?: smart.analyze(t)

    private var reading: kotlinx.coroutines.Job? = null
    /** The words the AI could not be asked about, to try again; in memory only. */
    private var unanswered: String? = null

    /** Says [words] (or what is typed) to the AI. Its answer is shown as cards; nothing is saved until the user confirms. */
    fun send(words: String = text.value, skillId: String? = null) {
        val t = words.trim().ifEmpty { return }
        if (aiBusy.value || phase.value != CapturePhase.Editing) return
        val before = talk.value
        if (words == text.value) text.value = ""
        given.value = null
        left.value = null
        talk.value = before.said(com.lifora.core.model.smart.SecretDetect.veil(t))
        // Kept once it is known what it was about, or when the screen goes away.
        ask(t, before, skillId)
    }

    // ---------------------------------------------------------------- the talk as an assistant

    /** The whole screen is the talk: it goes on after something was saved. */
    var staying = false

    /** Writes the talk to the history as it is now. */
    private fun keep() = talk.value.let { t -> store.keep(t.thread, t.messages(), t.cards.map { it.p }) }

    private fun did(event: TalkEvent, items: List<String>, private: Boolean = false) {
        talk.value = talk.value.did(event, items, private)
        keep()
    }

    /** A talk of the history with its cards; accounts may have changed since. */
    private suspend fun fromHistory(id: String): Talk? {
        val t = Talk.of(store.open(id) ?: return null)
        val m = smart.moneyPlace()
        return t.copy(cards = t.cards.map { c -> m.fill(c.p).let { Understood(c.id, it) } })
    }

    /** Opens a talk of the history; null begins a new one. */
    fun openTalk(id: String?, then: () -> Unit = {}) {
        viewModelScope.launch {
            val open = id?.let { memory.take(it) ?: fromHistory(it) }
            reset()
            left.value = null
            if (open != null) talk.value = open
            then()
        }
    }

    // ---------------------------------------------------------------- the assistant's window

    /** What was saved from here, newest first. In memory only. */
    val log = MutableStateFlow<List<Kept>>(emptyList())
    /** A saved entry being put right, with the changes so far. */
    val editing = MutableStateFlow<Pair<Int, SmartProposal>?>(null)
    /** Whether what the AI is sure of is saved without a tap. */
    var savesItself: () -> Boolean = { false }
    private var logId = 0
    /** One correction at a time: Undo pressed while an edit is being saved takes back what the edit made. */
    private val correcting = kotlinx.coroutines.sync.Mutex()
    private suspend fun correct(id: Int, how: suspend (Kept) -> Unit) = correcting.withLock { log.value.firstOrNull { it.id == id && !it.undone }?.let { how(it) } }

    val threads: StateFlow<List<com.lifora.core.ai.TalkThread>> = store.threads.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Something is waiting for an answer, a tap or the AI. */
    val unfinished: Boolean
        get() = aiBusy.value || aiError.value != null || text.value.isNotBlank() || editing.value != null ||
            talk.value.let { it.cards.isNotEmpty() || it.asks.isNotEmpty() || it.changes.isNotEmpty() || it.skill != null }

    /** A password waits here, in a card or in the text. */
    val hasLogin: Boolean get() = looksSecret.value || talk.value.cards.any { it.p.kind == SmartKind.SECRET } || (unanswered?.let { com.lifora.core.model.smart.SecretDetect.detect(it) } != null)

    /** Forgets passwords that waited too long. */
    fun dropLogins() {
        if (looksSecret.value) text.value = ""
        unanswered = null
        aiError.value = null
        talk.value = talk.value.let { t -> t.copy(cards = t.cards.filter { it.p.kind != SmartKind.SECRET }) }
    }

    /** Words from the microphone join what is typed. [whole]: nobody has to look at them first, so they go to the AI: at once with [send], else as soon as it may be asked. */
    fun hear(words: String, whole: Boolean, send: Boolean = whole) {
        val all = listOf(text.value.trim(), words.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        fromVoice = true
        text.value = all
        given.value = all.takeIf { whole }
        if (whole && send && aiReady.value && !aiBusy.value && com.lifora.core.model.records.LinkTools.onlyLink(all) == null) send(all)
    }

    /** Stops the AI and gives the last words back, to say more or to put them right; null when it has answered already. */
    fun takeBack(): String? {
        val t = unanswered ?: return null
        if (!aiBusy.value && aiError.value == null) return null
        reading?.cancel()
        aiBusy.value = false
        aiError.value = null
        unanswered = null
        talk.value = talk.value.let { it.copy(lines = it.lines.dropLast(1)) }
        return t
    }

    /** An empty card to fill in by hand, right here; in project [projectId] or with [person] when it goes on from something there is. */
    fun addBlank(kind: SmartKind, projectId: String? = null, person: String? = null) {
        val p = SmartProposal(kind, 1.0, "", "", projectId = projectId, person = person).let { place.value?.fill(it) ?: it }
        talk.value = talk.value.let { t -> t.copy(cards = t.cards + Understood(t.next, p), next = t.next + 1) }
    }

    /** After a result was shown (a link, a note in the Inbox): back to the talk. */
    fun shownResult() { if (phase.value != CapturePhase.Saving) phase.value = CapturePhase.Editing; text.value = ""; given.value = null }

    /** The talk as it is goes to the history; its id. */
    fun keepNow(): String? = talk.value.takeIf { it.started }?.also { keep() }?.thread

    /** After Lifora was closed by the phone: the talk [id] with its cards, and the words not sent yet. */
    suspend fun bringBack(id: String?, draft: String) {
        val t = id?.let { fromHistory(it) }
        if (talk.value.started || unfinished) return
        if (t != null) {
            talk.value = t
            // It was closed before the AI had answered.
            t.lines.lastOrNull()?.takeIf { it.mine && "•••" !in it.text }?.let { unanswered = it.text; aiError.value = com.lifora.core.ai.AiException.Kind.NETWORK.name }
        }
        text.value = draft
    }

    /**
     * What the AI is sure of needs no tap. A yes is always needed for a login, a transfer, a phone lock, anything new that would be
     * opened, a person not known yet, and whatever the AI marked as unclear or asks about.
     */
    private fun sure(p: SmartProposal): Boolean = p.fromAi && p.missing == null && p.unsure.isEmpty() && p.names.isEmpty() &&
        p.kind != SmartKind.SECRET && p.kind != SmartKind.TRANSFER && p.kind != SmartKind.PHONE_LOCK && p.kind != SmartKind.PROJECT &&
        p.newProject == null && p.newAccount == null && p.newBusiness == null &&
        (p.person.isNullOrBlank() || (p.kind != SmartKind.LEND && p.kind != SmartKind.BORROW) || people.value.any { com.lifora.core.model.smart.Names.same(it, p.person!!) })

    private fun saveSure() {
        val t = talk.value
        if (!savesItself() || t.asks.isNotEmpty() || t.changes.isNotEmpty() || t.skill != null) return
        val ids = t.cards.filter { sure(it.p) }.map { it.id }.toSet()
        if (ids.isNotEmpty()) addCards({}, ids)
    }

    fun undo(k: Kept) {
        if (editing.value?.first == k.id) editing.value = null
        viewModelScope.launch {
            correct(k.id) { now ->
                put(now.copy(undone = true))
                smart.undo(now.card)
                memory.undone(now.card.p)
                did(TalkEvent.UNDONE, listOf(now.card.p.line()))
            }
        }
    }

    fun edit(k: Kept?) { editing.value = k?.let { it.id to it.card.p } }
    fun editTo(p: SmartProposal) { editing.value = editing.value?.copy(second = p) }

    /** The saved entry becomes what the user made of it. */
    fun saveEdit() {
        val (id, p) = editing.value ?: return
        val k = log.value.firstOrNull { it.id == id } ?: return
        if (p.missing != null) return
        editing.value = null
        if (p == k.card.p) return
        viewModelScope.launch {
            correct(id) { now ->
                val new = smart.replace(now.card, p)
                put(now.copy(card = new))
                memory.undone(now.card.p)
                if (!new.kept) memory.saved(listOf(new.p), projects.value.associate { it.id to it.title })
                did(TalkEvent.CHANGED, listOf(new.p.line()))
            }
        }
    }

    private fun put(k: Kept) { log.value = log.value.map { if (it.id == k.id) k else it } }

    /** The talk goes on elsewhere; its id, or null when nothing was said yet. */
    fun handOver(): String? {
        val t = talk.value
        leave()
        talk.value = Talk()
        return t.thread.takeIf { t.started }
    }

    fun deleteLine(id: Int) {
        talk.value = talk.value.let { t -> t.copy(lines = t.lines.filter { it.id != id }) }
        if (talk.value.lines.isEmpty()) viewModelScope.launch { store.delete(talk.value.thread); reset() } else keep()
    }

    /** Keeps an answer as a note. */
    fun keepAsNote(l: TalkLine) {
        viewModelScope.launch {
            val question = talk.value.lines.lastOrNull { it.mine && it.id < l.id }?.text.orEmpty()
            val title = question.lineSequence().firstOrNull()?.take(80)?.ifBlank { null } ?: l.text.take(60)
            val body = listOfNotNull(l.text, l.shown?.facts?.joinToString("\n") { "- ${it.label}: ${it.value}" }, l.shown?.items?.joinToString("\n") { "- ${it.label}" }).filter { it.isNotBlank() }.joinToString("\n\n")
            records2.save(com.lifora.core.model.records.Record(id = "", kind = com.lifora.core.model.records.RecordKind.NOTE, title = title, body = body, tags = listOf("assistant")))
            did(TalkEvent.SAVED, listOf(title))
        }
    }

    /** A found thing as it is now. */
    fun now(f: com.lifora.core.ai.Found) = found.observe(f)

    /** A button on a found thing: pressing it is the user's yes. */
    fun change(c: com.lifora.core.ai.Change) { viewModelScope.launch { found.apply(c) } }

    /** Yes or no to the changes the AI worked out. */
    fun answerChanges(yes: Boolean) {
        val list = talk.value.changes
        talk.value = talk.value.copy(changes = emptyList())
        if (!yes || list.isEmpty()) return
        viewModelScope.launch {
            val done = list.filter { found.apply(it) }
            if (done.isNotEmpty()) did(TalkEvent.CHANGED, done.map { it.item.label })
        }
    }

    fun dropChange(c: com.lifora.core.ai.Change) { talk.value = talk.value.let { t -> t.copy(changes = t.changes - c) } }

    /** "Shall I remember this?" */
    fun answerOfferToRemember(yes: Boolean) {
        val fact = talk.value.offer ?: return
        talk.value = talk.value.copy(offer = null)
        viewModelScope.launch { if (!yes) agent.decline(fact) else agent.remember(fact)?.let { did(TalkEvent.REMEMBERED, listOf(it.text)) } }
    }

    fun changeSkill(d: com.lifora.core.model.smart.AiSkillDraft) { talk.value = talk.value.copy(skill = d) }

    /** Keeps the skill on the screen, or lets it go. */
    fun answerSkill(yes: Boolean) {
        val t = talk.value
        val d = t.skill ?: return
        viewModelScope.launch {
            if (yes) {
                if (agent.saveSkill(d.replaces, d.name, d.whenTo, d.how) == null) { skillRefused.value = true; return@launch }
                skillRefused.value = false
                talk.value = talk.value.copy(skill = null)
                did(TalkEvent.SKILL, listOf(d.name))
            } else {
                skillRefused.value = false
                talk.value = talk.value.copy(skill = null)
                if (t.skillOffered) t.lines.lastOrNull { it.mine }?.let { agent.skillDeclined(it.text) }
            }
        }
    }

    /** A skill with a password in it is not kept. */
    val skillRefused = MutableStateFlow(false)

    /** Skills to start from, the ones used most first. */
    val skills: StateFlow<List<com.lifora.core.ai.Skill>> = agent.skills.map { l -> l.filter { it.active }.sortedByDescending { it.uses } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    init { viewModelScope.launch { runCatching { agent.seed() } } }

    fun runSkill(s: com.lifora.core.ai.Skill) = send(s.name, s.id)

    /** The same words once more, after the AI could not be reached. */
    fun retry() {
        val t = unanswered ?: return
        ask(t, talk.value.let { it.copy(lines = it.lines.dropLast(1)) }, unansweredSkill)
    }

    private var unansweredSkill: String? = null

    private fun ask(t: String, before: Talk, skillId: String?) {
        aiBusy.value = true
        aiError.value = null
        unanswered = t
        unansweredSkill = skillId
        reading?.cancel()
        reading = viewModelScope.launch {
            try {
                vault.value = secrets.outline()
                namesWaiting.value = secrets.namesWaiting()
                val h = understanding.talk(t, before.forAi(memory.justSaved()), store.saidBefore(before.thread), skillId)
                place.value = smart.moneyPlace()
                unanswered = null
                // Together with the answer, so that its buttons work as soon as they are seen.
                aiBusy.value = false
                // The questions it asked are part of the talk.
                talk.value = talk.value.heard(h.copy(say = listOf(h.say, h.ask.joinToString(" ") { it.text.replace('\n', ' ') }).filter { it.isNotBlank() }.joinToString("\n")))
                // Told to remember or forget: done at once, and said so.
                val kept = h.remember.mapNotNull { agent.remember(it) }
                if (h.forget.isNotEmpty()) {
                    val gone = agent.memories.first().filter { it.id in h.forget }
                    gone.forEach { agent.forget(it.id) }
                    if (gone.isNotEmpty()) did(TalkEvent.FORGOT, gone.map { it.text })
                }
                if (kept.isNotEmpty()) did(TalkEvent.REMEMBERED, kept.map { it.text })
                if (h.save) {
                    if (talk.value.cards.isNotEmpty()) saveAsked.value = true
                    answerChanges(true)
                    if (talk.value.skill != null) answerSkill(true)
                } else {
                    saveSure()
                }
                keep()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                aiError.value = (e as? com.lifora.core.ai.AiException)?.kind?.name ?: com.lifora.core.ai.AiException.Kind.NETWORK.name
            }
            aiBusy.value = false
        }
    }

    /** The names in the Vault are not known yet: the screen offers to read them. */
    val namesWaiting = MutableStateFlow(false)
    val vaultFingerprint: Boolean get() = secrets.biometricEnabled()
    /** Why the names could not be read: "wrong", or until when it is locked. */
    val namesError = MutableStateFlow<String?>(null)

    /** Lets Lifora know the names in the Vault, after a fingerprint ([password] null) or with the master password; then it looks again with [again]. */
    fun readNames(password: String?, again: String) {
        viewModelScope.launch {
            namesError.value = null
            val ok = if (password == null) secrets.readNamesWithBiometric()
            else secrets.readNamesWithPassword(password.toCharArray()) is com.lifora.core.data.secrets.UnlockResult.Success
            vault.value = secrets.outline()
            namesWaiting.value = secrets.namesWaiting()
            if (ok && vault.value != null) send(again) else namesError.value = "wrong"
        }
    }

    /** "Save it", said in the talk: the screen presses its own button, which also knows whether it may. */
    val saveAsked = MutableStateFlow(false)

    fun changeCard(id: Int, p: SmartProposal) { talk.value = talk.value.change(id, p) }

    /** Goes on with the talk that was closed. */
    fun goOn() {
        memory.take()?.let { talk.value = it }
        left.value = null
    }

    /** The screen is going away. */
    fun leave() {
        if (talk.value.started) keep()
        if (phase.value == CapturePhase.Editing && !staying) memory.leave(talk.value)
    }

    override fun onCleared() = leave()

    /** Keeps the user's own words in the Inbox instead. Never when there was a password in them. */
    fun keepWords() {
        val t = talk.value.words
        if (t.isBlank() || "•••" in t) return
        reading?.cancel()
        aiBusy.value = false
        text.value = t
        save()
    }

    /** Fills in accounts and businesses; made anew when the user's lists or defaults change. */
    val place = MutableStateFlow<com.lifora.core.model.smart.MoneyPlace?>(null)
    init {
        viewModelScope.launch { kotlinx.coroutines.flow.combine(finance.catalog, smart.moneyDefaults) { _, _ -> }.collect { place.value = smart.moneyPlace() } }
    }

    /** Every money card goes to the same account. */
    fun sameAccount(accountId: String) {
        val m = place.value ?: return
        talk.value = talk.value.let { t -> t.copy(cards = t.cards.map { if (it.p.isMoney && it.p.kind != SmartKind.TRANSFER) it.copy(p = m.pickAccount(it.p, accountId)) else it }) }
    }

    /** "Always there?" for a category the user keeps moving to the same place. */
    val placeOffer: StateFlow<com.lifora.core.model.smart.PlaceOffer?> = smart.placeOffer
    fun answerOffer(o: com.lifora.core.model.smart.PlaceOffer, yes: Boolean) {
        viewModelScope.launch {
            smart.answerOffer(o, yes)
            val m = smart.moneyPlace()
            place.value = m
            if (yes) talk.value = talk.value.let { t -> t.copy(cards = t.cards.map { if (it.p.isMoney && it.p.categoryId == o.categoryId) it.copy(p = m.again(it.p)) else it }) }
        }
    }

    fun removeCard(id: Int) { talk.value = talk.value.let { t -> t.copy(cards = t.cards.filter { it.id != id }) } }

    /** Saves every card, or [only] some of them by itself. A login goes to the Vault's editor (in memory only) and [onVault] opens it. */
    fun addCards(onVault: () -> Unit, only: Set<Int>? = null) {
        val shown = talk.value.cards.filter { only == null || it.id in only }.ifEmpty { return }
        val list = shown.map { it.p }
        if (phase.value != CapturePhase.Editing || list.any { it.missing != null }) return
        phase.value = CapturePhase.Saving
        viewModelScope.launch {
            try {
                val logins = list.filter { it.kind == SmartKind.SECRET }
                val done = smart.saveAll(list, read = shown.map { it.read })
                val kept = done.count { it.kept }
                val saved = done.size - kept
                val now = System.currentTimeMillis()
                log.value = (done.map { Kept(logId++, it, now, byItself = only != null) } + log.value).take(30)
                memory.saved(list, projects.value.associate { it.id to it.title })
                val others = list - logins.toSet()
                val ids = shown.map { it.id }.toSet()
                talk.value = talk.value.let { t -> t.copy(cards = t.cards.filter { it.id !in ids }, asks = if (only == null) emptyList() else t.asks) }
                if (logins.isNotEmpty()) did(TalkEvent.VAULT, emptyList(), private = true)
                if (others.isNotEmpty()) did(TalkEvent.SAVED, others.map { it.line() })
                if (logins.isNotEmpty()) {
                    secrets.stageDrafts(logins.mapNotNull { l -> l.secret?.copy(title = l.title) })
                    if (staying) phase.value = CapturePhase.Editing else reset()
                    onVault()
                } else if (staying) {
                    phase.value = CapturePhase.Editing
                } else {
                    phase.value = if (list.size == 1 && saved == 1) CapturePhase.Added(list.single().kind) else CapturePhase.AddedAll(saved, kept)
                }
            } finally {
                if (phase.value == CapturePhase.Saving) phase.value = CapturePhase.Editing
            }
        }
    }

    /** Lifora's own idea of where it goes: a learned habit ("Idea → LifOra"), else the suggested kind. */
    val whereTo: StateFlow<com.lifora.core.model.smart.Destination?> = suggestion.mapLatest { p ->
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
        if (looksSecret.value) return
        phase.value = CapturePhase.Saving
        viewModelScope.launch {
            val id = inbox.capture(t) ?: run { phase.value = CapturePhase.Editing; return@launch }
            val now = System.currentTimeMillis()
            val item = InboxItem(id, t, now, now)
            val p = proposalFor(t)
            phase.value = when (smart.fileTo(item, dest, p, medicinesTitle)) {
                AcceptResult.SAVED -> CapturePhase.Added(dest.kind ?: p.kind)
                AcceptResult.ALREADY -> CapturePhase.Added(dest.kind ?: p.kind, already = true)
                AcceptResult.NEEDS_EDITOR -> CapturePhase.Saved(item, p.copy(kind = dest.kind ?: p.kind))
            }
            chosen.value = null
        }
    }

    fun setText(t: String) {
        if (t.trim() != given.value?.trim()) given.value = null
        text.value = t
    }

    /**
     * The current capture has logins / keys in it → stage their fields in memory for the Vault. Returns true when there
     * is one. The raw text is never written to the Inbox in the clear for a secret.
     */
    fun stageSecret(): Boolean {
        val drafts = com.lifora.core.model.smart.SecretDetect.detectAll(text.value)
        secrets.stageDrafts(drafts)
        return drafts.isNotEmpty()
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
        if (phase.value == CapturePhase.Editing && text.value.isEmpty() && !talk.value.started) give(initial)
    }

    /** Words that are complete as they are. */
    fun give(words: String) {
        text.value = words
        given.value = words.ifBlank { null }
        if (words.isBlank()) left.value = memory.left()
    }

    /** Saves to the Inbox and shows the result with the suggestion. */
    fun save() {
        val t = text.value.trim()
        // A login never goes to the Inbox in the clear, whatever button was on screen.
        if (t.isEmpty() || phase.value != CapturePhase.Editing || looksSecret.value) return
        phase.value = CapturePhase.Saving
        val gen = gate.current
        viewModelScope.launch {
            // Only a link (copied, shared or typed): it goes to Links at once; its title is read in the background.
            com.lifora.core.model.records.LinkTools.onlyLink(t)?.let { (url, hint) ->
                val (id, again) = links.saveWithStatus(url, hint)
                show(gen, CapturePhase.LinkSaved(id, records2.get(id)?.title ?: url, again))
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
    /** [edited] holds the account, business and category as the confirm card showed them. */
    fun addNow(edited: SmartProposal? = null) {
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
            val prop = if (edited == null) saved.proposal else saved.proposal.copy(
                accountId = edited.accountId, accountFrom = edited.accountFrom, businessUnitId = edited.businessUnitId, businessFrom = edited.businessFrom, categoryId = edited.categoryId,
            )
            phase.value = when (smart.accept(saved.item, prop, corrected = edited != null)) {
                AcceptResult.SAVED -> CapturePhase.Added(prop.kind)
                AcceptResult.ALREADY -> CapturePhase.Added(prop.kind, already = true)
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
        reading?.cancel()
        aiBusy.value = false
        leave()
        talk.value = Talk()
        skillRefused.value = false
        unanswered = null
        saveAsked.value = false
        aiError.value = null
        editing.value = null
        fromVoice = false
        given.value = null
        text.value = initial
        left.value = memory.left()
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
    // Its title and picture before it is saved (YouTube and Facebook).
    link?.first?.let { LinkPreviewCard(it) }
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
    place: com.lifora.core.model.smart.MoneyPlace? = null,
) {
    var touched by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    val haptic = rememberConfirmHaptic()
    val context = androidx.compose.ui.platform.LocalContext.current
    val spoken = (phase as? CapturePhase.Added)?.let { if (it.already) stringResource(R.string.inbox_already) else stringResource(R.string.inbox_saved_as, kindLabel(it.kind)) }
        ?: (phase as? CapturePhase.AddedAll)?.let { stringResource(R.string.cap_added_all, it.saved) }
    LaunchedEffect(phase) {
        haptic()
        if (speak && spoken != null && com.lifora.core.ui.VoicePrefs.readBack(context)) com.lifora.core.ui.VoiceSpeaker.say(context, spoken)
        delay(if (phase is CapturePhase.Added || phase is CapturePhase.AddedAll) 1_400 else 4_500)
        if (!touched && !confirming) onDone()
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SuccessTick()
        when (phase) {
            is CapturePhase.Added -> Text(spoken.orEmpty(), style = MaterialTheme.typography.titleMedium)
            is CapturePhase.AddedAll -> {
                Text(stringResource(R.string.cap_added_all, phase.saved), style = MaterialTheme.typography.titleMedium)
                if (phase.kept > 0) {
                    Text(stringResource(R.string.cap_added_kept, phase.kept), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (onOpenInbox != null) GlassButton(stringResource(R.string.cap_view_inbox), { touched = true; onOpenInbox() })
                }
            }
            is CapturePhase.LinkSaved -> {
                Text(stringResource(if (phase.again) R.string.ln_saved_again else R.string.cap_link_saved), style = MaterialTheme.typography.titleMedium)
                SavedLinkPreview(phase.id, phase.title)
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
                if (!p.undecided) androidx.compose.animation.AnimatedVisibility(true, enter = fadeIn() + slideInVertically { it / 3 }) {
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
                    if (canAddNow && !p.undecided && p.kind != SmartKind.TRANSFER) {
                        GradientButton(stringResource(R.string.cap_add_now), { touched = true; confirming = true }, icon = Icons.Outlined.Check)
                    }
                }
                if (confirming) {
                    ConfirmDialog(
                        Confirm.Add(InboxCardState(phase.item, p)), categories, accounts, businesses, place,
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
    onUnlock: (() -> Unit)? = null,
) {
    val text by vm.text.collectAsStateWithLifecycle()
    val phase by vm.phase.collectAsStateWithLifecycle()
    val suggestion by vm.suggestion.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val businesses by vm.businesses.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }
    AnimatedContent(
        targetState = phase is CapturePhase.Saved || phase is CapturePhase.Added || phase is CapturePhase.Many || phase is CapturePhase.LinkSaved || phase is CapturePhase.AddedAll,
        transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.96f)).togetherWith(fadeOut()) },
        label = "review",
    ) { done ->
        if (done) {
            CaptureResult(
                phase, categories, canAddNow,
                onAddNow = { e -> vm.addNow(e?.proposal) },
                onOpenInbox = onOpenApp, onMore = vm::reset, onDone = onDone, onOpenLinks = onOpenLinks, speak = vm.fromVoice,
                accounts = accounts, businesses = businesses, place = vm.place.collectAsStateWithLifecycle().value,
            )
        } else {
            val talk by vm.talk.collectAsStateWithLifecycle()
            // What was found in the app is not shown while the app is locked.
            if (talk.started && !canAddNow) LockedTalk(onUnlock, onOpenApp)
            else if (talk.started) TalkScreen(vm, onOpenVault)
            else Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val asks = vm.aiReady.collectAsStateWithLifecycle().value && canAddNow
                if (asks) TalkGreeting(vm)
                androidx.compose.material3.OutlinedTextField(
                    value = text, onValueChange = vm::setText,
                    placeholder = { Text(stringResource(R.string.capture_hint)) },
                    modifier = Modifier.fillMaxWidth().height(130.dp),
                    shape = RoundedCornerShape(20.dp),
                )
                val people by vm.people.collectAsStateWithLifecycle()
                CompletionChips(text, categories, people, vm::setText)
                val parts by vm.parts.collectAsStateWithLifecycle()
                val aiReady by vm.aiReady.collectAsStateWithLifecycle()
                val cards by vm.cards.collectAsStateWithLifecycle()
                // With an AI, it tells several things apart by itself.
                if (!aiReady) SplitHint(parts) { vm.saveParts(parts) }
                LinkHint(text)
                // With an AI there is one opinion on what it is: the AI's.
                if (cards == null && (!aiReady || (suggestion != null && suggestion?.kind != SmartKind.SECRET))) LiveSuggestion(suggestion, categories)
                if (asks) AskButton(vm, mic = true)
                val projects by vm.projects.collectAsStateWithLifecycle()
                val chosen by vm.chosen.collectAsStateWithLifecycle()
                val place by vm.whereTo.collectAsStateWithLifecycle()
                // Read before any && or ||: what is remembered behind one gets no place of its own, and the window crashes when it changes.
                val looksSecret by vm.looksSecret.collectAsStateWithLifecycle()
                if (canAddNow && cards == null && !looksSecret && text.isNotBlank() && com.lifora.core.model.records.LinkTools.onlyLink(text) == null) PlaceChip(chosen ?: place, projects) { vm.chosen.value = it }
                if (lockedHint && onUnlock != null && aiReady) LockedTalk(onUnlock, null)
                else if (lockedHint) Text(stringResource(R.string.cap_locked_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val isSecret = cards == null && looksSecret
                if (isSecret && !(aiReady && canAddNow)) Text(stringResource(R.string.cap_vault_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onOpenApp != null) com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.Inbox, stringResource(R.string.cap_open_app), onOpenApp)
                    Spacer(Modifier.weight(1f))
                    if (phase == CapturePhase.Saving) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    val isLink = remember(text) { com.lifora.core.model.records.LinkTools.onlyLink(text) != null }
                    // A login / key goes to the encrypted Vault, never saved to the Inbox in the clear.
                    if (isSecret && asks) Unit
                    else if (isSecret) {
                        GradientButton(stringResource(R.string.cap_save_vault), { if (vm.stageSecret()) onOpenVault?.invoke() }, enabled = text.isNotBlank(), icon = Icons.Outlined.Lock)
                    } else {
                        GlassButton(stringResource(if (isLink) R.string.cap_save_link else R.string.cap_keep_inbox), { vm.save() })
                    }
                    val s = suggestion
                    val target = chosen ?: place
                    val direct = target != null && target.type != com.lifora.core.model.smart.Destination.Type.KIND
                    if (!isSecret && !isLink && canAddNow && cards == null && (s != null || chosen != null) && (direct || s?.kind != SmartKind.TRANSFER) && target?.type != com.lifora.core.model.smart.Destination.Type.INBOX) {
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
                val target = chosen ?: place
                if (confirming && s != null && (target == null || target.type == com.lifora.core.model.smart.Destination.Type.KIND)) {
                    val now = System.currentTimeMillis()
                    val kind = target?.kind ?: s.kind
                    ConfirmDialog(
                        Confirm.Add(InboxCardState(InboxItem("", text, now, now), s.copy(kind = kind))), categories, accounts, businesses, vm.place.collectAsStateWithLifecycle().value,
                        onDismiss = { confirming = false },
                        onConfirm = { edited -> confirming = false; if (kind == s.kind) vm.addNow(edited?.proposal) else vm.saveTo(com.lifora.core.model.smart.Destination.of(kind), "") },
                    )
                }
            }
        }
    }
}




/** A thing opened from the sheet closes the sheet. */
@Composable
internal fun ClosingOpener(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val opener = com.lifora.core.ui.LocalEntityOpener.current
    androidx.compose.runtime.CompositionLocalProvider(com.lifora.core.ui.LocalEntityOpener provides { onDismiss(); opener(it) }, content = content)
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
) {
    val vm: CaptureFlowViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(key = "review")
    LaunchedEffect(initialText) {
        vm.reset()
        vm.give(initialText)
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.cap_clip_title), style = MaterialTheme.typography.headlineSmall)
            }
            Spacer(Modifier.height(12.dp))
            ClosingOpener(onDismiss) { CaptureReview(vm, canAddNow = true, lockedHint = false, onOpenApp = { onOpenInbox(); onDismiss() }, onDone = onDismiss, onOpenLinks = { onOpenLinks(); onDismiss() }, onOpenVault = { onOpenVault(); onDismiss() }) }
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
    /** Opens Lifora's lock here; null when only the app itself can. */
    onUnlock: (() -> Unit)? = null,
    /** Opens a talk (or the list of talks) in the app. */
    onOpenTalk: ((String?) -> Unit)? = null,
    /** The newest clips of the clipboard history: one tap puts one in the empty sheet. */
    recentClips: List<String> = emptyList(),
) {
    val vm: CaptureFlowViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
    LaunchedEffect(Unit) { vm.start(initialText) }
    // Copied text is put in only while the sheet is still empty; a chip says so and can take it out again.
    var pastedShown by remember { mutableStateOf(false) }
    LaunchedEffect(pastedText) {
        if (!pastedText.isNullOrBlank() && vm.text.value.isEmpty()) {
            vm.give(pastedText)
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
                    // A long talk stays below the clock and the camera.
                    .statusBarsPadding()
                    .background(LiforaThemeExtras.colors.glassFillStrong.copy(alpha = 1f).compositeOver(MaterialTheme.colorScheme.surface), RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(horizontal = 20.dp, vertical = 18.dp)
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GradientIcon(Icons.Outlined.Inbox, LiforaThemeExtras.colors.accentGradient, size = 32.dp, iconSize = 16.dp, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.cap_floating_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    val open = vm.talk.collectAsStateWithLifecycle().value
                    val ready by vm.aiReady.collectAsStateWithLifecycle()
                    // A login that waits here lives in this window only.
                    if (onOpenTalk != null && canAddNow && open.cards.none { it.p.kind == SmartKind.SECRET } && ready) {
                        com.lifora.core.designsystem.component.ActionIcon(Icons.Outlined.History, stringResource(R.string.talk_history), { onOpenTalk(vm.handOver()) })
                    }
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
                val talking by vm.talk.collectAsStateWithLifecycle()
                if (current.isEmpty() && !talking.started && recentClips.isNotEmpty() && phaseNow == CapturePhase.Editing) {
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
                CaptureReview(vm, canAddNow = canAddNow, lockedHint = !canAddNow, onOpenApp = onOpenApp, onDone = onDone, onOpenLinks = onOpenLinks, onOpenVault = onOpenVault, onUnlock = onUnlock)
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
