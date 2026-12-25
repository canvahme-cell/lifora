package com.lifora.feature.secrets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.Ids
import com.lifora.core.data.secrets.SecretsRepository
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.VaultPlacer
import com.lifora.core.model.secrets.VaultSpot
import com.lifora.core.model.smart.SecretDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One login being placed: where the user wants it (null: where the phone suggests) and which old values stay. */
data class Intake(val draft: SecretDraft, val item: Choice? = null, val part: VaultSpot.Part? = null, val keep: Set<Int> = emptySet()) {
    /** [id] null: a new entry. */
    data class Choice(val id: String?)
}

/** A login in its place: what the entry looks like with it, and what it changes there. */
data class IntakeCard(
    val intake: Intake,
    val spot: VaultSpot,
    /** Several entries, or several parts of the entry, fit: the user has to choose. */
    val askEntry: Boolean,
    val askPart: Boolean,
    val placed: VaultPlacer.Placed,
    /** The entry as it was; null for a new one. */
    val before: SecretItem?,
    /** What it can be put into, the best first. */
    val entries: List<SecretItem>,
) {
    val ready: Boolean get() = !askEntry && !askPart && placed.item.title.isNotBlank()
}

/** Pure: puts the logins into [items] one after another, so two for the same new project end up together. */
internal fun arrange(list: List<Intake>, items: List<SecretItem>, newId: () -> String): List<IntakeCard> {
    var now = items
    return list.map { x ->
        val best = VaultPlacer.suggest(x.draft, now)
        val item = if (x.item == null) best.spot.item else x.item.id?.takeIf { id -> now.any { it.id == id } }
        val target = now.firstOrNull { it.id == item }
        val (part, askPart) = when {
            x.part is VaultSpot.Part.Existing && target?.sections?.any { it.id == x.part.sectionId } != true -> null
            else -> x.part
        }?.let { it to false } ?: when {
            target != null -> VaultPlacer.part(x.draft, target)
            else -> (if (VaultPlacer.inProject(x.draft)) VaultSpot.Part.New else VaultSpot.Part.Own) to false
        }
        val spot = VaultSpot(item, part)
        val placed = VaultPlacer.put(x.draft, spot, now, x.keep, newId)
        val likely = VaultPlacer.candidates(x.draft, now).map { it.first }
        val entries = likely + now.filter { i -> i.kind == com.lifora.core.model.secrets.ItemKind.ITEM && likely.none { it.id == i.id } }.sortedBy { it.title.lowercase() }
        now = now.filter { it.id != placed.item.id } + placed.item
        IntakeCard(x, spot, x.item == null && best.ask, askPart, placed, target, entries)
    }
}

@HiltViewModel
class VaultIntakeViewModel @Inject constructor(private val repo: SecretsRepository) : ViewModel() {
    // Counts as a vault screen: leaving the vault (its last screen) locks it.
    init { repo.enterSection() }
    override fun onCleared() { repo.leaveSection() }

    private var items: List<SecretItem> = emptyList()
    private var intakes: List<Intake> = repo.takeDrafts().map { Intake(VaultPlacer.complete(it)) }

    /** Ids of what is new here, the same each time the cards are made again. */
    private val ids = ArrayList<String>()

    private val _cards = MutableStateFlow<List<IntakeCard>?>(null)
    /** Null while the Vault is being read. */
    val cards: StateFlow<List<IntakeCard>?> = _cards

    /** Saved: the entry to show when there is just one, else "". */
    val saved = MutableStateFlow<String?>(null)
    private var saving = false

    init {
        viewModelScope.launch {
            items = repo.items.first()
            show()
        }
    }

    private fun show() {
        var n = 0
        _cards.value = arrange(intakes, items) { if (n == ids.size) ids += Ids.newId(); ids[n++] }
    }

    private fun change(i: Int, block: (Intake) -> Intake) {
        intakes = intakes.mapIndexed { j, x -> if (j == i) block(x) else x }
        show()
    }

    fun setTitle(i: Int, title: String) = change(i) { it.copy(draft = it.draft.copy(title = title)) }

    /** What the new entry is called. */
    fun setProject(i: Int, name: String) = change(i) { x -> x.copy(draft = if (x.draft.project.isBlank()) x.draft.copy(title = name) else x.draft.copy(project = name), item = x.item ?: Intake.Choice(null)) }
    fun setValue(i: Int, field: Int, value: String) = change(i) { x -> x.copy(draft = x.draft.copy(fields = x.draft.fields.mapIndexed { j, f -> if (j == field) f.copy(value = value) else f })) }

    fun keepOld(i: Int, field: Int, keep: Boolean) = change(i) { x -> x.copy(keep = if (keep) x.keep + field else x.keep - field) }

    /** [id] null: a new entry. The part and the kept values belong to the earlier choice. */
    fun chooseEntry(i: Int, id: String?) = change(i) { it.copy(item = Intake.Choice(id), part = null, keep = emptySet()) }

    fun choosePart(i: Int, part: VaultSpot.Part) = change(i) { x -> x.copy(item = Intake.Choice(_cards.value?.getOrNull(i)?.spot?.item), part = part, keep = emptySet()) }

    fun remove(i: Int) {
        intakes = intakes.filterIndexed { j, _ -> j != i }
        if (intakes.isEmpty()) saved.value = "" else show()
    }

    fun save() {
        val cards = _cards.value ?: return
        if (saving || cards.any { !it.ready }) return
        saving = true
        viewModelScope.launch {
            try {
                // An entry touched by several logins holds all of them in its last form.
                val changed = cards.map { it.placed.item }.associateBy { it.id }.values
                val saved = changed.map { x -> repo.save(if (items.any { it.id == x.id }) x else x.copy(id = "")) }
                this@VaultIntakeViewModel.saved.value = saved.singleOrNull().orEmpty()
            } finally {
                saving = false
            }
        }
    }
}
