package com.lifora.feature.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.ai.AiException
import com.lifora.core.ai.InboxSorter
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.smart.AcceptResult
import com.lifora.core.data.smart.SmartInboxRepository
import com.lifora.core.model.InboxItem
import com.lifora.core.model.finance.Category
import com.lifora.core.model.smart.Reason
import com.lifora.core.model.smart.ReasonCode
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/** One captured note with what Lifora proposes for it. */
data class InboxCardState(
    val item: InboxItem,
    val proposal: SmartProposal,
    /** The user picked another kind, or the AI rearranged it. */
    val corrected: Boolean = false,
    val aiBusy: Boolean = false,
    val aiError: String? = null,
)

sealed interface InboxUiState {
    data object Loading : InboxUiState
    data class Ready(val cards: List<InboxCardState>, val categories: Map<String, Category> = emptyMap()) : InboxUiState {
        val items: List<InboxItem> get() = cards.map { it.item }
    }
}

sealed interface InboxEvent {
    data class Saved(val kind: SmartKind) : InboxEvent
    data class SavedMany(val count: Int) : InboxEvent
    data class OpenEditor(val card: InboxCardState) : InboxEvent
    data class MovedToLinks(val count: Int) : InboxEvent
}

private data class CardChoice(val kind: SmartKind? = null, val ai: SmartProposal? = null, val aiBusy: Boolean = false, val aiError: String? = null)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InboxViewModel @Inject constructor(
    private val repo: InboxRepository,
    private val smart: SmartInboxRepository,
    private val sorter: InboxSorter,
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
        finance.catalog.map { c -> c.businessUnits }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val state: StateFlow<InboxUiState> = combine(repo.items, overrides, finance.catalog.map { it.categoryById }) { items, ov, cats -> Triple(items, ov, cats) }
        .mapLatest { (items, ov, cats) ->
            val cards = items.map { item ->
                val base = cache.getOrPut(item.id + "|" + item.text) { smart.analyzeItem(item) }
                val o = ov[item.id]
                val p = o?.ai ?: o?.kind?.let { k -> base.withKind(k) } ?: base
                InboxCardState(item, p, corrected = o?.kind != null || o?.ai != null, aiBusy = o?.aiBusy == true, aiError = o?.aiError)
            }
            InboxUiState.Ready(cards, cats) as InboxUiState
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InboxUiState.Loading)

    private fun SmartProposal.withKind(k: SmartKind) = copy(
        kind = k, confidence = 1.0,
        alternatives = (listOf(kind) + alternatives).filter { it != k }.distinct().take(2),
    )

    /** The user taps one of the other suggestions. */
    fun choose(item: InboxItem, kind: SmartKind) = overrides.update { it + (item.id to (it[item.id] ?: CardChoice()).copy(kind = kind, ai = null)) }

    /** ✓ — file it as proposed. */
    fun accept(card: InboxCardState) = viewModelScope.launch {
        when (smart.accept(card.item, card.proposal, card.corrected)) {
            AcceptResult.SAVED -> {
                overrides.update { it - card.item.id }
                _events.emit(InboxEvent.Saved(card.proposal.kind))
            }
            AcceptResult.NEEDS_EDITOR -> edit(card)
        }
    }

    /** Files every item the brain is sure about. */
    fun acceptAllConfident() = viewModelScope.launch {
        val sure = sureCards()
        sure.forEach { smart.accept(it.item, it.proposal, it.corrected) }
        if (sure.isNotEmpty()) _events.emit(InboxEvent.SavedMany(sure.size))
    }

    /**
     * ✎ — open the full editor with everything filled in. The item stays in the Inbox until the editor is saved
     * (the editor files it and the brain learns then); going back without saving keeps it here.
     */
    fun edit(card: InboxCardState) = viewModelScope.launch { _events.emit(InboxEvent.OpenEditor(card)) }

    /** How many items "add all sure ones" would file. */
    fun sureCards(): List<InboxCardState> =
        (state.value as? InboxUiState.Ready)?.cards?.filter {
            // Links are not "sure" notes: they belong in Links, moved with their own button.
            it.proposal.confident && it.proposal.kind != SmartKind.TRANSFER && com.lifora.core.model.records.LinkTools.onlyLink(it.item.text) == null
        }.orEmpty()

    /** ✨ — ask the AI to arrange it again; shown as the same card, nothing saved until ✓. */
    fun arrangeWithAi(item: InboxItem) {
        overrides.update { it + (item.id to (it[item.id] ?: CardChoice()).copy(aiBusy = true, aiError = null)) }
        viewModelScope.launch {
            val cats = (state.value as? InboxUiState.Ready)?.categories?.values?.filter { !it.archived }.orEmpty()
            val names = cats.mapNotNull { it.name ?: it.systemKey }.distinct()
            val result = runCatching { sorter.propose(item.text, categories = names) }
            overrides.update { m ->
                val o = m[item.id] ?: CardChoice()
                m + (item.id to result.fold(
                    onSuccess = { a ->
                        val base = cache[item.id + "|" + item.text]
                        val kind = runCatching { SmartKind.valueOf(a.kind) }.getOrDefault(SmartKind.NOTE)
                        o.copy(
                            aiBusy = false, kind = null,
                            ai = SmartProposal(
                                kind = kind, confidence = 0.9, title = a.title.ifBlank { item.text.lines().first() }, body = a.body,
                                amountMinor = a.amount?.let { BigDecimal.valueOf(it).movePointRight(2).toLong() } ?: base?.amountMinor,
                                date = a.dueDate ?: base?.date, time = base?.time, categoryKey = base?.categoryKey,
                                categoryId = a.category?.let { n -> cats.firstOrNull { (it.name ?: it.systemKey).equals(n.trim(), ignoreCase = true) }?.id } ?: base?.categoryId,
                                accountType = base?.accountType, incoming = base?.incoming, reasons = listOf(Reason(ReasonCode.AI)),
                                alternatives = listOfNotNull(base?.kind).filter { it != kind },
                            ),
                        )
                    },
                    onFailure = { e -> o.copy(aiBusy = false, aiError = (e as? AiException)?.kind?.name ?: AiException.Kind.NETWORK.name) },
                ))
            }
        }
    }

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

    fun update(id: String, text: String) = viewModelScope.launch { repo.updateText(id, text) }

    fun moveToTrash(id: String) = viewModelScope.launch { repo.moveToTrash(id) }

    fun undoTrash(id: String) = viewModelScope.launch { repo.restore(id) }
}
