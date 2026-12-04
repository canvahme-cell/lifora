package com.lifora.feature.finance

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.Person
import com.lifora.core.model.finance.Transaction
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

enum class TxnError { AMOUNT, ACCOUNT, SAME_ACCOUNT, BUSINESS }

data class TxnForm(
    val id: String = "",
    val type: TxnType = TxnType.EXPENSE,
    val amount: String = "",
    val toAmount: String = "",
    val accountId: String? = null,
    val toAccountId: String? = null,
    val businessUnitId: String? = null,
    val toBusinessUnitId: String? = null,
    val categoryId: String? = null,
    val personId: String? = null,
    val occurredAt: Long = System.currentTimeMillis(),
    val description: String = "",
    val dueId: String? = null,
    val createdAt: Long = 0,
    val error: TxnError? = null,
    val loaded: Boolean = false,
    val saved: Boolean = false,
    val deleted: Boolean = false,
)

@HiltViewModel
class TxnEditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val finance: FinanceRepository,
    private val txns: TransactionRepository,
) : ViewModel() {
    private val editId: String? = savedState.get<String>("id")?.takeIf { it.isNotEmpty() }
    private val startType: String? = savedState.get<String>("type")
    private val startNote: String = savedState.get<String>("note").orEmpty()

    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())

    private val _form = MutableStateFlow(TxnForm())
    val form: StateFlow<TxnForm> = _form.asStateFlow()

    init {
        viewModelScope.launch {
            val cat = finance.catalog.first()
            if (editId != null) {
                val t = txns.get(editId)
                if (t != null) {
                    val digits = Currencies.byCode(t.currency).minorDigits
                    _form.value = TxnForm(
                        id = t.id, type = t.type, amount = MoneyInput.fromMinor(t.amountMinor, digits),
                        toAmount = t.toAmountMinor?.let { MoneyInput.fromMinor(it, digits) }.orEmpty(),
                        accountId = t.accountId, toAccountId = t.toAccountId, businessUnitId = t.businessUnitId,
                        toBusinessUnitId = t.toBusinessUnitId, categoryId = t.categoryId, personId = t.personId,
                        occurredAt = t.occurredAt, description = t.description, dueId = t.dueId, createdAt = t.createdAt, loaded = true,
                    )
                    return@launch
                }
            }
            val type = TxnType.entries.firstOrNull { it.name == startType } ?: TxnType.EXPENSE
            applyDefaults(type, cat)
        }
    }

    private suspend fun applyDefaults(type: TxnType, cat: FinanceCatalog) {
        val last = txns.lastUsed(type)
        val active = cat.accounts.filter { !it.account.archived }.map { it.account }
        val account = active.firstOrNull { it.id == last.accountId } ?: active.firstOrNull()
        val business = last.businessUnitId?.takeIf { id -> cat.businessUnits.any { it.id == id && !it.archived } }
            ?: account?.defaultBusinessUnitId ?: cat.businessUnits.firstOrNull { !it.archived }?.id
        val kind = if (type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        val category = last.categoryId?.takeIf { id -> cat.categoryById[id]?.kind == kind }
        _form.update {
            it.copy(
                type = type,
                accountId = account?.id,
                toAccountId = if (type == TxnType.BUSINESS_TRANSFER) account?.id else null,
                businessUnitId = business,
                categoryId = if (type.affectsProfit) category else null,
                description = it.description.ifEmpty { startNote },
                loaded = true,
            )
        }
    }

    fun setType(type: TxnType) {
        val old = _form.value
        if (old.type == type) return
        val kindChanged = (old.type == TxnType.INCOME) != (type == TxnType.INCOME)
        _form.update {
            it.copy(
                type = type,
                categoryId = if (kindChanged || !type.affectsProfit) null else it.categoryId,
                toAccountId = when (type) {
                    TxnType.BUSINESS_TRANSFER -> it.toAccountId ?: it.accountId
                    TxnType.TRANSFER -> it.toAccountId?.takeIf { t -> t != it.accountId }
                    else -> null
                },
                toBusinessUnitId = if (type == TxnType.BUSINESS_TRANSFER) it.toBusinessUnitId else null,
                error = null,
            )
        }
        if (old.id.isEmpty() && type.affectsProfit) {
            viewModelScope.launch {
                val last = txns.lastUsed(type)
                val kind = if (type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                val c = last.categoryId?.takeIf { id -> catalog.value.categoryById[id]?.kind == kind }
                if (_form.value.categoryId == null && c != null) _form.update { it.copy(categoryId = c) }
            }
        }
    }

    fun update(block: (TxnForm) -> TxnForm) = _form.update { block(it).copy(error = null) }

    fun setAccount(id: String) = update {
        val acc = catalog.value.accountById[id]
        it.copy(
            accountId = id,
            businessUnitId = if (it.id.isEmpty() && it.businessUnitId == null) acc?.defaultBusinessUnitId else it.businessUnitId,
            toAccountId = if (it.type == TxnType.BUSINESS_TRANSFER && it.toAccountId == it.accountId) id else it.toAccountId,
        )
    }

    fun addPerson(name: String, phone: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = finance.savePerson(Person("", name, phone))
            update { it.copy(personId = id) }
        }
    }

    fun save() {
        val f = _form.value
        val cat = catalog.value
        val account = f.accountId?.let { cat.accountById[it] }
        val currency = account?.currency ?: cat.baseCurrency
        val digits = Currencies.byCode(currency).minorDigits
        val amount = MoneyInput.toMinor(f.amount, digits)
        val error = when {
            amount == null || amount <= 0 -> TxnError.AMOUNT
            account == null -> TxnError.ACCOUNT
            f.type == TxnType.TRANSFER && (f.toAccountId == null || f.toAccountId == f.accountId) -> TxnError.SAME_ACCOUNT
            f.type == TxnType.BUSINESS_TRANSFER && (f.businessUnitId == null || f.toBusinessUnitId == null || f.businessUnitId == f.toBusinessUnitId) -> TxnError.BUSINESS
            else -> null
        }
        if (error != null) {
            _form.update { it.copy(error = error) }
            return
        }
        val toAccount = f.toAccountId?.let { cat.accountById[it] }
        val toAmount = if (f.type.isTransfer && toAccount != null && toAccount.currency != currency) {
            MoneyInput.toMinor(f.toAmount, Currencies.byCode(toAccount.currency).minorDigits)
        } else {
            null
        }
        viewModelScope.launch {
            txns.save(
                Transaction(
                    id = f.id,
                    type = f.type,
                    amountMinor = amount!!,
                    currency = currency,
                    occurredAt = f.occurredAt,
                    accountId = account!!.id,
                    toAccountId = if (f.type.isTransfer) (f.toAccountId ?: account.id) else null,
                    toAmountMinor = toAmount,
                    businessUnitId = f.businessUnitId,
                    toBusinessUnitId = if (f.type == TxnType.BUSINESS_TRANSFER) f.toBusinessUnitId else null,
                    categoryId = if (f.type.affectsProfit) f.categoryId else null,
                    personId = f.personId,
                    description = f.description,
                    createdAt = f.createdAt,
                ),
            )
            _form.update { it.copy(saved = true) }
        }
    }

    fun delete() {
        val id = _form.value.id.ifEmpty { return }
        viewModelScope.launch {
            txns.moveToTrash(id)
            _form.update { it.copy(deleted = true) }
        }
    }
}
