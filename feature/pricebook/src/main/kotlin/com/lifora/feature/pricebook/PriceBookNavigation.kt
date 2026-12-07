package com.lifora.feature.pricebook

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable data object PriceBookRoute

@Serializable data class ProductRoute(val id: String)

@Serializable data class ProductEditRoute(val id: String = "")

fun NavController.openProduct(id: String) = navigate(ProductRoute(id))

fun NavGraphBuilder.priceBookGraph(nav: NavController, onOpenBazar: () -> Unit = {}) {
    composable<PriceBookRoute> {
        PriceBookScreen({ nav.popBackStack() }, onOpenProduct = { nav.navigate(ProductRoute(it)) }, onNewProduct = { nav.navigate(ProductEditRoute()) }, onOpenBazar = onOpenBazar)
    }
    composable<ProductRoute> { ProductDetailScreen({ nav.popBackStack() }, onEdit = { nav.navigate(ProductEditRoute(it)) }) }
    composable<ProductEditRoute> {
        ProductEditorScreen({ nav.popBackStack() }, onOpenExisting = { id ->
            nav.popBackStack()
            nav.navigate(ProductRoute(id))
        })
    }
}
