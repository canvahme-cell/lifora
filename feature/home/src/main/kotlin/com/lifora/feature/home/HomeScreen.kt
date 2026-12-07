package com.lifora.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.component.Sparkline
import com.lifora.core.designsystem.component.animatedLong
import com.lifora.core.designsystem.component.glass
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.component.springClick
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.DashboardCard
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.MoneyText
import com.lifora.core.ui.Section
import com.lifora.core.ui.label
import com.lifora.core.ui.labelRes
import com.lifora.core.model.finance.TxnType
import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.FormatStyle

// Decorative curve for the hero card until real balances arrive in milestone 1B.
private val HeroWave = listOf(0.15f, 0.28f, 0.22f, 0.4f, 0.34f, 0.52f, 0.47f, 0.63f, 0.58f, 0.74f, 0.82f)

@Composable
fun HomeScreen(
    actions: HomeActions,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val onOpenInbox = actions.openInbox
    val onOpenSettings = actions.openSettings
    val onCapture = actions.capture
    val state by viewModel.state.collectAsStateWithLifecycle()
    val formatter = LocalAppFormatter.current
    var editing by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val todayTasks by viewModel.todayTasks.collectAsStateWithLifecycle()
    val insights by viewModel.insights.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "header") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(top = 10.dp)
                        .reveal(0),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(greeting()) + " 👋",
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            formatter.date(System.currentTimeMillis(), FormatStyle.FULL),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassIconButton(Icons.Outlined.Timeline, stringResource(R.string.home_timeline), actions.openTimeline)
                        GlassIconButton(Icons.Outlined.Search, stringResource(R.string.home_search), actions.search)
                        GlassIconButton(Icons.Outlined.Settings, stringResource(R.string.home_settings), onOpenSettings)
                    }
                }
            }
            if (editing) {
                item(key = "hint") {
                    Text(
                        stringResource(R.string.home_arrange_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            itemsIndexed(state.cards.filter { editing || it !in state.hidden }, key = { _, c -> c.name }) { index, card ->
                Column(Modifier.animateItem().reveal(index + 1)) {
                    if (editing) {
                        // Arrange mode: each card can be hidden or shown again.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.home_show_card), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            androidx.compose.material3.Switch(card !in state.hidden, { viewModel.toggleHidden(card) })
                        }
                    }
                    DashboardCardView(
                        card = card,
                        state = state,
                        editing = editing,
                        canMoveUp = index > 0,
                        canMoveDown = index < state.cards.lastIndex,
                        onMove = { viewModel.move(card, it) },
                        actions = actions,
                        tasks = todayTasks,
                        onToggleTask = viewModel::toggleTask,
                    )
                    if (index == 0 && !editing) {
                        Spacer(Modifier.height(18.dp))
                        QuickActions(
                            onExpense = { actions.newTxn("EXPENSE") },
                            onIncome = { actions.newTxn("INCOME") },
                            onDue = actions.newDue,
                            onNote = onCapture,
                        )
                        if (insights.isNotEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            InsightsCard(insights, state.catalog, actions, viewModel::dismissInsight)
                        }
                        TextButton(onClick = actions.openReport) { Text(stringResource(R.string.rpt_title)) }
                    }
                }
            }
            item(key = "arrange") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = { editing = !editing }) {
                        Icon(if (editing) Icons.Outlined.Check else Icons.Outlined.Tune, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (editing) R.string.home_done_arranging else R.string.home_arrange))
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

private fun greeting(): Int = when (LocalTime.now().hour) {
    in 5..11 -> R.string.home_greeting_morning
    in 12..15 -> R.string.home_greeting_afternoon
    in 16..19 -> R.string.home_greeting_evening
    else -> R.string.home_greeting_night
}

@Composable
private fun QuickActions(onExpense: () -> Unit, onIncome: () -> Unit, onDue: () -> Unit, onNote: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        QuickAction(Icons.Outlined.ArrowDownward, stringResource(R.string.home_quick_expense), onExpense)
        QuickAction(Icons.Outlined.ArrowUpward, stringResource(R.string.home_quick_income), onIncome)
        QuickAction(Icons.Outlined.Handshake, stringResource(R.string.home_quick_due), onDue)
        QuickAction(Icons.Outlined.EditNote, stringResource(R.string.home_quick_note), onNote)
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(78.dp)) {
        Box(
            Modifier
                .size(62.dp)
                .springClick(onClick = onClick)
                .glass(RoundedCornerShape(22.dp), elevation = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun ArrangeArrows(canMoveUp: Boolean, canMoveDown: Boolean, onMove: (Int) -> Unit) {
    Row {
        GlassIconButton(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.home_move_up), { if (canMoveUp) onMove(-1) })
        Spacer(Modifier.width(8.dp))
        GlassIconButton(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.home_move_down), { if (canMoveDown) onMove(1) })
    }
}

@Composable
private fun DashboardCardView(
    card: DashboardCard,
    state: HomeUiState,
    editing: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    actions: HomeActions,
    tasks: List<com.lifora.core.model.records.Record> = emptyList(),
    onToggleTask: (String) -> Unit = {},
) {
    when (card) {
        DashboardCard.CASH -> CashHero(state, editing, canMoveUp, canMoveDown, onMove) { actions.openFinanceTab(3) }
        DashboardCard.INBOX -> InboxCard(state, editing, canMoveUp, canMoveDown, onMove, actions.openInbox)
        DashboardCard.BAZAR -> Column {
            BazarHomeCard(editing, actions.openBazar)
            if (editing) ArrangeArrows(canMoveUp, canMoveDown, onMove)
        }
        DashboardCard.BRIEF -> Column {
            BriefHomeCard(editing, actions.openAgenda)
            if (editing) ArrangeArrows(canMoveUp, canMoveDown, onMove)
        }
        DashboardCard.AGENDA -> Column {
            AgendaHomeCard(editing, actions.openAgenda, actions.openAgendaItem)
            if (editing) ArrangeArrows(canMoveUp, canMoveDown, onMove)
        }
        else -> SimpleCard(card, state, editing, canMoveUp, canMoveDown, onMove, actions, tasks, onToggleTask)
    }
}

@Composable
private fun CashHero(state: HomeUiState, editing: Boolean, canMoveUp: Boolean, canMoveDown: Boolean, onMove: (Int) -> Unit, onOpen: () -> Unit) {
    val formatter = LocalAppFormatter.current
    val amount = animatedLong(state.cash)
    GradientCard(Modifier.fillMaxWidth().height(206.dp), contentPadding = PaddingValues(0.dp), onClick = if (editing) null else onOpen) {
        Sparkline(HeroWave, Modifier.fillMaxWidth().height(46.dp).align(Alignment.BottomCenter))
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.home_card_cash_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalContentColor.current.copy(alpha = 0.85f),
                    modifier = Modifier.weight(1f),
                )
                if (editing) ArrangeArrows(canMoveUp, canMoveDown, onMove)
            }
            Text(formatter.money(amount), style = MaterialTheme.typography.displayMedium, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(
                    "▲ " + formatter.money(state.monthIncome),
                    container = Color.White.copy(alpha = 0.22f),
                    content = Color.White,
                )
                Pill(
                    "▼ " + formatter.money(state.monthExpense),
                    container = Color.White.copy(alpha = 0.22f),
                    content = Color.White,
                )
            }
        }
    }
}

@Composable
private fun InboxCard(
    state: HomeUiState,
    editing: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    onOpenInbox: () -> Unit,
) {
    val formatter = LocalAppFormatter.current
    val count = animatedLong(state.inboxCount.toLong(), 600)
    // The Inbox icon gives a little bounce when something new arrives.
    val pulse = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    var last by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(state.inboxCount) }
    androidx.compose.runtime.LaunchedEffect(state.inboxCount) {
        if (state.inboxCount > last) {
            pulse.animateTo(1.25f, androidx.compose.animation.core.tween(160))
            pulse.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f))
        }
        last = state.inboxCount
    }
    GlassCard(Modifier.fillMaxWidth(), onClick = if (editing) null else onOpenInbox) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(Icons.Outlined.Inbox, Section.INBOX.gradient, Modifier.graphicsLayer { scaleX = pulse.value; scaleY = pulse.value })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_card_inbox), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.home_inbox_count, formatter.number(count)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (editing) {
                ArrangeArrows(canMoveUp, canMoveDown, onMove)
            } else {
                Text(stringResource(R.string.home_open_inbox), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (!editing && state.recentInbox.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            state.recentInbox.forEach { item ->
                Text(
                    "•  " + item.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun SimpleCard(
    card: DashboardCard,
    state: HomeUiState,
    editing: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    actions: HomeActions,
    tasks: List<com.lifora.core.model.records.Record>,
    onToggleTask: (String) -> Unit,
) {
    val formatter = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val cat = state.catalog
    val (icon, title, gradient) = when (card) {
        DashboardCard.TODAY -> Triple(Icons.Outlined.WbSunny, R.string.home_card_today, listOf(Color(0xFFF59E0B), Color(0xFFF472B6)))
        DashboardCard.NET_WORTH -> Triple(Icons.Outlined.AccountBalance, R.string.home_card_net_worth, Section.FINANCE.gradient)
        DashboardCard.DUES -> Triple(Icons.Outlined.Handshake, R.string.home_card_dues, Section.LEDGER.gradient)
        else -> Triple(Icons.Outlined.History, R.string.home_card_recent, Section.PEOPLE.gradient)
    }
    val open: (() -> Unit)? = when (card) {
        DashboardCard.DUES -> ({ actions.openFinanceTab(1) })
        DashboardCard.NET_WORTH -> ({ actions.openFinanceTab(2) })
        DashboardCard.RECENT -> ({ actions.openFinanceTab(0) })
        DashboardCard.TODAY -> actions.openTasks
        else -> null
    }
    GlassCard(Modifier.fillMaxWidth(), onClick = if (editing) null else open) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(icon, gradient)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (editing) ArrangeArrows(canMoveUp, canMoveDown, onMove)
            if (!editing && card == DashboardCard.NET_WORTH) {
                Text(formatter.money(animatedLong(state.netWorth)), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (editing) return@GlassCard
        Spacer(Modifier.height(10.dp))
        when (card) {
            DashboardCard.DUES -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DueBox(stringResource(R.string.home_dues_get), formatter.money(state.receivable), ext.incomeContainer, ext.income, Modifier.weight(1f))
                    DueBox(stringResource(R.string.home_dues_give), formatter.money(state.payable), ext.expenseContainer, ext.expense, Modifier.weight(1f))
                }
                if (state.upcomingDues.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Hint(stringResource(R.string.home_dues_none))
                } else {
                    Spacer(Modifier.height(6.dp))
                    val now = System.currentTimeMillis()
                    state.upcomingDues.forEach { d ->
                        val rec = d.due.direction == com.lifora.core.model.finance.DueDirection.RECEIVABLE
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { actions.openDue(d.due.id) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(cat.personById[d.due.personId]?.name.orEmpty(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(
                                d.due.dueAt?.let { formatter.date(it, FormatStyle.SHORT) }.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (d.overdue(now)) ext.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 10.dp),
                            )
                            Text(formatter.money(d.remainingMinor, d.due.currency), style = MaterialTheme.typography.titleSmall, color = if (rec) ext.income else ext.expense)
                        }
                    }
                }
            }
            DashboardCard.TODAY -> {
                Text(stringResource(R.string.home_today_spent, formatter.money(state.todayExpense)), style = MaterialTheme.typography.titleMedium)
                if (state.overdueCount > 0) {
                    Text(
                        stringResource(R.string.home_overdue_count, formatter.number(state.overdueCount.toLong())),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.expense,
                    )
                }
                if (tasks.isEmpty()) {
                    Hint(stringResource(R.string.home_today_no_tasks))
                } else {
                    Spacer(Modifier.height(6.dp))
                    tasks.forEach { t ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { actions.openTask(t.id) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val overdue = (t.dueAt ?: Long.MAX_VALUE) < System.currentTimeMillis()
                            Box(
                                Modifier.size(22.dp).clip(RoundedCornerShape(11.dp))
                                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(11.dp))
                                    .clickable { onToggleTask(t.id) },
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(t.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            t.dueAt?.let {
                                Text(
                                    formatter.date(it, FormatStyle.SHORT),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (overdue) ext.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            DashboardCard.NET_WORTH -> Hint(
                "${formatter.money(state.cash)} + ${formatter.money(state.receivable)} − ${formatter.money(state.payable)}",
            )
            else -> if (state.recentTxns.isEmpty()) {
                Hint(stringResource(R.string.home_recent_empty))
            } else {
                state.recentTxns.forEach { t ->
                    val label = t.categoryId?.let { cat.categoryById[it] }?.label() ?: stringResource(t.type.labelRes())
                    val sign = when (t.type) {
                        TxnType.INCOME, TxnType.LOAN_TAKEN, TxnType.REPAYMENT_RECEIVED, TxnType.ADJUST_IN -> 1
                        TxnType.EXPENSE, TxnType.LOAN_GIVEN, TxnType.REPAYMENT_PAID, TxnType.ADJUST_OUT -> -1
                        else -> 0
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { actions.openTxn(t.id) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatter.date(t.occurredAt, FormatStyle.MEDIUM), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        MoneyText(t.amountMinor, t.currency, sign = sign, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun DueBox(label: String, value: String, container: Color, content: Color, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(container)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = content)
        Text(value, style = MaterialTheme.typography.titleLarge, color = content, maxLines = 1)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
