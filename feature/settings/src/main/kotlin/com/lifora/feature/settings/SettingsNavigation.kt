package com.lifora.feature.settings

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.lifora.feature.lock.PinSetupMode
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

fun NavController.navigateToSettings() = navigate(SettingsRoute)

fun NavGraphBuilder.settingsScreen(onBack: () -> Unit, onPinSetup: (PinSetupMode) -> Unit) {
    composable<SettingsRoute> { SettingsScreen(onBack = onBack, onPinSetup = onPinSetup) }
}
