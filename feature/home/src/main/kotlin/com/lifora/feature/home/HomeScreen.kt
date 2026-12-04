package com.lifora.feature.home

import androidx.compose.foundation.background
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
import com.lifora.core.ui.Section
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.FormatStyle

// Decorative curve for the hero card until real balances arrive in milestone 1B.
private val HeroWave = listOf(0.15f, 0.28f, 0.22f, 0.4f, 0.34f, 0.52f, 0.47f, 0.63f, 0.58f, 0.74f, 0.82f)

@Composable
fun HomeScreen(
    onOpenInbox: () -> Unit,
    onOpenSettings: () -> Unit,
    onCapture: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val formatter = LocalAppFormatter.current
    var editing by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val searchSoon = stringResource(R.string.home_search_soon)
    val moneySoon = stringResource(R.string.home_action_soon)
    val showSoon: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }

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
                        GlassIconButton(Icons.Outlined.Search, stringResource(R.string.home_search), { showSoon(searchSoon) })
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
            itemsIndexed(state.cards, key = { _, c -> c.name }) { index, card ->
                Column(Modifier.animateItem().reveal(index + 1)) {
                    DashboardCardView(
                        card = card,
                        state = state,
                        editing = editing,
                        canMoveUp = index > 0,
                        canMoveDown = index < state.cards.lastIndex,
                        onMove = { viewModel.move(card, it) },
                        onOpenInbox = onOpenInbox,
                    )
                    if (index == 0 && !editing) {
                        Spacer(Modifier.height(18.dp))
                        QuickActions(
                            onExpense = { showSoon(moneySoon) },
                            onIncome = { showSoon(moneySoon) },
                            onDue = { showSoon(moneySoon) },
                            onNote = onCapture,
                        )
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
    onOpenInbox: () -> Unit,
) {
    when (card) {
        DashboardCard.CASH -> CashHero(editing, canMoveUp, canMoveDown, onMove)
        DashboardCard.INBOX -> InboxCard(state, editing, canMoveUp, canMoveDown, onMove, onOpenInbox)
        else -> SimpleCard(card, state, editing, canMoveUp, canMoveDown, onMove)
    }
}

@Composable
private fun CashHero(editing: Boolean, canMoveUp: Boolean, canMoveDown: Boolean, onMove: (Int) -> Unit) {
    val formatter = LocalAppFormatter.current
    val amount = animatedLong(0)
    GradientCard(Modifier.fillMaxWidth().height(206.dp), contentPadding = PaddingValues(0.dp)) {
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
            Text(formatter.money(amount * 100), style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(4.dp))
            Pill(
                stringResource(R.string.home_cash_setup_hint),
                container = Color.White.copy(alpha = 0.22f),
                content = Color.White,
            )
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
    GlassCard(Modifier.fillMaxWidth(), onClick = if (editing) null else onOpenInbox) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(Icons.Outlined.Inbox, Section.INBOX.gradient)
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
        if (!editing && state.recent.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            state.recent.forEach { item ->
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "•  " + item.text,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
) {
    val formatter = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val (icon, title, gradient) = when (card) {
        DashboardCard.TODAY -> Triple(Icons.Outlined.WbSunny, R.string.home_card_today, listOf(Color(0xFFF59E0B), Color(0xFFF472B6)))
        DashboardCard.NET_WORTH -> Triple(Icons.Outlined.AccountBalance, R.string.home_card_net_worth, Section.FINANCE.gradient)
        DashboardCard.DUES -> Triple(Icons.Outlined.Handshake, R.string.home_card_dues, Section.LEDGER.gradient)
        else -> Triple(Icons.Outlined.History, R.string.home_card_recent, Section.PEOPLE.gradient)
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIcon(icon, gradient)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (editing) ArrangeArrows(canMoveUp, canMoveDown, onMove)
        }
        if (!editing) {
            Spacer(Modifier.height(10.dp))
            when (card) {
                DashboardCard.DUES -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DueBox(stringResource(R.string.home_dues_get), formatter.money(0), ext.incomeContainer, ext.income, Modifier.weight(1f))
                        DueBox(stringResource(R.string.home_dues_give), formatter.money(0), ext.expenseContainer, ext.expense, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Hint(stringResource(R.string.home_dues_soon))
                }
                DashboardCard.TODAY -> Hint(stringResource(R.string.home_today_soon))
                DashboardCard.NET_WORTH -> Hint(stringResource(R.string.home_money_soon))
                else -> if (state.recent.isEmpty()) {
                    Hint(stringResource(R.string.home_recent_empty))
                } else {
                    state.recent.forEach {
                        Text(
                            it.text,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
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
        Text(value, style = MaterialTheme.typography.titleLarge, color = content)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
