package com.lifora.feature.home

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

fun NavGraphBuilder.homeScreen(onOpenInbox: () -> Unit, onOpenSettings: () -> Unit, onCapture: () -> Unit) {
    composable<HomeRoute> { HomeScreen(onOpenInbox = onOpenInbox, onOpenSettings = onOpenSettings, onCapture = onCapture) }
}
