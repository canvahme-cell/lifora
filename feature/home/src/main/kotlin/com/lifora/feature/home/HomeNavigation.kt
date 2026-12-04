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
) {
    composable<HomeRoute> {
        HomeScreen(HomeActions(onOpenInbox, onOpenSettings, onCapture, onNewTxn, onNewDue, onOpenFinanceTab, onOpenTxn, onOpenDue, onSearch, onOpenTask, onOpenTasks))
    }
}
