package com.lifora.feature.pricebook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Store
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.common.MoneyInput
import com.lifora.core.data.records.PurchaseInput
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.model.finance.UnitPrice
import com.lifora.core.model.records.PlaceData
import com.lifora.core.model.records.Record
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.FormSheet
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.label
import kotlinx.coroutines.launch
import java.math.BigDecimal

internal fun unitLabel(u: String) = when (u) {
    "G" -> R.string.unit_G
    "KG" -> R.string.unit_KG
    "ML" -> R.string.unit_ML
    "L" -> R.string.unit_L
    "DOZEN" -> R.string.unit_DOZEN
    else -> R.string.unit_PIECE
}

/** The base unit a price is compared in: per kg, per litre or per piece. */
internal fun baseUnitLabel(u: String) = when (u) {
    "G", "KG" -> R.string.unit_KG
    "ML", "L" -> R.string.unit_L
    else -> R.string.unit_PIECE
}

/**
 * Price + quantity + shop, and optionally the expense. Warns when the price is higher than
 * the best price seen before for the same product.
 */
@Composable
internal fun PriceSheet(vm: PriceBookViewModel, product: Record, onDismiss: () -> Unit) {
    val cat by vm.catalog.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val pdata = vm.productData(product)
    var price by rememberSaveable { mutableStateOf("") }
    var qty by rememberSaveable { mutableStateOf(pdata.size.ifBlank { "1" }) }
    var unit by rememberSaveable { mutableStateOf(pdata.unit) }
    var place by rememberSaveable { mutableStateOf<String?>(vm.observations(product.id).firstOrNull()?.data?.placeId) }
    var date by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    var bought by rememberSaveable { mutableStateOf(true) }
    var account by rememberSaveable { mutableStateOf(cat.accounts.firstOrNull { !it.account.archived }?.account?.id) }
    var business by rememberSaveable { mutableStateOf<String?>(cat.businessUnits.firstOrNull()?.id) }
    var category by rememberSaveable { mutableStateOf(cat.categories.firstOrNull { it.systemKey == "groceries" }?.id) }
    var pickPlace by rememberSaveable { mutableStateOf(false) }
    var pickCat by rememberSaveable { mutableStateOf(false) }
    var newPlace by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }

    val minor = MoneyInput.toMinor(price)
    val u = UnitPrice.Unit.entries.firstOrNull { it.name == unit } ?: UnitPrice.Unit.PIECE
    val perUnit = minor?.let { m -> qty.toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }?.let { runCatching { UnitPrice.perBaseUnit(m, it, u) }.getOrNull() } }
    val best = vm.observations(product.id).minByOrNull { it.unitPrice }

    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(product.title) },
        text = {
            Column(Modifier.heightIn(max = 620.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(price, { price = it; error = false }, "৳", label = stringResource(R.string.pb_price))
                if (error) Text(stringResource(R.string.pb_err_price), color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LiforaTextField(qty, { qty = MoneyInput.sanitize(it, 3) }, stringResource(R.string.pb_quantity), Modifier.weight(1f), keyboardType = KeyboardType.Decimal, decimals = 3)
                }
                ChipSelector(listOf("G", "KG", "ML", "L", "PIECE", "DOZEN").map { ChipOption(it, stringResource(unitLabel(it))) }, unit, { unit = it })
                if (perUnit != null) {
                    Text(f.money(perUnit) + " " + stringResource(R.string.pb_per_unit, stringResource(baseUnitLabel(unit))), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                if (perUnit != null && best != null && perUnit > best.unitPrice) {
                    val placeName = places.firstOrNull { it.id == best.data.placeId }?.title ?: "?"
                    Text(
                        stringResource(R.string.pb_cheaper_before, f.money(best.record.amountMinor ?: 0), placeName, f.date(best.at)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = LiforaThemeExtras.colors.expense,
                    )
                }
                PickerRow(stringResource(R.string.pb_place), place?.let { id -> places.firstOrNull { it.id == id }?.title } ?: stringResource(R.string.pb_no_place), Icons.Outlined.Store, { pickPlace = true })
                DateRow(stringResource(com.lifora.core.ui.R.string.form_date), date, { v -> v?.let { date = it } })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.pb_purchased), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.pb_checked_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(bought, { bought = it })
                }
                if (bought) {
                    ChipSelector(cat.accounts.filter { !it.account.archived }.map { ChipOption(it.account.id, it.account.label(), FinanceIcons.of(it.account.type), FinanceIcons.accountColor(it.account.type)) }, account, { account = it })
                    ChipSelector(cat.businessUnits.filter { !it.archived }.map { ChipOption<String?>(it.id, it.label(), color = it.color) }, business, { business = it })
                    PickerRow(stringResource(R.string.pb_category), category?.let { cat.categoryById[it] }?.label() ?: stringResource(R.string.pb_choose_category), Icons.Outlined.Category, { pickCat = true })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (minor == null || minor <= 0) {
                    error = true
                } else {
                    vm.recordPrice(
                        PurchaseInput(
                            productId = product.id, placeId = place, priceMinor = minor, currency = cat.baseCurrency, quantity = qty.ifBlank { "1" },
                            unit = unit, at = date, purchased = bought, accountId = if (bought) account else null,
                            businessUnitId = business, categoryId = category, note = "",
                        ),
                    )
                    onDismiss()
                }
            }) { Text(stringResource(R.string.pb_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
    )
    if (pickPlace) {
        PickerSheet(
            stringResource(R.string.pb_place),
            places.map { p -> val d = vm.placeData(p); PickItem(p.id, p.title, listOf(d.area, d.city, if (d.online) "🌐" else "").filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { null }) },
            place, { place = it }, { pickPlace = false },
            onAdd = { newPlace = true }, addLabel = stringResource(R.string.pb_new_place),
        )
    }
    if (pickCat) {
        val items = cat.categories.filter { it.kind == CategoryKind.EXPENSE && !it.archived }.map { PickItem(it.id, it.label(), icon = FinanceIcons.of(it.icon), colors = FinanceIcons.gradient(it.color), indent = it.parentId != null) }
        PickerSheet(stringResource(R.string.pb_category), items, category, { category = it }, { pickCat = false })
    }
    if (newPlace) PlaceSheet(null, vm, onSaved = { name, data -> scope.launch { place = vm.addPlace(name, data) } }, onDismiss = { newPlace = false })
}

/** Create or edit a shop. */
@Composable
internal fun PlaceSheet(existing: Record?, vm: PriceBookViewModel, onSaved: (String, PlaceData) -> Unit, onDismiss: () -> Unit) {
    val d0 = existing?.let { vm.placeData(it) } ?: PlaceData()
    var name by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var area by rememberSaveable { mutableStateOf(d0.area) }
    var city by rememberSaveable { mutableStateOf(d0.city) }
    var online by rememberSaveable { mutableStateOf(d0.online) }
    var url by rememberSaveable { mutableStateOf(d0.url) }
    FormSheet(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.pb_new_place else R.string.pb_place)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(name, { name = it }, stringResource(R.string.pb_place_name))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.pb_online), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Switch(online, { online = it })
                }
                if (online) {
                    LiforaTextField(url, { url = it }, stringResource(R.string.pb_url), keyboardType = KeyboardType.Uri)
                } else {
                    LiforaTextField(area, { area = it }, stringResource(R.string.pb_area))
                }
                LiforaTextField(city, { city = it }, stringResource(R.string.pb_city))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSaved(name, PlaceData(area.trim(), city.trim(), online, url.trim()))
                onDismiss()
            }, enabled = name.isNotBlank()) { Text(stringResource(R.string.pb_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.lifora.core.ui.R.string.action_cancel)) } },
    )
}

