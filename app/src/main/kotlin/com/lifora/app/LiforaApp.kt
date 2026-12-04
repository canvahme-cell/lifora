package com.lifora.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lifora.app.navigation.FinanceRoute
import com.lifora.app.navigation.TasksRoute
import com.lifora.app.navigation.TopLevelDestination
import com.lifora.core.ui.ComingSoonScreen
import com.lifora.core.ui.Section
import com.lifora.feature.home.HomeRoute
import com.lifora.feature.home.homeScreen
import com.lifora.feature.inbox.CaptureSheet
import com.lifora.feature.inbox.inboxScreen
import com.lifora.feature.inbox.navigateToInbox
import com.lifora.feature.lock.LockScreen
import com.lifora.feature.lock.PinSetupMode
import com.lifora.feature.lock.navigateToPinSetup
import com.lifora.feature.lock.pinSetupScreen
import com.lifora.feature.more.comingSoonScreen
import com.lifora.feature.more.moreScreen
import com.lifora.feature.more.navigateToComingSoon
import com.lifora.feature.more.navigateToTrash
import com.lifora.feature.more.trashScreen
import com.lifora.feature.settings.WelcomeScreen
import com.lifora.feature.settings.navigateToSettings
import com.lifora.feature.settings.settingsScreen
import kotlinx.coroutines.launch
import com.lifora.feature.inbox.R as InboxR

@Composable
fun LiforaApp(showWelcome: Boolean, locked: Boolean) {
    // Set on the Welcome screen; opens PIN setup once the main screens appear.
    var openPinSetup by rememberSaveable { mutableStateOf(false) }
    if (showWelcome) {
        WelcomeScreen(onFinished = { setPin -> openPinSetup = setPin })
    } else {
        MainShell(
            locked = locked,
            openPinSetup = openPinSetup,
            onPinSetupOpened = { openPinSetup = false },
        )
    }
}

@Composable
private fun MainShell(locked: Boolean, openPinSetup: Boolean, onPinSetupOpened: () -> Unit) {
    val navController = rememberNavController()
    var showCapture by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val savedMsg = stringResource(InboxR.string.capture_saved)

    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val showBottomBar = TopLevelDestination.entries.any { destination.isRoute(it) }

    LaunchedEffect(openPinSetup) {
        if (openPinSetup) {
            navController.navigateToPinSetup(PinSetupMode.CREATE)
            onPinSetupOpened()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            modifier = if (locked) Modifier.clearAndSetSemantics { } else Modifier,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (showBottomBar) {
                    LiforaBottomBar(
                        destination = destination,
                        onNavigate = { navController.navigateTopLevel(it) },
                        onCapture = { showCapture = true },
                    )
                }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = HomeRoute,
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding),
            ) {
                homeScreen(
                    onOpenInbox = { navController.navigateToInbox() },
                    onOpenSettings = { navController.navigateToSettings() },
                )
                composable<FinanceRoute> { ComingSoonScreen(Section.FINANCE, onBack = null) }
                composable<TasksRoute> { ComingSoonScreen(Section.TASKS, onBack = null) }
                moreScreen(
                    onOpen = { section ->
                        when (section) {
                            Section.INBOX -> navController.navigateToInbox()
                            Section.TRASH -> navController.navigateToTrash()
                            Section.SETTINGS -> navController.navigateToSettings()
                            else -> navController.navigateToComingSoon(section)
                        }
                    },
                )
                inboxScreen(onBack = navController::popBackStack, onCapture = { showCapture = true })
                trashScreen(onBack = navController::popBackStack)
                comingSoonScreen(onBack = navController::popBackStack)
                settingsScreen(
                    onBack = navController::popBackStack,
                    onPinSetup = { navController.navigateToPinSetup(it) },
                )
                pinSetupScreen(
                    onDone = { navController.popBackStack() },
                    onBack = { navController.popBackStack() },
                )
            }
        }

        if (showCapture && !locked) {
            CaptureSheet(
                onDismiss = { showCapture = false },
                onSaved = {
                    showCapture = false
                    scope.launch { snackbar.showSnackbar(savedMsg) }
                },
            )
        }

        if (locked) {
            LockScreen()
        }
    }
}

@Composable
private fun LiforaBottomBar(
    destination: NavDestination?,
    onNavigate: (TopLevelDestination) -> Unit,
    onCapture: () -> Unit,
) {
    NavigationBar {
        val items = TopLevelDestination.entries
        items.take(2).forEach { item -> TopLevelItem(item, destination.isRoute(item), onNavigate) }
        // Centre: Quick Capture, reachable from every main screen.
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            LargeFloatingActionButton(
                onClick = onCapture,
                modifier = Modifier.size(56.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            ) {
                Icon(Icons.Filled.Add, stringResource(R.string.nav_capture), Modifier.size(30.dp))
            }
        }
        items.drop(2).forEach { item -> TopLevelItem(item, destination.isRoute(item), onNavigate) }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TopLevelItem(
    item: TopLevelDestination,
    selected: Boolean,
    onNavigate: (TopLevelDestination) -> Unit,
) {
    NavigationBarItem(
        selected = selected,
        onClick = { onNavigate(item) },
        icon = { Icon(if (selected) item.selectedIcon else item.icon, null) },
        label = { Text(stringResource(item.label), maxLines = 1) },
    )
}

private fun NavDestination?.isRoute(item: TopLevelDestination): Boolean =
    this?.hierarchy?.any { it.hasRoute(item.routeClass) } == true

private fun NavHostController.navigateTopLevel(item: TopLevelDestination) {
    navigate(item.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
