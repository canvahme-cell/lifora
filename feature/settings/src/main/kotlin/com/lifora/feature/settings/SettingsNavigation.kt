package com.lifora.feature.settings

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.lifora.feature.lock.PinSetupMode
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

@Serializable
data object AccountRoute

@Serializable
data object NotificationsRoute

@Serializable
data object AccessibilityRoute

@Serializable
data object PhoneLockRoute

fun NavController.navigateToNotifications() = navigate(NotificationsRoute)

fun NavController.navigateToSettings() = navigate(SettingsRoute)

fun NavGraphBuilder.settingsScreen(
    onBack: () -> Unit,
    onPinSetup: (PinSetupMode) -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenBusinessUnits: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenRates: () -> Unit,
    onOpenSecrets: () -> Unit,
    onOpenAccount: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenClipboard: () -> Unit = {},
    onOpenAccessibility: () -> Unit = {},
    onOpenPhoneLock: () -> Unit = {},
) {
    composable<SettingsRoute> {
        SettingsScreen(
            onBack = onBack,
            onPinSetup = onPinSetup,
            links = SettingsLinks(onOpenAccounts, onOpenBusinessUnits, onOpenCategories, onOpenRates, onOpenSecrets, onOpenAccount, notifications = onOpenNotifications, clipboard = onOpenClipboard, accessibility = onOpenAccessibility, phoneLock = onOpenPhoneLock),
        )
    }
    composable<AccountRoute> { AccountScreen(onBack = onBack) }
    composable<NotificationsRoute> { NotificationSettingsScreen(onBack = onBack) }
    composable<PhoneLockRoute> { PhoneLockScreen(onBack = onBack, onOpenAccessibility = onOpenAccessibility) }
    composable<AccessibilityRoute> { AccessibilityScreen(onBack = onBack) }
}
