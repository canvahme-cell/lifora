package com.lifora.feature.finance

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.DueState
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.DueItems
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable data object ShopCreditRoute

@HiltViewModel
class ShopCreditViewModel @Inject constructor(ledger: LedgerRepository, finance: FinanceRepository) : ViewModel() {
    val dues: StateFlow<List<DueState>> = ledger.dues.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
}

/**
 * The shop's credit book (বাকির খাতা): every customer who owes, how much and since when, with the goods taken;
 * a polite reminder on WhatsApp or SMS in one tap. Built on Dues, so payments and balances stay in one place.
 */
@Composable
fun ShopCreditScreen(onBack: () -> Unit, onOpenPerson: (String) -> Unit, onNewCredit: () -> Unit, viewModel: ShopCreditViewModel = hiltViewModel()) {
    val dues by viewModel.dues.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val context = LocalContext.current
    var shop by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(0) } // 0 most owed, 1 oldest
    val now = System.currentTimeMillis()
    val open = dues.filter { it.due.direction == DueDirection.RECEIVABLE && !it.settled }
    val byPerson = open.groupBy { it.due.personId }.map { (pid, l) -> Triple(pid, l, l.sumOf { it.remainingMinor }) }
        .let { l -> if (sort == 0) l.sortedByDescending { it.third } else l.sortedBy { t -> t.second.minOf { it.due.givenAt } } }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.sc_title), onBack = onBack, backDescription = stringResource(R.string.cf_back), actions = {
                InfoTip(stringResource(R.string.sc_title), stringResource(R.string.sc_info))
            })
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.sc_total), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(f.money(byPerson.sumOf { it.third }), style = MaterialTheme.typography.headlineMedium, color = ext.income)
                        Text(stringResource(R.string.sc_customers, byPerson.size), style = MaterialTheme.typography.bodySmall)
                    }
                }
                item { LiforaTextField(shop, { shop = it }, stringResource(R.string.sc_shop_name), supporting = stringResource(R.string.sc_shop_hint)) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(sort == 0, { sort = 0 }, label = { Text(stringResource(R.string.sc_sort_amount)) })
                        FilterChip(sort == 1, { sort = 1 }, label = { Text(stringResource(R.string.sc_sort_oldest)) })
                    }
                }
                if (byPerson.isEmpty()) item { Text(stringResource(R.string.sc_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
                items(byPerson, key = { it.first }) { (pid, list, total) ->
                    val p = cat.personById[pid]
                    val oldest = list.minOf { it.due.givenAt }
                    val days = ((now - oldest) / 86_400_000L).coerceAtLeast(0)
                    val items = list.flatMap { DueItems.parse(it.due.note).first }
                    GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenPerson(pid) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p?.name ?: "?", style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.sc_since, f.date(oldest), f.number(days)), style = MaterialTheme.typography.bodySmall,
                                    color = if (days > 30) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                if (items.isNotEmpty()) Text(items.take(4).joinToString(", ") { it.name }, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            }
                            Text(f.money(total), style = MaterialTheme.typography.titleMedium, color = ext.income)
                        }
                        val phone = p?.phone.orEmpty().filter { it.isDigit() || it == '+' }
                        if (phone.isNotBlank()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            val msg = context.getString(R.string.sc_message, p?.name.orEmpty(), f.money(total), shop.ifBlank { context.getString(R.string.sc_our_shop) }) +
                                if (items.isNotEmpty()) "\n" + items.take(10).joinToString("\n") { DueItems.line(it) } else ""
                            ActionIcon(Icons.Outlined.Call, stringResource(R.string.sc_call), { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))) } })
                            ActionIcon(Icons.Outlined.Sms, stringResource(R.string.sc_sms), {
                                runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone")).putExtra("sms_body", msg)) }
                            })
                            androidx.compose.material3.TextButton(onClick = {
                                val wa = phone.removePrefix("+").let { if (it.startsWith("0")) "88$it" else it }
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$wa?text=" + Uri.encode(msg)))) }
                            }) { Text(stringResource(R.string.sc_whatsapp)) }
                        }
                    }
                }
            }
        }
        GradientButton(stringResource(R.string.sc_new), onNewCredit, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
}
