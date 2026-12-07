package com.lifora.feature.home

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

/** Everything Home can open. Finance tabs: 0 transactions, 1 dues, 2 reports, 3 accounts. */
class HomeActions(
    val openInbox: () -> Unit,
    val openSettings: () -> Unit,
    val capture: () -> Unit,
    val newTxn: (type: String) -> Unit,
    val newDue: () -> Unit,
    val openFinanceTab: (Int) -> Unit,
    val openTxn: (String) -> Unit,
    val openDue: (String) -> Unit,
    val search: () -> Unit = {},
    val openTask: (String) -> Unit = {},
    val openTasks: () -> Unit = {},
    /** From an insight: a bill with this name, amount (e.g. "1200"), category, account and day of month. */
    val makeBill: (name: String, amount: String, categoryId: String, accountId: String, day: Int) -> Unit = { _, _, _, _, _ -> },
    val openBudgets: () -> Unit = {},
    val openCashflow: () -> Unit = {},
    val openGoals: () -> Unit = {},
    val openTimeline: () -> Unit = {},
    val openReport: () -> Unit = {},
    /** The all-in-one timeline, and one of its items (opened in its own section). */
    val openAgenda: () -> Unit = {},
    val openAgendaItem: (com.lifora.core.model.agenda.AgendaItem) -> Unit = {},
    /** The bazar list ("" ) or one trip. */
    val openBazar: (String) -> Unit = {},
)

fun NavGraphBuilder.homeScreen(
    onOpenInbox: () -> Unit,
    onOpenSettings: () -> Unit,
    onCapture: () -> Unit,
    onNewTxn: (String) -> Unit,
    onNewDue: () -> Unit,
    onOpenFinanceTab: (Int) -> Unit,
    onOpenTxn: (String) -> Unit,
    onOpenDue: (String) -> Unit,
    onSearch: () -> Unit = {},
    onOpenTask: (String) -> Unit = {},
    onOpenTasks: () -> Unit = {},
    onMakeBill: (String, String, String, String, Int) -> Unit = { _, _, _, _, _ -> },
    onOpenBudgets: () -> Unit = {},
    onOpenCashflow: () -> Unit = {},
    onOpenGoals: () -> Unit = {},
    onOpenTimeline: () -> Unit = {},
    onOpenReport: () -> Unit = {},
    onBackFromReport: () -> Unit = {},
    onOpenWeekly: () -> Unit = {},
    onOpenAgenda: () -> Unit = {},
    onOpenAgendaItem: (com.lifora.core.model.agenda.AgendaItem) -> Unit = {},
    onOpenBazar: (String) -> Unit = {},
) {
    composable<AgendaRoute> { AgendaScreen(onBack = onBackFromReport, onOpen = onOpenAgendaItem) }
    composable<ReportCardRoute> { ReportCardScreen(onBack = onBackFromReport, onWeekly = onOpenWeekly) }
    composable<WeeklyReviewRoute> { WeeklyReviewScreen(onBack = onBackFromReport) }
    composable<HomeRoute> {
        HomeScreen(HomeActions(onOpenInbox, onOpenSettings, onCapture, onNewTxn, onNewDue, onOpenFinanceTab, onOpenTxn, onOpenDue, onSearch, onOpenTask, onOpenTasks, onMakeBill, onOpenBudgets, onOpenCashflow, onOpenGoals, onOpenTimeline, onOpenReport, onOpenAgenda, onOpenAgendaItem, onOpenBazar))
    }
}
