package com.lifora.feature.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.ai.AiException
import com.lifora.core.ai.Understanding
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.smart.AcceptResult
import com.lifora.core.data.smart.SmartInboxRepository
import com.lifora.core.model.InboxItem
import com.lifora.core.model.finance.Category
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One captured note with what Lifora proposes for it. */
data class InboxCardState(
    val item: InboxItem,
    val proposal: SmartProposal,
    /** The user picked another kind, or the AI rearranged it. */
    val corrected: Boolean = false,
    val aiBusy: Boolean = false,
    val aiError: String? = null,
    /** The other things the AI found in the same note; they are added together with [proposal]. */
    val more: List<SmartProposal> = emptyList(),
)

sealed interface InboxUiState {
    data object Loading : InboxUiState
    data class Ready(val cards: List<InboxCardState>, val categories: Map<String, Category> = emptyMap()) : InboxUiState {
        val items: List<InboxItem> get() = cards.map { it.item }
    }
}

sealed interface InboxEvent {
    data class Saved(val kind: SmartKind) : InboxEvent
    /** That transaction is in Finance already. */
    data object Already : InboxEvent
    data class SavedMany(val count: Int) : InboxEvent
    data class OpenEditor(val card: InboxCardState) : InboxEvent
    data class MovedToLinks(val count: Int) : InboxEvent
    data object OpenVault : InboxEvent
}

private data class CardChoice(val kind: SmartKind? = null, val ai: List<SmartProposal>? = null, val aiBusy: Boolean = false, val aiError: String? = null)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InboxViewModel @Inject constructor(
    private val repo: InboxRepository,
    private val smart: SmartInboxRepository,
    private val understanding: Understanding,
    private val secrets: com.lifora.core.data.secrets.SecretsRepository,
    private val scan: com.lifora.core.scan.ScanEngine,
    finance: FinanceRepository,
    records: com.lifora.core.data.records.RecordRepository,
    private val links: com.lifora.core.ai.LinkRepository,
) : ViewModel() {
    /** Moves a link that sits in the Inbox to Links (title and description are filled in there). */
    fun toLinks(card: InboxCardState) = viewModelScope.launch {
        val (url, hint) = com.lifora.core.model.records.LinkTools.onlyLink(card.item.text) ?: return@launch
        links.save(url, hint)
        repo.moveToTrash(card.item.id)
        _events.emit(InboxEvent.MovedToLinks(1))
    }

    /** Every Inbox item that is just a link, moved to Links at once. */
    fun allLinksToLinks() = viewModelScope.launch {
        val cards = (state.value as? InboxUiState.Ready)?.cards.orEmpty().filter { com.lifora.core.model.records.LinkTools.onlyLink(it.item.text) != null }
        cards.forEach { c ->
            com.lifora.core.model.records.LinkTools.onlyLink(c.item.text)?.let { (u, h) -> links.save(u, h); repo.moveToTrash(c.item.id) }
        }
        if (cards.isNotEmpty()) _events.emit(InboxEvent.MovedToLinks(cards.size))
    }
    val projects: StateFlow<List<com.lifora.core.model.records.Record>> = records.observeKind(com.lifora.core.model.records.RecordKind.PROJECT)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** "Where to?" from an Inbox item: a kind, a project, the medicine list or the price book. */
    fun fileTo(card: InboxCardState, d: com.lifora.core.model.smart.Destination, medicinesTitle: String) = viewModelScope.launch {
        when (smart.fileTo(card.item, d, card.proposal, medicinesTitle)) {
            AcceptResult.SAVED -> _events.emit(InboxEvent.Saved(d.kind ?: card.proposal.kind))
            AcceptResult.ALREADY -> _events.emit(InboxEvent.Already)
            AcceptResult.NEEDS_EDITOR -> if (d.type == com.lifora.core.model.smart.Destination.Type.KIND) edit(card.copy(proposal = card.proposal.copy(kind = d.kind!!)))
        }
    }
    val rules: StateFlow<List<com.lifora.core.model.smart.SmartRule>> = smart.rules
    val ruleSuggestion: StateFlow<com.lifora.core.model.smart.RuleSuggestion?> = smart.ruleSuggestion
    val autoFiled: StateFlow<List<com.lifora.core.data.smart.AutoFiled>> = smart.autoFiled

    init { viewModelScope.launch { smart.loadRules() } }

    fun makeRule(s: com.lifora.core.model.smart.RuleSuggestion, autoAdd: Boolean) = viewModelScope.launch {
        smart.saveRule(com.lifora.core.model.smart.SmartRule(java.util.UUID.randomUUID().toString(), s.phrase, s.kind, s.categoryId, null, autoAdd))
    }
    fun saveRule(r: com.lifora.core.model.smart.SmartRule) = viewModelScope.launch { smart.saveRule(r) }
    fun deleteRule(id: String) = viewModelScope.launch { smart.deleteRule(id) }
    fun dismissSuggestion(phrase: String) = viewModelScope.launch { smart.dismissSuggestion(phrase) }
    fun undoAuto(a: com.lifora.core.data.smart.AutoFiled) = viewModelScope.launch { smart.undo(a) }
    fun clearAuto() { smart.autoFiled.value = emptyList() }

    private val overrides = MutableStateFlow<Map<String, CardChoice>>(emptyMap())
    private val cache = HashMap<String, SmartProposal>()
    private val _events = MutableSharedFlow<InboxEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<InboxEvent> = _events

    /** Accounts and businesses for the quick pickers in the Add dialog. */
    val accounts: StateFlow<List<com.lifora.core.model.finance.Account>> =
        finance.catalog.map { c -> c.accounts.map { it.account }.filter { !it.archived } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val businesses: StateFlow<List<com.lifora.core.model.finance.BusinessUnit>> =
        finance.catalog.map { c -> c.businessUnits.filter { !it.archived } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    /** Fills in the account and business of a money entry, following the user's lists and defaults. */
    val place: StateFlow<com.lifora.core.model.smart.MoneyPlace?> = combine(finance.catalog, smart.moneyDefaults) { _, _ -> }
        .mapLatest { smart.moneyPlace() }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val state: StateFlow<InboxUiState> = combine(repo.items, overrides, finance.catalog.map { it.categoryById }, smart.aiDecides) { items, ov, cats, _ -> Triple(items, ov, cats) }
        .mapLatest { (items, ov, cats) ->
            val decides = smart.aiDecides.value
            val cards = items.map { item ->
                val base = cache.getOrPut("$decides|" + item.id + "|" + item.text) { smart.analyzeItem(item) }
                val o = ov[item.id]
                val p = o?.ai?.first() ?: o?.kind?.let { k -> base.withKind(k) } ?: base
                InboxCardState(item, p, corrected = o?.kind != null || o?.ai != null, aiBusy = o?.aiBusy == true, aiError = o?.aiError, more = o?.ai?.drop(1).orEmpty())
            }
            InboxUiState.Ready(cards, cats) as InboxUiState
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InboxUiState.Loading)

    private fun SmartProposal.withKind(k: SmartKind) = copy(
        kind = k, confidence = 1.0, undecided = false,
        alternatives = (listOf(kind) + alternatives).filter { it != k }.distinct().take(2),
    )

    /** The user taps one of the other suggestions. */
    fun choose(item: InboxItem, kind: SmartKind) = overrides.update { it + (item.id to (it[item.id] ?: CardChoice()).copy(kind = kind, ai = null)) }

    /** ✓ — file it as proposed. */
    fun accept(card: InboxCardState) = viewModelScope.launch {
        val read = overrides.value[card.item.id]?.ai.orEmpty()
        if (card.more.isNotEmpty()) {
            val all = listOf(card.proposal) + card.more
            val (saved, _) = smart.addAll(all, card.item, read)
            // A login said along with other things is all that is left of the note; it is finished in the Vault.
            val logins = all.filter { it.kind == SmartKind.SECRET }
            overrides.update { m -> if (logins.isEmpty()) m - card.item.id else m + (card.item.id to CardChoice(ai = logins)) }
            if (logins.isNotEmpty()) {
                secrets.stageDrafts(logins.mapNotNull { l -> l.secret?.copy(title = l.title) })
                _events.emit(InboxEvent.OpenVault)
                return@launch
            }
            _events.emit(InboxEvent.SavedMany(saved))
            return@launch
        }
        when (smart.accept(card.item, card.proposal, card.corrected, read.singleOrNull())) {
            AcceptResult.SAVED -> {
                overrides.update { it - card.item.id }
                _events.emit(InboxEvent.Saved(card.proposal.kind))
            }
            AcceptResult.ALREADY -> _events.emit(InboxEvent.Already)
            AcceptResult.NEEDS_EDITOR -> edit(card)
        }
    }

    /** Files every item the brain is sure about. */
    fun acceptAllConfident() = viewModelScope.launch {
        val sure = sureCards()
        val saved = sure.count { smart.accept(it.item, it.proposal, it.corrected) != AcceptResult.ALREADY }
        if (sure.isNotEmpty()) _events.emit(InboxEvent.SavedMany(saved))
    }

    /**
     * ✎ — open the full editor with everything filled in. The item stays in the Inbox until the editor is saved
     * (the editor files it and the brain learns then); going back without saving keeps it here.
     */
    fun edit(card: InboxCardState) = viewModelScope.launch {
        // A login is finished in the Vault's editor, never in a plain one.
        card.proposal.secret?.takeIf { card.proposal.kind == SmartKind.SECRET }?.let {
            secrets.stageDrafts(listOf(it.copy(title = card.proposal.title)))
            _events.emit(InboxEvent.OpenVault)
            return@launch
        }
        _events.emit(InboxEvent.OpenEditor(card))
    }

    /** How many items "add all sure ones" would file. */
    fun sureCards(): List<InboxCardState> =
        (state.value as? InboxUiState.Ready)?.cards?.filter {
            // Links are not "sure" notes: they belong in Links, moved with their own button.
            it.proposal.confident && it.more.isEmpty() && it.proposal.kind != SmartKind.TRANSFER && com.lifora.core.model.records.LinkTools.onlyLink(it.item.text) == null
        }.orEmpty()

    /** ✨ — ask the AI what it means; shown as the same card, nothing saved until ✓. */
    fun arrangeWithAi(item: InboxItem) { viewModelScope.launch { readItem(item) } }

    private suspend fun readItem(item: InboxItem): Boolean {
        overrides.update { it + (item.id to (it[item.id] ?: CardChoice()).copy(aiBusy = true, aiError = null)) }
        val result = runCatching { understanding.read(item.text, item.createdAt) }
        overrides.update { m ->
            val o = m[item.id] ?: CardChoice()
            m + (item.id to result.fold(
                onSuccess = { o.copy(aiBusy = false, kind = null, ai = it) },
                onFailure = { e -> o.copy(aiBusy = false, aiError = (e as? AiException)?.kind?.name ?: AiException.Kind.NETWORK.name) },
            ))
        }
        return result.isSuccess
    }

    /** Notes nobody has decided on yet are read by the AI while the Inbox is open: the newest few, one after another. */
    private val asked = HashSet<String>()
    fun readNew() = viewModelScope.launch {
        if (reading) return@launch
        reading = true
        try {
            repo.items.first().filter { com.lifora.core.model.records.LinkTools.onlyLink(it.text) == null && it.id + it.text !in asked }.take(10).forEach { item ->
                if (!smart.analyzeItem(item).undecided) return@forEach
                asked += item.id + item.text
                // The first failure stops the round; each card has its own button to try again.
                if (!readItem(item)) return@launch
            }
        } finally {
            reading = false
        }
    }
    private var reading = false

    fun capture(text: String) = viewModelScope.launch { repo.capture(text) }

    /** The item just captured (glows for a few seconds in the list). */
    val justCaptured: StateFlow<Pair<String, Long>?> = repo.lastCaptured

    /** Busy while a photo is being read. */
    val readingPhoto = MutableStateFlow(false)

    /**
     * A photo for the Inbox: its text is read on the phone; Bangla or unclear photos go to the AI when one is set up.
     * The text becomes an Inbox item, so the brain can propose where it belongs.
     */
    fun capturePhoto(bytes: ByteArray) = capturePhotos(listOf(bytes))

    /** Several photos, read one after another; a photo of several messages is split like pasted text. */
    fun capturePhotos(photos: List<ByteArray>) = viewModelScope.launch {
        readingPhoto.value = true
        try {
            photos.forEach { bytes -> readOne(bytes) }
        } finally {
            readingPhoto.value = false
        }
    }

    private suspend fun readOne(bytes: ByteArray) {
        run {
            val small = scan.shrink(bytes)
            val local = runCatching { scan.readText(small) }.getOrDefault("").trim()
            val letters = local.count { it.isLetter() }
            val text = if (letters >= 12) local else runCatching {
                scan.describe(small)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: local
            if (com.lifora.core.model.smart.Batch.split(text).size > 1) {
                repo.captureMany(text)
            } else {
                repo.capture("📷 " + text.ifBlank { "Photo" }.take(1500))
            }
        }
    }

    /** New words: the earlier reading no longer counts. */
    fun update(id: String, text: String) = viewModelScope.launch {
        overrides.update { it - id }
        repo.updateText(id, text)
    }

    fun moveToTrash(id: String) = viewModelScope.launch { repo.moveToTrash(id) }

    fun undoTrash(id: String) = viewModelScope.launch { repo.restore(id) }
}
