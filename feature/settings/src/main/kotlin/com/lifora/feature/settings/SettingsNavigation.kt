package com.lifora.feature.settings

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.lifora.feature.lock.PinSetupMode
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

fun NavController.navigateToSettings() = navigate(SettingsRoute)

fun NavGraphBuilder.settingsScreen(
    onBack: () -> Unit,
    onPinSetup: (PinSetupMode) -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenBusinessUnits: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenRates: () -> Unit,
    onOpenSecrets: () -> Unit,
) {
    composable<SettingsRoute> {
        SettingsScreen(
            onBack = onBack,
            onPinSetup = onPinSetup,
            links = SettingsLinks(onOpenAccounts, onOpenBusinessUnits, onOpenCategories, onOpenRates, onOpenSecrets),
        )
    }
}
