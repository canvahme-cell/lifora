package com.lifora.feature.secrets

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable data object SecretsRoute

@Serializable data class SecretItemRoute(val id: String)

@Serializable data class SecretEditorRoute(val id: String = "", val template: String = "", val customTemplateId: String = "")

/** Logins sent here from a capture: where each goes, what it changes, then saved. */
@Serializable data object VaultIntakeRoute

@Serializable data object VaultSettingsRoute

fun NavController.navigateToSecrets() = navigate(SecretsRoute)

fun NavGraphBuilder.secretsGraph(nav: NavController) {
    composable<SecretsRoute> {
        SecretsScreen(
            onBack = { nav.popBackStack() },
            onOpenItem = { nav.navigate(SecretItemRoute(it)) },
            onNewItem = { t, c -> nav.navigate(SecretEditorRoute(template = t, customTemplateId = c)) },
            onSettings = { nav.navigate(VaultSettingsRoute) },
            onIntake = { nav.navigate(VaultIntakeRoute) },
        )
    }
    composable<VaultIntakeRoute> {
        VaultIntakeScreen(
            onBack = { nav.popBackStack() },
            onSaved = { id -> nav.popBackStack(); if (id != null) nav.navigate(SecretItemRoute(id)) },
        )
    }
    composable<SecretItemRoute> {
        ItemDetailScreen(
            onBack = { nav.popBackStack() },
            onEdit = { nav.navigate(SecretEditorRoute(id = it)) },
            onOpenItem = { nav.navigate(SecretItemRoute(it)) },
        )
    }
    composable<SecretEditorRoute> { ItemEditorScreen(onBack = { nav.popBackStack() }, onSaved = { nav.popBackStack() }) }
    composable<VaultSettingsRoute> { VaultSettingsScreen(onBack = { nav.popBackStack() }) }
}
