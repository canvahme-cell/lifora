package com.lifora.feature.secrets

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable data object SecretsRoute

@Serializable data class SecretItemRoute(val id: String)

@Serializable data class SecretEditorRoute(val id: String = "", val template: String = "", val customTemplateId: String = "")

@Serializable data object VaultSettingsRoute

fun NavController.navigateToSecrets() = navigate(SecretsRoute)

fun NavGraphBuilder.secretsGraph(nav: NavController) {
    composable<SecretsRoute> {
        SecretsScreen(
            onBack = { nav.popBackStack() },
            onOpenItem = { nav.navigate(SecretItemRoute(it)) },
            onNewItem = { t, c -> nav.navigate(SecretEditorRoute(template = t, customTemplateId = c)) },
            onSettings = { nav.navigate(VaultSettingsRoute) },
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
