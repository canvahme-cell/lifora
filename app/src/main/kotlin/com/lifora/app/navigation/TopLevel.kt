package com.lifora.app.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.ui.graphics.vector.ImageVector
import com.lifora.app.R
import com.lifora.feature.finance.FinanceHomeRoute
import com.lifora.feature.home.HomeRoute
import com.lifora.feature.more.MoreRoute
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

@Serializable
data object TasksRoute

enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    val selectedIcon: ImageVector,
    val icon: ImageVector,
    @StringRes val label: Int,
) {
    HOME(HomeRoute, HomeRoute::class, Icons.Filled.Home, Icons.Outlined.Home, R.string.nav_home),
    FINANCE(FinanceHomeRoute, FinanceHomeRoute::class, Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, R.string.nav_finance),
    TASKS(TasksRoute, TasksRoute::class, Icons.Filled.CheckCircle, Icons.Outlined.CheckCircle, R.string.nav_tasks),
    MORE(MoreRoute, MoreRoute::class, Icons.Filled.GridView, Icons.Outlined.GridView, R.string.nav_more),
}
