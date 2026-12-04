package com.lifora.feature.lock

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** The mode is passed as a String: enum navigation arguments break when R8 renames classes. */
@Serializable
data class PinSetupRoute(val mode: String) {
    val pinMode: PinSetupMode get() = PinSetupMode.entries.firstOrNull { it.name == mode } ?: PinSetupMode.CREATE
}

fun NavController.navigateToPinSetup(mode: PinSetupMode) = navigate(PinSetupRoute(mode.name))

fun NavGraphBuilder.pinSetupScreen(onDone: () -> Unit, onBack: () -> Unit) {
    composable<PinSetupRoute> {
        PinSetupScreen(onDone = onDone, onBack = onBack)
    }
}
