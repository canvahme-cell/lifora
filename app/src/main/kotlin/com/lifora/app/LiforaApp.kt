package com.lifora.app

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lifora.app.navigation.TopLevelDestination
import com.lifora.core.designsystem.component.gloss
import com.lifora.core.designsystem.component.glass
import com.lifora.core.designsystem.component.springClick
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import androidx.compose.runtime.CompositionLocalProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.EntityRef
import com.lifora.core.ui.LocalEntityOpener
import com.lifora.feature.finance.PersonRoute
import com.lifora.feature.life.CollectionsRoute
import com.lifora.feature.life.DocsRoute
import com.lifora.feature.life.HealthRoute
import com.lifora.feature.life.NotesRoute
import com.lifora.feature.life.ProjectsRoute
import com.lifora.feature.life.lifeGraph
import com.lifora.feature.life.openRecord
import com.lifora.feature.pricebook.PriceBookRoute
import com.lifora.feature.pricebook.ProductRoute
import com.lifora.feature.pricebook.priceBookGraph
import com.lifora.feature.search.SearchRoute
import com.lifora.feature.assistant.AssistantRoute
import com.lifora.feature.assistant.assistantGraph
import com.lifora.feature.prayer.prayerScreen
import com.lifora.feature.search.searchScreen
import com.lifora.core.ui.Section
import com.lifora.feature.finance.DueDetailRoute
import com.lifora.feature.finance.FinanceTabs
import com.lifora.feature.finance.TxnEditorRoute
import com.lifora.feature.finance.financeGraph
import com.lifora.feature.finance.navigateToAccounts
import com.lifora.feature.finance.navigateToBusinessUnits
import com.lifora.feature.finance.navigateToCategories
import com.lifora.feature.finance.navigateToFinanceTab
import com.lifora.feature.finance.navigateToNewDue
import com.lifora.feature.finance.navigateToNewTxn
import com.lifora.feature.finance.navigateToPeople
import com.lifora.feature.finance.navigateToRates
import com.lifora.feature.home.HomeRoute
import com.lifora.feature.secrets.navigateToSecrets
import com.lifora.feature.secrets.secretsGraph
import com.lifora.feature.home.homeScreen
import com.lifora.feature.inbox.CaptureSheet
import com.lifora.feature.inbox.ClipOfferBanner
import com.lifora.feature.inbox.QuickAdd
import com.lifora.feature.inbox.inboxScreen
import com.lifora.feature.inbox.navigateToInbox
import com.lifora.feature.lock.LockScreen
import com.lifora.feature.lock.PinSetupMode
import com.lifora.feature.lock.navigateToPinSetup
import com.lifora.feature.lock.pinSetupScreen
import com.lifora.feature.more.comingSoonScreen
import com.lifora.feature.more.moreScreen
import com.lifora.feature.more.navigateToComingSoon
import com.lifora.feature.kit.kitGraph
import com.lifora.feature.more.navigateToTrash
import com.lifora.feature.more.trashScreen
import com.lifora.feature.settings.WelcomeScreen
import com.lifora.feature.settings.navigateToSettings
import com.lifora.feature.settings.settingsScreen
import kotlinx.coroutines.flow.first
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

private const val NAV_MS = 380

private fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(): EnterTransition =
    fadeIn(tween(NAV_MS)) + slideInHorizontally(tween(NAV_MS, easing = FastOutSlowInEasing)) { it / 6 } +
        scaleIn(tween(NAV_MS), initialScale = 0.97f)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(): ExitTransition =
    fadeOut(tween(NAV_MS / 2)) + scaleOut(tween(NAV_MS), targetScale = 0.97f)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(): EnterTransition =
    fadeIn(tween(NAV_MS)) + scaleIn(tween(NAV_MS), initialScale = 0.97f)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(): ExitTransition =
    fadeOut(tween(NAV_MS / 2)) + slideOutHorizontally(tween(NAV_MS, easing = FastOutSlowInEasing)) { it / 6 }

@Composable
private fun MainShell(locked: Boolean, openPinSetup: Boolean, onPinSetupOpened: () -> Unit) {
    val navController = rememberNavController()
    var showCapture by rememberSaveable { mutableStateOf(false) }
    var clipOffer by rememberSaveable { mutableStateOf(false) }
    var clipText by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val savedMsg = stringResource(InboxR.string.capture_saved)
    val still = LiforaThemeExtras.reduceMotion

    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val showBottomBar = TopLevelDestination.entries.any { destination.isRoute(it) }
    val shell: ShellViewModel = hiltViewModel()
    val opener: (EntityRef) -> Unit = remember(navController) {
        { ref ->
            when (ref.type) {
                EntityTypes.TXN -> navController.navigate(TxnEditorRoute(id = ref.id))
                EntityTypes.DUE -> navController.navigate(DueDetailRoute(ref.id))
                EntityTypes.PERSON -> navController.navigate(PersonRoute(ref.id))
                EntityTypes.INBOX -> navController.navigateToInbox()
                else -> when (ref.kind) {
                    RecordKind.PRODUCT.name -> navController.navigate(ProductRoute(ref.id))
                    RecordKind.PRICE.name -> scope.launch {
                        shell.parentOf(ref.id)?.let { navController.navigate(ProductRoute(it)) }
                    }
                    RecordKind.PLACE.name -> navController.navigate(PriceBookRoute)
                    RecordKind.SHOPPING.name -> navController.navigate(com.lifora.feature.kit.BazarRoute())
                    RecordKind.LINK.name -> navController.navigate(com.lifora.feature.inbox.LinksRoute)
                    // A bazar trip opens in Bazar; other tools in Tools.
                    RecordKind.KIT.name -> scope.launch {
                        if (shell.kitTool(ref.id) == com.lifora.core.model.records.KitTool.SHOP_SPEND.name) navController.navigate(com.lifora.feature.kit.BazarRoute(tripId = ref.id))
                        else navController.navigate(com.lifora.feature.kit.ToolsRoute)
                    }
                    else -> navController.openRecord(ref.id, ref.kind)
                }
            }
        }
    }

    LaunchedEffect(openPinSetup) {
        if (openPinSetup) {
            navController.navigateToPinSetup(PinSetupMode.CREATE)
            onPinSetupOpened()
        }
    }

    val shared by SharedIntake.pending.collectAsState()
    val sharedSaved = stringResource(R.string.shared_saved)
    val linkSaved = stringResource(R.string.shared_link_saved)
    val linkOpen = stringResource(R.string.shared_link_open)
    val moneyAdd = stringResource(R.string.clip_money_add)
    val moneyFound = stringResource(R.string.clip_money_found)
    LaunchedEffect(shared, locked) {
        val item = shared ?: return@LaunchedEffect
        if (locked) return@LaunchedEffect
        SharedIntake.pending.value = null
        // Its own coroutine: clearing pending restarts this effect, which must not cancel the work or the snackbar.
        scope.launch {
            // Opened from outside while the app was closed: the screens may not be set up yet.
            navController.currentBackStackEntryFlow.first()
            when (item) {
                is Shared.Text -> {
                    // Just a link goes to Links (with its title), anything else to the Inbox.
                    val toLinks = shell.captureShared(item.text)
                    if (toLinks) {
                        val r = snackbar.showSnackbar(linkSaved, actionLabel = linkOpen)
                        if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) navController.navigate(com.lifora.feature.inbox.LinksRoute)
                    } else {
                        snackbar.showSnackbar(sharedSaved)
                    }
                }
                is Shared.Image -> navController.navigate(com.lifora.feature.finance.ReceiptRoute(item.uri.toString()))
                Shared.ClipOffer -> clipOffer = true
                is Shared.Open -> opener(item.ref)
                is Shared.Existing -> openExisting(navController, item.what, item.id, item.edit)
                is Shared.Talk -> navController.navigate(AssistantRoute(item.thread)) { popUpTo<AssistantRoute> { inclusive = true } }
                is Shared.Quick -> when (item.what) {
                    "expense" -> navController.navigate(TxnEditorRoute(type = "EXPENSE"))
                    "income" -> navController.navigate(TxnEditorRoute(type = "INCOME"))
                    "note" -> navController.navigate(com.lifora.feature.life.RecordEditRoute(kind = com.lifora.core.model.records.RecordKind.NOTE.name))
                    "scan" -> navController.navigate(com.lifora.feature.finance.ReceiptRoute())
                    "inbox" -> navController.navigateToInbox()
                    "lock" -> navController.navigate(com.lifora.feature.settings.PhoneLockRoute) { launchSingleTop = true }
                    "links" -> navController.navigate(com.lifora.feature.inbox.LinksRoute)
                    "clipboard" -> navController.navigate(com.lifora.feature.inbox.ClipboardRoute)
                    "secrets" -> navController.navigateToSecrets()
                    "vault" -> navController.navigateToSecrets()
                    "review" -> navController.navigate(com.lifora.feature.home.WeeklyReviewRoute)
                    "agenda" -> navController.navigate(com.lifora.feature.home.AgendaRoute)
                    "bazar" -> navController.navigate(com.lifora.feature.kit.BazarRoute())
                    "prayer" -> navController.navigate(com.lifora.feature.prayer.PrayerRoute)
                    "journal" -> navController.navigate(com.lifora.feature.life.RecordEditRoute(kind = com.lifora.core.model.records.RecordKind.JOURNAL.name))
                    else -> QuickAdd.entries.firstOrNull { "add-" + it.name == item.what }?.let { openAdd(navController, it) } ?: run { showCapture = true }
                }
            }
        }
    }
    CompositionLocalProvider(LocalEntityOpener provides opener) {
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            modifier = if (locked) Modifier.clearAndSetSemantics { } else Modifier,
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (showBottomBar) {
                    FloatingNavBar(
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
                enterTransition = { if (still) EnterTransition.None else enter() },
                exitTransition = { if (still) ExitTransition.None else exit() },
                popEnterTransition = { if (still) EnterTransition.None else popEnter() },
                popExitTransition = { if (still) ExitTransition.None else popExit() },
            ) {
                homeScreen(
                    onOpenInbox = { navController.navigateToInbox() },
                    onOpenSettings = { navController.navigateToSettings() },
                    onCapture = { showCapture = true },
                    onNewTxn = { navController.navigateToNewTxn(it) },
                    onNewDue = { navController.navigateToNewDue() },
                    onOpenFinanceTab = { navController.navigateToFinanceTab(it) },
                    onOpenTxn = { navController.navigate(TxnEditorRoute(id = it)) },
                    onOpenDue = { navController.navigate(DueDetailRoute(it)) },
                    onSearch = { navController.navigate(SearchRoute) },
                    onOpenTask = { navController.openRecord(it, RecordKind.TASK.name) },
                    onOpenTasks = { navController.navigateTopLevel(TopLevelDestination.TASKS) },
                    onMakeBill = { name, amount, categoryId, accountId, day ->
                        navController.navigate(com.lifora.feature.finance.RecurringEditorRoute(name = name, amount = amount, categoryId = categoryId, accountId = accountId, day = day))
                    },
                    onOpenBudgets = { navController.navigate(com.lifora.feature.finance.BudgetsRoute) },
                    onOpenCashflow = { navController.navigate(com.lifora.feature.finance.CashflowRoute) },
                    onOpenGoals = { navController.navigate(com.lifora.feature.life.GoalsRoute) },
                    onOpenTimeline = { navController.navigate(com.lifora.feature.life.TimelineRoute) },
                    onOpenReport = { navController.navigate(com.lifora.feature.home.ReportCardRoute) },
                    onBackFromReport = { navController.popBackStack() },
                    onOpenWeekly = { navController.navigate(com.lifora.feature.home.WeeklyReviewRoute) },
                    onOpenAgenda = { navController.navigate(com.lifora.feature.home.AgendaRoute) },
                    onOpenAgendaItem = { openAgendaItem(navController, it) },
                    onOpenBazar = { id -> navController.navigate(com.lifora.feature.kit.BazarRoute(tripId = id)) },
                )
                financeGraph(navController, onOpenInbox = { navController.navigateToInbox() })
                secretsGraph(navController)
                lifeGraph(navController, onOpenRecurring = { navController.navigate(com.lifora.feature.finance.RecurringEditorRoute(it)) })
                priceBookGraph(navController, onOpenBazar = { navController.navigate(com.lifora.feature.kit.BazarRoute()) })
                searchScreen(onBack = navController::popBackStack)
                assistantGraph(navController, onOpenVault = { navController.navigateToSecrets() })
                prayerScreen(onBack = { navController.popBackStack() })
                kitGraph(navController, onShopCredit = { navController.navigate(com.lifora.feature.finance.ShopCreditRoute) })
                moreScreen(
                    onOpen = { section ->
                        when (section) {
                            Section.INBOX -> navController.navigateToInbox()
                            Section.LINKS -> navController.navigate(com.lifora.feature.inbox.LinksRoute)
                            Section.CLIPBOARD -> navController.navigate(com.lifora.feature.inbox.ClipboardRoute)
                            Section.TOOLS -> navController.navigate(com.lifora.feature.kit.ToolsRoute)
                            Section.TRASH -> navController.navigateToTrash()
                            Section.SETTINGS -> navController.navigateToSettings()
                            Section.FINANCE -> navController.navigateTopLevel(TopLevelDestination.FINANCE)
                            Section.LEDGER -> navController.navigateToFinanceTab(FinanceTabs.DUES)
                            Section.PEOPLE -> navController.navigateToPeople()
                            Section.SECRETS -> navController.navigateToSecrets()
                            Section.TASKS -> navController.navigateTopLevel(TopLevelDestination.TASKS)
                            Section.PROJECTS -> navController.navigate(ProjectsRoute)
                            Section.NOTES -> navController.navigate(NotesRoute)
                            Section.HEALTH -> navController.navigate(HealthRoute)
                            Section.PRICE_BOOK -> navController.navigate(PriceBookRoute)
                            Section.VAULT -> navController.navigate(DocsRoute)
                            Section.COLLECTIONS -> navController.navigate(CollectionsRoute)
                            Section.ASSISTANT -> navController.navigate(AssistantRoute())
                            Section.CALENDAR -> navController.navigate(com.lifora.feature.life.CalendarRoute)
                            Section.HABITS -> navController.navigate(com.lifora.feature.life.HabitsRoute)
                            Section.PRAYER -> navController.navigate(com.lifora.feature.prayer.PrayerRoute)
                            Section.GOALS -> navController.navigate(com.lifora.feature.life.GoalsRoute)
                            Section.ASSETS -> navController.navigate(com.lifora.feature.life.AssetsRoute)
                            Section.ZAKAT -> navController.navigate(com.lifora.feature.finance.ZakatRoute)
                            Section.AGENDA -> navController.navigate(com.lifora.feature.home.AgendaRoute)
                            Section.BAZAR -> navController.navigate(com.lifora.feature.kit.BazarRoute())
                            else -> navController.navigateToComingSoon(section)
                        }
                    },
                )
                inboxScreen(
                    onBack = navController::popBackStack,
                    onCapture = { showCapture = true },
                    onEditRecord = { kind, title, body, dueAt, inboxId ->
                        navController.navigate(com.lifora.feature.life.RecordEditRoute(kind = kind, title = title.take(200), body = body.take(2000), dueAt = dueAt, inboxId = inboxId))
                    },
                    onMoneyTxn = { type, note, amount, accountType, incoming, inboxId ->
                        navController.navigate(TxnEditorRoute(type = type, note = note.take(200), amount = amount, accountType = accountType, incoming = incoming, inboxId = inboxId))
                    },
                    onOpenLinks = { navController.navigate(com.lifora.feature.inbox.LinksRoute) },
                    onOpenVault = { navController.navigateToSecrets() },
                    onOpenLink = { navController.navigate(com.lifora.feature.inbox.LinkDetailRoute(it)) },
                    onOpenClipboardSettings = { navController.navigate(com.lifora.feature.inbox.ClipboardSettingsRoute) },
                    onOpenAccessibility = { navController.navigate(com.lifora.feature.settings.AccessibilityRoute) },
                    onClipMoney = { type, amount -> navController.navigate(TxnEditorRoute(type = type, amount = amount)) },
                    onClipNote = { t -> navController.navigate(com.lifora.feature.life.RecordEditRoute(kind = com.lifora.core.model.records.RecordKind.NOTE.name, body = t.take(2000))) },
                    onClipTask = { t -> navController.navigate(com.lifora.feature.life.RecordEditRoute(kind = com.lifora.core.model.records.RecordKind.TASK.name, title = t.lines().first().take(200), body = t.take(2000))) },
                    onLoan = { direction, amount, person, reason, dueAt, inboxId ->
                        navController.navigate(
                            com.lifora.feature.finance.DueEditorRoute(direction = direction, amount = amount, personName = person.take(80), reason = reason.take(200), dueAt = dueAt, inboxId = inboxId),
                        )
                    },
                )
                trashScreen(onBack = navController::popBackStack)
                comingSoonScreen(onBack = navController::popBackStack)
                settingsScreen(
                    onBack = navController::popBackStack,
                    onPinSetup = { navController.navigateToPinSetup(it) },
                    onOpenAccounts = { navController.navigateToAccounts() },
                    onOpenBusinessUnits = { navController.navigateToBusinessUnits() },
                    onOpenCategories = { navController.navigateToCategories() },
                    onOpenRates = { navController.navigateToRates() },
                    onOpenNotifications = { navController.navigate(com.lifora.feature.settings.NotificationsRoute) },
                    onOpenSecrets = { navController.navigateToSecrets() },
                    onOpenAccount = { navController.navigate(com.lifora.feature.settings.AccountRoute) },
                    onOpenClipboard = { navController.navigate(com.lifora.feature.inbox.ClipboardSettingsRoute) },
                    onOpenAccessibility = { navController.navigate(com.lifora.feature.settings.AccessibilityRoute) },
                    onOpenPhoneLock = { navController.navigate(com.lifora.feature.settings.PhoneLockRoute) },
                )
                pinSetupScreen(
                    onDone = { navController.popBackStack() },
                    onBack = { navController.popBackStack() },
                )
            }
        }

        if (showCapture && !locked) {
            CaptureSheet(
                onScanReceipt = {
                    showCapture = false
                    navController.navigate(com.lifora.feature.finance.ReceiptRoute())
                },
                onDismiss = { showCapture = false },
                onOpenInbox = { navController.navigateToInbox() },
                onOpenLinks = { navController.navigate(com.lifora.feature.inbox.LinksRoute) },
                onOpenVault = { navController.navigateToSecrets() },
            )
        }

        // "Copied text found: add it to the Inbox?" The text is read only after "Add".
        val ctx = androidx.compose.ui.platform.LocalContext.current
        // The copy counts as offered only once the question is really on screen.
        LaunchedEffect(clipOffer, locked) { if (clipOffer && !locked) com.lifora.core.data.capture.ClipOffer.markOffered(ctx) }
        ClipOfferBanner(
            visible = clipOffer && !locked,
            onNo = { clipOffer = false; com.lifora.core.data.capture.ClipOffer.markOffered(ctx) },
            onYes = {
                clipOffer = false
                com.lifora.core.data.capture.ClipOffer.markOffered(ctx)
                clipText = com.lifora.core.data.capture.ClipOffer.read(ctx)
                clipText?.let { com.lifora.core.data.capture.ClipHistoryRepository.from(ctx).addLater(it, "focus") }
            },
        )
        // An alarm that rings or waits to ring again: answer it from here too.
        if (!locked) RingingBanner()
        // A video still playing from Links: the small player above the bottom bar; in picture-in-picture only it.
        if (!locked) Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (showBottomBar) 92.dp else 12.dp)) {
            com.lifora.feature.inbox.player.MiniPlayer(onOpen = { navController.navigate(com.lifora.feature.inbox.LinkDetailRoute(it)) })
        }
        com.lifora.feature.inbox.player.PipPlayer()
        clipText?.let { t ->
            com.lifora.feature.inbox.CaptureReviewSheet(
                t, onDismiss = { clipText = null }, onOpenInbox = { navController.navigateToInbox() },
                onOpenLinks = { navController.navigate(com.lifora.feature.inbox.LinksRoute) },
                onOpenVault = { navController.navigateToSecrets() },
            )
        }

        // The assistant's floating button (main screens): speak, type or add. Its window keeps what is unfinished.
        val assist = com.lifora.feature.inbox.rememberAssist()
        val assistWaits by remember { com.lifora.feature.inbox.AssistHost.from(ctx).waits }.collectAsState()
        val micOn by com.lifora.core.ui.VoicePrefs.floatingMic(ctx).collectAsState()
        var showAssist by rememberSaveable { mutableStateOf(false) }
        if (micOn == true && showBottomBar && !locked && !showCapture && clipText == null && !showAssist) {
            com.lifora.core.ui.FloatingAssistButton(onOpen = { showAssist = true }, onText = { showAssist = true; assist.say(it) }, waiting = assistWaits)
        }
        if (showAssist && !locked) {
            com.lifora.feature.inbox.AssistSheet(
                ways = com.lifora.feature.inbox.AssistWays(
                    add = { openAdd(navController, it) },
                    talk = { navController.navigate(AssistantRoute(it.orEmpty())) { launchSingleTop = true } },
                    inbox = { navController.navigateToInbox() },
                    links = { navController.navigate(com.lifora.feature.inbox.LinksRoute) },
                    vault = { navController.navigateToSecrets() },
                    open = { what, id, edit -> openExisting(navController, what, id, edit) },
                ),
                onHide = { showAssist = false },
                session = assist,
            )
        }
        // Names and categories the recognizer should lean towards.
        LaunchedEffect(Unit) { shell.vocabulary.collect { com.lifora.core.ui.VoiceVocabulary.words = it } }

        // "Open list" on a message (e.g. after adding a medicine to the bazar list).
        LaunchedEffect(navController) {
            com.lifora.core.common.BazarLink.opener = { navController.navigate(com.lifora.feature.kit.BazarRoute()) }
            com.lifora.core.common.BazarLink.tripOpener = { id -> navController.navigate(com.lifora.feature.kit.BazarRoute(tripId = id)) }
        }
        // "What just happened" cards after any action (saved, deleted with Undo, paid…), above everything but the lock.
        if (!locked) com.lifora.core.ui.FeedbackHost(Modifier.align(Alignment.TopCenter))

        if (locked) {
            // The lock is its own full-screen window, so it also covers any sheet, picture or dialog left open
            // (those are windows of their own and would otherwise stay on top of it).
            val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
            androidx.compose.ui.window.Dialog(
                onDismissRequest = {},
                properties = androidx.compose.ui.window.DialogProperties(
                    dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
                ),
            ) {
                androidx.activity.compose.BackHandler { activity?.moveTaskToBack(true) }
                com.lifora.core.designsystem.component.LiforaBackground(Modifier.fillMaxSize()) { LockScreen() }
            }
        }
    }
    }
}

/** Floating frosted-glass pill with a raised gradient Quick Capture button in the middle. */
@Composable
private fun FloatingNavBar(
    destination: NavDestination?,
    onNavigate: (TopLevelDestination) -> Unit,
    onCapture: () -> Unit,
) {
    val items = TopLevelDestination.entries
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 22.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .glass(RoundedCornerShape(28.dp), strong = true, elevation = 22.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            items.take(2).forEach { NavItem(it, destination.isRoute(it), onNavigate) }
            Box(Modifier.weight(1f))
            items.drop(2).forEach { NavItem(it, destination.isRoute(it), onNavigate) }
        }
        CaptureFab(onCapture, Modifier.align(Alignment.TopCenter).offset(y = (-6).dp))
    }
}

@Composable
private fun CaptureFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LiforaThemeExtras.colors
    val shape = RoundedCornerShape(22.dp)
    val description = stringResource(R.string.nav_capture)
    Box(
        modifier
            .size(64.dp)
            .springClick(onClick = onClick)
            .semantics { contentDescription = description }
            .shadow(18.dp, shape, ambientColor = c.accentGradient.first(), spotColor = c.accentGradient.first())
            .clip(shape)
            .background(Brush.linearGradient(c.accentGradient))
            .gloss(Color.White.copy(alpha = 0.3f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(32.dp))
    }
}

@Composable
private fun RowScope.NavItem(
    item: TopLevelDestination,
    selected: Boolean,
    onNavigate: (TopLevelDestination) -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val tint by animateColorAsState(if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant, label = "navTint")
    val pillAlpha by animateFloatAsState(if (selected) 1f else 0f, tween(260), label = "navPill")
    val bounce by animateFloatAsState(
        if (selected) 1.12f else 1f,
        spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMediumLow),
        label = "navBounce",
    )
    val label = stringResource(item.label)
    Column(
        Modifier
            .weight(1f)
            .springClick(role = Role.Tab) { onNavigate(item) }
            .semantics { contentDescription = label }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(primary.copy(alpha = 0.13f * pillAlpha))
                .padding(horizontal = 16.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (selected) item.selectedIcon else item.icon,
                null,
                tint = tint,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = bounce
                        scaleY = bounce
                    },
            )
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
    }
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

/** Opens the form for something new, chosen from the assistant's "+". */
private fun openAdd(nav: androidx.navigation.NavController, a: QuickAdd) {
    fun record(kind: RecordKind) = nav.navigate(com.lifora.feature.life.RecordEditRoute(kind = kind.name))
    fun health(type: com.lifora.core.model.records.HealthType) = nav.navigate(com.lifora.feature.life.RecordEditRoute(kind = RecordKind.HEALTH.name, healthType = type.name))
    when (a) {
        QuickAdd.EXPENSE -> nav.navigate(TxnEditorRoute(type = "EXPENSE"))
        QuickAdd.INCOME -> nav.navigate(TxnEditorRoute(type = "INCOME"))
        QuickAdd.TRANSFER -> nav.navigate(TxnEditorRoute(type = "TRANSFER"))
        QuickAdd.LEND -> nav.navigateToNewDue("RECEIVABLE")
        QuickAdd.BORROW -> nav.navigateToNewDue("PAYABLE")
        QuickAdd.RECEIPT -> nav.navigate(com.lifora.feature.finance.ReceiptRoute())
        QuickAdd.BILL -> nav.navigate(com.lifora.feature.finance.RecurringEditorRoute())
        QuickAdd.INVOICE -> nav.navigate(com.lifora.feature.finance.DocEditorRoute())
        QuickAdd.ACCOUNT -> nav.navigate(com.lifora.feature.finance.AccountEditorRoute())
        QuickAdd.TASK -> record(RecordKind.TASK)
        QuickAdd.CALL -> nav.navigate(com.lifora.feature.life.RecordEditRoute(kind = RecordKind.TASK.name, call = true))
        QuickAdd.PROJECT -> record(RecordKind.PROJECT)
        QuickAdd.GOAL -> nav.navigate(com.lifora.feature.life.GoalsRoute)
        QuickAdd.HABIT -> nav.navigate(com.lifora.feature.life.HabitsRoute)
        QuickAdd.CALENDAR -> nav.navigate(com.lifora.feature.life.CalendarRoute)
        QuickAdd.NOTE -> record(RecordKind.NOTE)
        QuickAdd.IDEA -> record(RecordKind.IDEA)
        QuickAdd.JOURNAL -> record(RecordKind.JOURNAL)
        QuickAdd.DOCUMENT -> record(RecordKind.DOCUMENT)
        QuickAdd.LINK -> nav.navigate(com.lifora.feature.inbox.LinksRoute)
        QuickAdd.LOGIN -> nav.navigateToSecrets()
        QuickAdd.SHOPPING -> nav.navigate(com.lifora.feature.kit.BazarRoute())
        QuickAdd.MEDICINE -> health(com.lifora.core.model.records.HealthType.MEDICINE)
        QuickAdd.HEALTH -> health(com.lifora.core.model.records.HealthType.VISIT)
        QuickAdd.PRICE -> nav.navigate(com.lifora.feature.pricebook.ProductEditRoute())
        QuickAdd.ASSET -> record(RecordKind.ASSET)
        QuickAdd.TOOLS -> nav.navigate(com.lifora.feature.kit.ToolsRoute)
    }
}

/** Opens what the user has of [a], by its [id]: the form that changes it, or its page. */
private fun openExisting(nav: androidx.navigation.NavController, a: QuickAdd, id: String, edit: Boolean) {
    fun record(kind: RecordKind) = if (edit) nav.navigate(com.lifora.feature.life.RecordEditRoute(id = id, kind = kind.name)) else nav.openRecord(id, kind.name)
    when (a) {
        QuickAdd.EXPENSE, QuickAdd.INCOME, QuickAdd.TRANSFER -> if (edit) nav.navigate(TxnEditorRoute(id = id)) else nav.navigate(com.lifora.feature.finance.TxnDetailRoute(id))
        QuickAdd.INVOICE -> nav.navigate(com.lifora.feature.finance.TxnDetailRoute(id))
        QuickAdd.LEND, QuickAdd.BORROW -> if (edit) nav.navigate(com.lifora.feature.finance.DueEditorRoute(id = id)) else nav.navigate(DueDetailRoute(id))
        QuickAdd.BILL -> nav.navigate(com.lifora.feature.finance.RecurringEditorRoute(id = id))
        QuickAdd.ACCOUNT -> if (edit) nav.navigate(com.lifora.feature.finance.AccountEditorRoute(id = id)) else nav.navigate(com.lifora.feature.finance.AccountRoute(id))
        QuickAdd.TASK, QuickAdd.CALL -> record(RecordKind.TASK)
        QuickAdd.PROJECT -> record(RecordKind.PROJECT)
        QuickAdd.NOTE -> record(RecordKind.NOTE)
        QuickAdd.IDEA -> record(RecordKind.IDEA)
        QuickAdd.JOURNAL -> record(RecordKind.JOURNAL)
        QuickAdd.DOCUMENT -> record(RecordKind.DOCUMENT)
        QuickAdd.ASSET -> record(RecordKind.ASSET)
        QuickAdd.MEDICINE, QuickAdd.HEALTH -> record(RecordKind.HEALTH)
        QuickAdd.PRICE -> if (edit) nav.navigate(com.lifora.feature.pricebook.ProductEditRoute(id)) else nav.navigate(ProductRoute(id))
        // Their own pages show what there is.
        else -> openAdd(nav, a)
    }
}

/** Opens one item of the all-in-one timeline in its own section. */
private fun openAgendaItem(nav: androidx.navigation.NavController, i: com.lifora.core.model.agenda.AgendaItem) {
    when (i.kind) {
        com.lifora.core.model.agenda.AgendaKind.TASK, com.lifora.core.model.agenda.AgendaKind.CALL -> nav.navigate(com.lifora.feature.life.TaskDetailRoute(i.refId))
        com.lifora.core.model.agenda.AgendaKind.MEDICINE -> if (i.refId.isNotEmpty()) nav.navigate(com.lifora.feature.life.MedicineDetailRoute(i.refId, i.ref2)) else nav.navigate(HealthRoute)
        com.lifora.core.model.agenda.AgendaKind.VACCINE, com.lifora.core.model.agenda.AgendaKind.VISIT -> nav.navigate(com.lifora.feature.life.HealthDetailRoute(i.refId))
        com.lifora.core.model.agenda.AgendaKind.PRAYER, com.lifora.core.model.agenda.AgendaKind.JAMAAT -> nav.navigate(com.lifora.feature.prayer.PrayerRoute)
        com.lifora.core.model.agenda.AgendaKind.DUE_IN, com.lifora.core.model.agenda.AgendaKind.DUE_OUT -> nav.navigate(DueDetailRoute(i.refId))
        com.lifora.core.model.agenda.AgendaKind.PAYMENT_IN, com.lifora.core.model.agenda.AgendaKind.PAYMENT_OUT -> if (i.refId.isNotEmpty()) nav.navigate(DueDetailRoute(i.refId)) else nav.navigate(TxnEditorRoute(id = i.ref2))
        com.lifora.core.model.agenda.AgendaKind.BILL, com.lifora.core.model.agenda.AgendaKind.BILL_INCOME -> nav.navigate(com.lifora.feature.finance.RecurringEditorRoute(i.refId))
        com.lifora.core.model.agenda.AgendaKind.GOAL -> nav.navigate(com.lifora.feature.life.GoalsRoute)
        com.lifora.core.model.agenda.AgendaKind.PROJECT -> nav.navigate(com.lifora.feature.life.ProjectRoute(i.refId))
        com.lifora.core.model.agenda.AgendaKind.DOCUMENT, com.lifora.core.model.agenda.AgendaKind.WARRANTY -> nav.navigate(com.lifora.feature.life.RecordDetailRoute(i.refId))
        com.lifora.core.model.agenda.AgendaKind.HABIT -> nav.navigate(com.lifora.feature.life.HabitsRoute)
        com.lifora.core.model.agenda.AgendaKind.APPOINTMENT -> nav.navigate(com.lifora.feature.kit.ToolRoute(com.lifora.core.model.records.KitTool.DOCTOR.name, i.refId))
        com.lifora.core.model.agenda.AgendaKind.RENT -> nav.navigate(com.lifora.feature.kit.ToolRoute(com.lifora.core.model.records.KitTool.RENT.name, i.refId))
        com.lifora.core.model.agenda.AgendaKind.EXAM -> nav.navigate(com.lifora.feature.kit.ToolRoute(com.lifora.core.model.records.KitTool.STUDY.name, i.refId))
        com.lifora.core.model.agenda.AgendaKind.FESTIVAL -> nav.navigate(com.lifora.feature.kit.ToolRoute(com.lifora.core.model.records.KitTool.FESTIVAL.name, i.refId))
        com.lifora.core.model.agenda.AgendaKind.VEHICLE -> nav.navigate(com.lifora.feature.kit.ToolRoute(com.lifora.core.model.records.KitTool.VEHICLE.name, i.refId))
        com.lifora.core.model.agenda.AgendaKind.BAZAR -> nav.navigate(com.lifora.feature.kit.BazarRoute(tripId = i.refId))
    }
}
