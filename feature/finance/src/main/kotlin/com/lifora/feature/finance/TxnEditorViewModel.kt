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
    val docKind: com.lifora.core.model.finance.DocKind? = null,
    val refDueId: String? = null,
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
    sales: com.lifora.core.data.finance.SalesRepository,
    private val smart: com.lifora.core.data.smart.SmartInboxRepository,
    private val tools: com.lifora.core.data.finance.FinanceToolsRepository,
) : ViewModel() {
    private val inboxId: String? = savedState.get<String>("inboxId")?.takeIf { it.isNotEmpty() }
    private val editId: String? = savedState.get<String>("id")?.takeIf { it.isNotEmpty() }
    private val startType: String? = savedState.get<String>("type")
    private val startNote: String = savedState.get<String>("note").orEmpty()
    private val startAmount: String = savedState.get<String>("amount").orEmpty()
    private val startAccountType: String? = savedState.get<String>("accountType")?.takeIf { it.isNotEmpty() }
    private val startIncoming: Boolean = savedState.get<Boolean>("incoming") ?: false
    private val startAccount: String? = savedState.get<String>("accountId")?.takeIf { it.isNotEmpty() }
    private val startBusiness: String? = savedState.get<String>("businessId")?.takeIf { it.isNotEmpty() }

    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())

    /** Item lines when this transaction is a sale or purchase. */
    val lines: StateFlow<List<com.lifora.core.model.finance.TxnLine>> =
        (editId?.let { sales.observeLines(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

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
                        occurredAt = t.occurredAt, description = t.description, dueId = t.dueId, docKind = t.docKind, refDueId = t.refDueId,
                        createdAt = t.createdAt, loaded = true,
                    )
                    // Older transfers had no business: take it from the accounts.
                    if (t.type == TxnType.TRANSFER) {
                        _form.update {
                            it.copy(
                                businessUnitId = it.businessUnitId ?: cat.accountById[t.accountId]?.defaultBusinessUnitId,
                                toBusinessUnitId = cat.accountById[t.toAccountId ?: ""]?.defaultBusinessUnitId ?: it.businessUnitId
                                    ?: cat.accountById[t.accountId]?.defaultBusinessUnitId,
                            )
                        }
                    }
                    return@launch
                }
            }
            val type = TxnType.entries.firstOrNull { it.name == startType } ?: TxnType.EXPENSE
            applyDefaults(type, cat)
        }
    }

    private suspend fun applyDefaults(type: TxnType, cat: FinanceCatalog) {
        val last = txns.lastUsed(type)
        val byType = startAccountType?.let { t -> cat.accounts.map { it.account }.firstOrNull { !it.archived && it.type.name == t } }
        val cash = cat.accounts.map { it.account }.firstOrNull { !it.archived && it.type == com.lifora.core.model.finance.AccountType.CASH }
        // Cash in (money comes into the wallet from cash) starts from cash; cash out goes the other way.
        val given = startAccount?.let { cat.accountById[it] } ?: if (type.isTransfer && startIncoming) cash else byType
        // What the user set as usual comes before what they happened to use last.
        smart.loadRules()
        val usual = smart.moneyDefaults.value
        val business = startBusiness?.takeIf { id -> cat.businessById.containsKey(id) }
            ?: given?.defaultBusinessUnitId
            ?: usual.business?.takeIf { id -> cat.businessUnits.any { it.id == id && !it.archived } }
            ?: last.businessUnitId?.takeIf { id -> cat.businessUnits.any { it.id == id && !it.archived } }
            ?: cat.businessUnits.firstOrNull { !it.archived }?.id
        val choices = accountsOf(cat, business)
        val own = (if (type == TxnType.INCOME) usual.receives else usual.pays)[business.orEmpty()]?.let { cat.accountById[it] }?.takeIf { !it.archived && type.affectsProfit }
        val account = given ?: own ?: choices.firstOrNull { it.id == last.accountId } ?: choices.firstOrNull()
        val kind = if (type == TxnType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        val category = last.categoryId?.takeIf { id -> cat.categoryById[id]?.kind == kind }
        _form.update {
            it.copy(
                type = type,
                accountId = account?.id,
                toAccountId = if (type.isTransfer && byType != null) (if (startIncoming) byType.id else cash?.id) else null,
                businessUnitId = business,
                toBusinessUnitId = if (type.isTransfer) business else null,
                categoryId = if (type.affectsProfit) category else null,
                description = it.description.ifEmpty { startNote },
                amount = it.amount.ifEmpty { startAmount },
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
                toAccountId = if (type.isTransfer) it.toAccountId?.takeIf { t -> t != it.accountId } else null,
                toBusinessUnitId = if (type.isTransfer) (it.toBusinessUnitId ?: it.businessUnitId) else null,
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

    /** Picking an account from the business's own list never changes the business. */
    fun setAccount(id: String) = update { it.copy(accountId = id) }

    /** Choosing a business shows only its accounts; the account follows if it does not belong to the new business. */
    fun setBusiness(id: String) = update {
        val list = accountsOf(catalog.value, id)
        it.copy(businessUnitId = id, accountId = it.accountId?.takeIf { a -> list.any { x -> x.id == a } } ?: list.firstOrNull()?.id)
    }

    fun setToBusiness(id: String) = update {
        val list = accountsOf(catalog.value, id)
        it.copy(toBusinessUnitId = id, toAccountId = it.toAccountId?.takeIf { a -> list.any { x -> x.id == a } } ?: list.firstOrNull { x -> x.id != it.accountId }?.id)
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
            f.type.isTransfer && f.toAccountId == null -> TxnError.SAME_ACCOUNT
            f.type.isTransfer && f.toAccountId == f.accountId && f.businessUnitId == f.toBusinessUnitId -> TxnError.SAME_ACCOUNT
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
        // Moving money inside one business is a transfer; between businesses it is an owner draw / investment.
        val type = if (f.type.isTransfer) {
            if (f.businessUnitId != null && f.toBusinessUnitId != null && f.businessUnitId != f.toBusinessUnitId) TxnType.BUSINESS_TRANSFER else TxnType.TRANSFER
        } else {
            f.type
        }
        viewModelScope.launch {
            txns.save(
                Transaction(
                    id = f.id,
                    type = type,
                    amountMinor = amount!!,
                    currency = currency,
                    occurredAt = f.occurredAt,
                    accountId = account!!.id,
                    toAccountId = if (f.type.isTransfer) (f.toAccountId ?: account.id) else null,
                    toAmountMinor = toAmount,
                    businessUnitId = f.businessUnitId,
                    toBusinessUnitId = if (type.isTransfer) f.toBusinessUnitId ?: f.businessUnitId else null,
                    categoryId = if (f.type.affectsProfit) f.categoryId else null,
                    personId = f.personId,
                    description = f.description,
                    createdAt = f.createdAt,
                    docKind = f.docKind,
                    refDueId = f.refDueId,
                ),
            )
            inboxId?.let { id ->
                val kind = when (type) {
                    TxnType.INCOME -> com.lifora.core.model.smart.SmartKind.INCOME
                    TxnType.EXPENSE -> com.lifora.core.model.smart.SmartKind.EXPENSE
                    else -> com.lifora.core.model.smart.SmartKind.TRANSFER
                }
                runCatching { smart.filed(id, kind, if (f.type.affectsProfit) f.categoryId else null) }
            }
            com.lifora.core.common.Feedback.show(
                when { f.id.isNotEmpty() -> com.lifora.core.common.FeedbackKind.SAVED; type == TxnType.INCOME -> com.lifora.core.common.FeedbackKind.ADDED; else -> com.lifora.core.common.FeedbackKind.PAID },
                if (f.id.isNotEmpty()) R.string.fb_txn_saved else R.string.fb_txn_added,
                com.lifora.core.model.Currencies.byCode(currency).symbol + " " + MoneyInput.fromMinor(amount, com.lifora.core.model.Currencies.byCode(currency).minorDigits),
                detail = listOfNotNull(f.categoryId?.let { cat.categoryById[it]?.name ?: cat.categoryById[it]?.systemKey }, account.name ?: account.systemKey, f.description.ifBlank { null }).joinToString(" · "),
            )
            _form.update { it.copy(saved = true) }
        }
    }

    /** What deleting this entry takes with it (a sale's due and its payments…), for the delete dialog. */
    val deletePlan = kotlinx.coroutines.flow.MutableStateFlow<com.lifora.core.model.finance.DeletePlan?>(null)

    fun loadDeletePlan() {
        val id = _form.value.id.ifEmpty { return }
        viewModelScope.launch { deletePlan.value = tools.deletePlan(listOf(id)) }
    }

    /**
     * Deletes the entry (and what goes with it) to Trash. With [keepBalance] the balances stay as they are: only the
     * history changes. One Undo puts everything back.
     */
    fun delete(keepBalance: Boolean = false, note: String = "", intoOpening: Boolean = false) {
        val id = _form.value.id.ifEmpty { return }
        viewModelScope.launch {
            val undo = tools.delete(listOf(id), keepBalance, note, intoOpening)
            com.lifora.core.common.Feedback.show(com.lifora.core.common.FeedbackKind.DELETED, com.lifora.core.ui.R.string.fb_trashed, _form.value.description.ifBlank { _form.value.amount }, actionRes = com.lifora.core.ui.R.string.fb_undo, action = com.lifora.core.common.Feedback.later { tools.undo(undo) })
            _form.update { it.copy(deleted = true) }
        }
    }
}


/** Accounts shown for a business: its own accounts plus shared accounts that belong to no business. */
/**
 * Accounts to choose for a business. Accounts are shared: any business can use any account (one bKash or bank
 * account serves several businesses; each entry keeps its business). Those usually used for this business come
 * first, then the common ones, then the rest.
 */
internal fun accountsOf(cat: FinanceCatalog, businessId: String?, keep: String? = null): List<com.lifora.core.model.finance.Account> =
    cat.accounts.map { it.account }.filter { a -> !a.archived || a.id == keep }
        .sortedBy { a -> when (a.defaultBusinessUnitId) { businessId -> 0; null -> 1; else -> 2 } }
