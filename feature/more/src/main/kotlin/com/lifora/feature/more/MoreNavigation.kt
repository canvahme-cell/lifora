package com.lifora.feature.more

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.lifora.core.ui.ComingSoonScreen
import com.lifora.core.ui.Section
import kotlinx.serialization.Serializable

@Serializable
data object MoreRoute

@Serializable
data object TrashRoute

/** Placeholder route for sections built in later milestones. */
@Serializable
data class ComingSoonRoute(val sectionKey: String)

fun NavController.navigateToTrash() = navigate(TrashRoute)

fun NavController.navigateToComingSoon(section: Section) = navigate(ComingSoonRoute(section.key))

fun NavGraphBuilder.moreScreen(onOpen: (Section) -> Unit) {
    composable<MoreRoute> { MoreScreen(onOpen = onOpen) }
}

fun NavGraphBuilder.trashScreen(onBack: () -> Unit) {
    composable<TrashRoute> { TrashScreen(onBack = onBack) }
}

fun NavGraphBuilder.comingSoonScreen(onBack: () -> Unit) {
    composable<ComingSoonRoute> { entry ->
        val route = entry.toRoute<ComingSoonRoute>()
        ComingSoonScreen(section = Section.fromKey(route.sectionKey), onBack = onBack)
    }
}
