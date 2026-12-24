package com.lifora.feature.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.smart.SmartInboxRepository
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.finance.Account
import com.lifora.core.model.smart.MoneyDefaults
import com.lifora.core.model.smart.MoneyPlace
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.GlassSelect
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.label
import com.lifora.core.ui.labelRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.lifora.core.ui.R as UiR

@HiltViewModel
class MoneyDefaultsViewModel @Inject constructor(finance: FinanceRepository, private val smart: SmartInboxRepository) : ViewModel() {
    val catalog: StateFlow<FinanceCatalog> = finance.catalog.stateIn(viewModelScope, SharingStarted.Eagerly, FinanceCatalog())
    val defaults: StateFlow<MoneyDefaults> = smart.moneyDefaults

    init { viewModelScope.launch { smart.loadRules() } }

    fun change(block: (MoneyDefaults) -> MoneyDefaults) = viewModelScope.launch { smart.setMoneyDefaults(block(defaults.value)) }
}

private fun Map<String, String>.with(key: String, value: String?) = if (value == null) this - key else this + (key to value)

/** Where money goes when the user does not say: the usual business, the accounts of each business, and fixed categories. */
@Composable
fun MoneyDefaultsScreen(onBack: () -> Unit, vm: MoneyDefaultsViewModel = hiltViewModel()) {
    val cat by vm.catalog.collectAsStateWithLifecycle()
    val d by vm.defaults.collectAsStateWithLifecycle()
    val accounts = cat.accounts.map { it.account }.filter { !it.archived }
    val units = cat.businessUnits.filter { !it.archived }
    val place = MoneyPlace(accounts, units, d, emptyList())
    // What "automatic" means right now, so nothing is left unsaid.
    val auto = MoneyPlace(accounts, units, MoneyDefaults(), emptyList())

    @Composable
    fun choices(businessId: String, incoming: Boolean): List<PickItem<String?>> =
        listOf(PickItem<String?>(null, stringResource(R.string.md_auto, auto.usual(businessId, incoming)?.label() ?: "—"), icon = Icons.Outlined.AccountBalanceWallet)) +
            accounts.map { a: Account ->
                PickItem<String?>(
                    a.id, a.label(), subtitle = listOfNotNull(stringResource(a.type.labelRes()), a.defaultBusinessUnitId?.let { cat.businessById[it] }?.label()).joinToString(" · "),
                    icon = FinanceIcons.of(a.type), colors = FinanceIcons.gradient(FinanceIcons.accountColor(a.type)),
                )
            }

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.md_defaults_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "main") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.md_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    GlassSelect(
                        label = stringResource(R.string.md_main_business),
                        items = units.map { PickItem(it.id, it.label(), icon = FinanceIcons.of(it.icon), colors = FinanceIcons.gradient(it.color)) },
                        selected = place.mainBusiness, onSelect = { id -> vm.change { it.copy(business = id) } }, icon = Icons.Outlined.Business,
                    )
                }
            }
            items(units, key = { it.id }) { b ->
                GlassCard(Modifier.fillMaxWidth(), strong = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GradientIcon(FinanceIcons.of(b.icon), FinanceIcons.gradient(b.color), size = 36.dp, iconSize = 18.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(b.label(), style = MaterialTheme.typography.titleMedium)
                    }
                    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassSelect(
                            label = stringResource(R.string.md_pays), items = choices(b.id, false), selected = d.pays[b.id],
                            onSelect = { id -> vm.change { it.copy(pays = it.pays.with(b.id, id)) } }, icon = Icons.Outlined.AccountBalanceWallet,
                        )
                        GlassSelect(
                            label = stringResource(R.string.md_receives), items = choices(b.id, true), selected = d.receives[b.id],
                            onSelect = { id -> vm.change { it.copy(receives = it.receives.with(b.id, id)) } }, icon = Icons.Outlined.AccountBalanceWallet,
                        )
                    }
                }
            }
            val fixed = d.always.entries.filter { cat.categoryById[it.key] != null }
            if (fixed.isNotEmpty()) {
                item(key = "always") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.md_always), style = MaterialTheme.typography.titleMedium)
                        fixed.forEach { (c, to) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    cat.categoryById[c]?.label().orEmpty() + " → " + listOfNotNull(to.account?.let { cat.accountById[it] }?.label(), to.business?.let { cat.businessById[it] }?.label()).joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                                )
                                ActionIcon(Icons.Outlined.Close, stringResource(UiR.string.action_delete), { vm.change { it.copy(always = it.always - c) } })
                            }
                        }
                    }
                }
            }
        }
    }
}
