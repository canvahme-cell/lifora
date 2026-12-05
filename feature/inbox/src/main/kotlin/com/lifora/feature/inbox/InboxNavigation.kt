package com.lifora.feature.inbox

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable
data object InboxRoute

fun NavController.navigateToInbox() = navigate(InboxRoute)

fun NavGraphBuilder.inboxScreen(
    onBack: () -> Unit,
    onCapture: () -> Unit,
    onToExpense: (String) -> Unit = {},
    onToTxn: (type: String, note: String, amount: String) -> Unit = { _, n, _ -> onToExpense(n) },
    onMoneyTxn: (type: String, note: String, amount: String, accountType: String, incoming: Boolean) -> Unit = { t, n, a, _, _ -> onToTxn(t, n, a) },
) {
    composable<InboxRoute> { InboxScreen(onBack = onBack, onCapture = onCapture, onToExpense = onToExpense, onToTxn = onToTxn, onMoneyTxn = onMoneyTxn) }
}
