package com.lifora.feature.assistant

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable data class AssistantRoute(val threadId: String = "")

@Serializable data object AiSettingsRoute

@Serializable data class AiConnectionRoute(val id: String)

@Serializable data object AiHistoryRoute

fun NavGraphBuilder.assistantGraph(nav: NavController) {
    composable<AssistantRoute> { AssistantScreen(onBack = { nav.popBackStack() }, onSettings = { nav.navigate(AiSettingsRoute) }) }
    composable<AiSettingsRoute> {
        AiSettingsScreen(onBack = { nav.popBackStack() }, onOpenConnection = { nav.navigate(AiConnectionRoute(it)) }, onHistory = { nav.navigate(AiHistoryRoute) })
    }
    composable<AiConnectionRoute> { AiConnectionScreen(onBack = { nav.popBackStack() }) }
    composable<AiHistoryRoute> { AiHistoryScreen(onBack = { nav.popBackStack() }) }
}
