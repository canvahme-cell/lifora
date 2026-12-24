package com.lifora.feature.finance

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import com.lifora.core.model.finance.DueDirection

/** Bottom-bar destination. */
@Serializable data object FinanceHomeRoute

/** The same screen opened on a given tab (e.g. Dues from the All sections screen). */
@Serializable data class FinanceTabRoute(val tab: Int)

@Serializable data class TxnEditorRoute(
    val id: String = "",
    val type: String = "",
    val note: String = "",
    val accountId: String = "",
    val businessId: String = "",
    val amount: String = "",
    /** Account type to pick (BKASH, NAGAD, ROCKET, BANK) for money read from a notification. */
    val accountType: String = "",
    val incoming: Boolean = false,
    /** Inbox item this came from: it leaves the Inbox only when the transaction is saved. */
    val inboxId: String = "",
)

@Serializable data class DueEditorRoute(
    val id: String = "",
    val direction: String = "",
    val personId: String = "",
    /** Filled in from the Inbox: amount, person's name, reason, due date and the Inbox item to file on save. */
    val amount: String = "",
    val personName: String = "",
    val reason: String = "",
    val dueAt: Long = 0L,
    val inboxId: String = "",
)

@Serializable data class DueDetailRoute(val id: String)

@Serializable data class TxnDetailRoute(val id: String)

@Serializable data class AccountEditorRoute(val id: String = "", val businessId: String = "")

@Serializable data class AccountRoute(val id: String)

@Serializable data class BusinessRoute(val id: String)

@Serializable data class DocEditorRoute(val kind: String = "SALE", val businessId: String = "", val personId: String = "")

@Serializable data class ItemsRoute(val businessId: String = "")

@Serializable data object RecurringRoute

@Serializable data class RecurringEditorRoute(
    val id: String = "",
    /** Filled in from a Home insight ("you pay this every month"). */
    val name: String = "",
    val amount: String = "",
    val categoryId: String = "",
    val accountId: String = "",
    val day: Int = 0,
)

@Serializable data object BudgetsRoute

/** Scan a receipt; [image] is a content Uri when a photo was shared to Lifora. */
@Serializable data class ReceiptRoute(val image: String = "")

@Serializable data object ZakatRoute

@Serializable data object BusinessUnitsRoute

/** Where money goes when the user does not say. */
@Serializable data object MoneyDefaultsRoute

@Serializable data object CategoriesRoute

@Serializable data object RatesRoute

@Serializable data object PeopleRoute

@Serializable data class PersonRoute(val id: String)

object FinanceTabs {
    const val TRANSACTIONS = 0
    const val DUES = 1
    const val REPORTS = 2
    const val ACCOUNTS = 3
}

fun NavController.navigateToNewTxn(type: String = "") = navigate(TxnEditorRoute(type = type))
fun NavController.navigateToNewDue(direction: String = "") = navigate(DueEditorRoute(direction = direction))
fun NavController.navigateToFinanceTab(tab: Int) = navigate(FinanceTabRoute(tab))
fun NavController.navigateToPeople() = navigate(PeopleRoute)
fun NavController.navigateToBusinessUnits() = navigate(BusinessUnitsRoute)
fun NavController.navigateToCategories() = navigate(CategoriesRoute)
fun NavController.navigateToRates() = navigate(RatesRoute)
fun NavController.navigateToAccounts() = navigate(FinanceTabRoute(FinanceTabs.ACCOUNTS))

private fun NavController.actions(onOpenInbox: () -> Unit = {}) = object : FinanceActions {
    override fun addTxn() = navigate(TxnEditorRoute())
    override fun openTxn(id: String) = navigate(TxnDetailRoute(id = id))
    override fun addDue() = navigate(DueEditorRoute())
    override fun openDue(id: String) = navigate(DueDetailRoute(id))
    override fun addAccount() = navigate(AccountEditorRoute())
    override fun openAccount(id: String) = navigate(AccountRoute(id))
    override fun businessUnits() = navigate(BusinessUnitsRoute)
    override fun moneyDefaults() = navigate(MoneyDefaultsRoute)
    override fun categories() = navigate(CategoriesRoute)
    override fun rates() = navigate(RatesRoute)
    override fun people() = navigate(PeopleRoute)
    override fun openBusiness(id: String) = navigate(BusinessRoute(id))
    override fun recurring() = navigate(RecurringRoute)
    override fun budgets() = navigate(BudgetsRoute)
    override fun cashflow() = navigate(CashflowRoute)
    override fun receipts() = navigate(ReceiptsRoute)
    override fun family() = navigate(FamilyBooksRoute)
    override fun billCalendar() = navigate(BillCalendarRoute)
    override fun legacy() = navigate(LegacyRoute)
    override fun importStatement() = navigate(StatementImportRoute)
    override fun moneyTools() = navigate(MoneyToolsRoute)
    override fun reconcile() = navigate(ReconcileRoute)
    override fun audit() = navigate(AuditRoute)
    override fun scanReceipt() = navigate(ReceiptRoute())
    override fun openPerson(id: String) = navigate(PersonRoute(id))
    override fun openInbox() = onOpenInbox()
}

fun NavGraphBuilder.financeGraph(nav: NavController, onOpenInbox: () -> Unit = {}) {
    composable<ZakatRoute> { ZakatScreen(onBack = { nav.popBackStack() }) }
    composable<CashflowRoute> { CashflowScreen(onBack = { nav.popBackStack() }) }
    composable<BillCalendarRoute> { BillCalendarScreen(onBack = { nav.popBackStack() }) }
    composable<LegacyRoute> { LegacyScreen(onBack = { nav.popBackStack() }) }
    composable<StatementImportRoute> { StatementImportScreen(onBack = { nav.popBackStack() }) }
    composable<ShopCreditRoute> {
        ShopCreditScreen(
            onBack = { nav.popBackStack() },
            onOpenPerson = { nav.navigate(PersonRoute(it)) },
            onNewCredit = { nav.navigate(DueEditorRoute(direction = DueDirection.RECEIVABLE.name)) },
        )
    }
    composable<MoneyToolsRoute> { MoneyToolsScreen(onBack = { nav.popBackStack() }) }
    composable<ReconcileRoute> { ReconcileScreen(onBack = { nav.popBackStack() }) }
    composable<AuditRoute> {
        val home: FinanceHomeViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
        val ctx = androidx.compose.ui.platform.LocalContext.current
        AuditScreen(
            onBack = { nav.popBackStack() }, onOpenTxn = { nav.navigate(TxnEditorRoute(id = it)) },
            onExport = { home.exportCsv(ctx) },
            onOpenRates = { nav.navigate(RatesRoute) }, onReconcile = { nav.navigate(ReconcileRoute) }, onOpenDue = { nav.navigate(DueDetailRoute(it)) },
        )
    }
    composable<FamilyBooksRoute> { FamilyBooksScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate(FamilyBookRoute(it)) }) }
    composable<FamilyBookRoute> { FamilyBookScreen(it.toRoute<FamilyBookRoute>().id, onBack = { nav.popBackStack() }) }
    composable<ReceiptsRoute> { ReceiptsScreen(onBack = { nav.popBackStack() }, onOpenTxn = { nav.navigate(TxnEditorRoute(id = it)) }) }
    composable<FinanceHomeRoute> { FinanceHomeScreen(nav.actions(onOpenInbox)) }
    composable<FinanceTabRoute> { FinanceHomeScreen(nav.actions(onOpenInbox), initialTab = it.toRoute<FinanceTabRoute>().tab) }
    composable<TxnEditorRoute> {
        TxnEditorScreen(onBack = { nav.popBackStack() }, onOpenDue = { id -> nav.navigate(DueDetailRoute(id)) })
    }
    composable<DueEditorRoute> {
        DueEditorScreen(
            onBack = { nav.popBackStack() },
            onSaved = { id ->
                val wasNew = it.toRoute<DueEditorRoute>().id.isEmpty()
                nav.popBackStack()
                if (wasNew) nav.navigate(DueDetailRoute(id))
            },
        )
    }
    composable<DueDetailRoute> {
        DueDetailScreen(onBack = { nav.popBackStack() }, onEdit = { id -> nav.navigate(DueEditorRoute(id = id)) })
    }
    composable<TxnDetailRoute> {
        TxnDetailScreen(onBack = { nav.popBackStack() }, onEdit = { id -> nav.navigate(TxnEditorRoute(id = id)) })
    }
    composable<AccountEditorRoute> { AccountEditorScreen(onBack = { nav.popBackStack() }, onOpenTxn = { id -> nav.navigate(TxnEditorRoute(id = id)) }) }
    composable<AccountRoute> {
        AccountDetailScreen(
            onBack = { nav.popBackStack() },
            onEdit = { id -> nav.navigate(AccountEditorRoute(id)) },
            onOpenTxn = { id -> nav.navigate(TxnEditorRoute(id = id)) },
            onNewTxn = { type, acc, bu -> nav.navigate(TxnEditorRoute(type = type, accountId = acc, businessId = bu)) },
        )
    }
    composable<BusinessRoute> {
        BusinessDetailScreen(
            onBack = { nav.popBackStack() },
            onOpenTxn = { id -> nav.navigate(TxnEditorRoute(id = id)) },
            onOpenAccount = { id -> nav.navigate(AccountRoute(id)) },
            onNewAccount = { bu -> nav.navigate(AccountEditorRoute(businessId = bu)) },
            onNewTxn = { type, bu -> nav.navigate(TxnEditorRoute(type = type, businessId = bu)) },
            onNewDoc = { kind, bu -> nav.navigate(DocEditorRoute(kind = kind, businessId = bu)) },
            onItems = { bu -> nav.navigate(ItemsRoute(bu)) },
            onOpenPerson = { id -> nav.navigate(PersonRoute(id)) },
        )
    }
    composable<DocEditorRoute> { DocEditorScreen(onBack = { nav.popBackStack() }) }
    composable<ItemsRoute> { ItemsScreen(onBack = { nav.popBackStack() }) }
    composable<RecurringRoute> { RecurringScreen(onBack = { nav.popBackStack() }, onEdit = { id -> nav.navigate(RecurringEditorRoute(id)) }) }
    composable<RecurringEditorRoute> { RecurringEditorScreen(onBack = { nav.popBackStack() }) }
    composable<BudgetsRoute> { BudgetsScreen(onBack = { nav.popBackStack() }) }
    composable<ReceiptRoute> {
        ReceiptScreen(onBack = { nav.popBackStack() }, onSaved = { id -> nav.popBackStack(); nav.navigate(TxnEditorRoute(id = id)) })
    }
    composable<BusinessUnitsRoute> { BusinessUnitsScreen(onBack = { nav.popBackStack() }, onOpen = { id -> nav.navigate(BusinessRoute(id)) }) }
    composable<MoneyDefaultsRoute> { MoneyDefaultsScreen(onBack = { nav.popBackStack() }) }
    composable<CategoriesRoute> { CategoriesScreen(onBack = { nav.popBackStack() }) }
    composable<RatesRoute> { ExchangeRatesScreen(onBack = { nav.popBackStack() }) }
    composable<PeopleRoute> { PeopleScreen(onBack = { nav.popBackStack() }, onOpen = { id -> nav.navigate(PersonRoute(id)) }) }
    composable<PersonRoute> {
        PersonDetailScreen(
            onBack = { nav.popBackStack() },
            onOpenDue = { id -> nav.navigate(DueDetailRoute(id)) },
            onOpenTxn = { id -> nav.navigate(TxnEditorRoute(id = id)) },
            onAddDue = { pid -> nav.navigate(DueEditorRoute(personId = pid)) },
            onNewDoc = { kind, pid -> nav.navigate(DocEditorRoute(kind = kind, personId = pid)) },
        )
    }
}

fun NavController.navigateToRecurring() = navigate(RecurringRoute)
fun NavController.navigateToBudgets() = navigate(BudgetsRoute)
