package com.lifora.feature.life

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.CollectionRepository
import com.lifora.core.data.records.LinkRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import com.lifora.core.model.records.CollectionDef
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.LinkRef
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.TaskStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * One editor model for every record kind. Arguments (from the route): id (empty = new), kind,
 * projectId, parentId, collectionId, personId. New records are saved on the first Save.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecordEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val records: RecordRepository,
    private val links: LinkRepository,
    private val txns: TransactionRepository,
    private val finance: FinanceRepository,
    collections: CollectionRepository,
    private val smart: com.lifora.core.data.smart.SmartInboxRepository,
) : ViewModel() {
    private var inboxId: String? = savedState.get<String>("inboxId")?.takeIf { it.isNotEmpty() }
    private val argId: String = savedState.get<String>("id").orEmpty()
    /** A new call reminder (see RecordEditRoute.call). */
    val isCall: Boolean = savedState.get<Boolean>("call") == true && savedState.get<String>("id").isNullOrEmpty()
    private val argKind = RecordKind.entries.firstOrNull { it.name == savedState.get<String>("kind") } ?: RecordKind.NOTE

    private val _record = MutableStateFlow<Record?>(null)
    val record: StateFlow<Record?> = _record.asStateFlow()
    private val _savedId = MutableStateFlow(argId)
    val savedId: StateFlow<String> = _savedId.asStateFlow()
    private val _closed = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = _closed.asStateFlow()

    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val projects: StateFlow<List<Record>> = records.observeKind(RecordKind.PROJECT).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val collectionDefs: StateFlow<List<CollectionDef>> = collections.collections.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Sub-tasks of a task (or any child records). */
    val children: StateFlow<List<Record>> = _savedId.flatMapLatest { id ->
        if (id.isEmpty()) flowOf(emptyList()) else records.observeChildren(id)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            _record.value = if (argId.isNotEmpty()) {
                records.get(argId)
            } else {
                Record(
                    id = "",
                    kind = argKind,
                    projectId = savedState.get<String>("projectId")?.takeIf { it.isNotEmpty() },
                    parentId = savedState.get<String>("parentId")?.takeIf { it.isNotEmpty() },
                    collectionId = savedState.get<String>("collectionId")?.takeIf { it.isNotEmpty() },
                    personId = savedState.get<String>("personId")?.takeIf { it.isNotEmpty() },
                    status = when (argKind) {
                        RecordKind.TASK -> TaskStatus.TODO.name
                        RecordKind.PROJECT -> "IN_PROGRESS"
                        else -> ""
                    },
                    startAt = if (argKind == RecordKind.JOURNAL || argKind == RecordKind.HEALTH || argKind == RecordKind.ACTIVITY) System.currentTimeMillis() else null,
                    title = savedState.get<String>("title").orEmpty(),
                    body = savedState.get<String>("body").orEmpty(),
                    dueAt = savedState.get<Long>("dueAt")?.takeIf { it > 0 }
                        ?: if (isCall) (System.currentTimeMillis() / 60_000 + 60) * 60_000 else null,
                ).let { r ->
                    if (argKind == RecordKind.HEALTH) newHealth(r, savedState.get<String>("healthType").orEmpty(), savedState.get<String>("prescriptionId").orEmpty())
                    // A guide entry: a tip or a medicine ("healthType" carries which).
                    else if (argKind == RecordKind.GUIDE) r.withData(
                        com.lifora.core.model.records.GuideEntryData.serializer(),
                        com.lifora.core.model.records.GuideEntryData(
                            type = savedState.get<String>("healthType")?.takeIf { it == com.lifora.core.model.records.GuideEntryData.MED } ?: com.lifora.core.model.records.GuideEntryData.TIP,
                            icon = "💡",
                        ),
                    )
                    else if (isCall) r.withData(com.lifora.core.model.records.TaskData.serializer(),
                        com.lifora.core.model.records.TaskData(remindAtTime = true, alert = com.lifora.core.model.records.AlertStyle.ALARM)) else r
                }
            }
        }
    }

    fun update(block: (Record) -> Record) = _record.update { it?.let(block) }

    /** A new health record of the chosen type, linked to its prescription (doctor, date and patient copied). */
    private suspend fun newHealth(r: Record, typeName: String, prescriptionId: String): Record {
        val type = com.lifora.core.model.records.HealthType.entries.firstOrNull { it.name == typeName } ?: com.lifora.core.model.records.HealthType.VISIT
        val pid = prescriptionId.ifEmpty { null }
        val from = pid?.let { records.get(it) }
        val today = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val d = when (type) {
            com.lifora.core.model.records.HealthType.MEDICINE -> com.lifora.core.model.records.HealthData(
                type = type.name,
                medicines = listOf(com.lifora.core.model.records.Medicine("", prescriptionId = pid, startAt = from?.startAt ?: today)),
            )
            com.lifora.core.model.records.HealthType.TEST -> com.lifora.core.model.records.HealthData(
                type = type.name, prescriptionId = pid,
                tests = listOf(com.lifora.core.model.records.LabTest("", date = if (pid == null) System.currentTimeMillis() else null, done = pid == null)),
            )
            com.lifora.core.model.records.HealthType.VACCINE -> com.lifora.core.model.records.HealthData(type = type.name, vaccines = listOf(com.lifora.core.model.records.Vaccine("", givenAt = today)))
            else -> com.lifora.core.model.records.HealthData(type = type.name)
        }
        return r.copy(personId = r.personId ?: from?.personId?.takeIf { it.isNotBlank() }).withData(com.lifora.core.model.records.HealthData.serializer(), d)
    }

    /**
     * Saves a health record. A prescription's new medicines and tests become records of their own (Medicines and
     * Tests tabs), linked back to it; a medicine, test or vaccine record takes its title from its name.
     */
    fun saveHealth() = viewModelScope.launch {
        val r0 = _record.value ?: return@launch
        val d = runCatching { r0.typed<com.lifora.core.model.records.HealthData>() }.getOrDefault(com.lifora.core.model.records.HealthData())
        val type = com.lifora.core.model.records.HealthTypes.of(d)
        val named = when (type) {
            com.lifora.core.model.records.HealthType.MEDICINE -> d.medicines.firstOrNull()?.name
            com.lifora.core.model.records.HealthType.TEST -> d.tests.firstOrNull()?.name
            com.lifora.core.model.records.HealthType.VACCINE -> d.vaccines.firstOrNull()?.name
            else -> null
        }?.trim()?.takeIf { it.isNotEmpty() }
        if (named != null) _record.value = r0.copy(title = named)
        if (type != com.lifora.core.model.records.HealthType.VISIT) {
            save()
            return@launch
        }
        val meds = d.medicines.filter { it.name.isNotBlank() }
        val tests = d.tests.filter { it.name.isNotBlank() }
        _record.value = r0.withData(com.lifora.core.model.records.HealthData.serializer(), d.copy(type = type.name, medicines = emptyList(), tests = emptyList()))
        val id = saveNow() ?: return@launch
        val r = _record.value ?: r0
        meds.forEach { m ->
            val md = com.lifora.core.model.records.HealthData(type = com.lifora.core.model.records.HealthType.MEDICINE.name, medicines = listOf(m.copy(prescriptionId = id, startAt = m.startAt ?: r.startAt)))
            records.save(Record("", RecordKind.HEALTH, title = m.name.trim(), personId = r.personId, startAt = m.startAt ?: r.startAt).withData(com.lifora.core.model.records.HealthData.serializer(), md))
        }
        tests.forEach { t ->
            val td = com.lifora.core.model.records.HealthData(type = com.lifora.core.model.records.HealthType.TEST.name, prescriptionId = id, tests = listOf(t.copy(done = t.result.isNotBlank())))
            records.save(Record("", RecordKind.HEALTH, title = t.name.trim(), personId = r.personId, startAt = t.date ?: r.startAt).withData(com.lifora.core.model.records.HealthData.serializer(), td))
        }
        com.lifora.core.common.Feedback.show(
            com.lifora.core.common.FeedbackKind.CREATED, R.string.fb_prescription_saved, r.title,
            detail = listOfNotNull(
                meds.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name },
                tests.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name },
            ).joinToString(" · "),
        )
        _closed.value = true
    }

    /** A doctor typed by name becomes a person in People with the Doctor role. Returns the person's id. */
    suspend fun addDoctor(name: String, phone: String = ""): String =
        finance.savePerson(com.lifora.core.model.finance.Person("", name.trim(), phone = phone, roles = setOf(com.lifora.core.model.finance.PersonRole.DOCTOR)))

    /** Saves and stays on the screen (e.g. before adding sub-tasks or files). Returns the id. */
    suspend fun saveNow(): String? {
        val r = _record.value ?: return null
        val id = records.save(r)
        inboxId?.let { from ->
            inboxId = null
            val kind = when (r.kind) {
                RecordKind.TASK -> com.lifora.core.model.smart.SmartKind.TASK
                RecordKind.IDEA -> com.lifora.core.model.smart.SmartKind.IDEA
                else -> com.lifora.core.model.smart.SmartKind.NOTE
            }
            runCatching { smart.filed(from, kind) }
        }
        _record.value = records.get(id)
        _savedId.value = id
        return id
    }

    fun save(close: Boolean = true) = viewModelScope.launch {
        val wasNew = _savedId.value.isEmpty()
        if (saveNow() != null && close) {
            val r = _record.value
            com.lifora.core.common.Feedback.show(
                if (wasNew) com.lifora.core.common.FeedbackKind.CREATED else com.lifora.core.common.FeedbackKind.SAVED,
                if (wasNew) com.lifora.core.ui.R.string.fb_created else com.lifora.core.ui.R.string.fb_saved,
                r?.title?.ifBlank { null } ?: r?.body?.take(40).orEmpty(),
            )
            _closed.value = true
        }
    }

    fun delete() = viewModelScope.launch {
        val id = _savedId.value
        if (id.isNotEmpty()) {
            records.moveToTrash(id)
            val t = _record.value?.title.orEmpty()
            com.lifora.core.common.Feedback.show(
                com.lifora.core.common.FeedbackKind.DELETED, com.lifora.core.ui.R.string.fb_trashed, t,
                actionRes = com.lifora.core.ui.R.string.fb_undo,
                action = com.lifora.core.common.Feedback.later { records.restore(id) },
            )
        }
        _closed.value = true
    }

    fun addChild(title: String) = viewModelScope.launch {
        if (title.isBlank()) return@launch
        val parent = saveNow() ?: return@launch
        val r = _record.value
        records.save(Record("", RecordKind.TASK, title = title.trim(), parentId = parent, projectId = r?.projectId, status = TaskStatus.TODO.name))
    }

    fun toggleChild(child: Record) = viewModelScope.launch { records.setTaskDone(child.id, child.status != TaskStatus.DONE.name) }

    fun deleteChild(child: Record) = viewModelScope.launch { records.moveToTrash(child.id) }

    fun setDone(done: Boolean) = viewModelScope.launch {
        val id = saveNow() ?: return@launch
        records.setTaskDone(id, done)
        _record.value = records.get(id)
        com.lifora.core.common.Feedback.show(
            if (done) com.lifora.core.common.FeedbackKind.DONE else com.lifora.core.common.FeedbackKind.INFO,
            if (done) com.lifora.core.ui.R.string.fb_done else com.lifora.core.ui.R.string.fb_reopened, _record.value?.title.orEmpty(),
        )
    }

    /** Records a cost (e.g. a doctor's bill) as an expense and links it to this record. */
    fun addCost(amountMinor: Long, accountId: String, categoryId: String?, businessUnitId: String?, note: String) = viewModelScope.launch {
        val id = saveNow() ?: return@launch
        val cur = catalog.value.accountById[accountId]?.currency ?: catalog.value.baseCurrency
        val tid = txns.save(
            Transaction(
                id = "", type = TxnType.EXPENSE, amountMinor = amountMinor, currency = cur, occurredAt = System.currentTimeMillis(),
                accountId = accountId, businessUnitId = businessUnitId, categoryId = categoryId,
                personId = _record.value?.personId, description = note.ifBlank { _record.value?.title.orEmpty() },
            ),
        )
        links.link(LinkRef(EntityTypes.RECORD, id), LinkRef(EntityTypes.TXN, tid))
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.PAID, R.string.fb_cost_added, _record.value?.title.orEmpty())
    }

    /** Records income or expense from a collection item's money field and links it. */
    fun createTransaction(type: TxnType, amountMinor: Long, accountId: String, businessUnitId: String?, note: String) = viewModelScope.launch {
        val id = saveNow() ?: return@launch
        val cur = catalog.value.accountById[accountId]?.currency ?: catalog.value.baseCurrency
        val tid = txns.save(
            Transaction("", type, amountMinor, cur, System.currentTimeMillis(), accountId, businessUnitId = businessUnitId, description = note),
        )
        links.link(LinkRef(EntityTypes.RECORD, id), LinkRef(EntityTypes.TXN, tid))
    }

    @Suppress("unused")
    private val keep = flowOf(0).map { it }
}
