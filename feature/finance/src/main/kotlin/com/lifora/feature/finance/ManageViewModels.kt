package com.lifora.feature.finance

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.DueState
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.BusinessUnit
import com.lifora.core.model.finance.Category
import com.lifora.core.model.finance.Person
import com.lifora.core.model.finance.Transaction
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

data class AccountForm(
    val id: String = "",
    val name: String = "",
    val systemKey: String? = null,
    val type: AccountType = AccountType.BKASH,
    val currency: String = "BDT",
    val opening: String = "",
    val defaultBusinessUnitId: String? = null,
    val archived: Boolean = false,
    val note: String = "",
    val sort: Int = 0,
    val errorName: Boolean = false,
    val loaded: Boolean = false,
    val done: Boolean = false,
    val inUse: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AccountEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val finance: FinanceRepository,
    txns: TransactionRepository,
    private val tools: com.lifora.core.data.finance.FinanceToolsRepository,
) : ViewModel() {
    /**
     * Removes this account: to Trash with its transactions, or after moving them to [target] (same currency). One
     * Undo brings it all back. Returns false (nothing done) when the target does not fit.
     */
    fun deleteAccount(mode: com.lifora.core.data.finance.AccountDeleteMode, target: String?, note: String, name: String) {
        val id = editId ?: return
        viewModelScope.launch {
            val undo = tools.deleteAccount(id, mode, target, note) ?: return@launch
            com.lifora.core.common.Feedback.show(
                com.lifora.core.common.FeedbackKind.DELETED, com.lifora.core.ui.R.string.fb_trashed, name,
                actionRes = com.lifora.core.ui.R.string.fb_undo, action = com.lifora.core.common.Feedback.later { tools.undo(undo) },
            )
            _form.update { it.copy(done = true) }
        }
    }

    private val editId: String? = savedState.get<String>("id")?.takeIf { it.isNotEmpty() }
    private val startBusiness: String? = savedState.get<String>("businessId")?.takeIf { it.isNotEmpty() }
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    private val _form = MutableStateFlow(AccountForm())
    val form: StateFlow<AccountForm> = _form.asStateFlow()
    val recent: StateFlow<List<Transaction>> = (editId?.let { txns.observeForAccount(it) } ?: flowOf(emptyList()))
        .map { it.take(20) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            val cat = finance.catalog.first()
            val a = editId?.let { cat.accountById[it] }
            _form.value = if (a != null) {
                AccountForm(
                    a.id, a.name.orEmpty(), a.systemKey, a.type, a.currency,
                    MoneyInput.fromMinor(a.openingBalanceMinor, Currencies.byCode(a.currency).minorDigits).let { if (it == "0") "" else it },
                    a.defaultBusinessUnitId, a.archived, a.note, a.sort, loaded = true, inUse = finance.accountHasTransactions(a.id),
                )
            } else {
                AccountForm(currency = cat.baseCurrency, defaultBusinessUnitId = startBusiness, loaded = true)
            }
        }
    }

    fun update(block: (AccountForm) -> AccountForm) = _form.update { block(it).copy(errorName = false) }

    fun save() {
        val f = _form.value
        if (f.name.isBlank() && f.systemKey == null) {
            _form.update { it.copy(errorName = true) }
            return
        }
        val opening = MoneyInput.toMinor(f.opening, Currencies.byCode(f.currency).minorDigits) ?: 0
        viewModelScope.launch {
            finance.saveAccount(
                Account(f.id, f.name.ifBlank { null }, f.systemKey, f.type, f.currency, opening, f.defaultBusinessUnitId, f.archived, f.sort, f.note),
            )
            com.lifora.core.common.Feedback.show(if (f.id.isEmpty()) com.lifora.core.common.FeedbackKind.CREATED else com.lifora.core.common.FeedbackKind.SAVED, if (f.id.isEmpty()) com.lifora.core.ui.R.string.fb_created else com.lifora.core.ui.R.string.fb_saved, f.name.ifBlank { f.systemKey.orEmpty() })
            _form.update { it.copy(done = true) }
        }
    }
}

@HiltViewModel
class CatalogViewModel @Inject constructor(
    private val finance: FinanceRepository,
    private val planning: com.lifora.core.data.finance.PlanningRepository,
) : ViewModel() {
    val fxHistory: StateFlow<List<com.lifora.core.model.finance.FxHistory>> =
        planning.fxHistory.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())

    fun saveBusiness(b: BusinessUnit) = viewModelScope.launch {
        finance.saveBusinessUnit(b.id.ifEmpty { null }, b.name.orEmpty(), b.color, b.icon, b.archived, b.systemKey)
    }

    fun saveCategory(c: Category) = viewModelScope.launch { finance.saveCategory(c) }

    /** [rateText] is how many base-currency units one unit of [currency] is worth, e.g. "122.5". */
    fun saveRate(currency: String, rateText: String): Boolean {
        val clean = com.lifora.core.common.MoneyInput.sanitize(rateText, minorDigits = 6).trimEnd('.')
        val micros = runCatching { BigDecimal(clean).movePointRight(6).longValueExact() }.getOrNull() ?: return false
        if (micros <= 0) return false
        viewModelScope.launch {
            finance.saveRate(currency, micros)
            planning.recordFx(currency, micros)
        }
        return true
    }

    fun deleteRate(currency: String) = viewModelScope.launch { finance.deleteRate(currency) }

    fun savePerson(p: Person) = viewModelScope.launch {
        finance.savePerson(p)
        com.lifora.core.common.Feedback.show(if (p.id.isEmpty()) com.lifora.core.common.FeedbackKind.CREATED else com.lifora.core.common.FeedbackKind.SAVED, if (p.id.isEmpty()) com.lifora.core.ui.R.string.fb_created else com.lifora.core.ui.R.string.fb_saved, p.name)
    }
}

data class PersonSummary(val person: Person, val receivable: Long, val payable: Long)

@HiltViewModel
class PeopleViewModel @Inject constructor(private val finance: FinanceRepository, ledger: LedgerRepository) : ViewModel() {
    fun addPerson(name: String, phone: String) = viewModelScope.launch { finance.savePerson(Person("", name, phone)) }

    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val dues: StateFlow<List<DueState>> = ledger.dues.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
}

@HiltViewModel
class PersonDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val finance: FinanceRepository,
    ledger: LedgerRepository,
    txns: TransactionRepository,
    sales: com.lifora.core.data.finance.SalesRepository,
) : ViewModel() {
    val personId: String = checkNotNull(savedState.get<String>("id"))
    val payments: StateFlow<List<com.lifora.core.model.finance.DuePayment>> =
        ledger.observePaymentsForPerson(personId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val docs: StateFlow<List<com.lifora.core.data.finance.Doc>> = sales.docs.map { l -> l.filter { it.txn.personId == personId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val dues: StateFlow<List<DueState>> = ledger.dues.map { l -> l.filter { it.due.personId == personId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val transactions: Flow<List<Transaction>> = txns.observeForPerson(personId)
    private val _trashed = MutableStateFlow(false)
    val trashed: StateFlow<Boolean> = _trashed.asStateFlow()

    fun save(p: Person) = viewModelScope.launch {
        finance.savePerson(p)
        com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.SAVED, com.lifora.core.ui.R.string.fb_saved, p.name)
    }
    fun moveToTrash() = viewModelScope.launch {
        finance.moveToTrash(personId)
        _trashed.value = true
    }
}
