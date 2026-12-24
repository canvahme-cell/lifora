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
    onEditRecord: (kind: String, title: String, body: String, dueAt: Long, inboxId: String) -> Unit = { _, _, _, _, _ -> },
    onMoneyTxn: (type: String, note: String, amount: String, accountType: String, incoming: Boolean, inboxId: String) -> Unit = { _, _, _, _, _, _ -> },
    onLoan: (direction: String, amount: String, person: String, reason: String, dueAt: Long, inboxId: String) -> Unit = { _, _, _, _, _, _ -> },
    onOpenLinks: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    onOpenLink: (String) -> Unit = {},
    onOpenClipboardSettings: () -> Unit = {},
    onOpenAccessibility: () -> Unit = {},
    onClipMoney: (type: String, amount: String) -> Unit = { _, _ -> },
    onClipNote: (String) -> Unit = {},
    onClipTask: (String) -> Unit = {},
) {
    composable<ClipboardRoute> { ClipboardScreen(onBack = onBack, onOpenSettings = onOpenClipboardSettings, onMoney = onClipMoney, onNote = onClipNote, onTask = onClipTask) }
    composable<ClipboardSettingsRoute> { ClipboardSettingsScreen(onBack = onBack, onOpenAccessibility = onOpenAccessibility) }
    composable<LinksRoute> { LinksScreen(onBack = onBack, onOpen = onOpenLink) }
    composable<LinkDetailRoute> { LinkDetailScreen(onBack = onBack, onOpenLink = onOpenLink) }
    composable<InboxRoute> { InboxScreen(onBack = onBack, onCapture = onCapture, onEditRecord = onEditRecord, onMoneyTxn = onMoneyTxn, onLoan = onLoan, onOpenLinks = onOpenLinks, onOpenVault = onOpenVault) }
}
