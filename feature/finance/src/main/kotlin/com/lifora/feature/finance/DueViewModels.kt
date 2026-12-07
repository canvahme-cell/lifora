package com.lifora.feature.finance

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.Due
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.DuePayment
import com.lifora.core.model.finance.Person
import com.lifora.core.model.finance.TxnType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DueForm(
    val id: String = "",
    val direction: DueDirection = DueDirection.RECEIVABLE,
    val personId: String? = null,
    val amount: String = "",
    val currency: String = "BDT",
    val businessUnitId: String? = null,
    val givenAt: Long = System.currentTimeMillis(),
    val dueAt: Long? = null,
    val reason: String = "",
    val note: String = "",
    val moneyMoved: Boolean = true,
    val accountId: String? = null,
    val errorPerson: Boolean = false,
    val errorAmount: Boolean = false,
    val loaded: Boolean = false,
    val savedId: String? = null,
    /** A name from the Inbox that is not in People yet: created when the due is saved. */
    val newPersonName: String = "",
)

@HiltViewModel
class DueEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val finance: FinanceRepository,
    private val ledger: LedgerRepository,
    private val txns: TransactionRepository,
    private val smart: com.lifora.core.data.smart.SmartInboxRepository,
) : ViewModel() {
    private val inboxId: String? = savedState.get<String>("inboxId")?.takeIf { it.isNotEmpty() }
    private val startAmount: String = savedState.get<String>("amount").orEmpty()
    private val startName: String = savedState.get<String>("personName").orEmpty().trim()
    private val startReason: String = savedState.get<String>("reason").orEmpty()
    private val startDue: Long? = savedState.get<Long>("dueAt")?.takeIf { it > 0 }
    private val editId: String? = savedState.get<String>("id")?.takeIf { it.isNotEmpty() }
    private val startDirection: String? = savedState.get<String>("direction")
    private val startPerson: String? = savedState.get<String>("personId")?.takeIf { it.isNotEmpty() }

    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    private val _form = MutableStateFlow(DueForm())
    val form: StateFlow<DueForm> = _form.asStateFlow()

    init {
        viewModelScope.launch {
            val cat = finance.catalog.first()
            val existing = editId?.let { ledger.observeDue(it).first() }
            if (existing != null) {
                _form.value = DueForm(
                    id = existing.id, direction = existing.direction, personId = existing.personId,
                    amount = MoneyInput.fromMinor(existing.principalMinor, Currencies.byCode(existing.currency).minorDigits),
                    currency = existing.currency, businessUnitId = existing.businessUnitId, givenAt = existing.givenAt,
                    dueAt = existing.dueAt, reason = existing.reason, note = existing.note,
                    moneyMoved = existing.accountId != null,
                    accountId = existing.accountId ?: cat.accounts.firstOrNull { !it.account.archived }?.account?.id,
                    loaded = true,
                )
            } else {
                val dir = DueDirection.entries.firstOrNull { it.name == startDirection } ?: DueDirection.RECEIVABLE
                val last = txns.lastUsed(if (dir == DueDirection.RECEIVABLE) TxnType.LOAN_GIVEN else TxnType.LOAN_TAKEN)
                val acc = cat.accounts.map { it.account }.filter { !it.archived }.let { l -> l.firstOrNull { it.id == last.accountId } ?: l.firstOrNull() }
                // A name from the Inbox picks the person with that name, if there is one.
                val named = startName.takeIf { it.isNotEmpty() }?.let { n ->
                    (cat.people.firstOrNull { it.name.trim().equals(n, ignoreCase = true) } ?: cat.people.firstOrNull { com.lifora.core.model.smart.Names.same(it.name, n) })?.id
                }
                _form.value = DueForm(
                    direction = dir, personId = startPerson ?: named, currency = acc?.currency ?: cat.baseCurrency,
                    accountId = acc?.id, businessUnitId = last.businessUnitId ?: acc?.defaultBusinessUnitId,
                    amount = startAmount, reason = startReason.take(200), dueAt = startDue, loaded = true,
                    newPersonName = if (startPerson == null && named == null) startName.take(80) else "",
                )
            }
        }
    }

    fun update(block: (DueForm) -> DueForm) = _form.update { block(it).copy(errorAmount = false, errorPerson = false) }

    /** Picking someone else (or adding a person) drops the suggested new name. */
    fun clearNewName() = _form.update { it.copy(newPersonName = "") }

    fun setAccount(id: String) = update { it.copy(accountId = id, currency = catalog.value.accountById[id]?.currency ?: it.currency) }

    fun addPerson(name: String, phone: String) {
        viewModelScope.launch {
            val id = finance.savePerson(Person("", name, phone))
            update { it.copy(personId = id) }
        }
    }

    fun save() {
        val f = _form.value
        val amount = MoneyInput.toMinor(f.amount, Currencies.byCode(f.currency).minorDigits)
        val willCreate = f.personId == null && f.newPersonName.isNotBlank()
        if ((f.personId == null && !willCreate) || amount == null || amount <= 0) {
            _form.update { it.copy(errorPerson = f.personId == null && !willCreate, errorAmount = amount == null || amount <= 0) }
            return
        }
        viewModelScope.launch {
            // A new name from the Inbox becomes a person in People now.
            val personId = f.personId ?: finance.savePerson(Person("", f.newPersonName.trim()))
            val id = ledger.saveDue(
                Due(f.id, personId, f.businessUnitId, f.direction, amount, f.currency, f.givenAt, f.dueAt, f.reason, f.note),
                accountId = if (f.moneyMoved) f.accountId else null,
            )
            inboxId?.let { i ->
                val kind = if (f.direction == DueDirection.RECEIVABLE) com.lifora.core.model.smart.SmartKind.LEND else com.lifora.core.model.smart.SmartKind.BORROW
                runCatching { smart.filed(i, kind) }
            }
            com.lifora.core.common.Feedback.show(if (f.id.isEmpty()) com.lifora.core.common.FeedbackKind.CREATED else com.lifora.core.common.FeedbackKind.SAVED, if (f.direction == DueDirection.RECEIVABLE) R.string.fb_due_in else R.string.fb_due_out,
                finance.catalog.first().personById[personId]?.name ?: f.newPersonName, com.lifora.core.model.Currencies.byCode(f.currency).symbol + " " + MoneyInput.fromMinor(amount, com.lifora.core.model.Currencies.byCode(f.currency).minorDigits))
            _form.update { it.copy(savedId = id) }
        }
    }
}

@HiltViewModel
class DueDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    finance: FinanceRepository,
    private val ledger: LedgerRepository,
) : ViewModel() {
    val dueId: String = checkNotNull(savedState.get<String>("id"))
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val due: StateFlow<Due?> = ledger.observeDue(dueId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val payments: StateFlow<List<DuePayment>> = ledger.observePayments(dueId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _trashed = MutableStateFlow(false)
    val trashed: StateFlow<Boolean> = _trashed.asStateFlow()

    fun addPayment(amountText: String, paidAt: Long, accountId: String?, note: String): Boolean {
        val d = due.value ?: return false
        val amount = MoneyInput.toMinor(amountText, Currencies.byCode(d.currency).minorDigits) ?: return false
        if (amount <= 0) return false
        viewModelScope.launch {
            ledger.addPayment(dueId, amount, paidAt, accountId, note)
            com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.PAID, if (d.direction == DueDirection.RECEIVABLE) com.lifora.core.ui.R.string.fb_received else com.lifora.core.ui.R.string.fb_paid, com.lifora.core.model.Currencies.byCode(d.currency).symbol + " " + MoneyInput.fromMinor(amount, com.lifora.core.model.Currencies.byCode(d.currency).minorDigits),
                detail = catalog.value.personById[d.personId]?.name.orEmpty())
        }
        return true
    }

    fun updatePayment(id: String, amountText: String, paidAt: Long, accountId: String?, note: String): Boolean {
        val d = due.value ?: return false
        val amount = MoneyInput.toMinor(amountText, Currencies.byCode(d.currency).minorDigits) ?: return false
        if (amount <= 0) return false
        viewModelScope.launch { ledger.updatePayment(id, amount, paidAt, accountId, note) }
        return true
    }

    fun deletePayment(id: String) = viewModelScope.launch { ledger.deletePayment(id) }

    fun moveToTrash() = viewModelScope.launch {
        ledger.moveToTrash(dueId)
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.DELETED, com.lifora.core.ui.R.string.fb_trashed, due.value?.let { d -> catalog.value.personById[d.personId]?.name }.orEmpty(), actionRes = com.lifora.core.ui.R.string.fb_undo, action = com.lifora.core.common.Feedback.later { ledger.restore(dueId) })
        _trashed.value = true
    }
}
