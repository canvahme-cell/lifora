package com.lifora.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.model.DashboardCard
import com.lifora.core.ui.LocalAppFormatter
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenInbox: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val formatter = LocalAppFormatter.current
    var editing by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val searchSoon = stringResource(R.string.home_search_soon)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(greeting()), style = MaterialTheme.typography.titleLarge)
                        Text(
                            formatter.date(System.currentTimeMillis(), FormatStyle.FULL),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { scope.launch { snackbar.showSnackbar(searchSoon) } }) {
                        Icon(Icons.Outlined.Search, stringResource(R.string.home_search))
                    }
                    IconButton(onClick = { editing = !editing }) {
                        Icon(
                            if (editing) Icons.Outlined.Check else Icons.Outlined.Tune,
                            stringResource(if (editing) R.string.home_done_arranging else R.string.home_arrange),
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, stringResource(R.string.home_settings))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (editing) {
                item {
                    Text(
                        stringResource(R.string.home_arrange_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.cards, key = { it.name }) { card ->
                val index = state.cards.indexOf(card)
                DashboardCardView(
                    card = card,
                    state = state,
                    editing = editing,
                    canMoveUp = index > 0,
                    canMoveDown = index < state.cards.lastIndex,
                    onMove = { viewModel.move(card, it) },
                    onOpenInbox = onOpenInbox,
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

private fun greeting(): Int {
    val hour = LocalTime.now().hour
    return when (hour) {
        in 5..11 -> R.string.home_greeting_morning
        in 12..15 -> R.string.home_greeting_afternoon
        in 16..19 -> R.string.home_greeting_evening
        else -> R.string.home_greeting_night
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
    modifier: Modifier = Modifier,
) {
    val formatter = LocalAppFormatter.current
    val (icon, title) = when (card) {
        DashboardCard.TODAY -> Icons.Outlined.WbSunny to R.string.home_card_today
        DashboardCard.INBOX -> Icons.Outlined.Inbox to R.string.home_card_inbox
        DashboardCard.CASH -> Icons.Outlined.AccountBalanceWallet to R.string.home_card_cash
        DashboardCard.NET_WORTH -> Icons.Outlined.AccountBalance to R.string.home_card_net_worth
        DashboardCard.DUES -> Icons.Outlined.Handshake to R.string.home_card_dues
        DashboardCard.RECENT -> Icons.Outlined.History to R.string.home_card_recent
    }
    val highlighted = card == DashboardCard.INBOX || card == DashboardCard.CASH
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(22.dp))
                Spacer(Modifier.size(10.dp))
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (editing) {
                    IconButton(onClick = { onMove(-1) }, enabled = canMoveUp) {
                        Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.home_move_up))
                    }
                    IconButton(onClick = { onMove(1) }, enabled = canMoveDown) {
                        Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.home_move_down))
                    }
                }
            }
            if (!editing) {
                Spacer(Modifier.size(8.dp))
                when (card) {
                    DashboardCard.TODAY -> Hint(stringResource(R.string.home_today_soon))
                    DashboardCard.INBOX -> {
                        Text(
                            stringResource(R.string.home_inbox_count, formatter.number(state.inboxCount.toLong())),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        TextButton(onClick = onOpenInbox, contentPadding = PaddingValues(0.dp)) {
                            Text(stringResource(R.string.home_open_inbox))
                        }
                    }
                    DashboardCard.CASH -> {
                        Text(formatter.money(0), style = MaterialTheme.typography.headlineSmall)
                        Hint(stringResource(R.string.home_money_soon))
                    }
                    DashboardCard.NET_WORTH -> Hint(stringResource(R.string.home_money_soon))
                    DashboardCard.DUES -> Hint(stringResource(R.string.home_dues_soon))
                    DashboardCard.RECENT -> if (state.recent.isEmpty()) {
                        Hint(stringResource(R.string.home_recent_empty))
                    } else {
                        state.recent.forEach { item ->
                            Text(
                                item.text,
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
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

