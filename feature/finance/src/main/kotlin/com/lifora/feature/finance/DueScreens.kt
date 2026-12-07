package com.lifora.feature.finance

import com.lifora.core.designsystem.component.ActionIcon

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientBar
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientCard
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.component.animatedLong
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.Currencies
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.FinanceMath
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.ChipSelector
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.PickerRow
import com.lifora.core.ui.PickerSheet
import com.lifora.core.ui.SegmentedTabs
import com.lifora.core.ui.label
import com.lifora.core.ui.R as UiR

@Composable
fun DueEditorScreen(onBack: () -> Unit, onSaved: (String) -> Unit, viewModel: DueEditorViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val ext = LiforaThemeExtras.colors
    var pickPerson by rememberSaveable { mutableStateOf(false) }
    var addPerson by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(form.savedId) { form.savedId?.let(onSaved) }
    val receivable = form.direction == DueDirection.RECEIVABLE
    val context = androidx.compose.ui.platform.LocalContext.current
    val notifyPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    val save = {
        if (form.dueAt != null && android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notifyPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.save()
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(
            title = stringResource(if (form.id.isEmpty()) R.string.fin_new_due else R.string.fin_edit_due),
            onBack = onBack,
            backDescription = stringResource(UiR.string.action_back),
        )
        if (!form.loaded) return@Column
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SegmentedTabs(
                listOf(stringResource(R.string.fin_dir_receivable), stringResource(R.string.fin_dir_payable)),
                if (receivable) 0 else 1,
                { i -> viewModel.update { it.copy(direction = if (i == 0) DueDirection.RECEIVABLE else DueDirection.PAYABLE) } },
            )
            PickerRow(
                stringResource(R.string.fin_person),
                form.personId?.let { cat.personById[it]?.name }
                    ?: form.newPersonName.takeIf { it.isNotBlank() }?.let { stringResource(R.string.fin_new_person, it) }
                    ?: stringResource(R.string.fin_err_person),
                Icons.Outlined.Person,
                onClick = { if (cat.people.isEmpty()) addPerson = true else pickPerson = true },
            )
            if (form.errorPerson) ErrorText(stringResource(R.string.fin_err_person))
            GlassCard(Modifier.fillMaxWidth()) {
                AmountField(
                    form.amount,
                    { v -> viewModel.update { it.copy(amount = v) } },
                    Currencies.byCode(form.currency).symbol,
                    color = if (receivable) ext.income else ext.expense,
                )
                if (form.errorAmount) ErrorText(stringResource(R.string.fin_err_amount))
            }
            Label(stringResource(R.string.fin_business))
            ChipSelector(businessChips(cat, form.businessUnitId), form.businessUnitId, { id -> viewModel.update { it.copy(businessUnitId = id) } })
            LiforaTextField(form.reason, { v -> viewModel.update { it.copy(reason = v) } }, stringResource(R.string.fin_reason))
            DateRow(stringResource(R.string.fin_given_date), form.givenAt, { v -> v?.let { m -> viewModel.update { it.copy(givenAt = m) } } })
            DateRow(stringResource(R.string.fin_due_date), form.dueAt, { v -> viewModel.update { it.copy(dueAt = v) } }, clearable = true)
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.fin_money_moved), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.fin_money_moved_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(form.moneyMoved, { v -> viewModel.update { it.copy(moneyMoved = v) } })
                }
                if (form.moneyMoved) {
                    Spacer(Modifier.height(8.dp))
                    ChipSelector(accountChips(cat, form.accountId), form.accountId, viewModel::setAccount)
                }
            }
            DueItemsCard(form.loaded, form.note, onChange = { note, total ->
                viewModel.update { it.copy(note = note, amount = total.ifEmpty { it.amount }, moneyMoved = if (total.isNotEmpty() && it.id.isEmpty()) false else it.moneyMoved) }
            })
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(stringResource(R.string.fin_save), onClick = save, modifier = Modifier.fillMaxWidth())
        }
    }
    if (pickPerson) {
        PickerSheet(
            title = stringResource(R.string.fin_person),
            items = personItems(cat),
            selected = form.personId,
            onPick = { id -> viewModel.update { it.copy(personId = id, newPersonName = "") } },
            onDismiss = { pickPerson = false },
            onAdd = {
                pickPerson = false
                addPerson = true
            },
            addLabel = stringResource(R.string.fin_add_person),
        )
    }
    if (addPerson) AddPersonDialog(onSave = viewModel::addPerson, onDismiss = { addPerson = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DueDetailScreen(onBack: () -> Unit, onEdit: (String) -> Unit, viewModel: DueDetailViewModel = hiltViewModel()) {
    val due by viewModel.due.collectAsStateWithLifecycle()
    val payments by viewModel.payments.collectAsStateWithLifecycle()
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val trashed by viewModel.trashed.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var paySheet by rememberSaveable { mutableStateOf(false) }
    var confirmTrash by rememberSaveable { mutableStateOf(false) }
    var deletePayment by rememberSaveable { mutableStateOf<String?>(null) }
    var editPayment by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(trashed) { if (trashed) onBack() }

    val d = due
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(
                title = d?.let { cat.personById[it.personId]?.name } ?: "",
                onBack = onBack,
                backDescription = stringResource(UiR.string.action_back),
            ) {
                if (d != null) {
                    GlassIconButton(Icons.Outlined.Edit, stringResource(UiR.string.action_edit), { onEdit(d.id) })
                    GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.fin_delete), { confirmTrash = true })
                }
            }
            if (d == null) return@Column
            val receivable = d.direction == DueDirection.RECEIVABLE
            val paid = FinanceMath.paid(payments)
            val remaining = FinanceMath.remaining(d, payments)
            val over = FinanceMath.overpaid(d, payments)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "hero") {
                    GradientCard(
                        Modifier.fillMaxWidth().reveal(0),
                        colors = if (receivable) listOf(Color(0xFF10B981), Color(0xFF06B6D4), Color(0xFF818CF8)) else listOf(Color(0xFFF43F5E), Color(0xFFF97316), Color(0xFFF59E0B)),
                    ) {
                        Column {
                            Text(
                                stringResource(if (receivable) R.string.fin_dir_receivable else R.string.fin_dir_payable) +
                                    (d.businessUnitId?.let { cat.businessById[it] }?.let { " · " + it.label() } ?: ""),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.9f),
                            )
                            Text(stringResource(R.string.fin_remaining), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                            Text(f.money(animatedLong(remaining), d.currency), style = MaterialTheme.typography.displaySmall, color = Color.White)
                            Spacer(Modifier.height(10.dp))
                            Box(Modifier.fillMaxWidth().height(8.dp).background(Color.White.copy(alpha = 0.25f), CircleShape)) {
                                Box(Modifier.fillMaxWidth(FinanceMath.progress(d, payments)).height(8.dp).background(Color.White, CircleShape))
                            }
                            Spacer(Modifier.height(10.dp))
                            Row {
                                Text("${stringResource(R.string.fin_principal)}: ${f.money(d.principalMinor, d.currency)}", color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text("${stringResource(R.string.fin_paid)}: ${f.money(paid, d.currency)}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                if (receivable && remaining > 0) item(key = "nudge") {
                    // A polite reminder, ready to send: WhatsApp when the person has a phone, else any app.
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val person = cat.personById[d.personId]
                    val msg = if (d.dueAt != null) stringResource(R.string.due_nudge_msg_date, person?.name.orEmpty(), f.money(remaining, d.currency), d.reason.ifBlank { "-" }, f.date(d.dueAt!!))
                        else stringResource(R.string.due_nudge_msg, person?.name.orEmpty(), f.money(remaining, d.currency), d.reason.ifBlank { "-" })
                    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                        Text("🤝 " + stringResource(R.string.due_nudge), style = MaterialTheme.typography.titleSmall)
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val phone = person?.phone.orEmpty()
                            if (phone.isNotBlank()) {
                                TextButton(onClick = { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/" + waNumber(phone) + "?text=" + android.net.Uri.encode(msg)))) } }) { Text("WhatsApp") }
                                TextButton(onClick = { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + phone)).putExtra("sms_body", msg)) } }) { Text("SMS") }
                            }
                            TextButton(onClick = { runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, msg), null)) } }) { Text(stringResource(R.string.due_nudge_share)) }
                        }
                    }
                }
                item(key = "info") {
                    GlassCard(Modifier.fillMaxWidth().reveal(1)) {
                        val now = System.currentTimeMillis()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                d.dueAt?.let { stringResource(R.string.fin_due_on, f.date(it)) } ?: stringResource(R.string.fin_no_due_date),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            when {
                                remaining == 0L -> Pill(stringResource(R.string.fin_settled), container = ext.incomeContainer, content = ext.income)
                                FinanceMath.isOverdue(d, payments, now) -> Pill(stringResource(R.string.fin_overdue), container = ext.expenseContainer, content = ext.expense)
                            }
                        }
                        Text(f.date(d.givenAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (d.reason.isNotBlank()) Text(d.reason, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
                        if (d.note.isNotBlank()) Text(d.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (over > 0) Text(stringResource(R.string.fin_overpaid, f.money(over, d.currency)), color = ext.expense, style = MaterialTheme.typography.bodyMedium)
                        d.accountId?.let { cat.accountById[it] }?.let {
                            Text("${stringResource(R.string.fin_account)}: ${it.label()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item(key = "ph") { Text(stringResource(R.string.fin_payments), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) }
                if (payments.isEmpty()) {
                    item(key = "none") { Text(stringResource(R.string.fin_no_payments), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp)) }
                }
                items(payments, key = { it.id }) { p ->
                    GlassCard(Modifier.fillMaxWidth().animateItem(), onClick = { editPayment = p.id }, contentPadding = PaddingValues(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(f.money(p.amountMinor, d.currency), style = MaterialTheme.typography.titleMedium, color = if (receivable) ext.income else ext.expense)
                                val sub = listOfNotNull(f.date(p.paidAt), p.accountId?.let { cat.accountById[it]?.label() }, p.note.takeIf { it.isNotBlank() }).joinToString(" · ")
                                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            ActionIcon(Icons.Outlined.DeleteOutline, stringResource(R.string.fin_delete), { deletePayment = p.id })
                        }
                    }
                }
            }
        }
        if (d != null) {
            GradientButton(
                stringResource(R.string.fin_add_payment),
                onClick = { paySheet = true },
                icon = Icons.Filled.Add,
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp),
            )
        }
    }

    if (paySheet && d != null) {
        PaymentSheet(viewModel, d.currency, FinanceMath.remaining(d, payments), d.accountId, onDismiss = { paySheet = false })
    }
    editPayment?.let { pid ->
        val p = payments.firstOrNull { it.id == pid }
        if (p != null && d != null) PaymentSheet(viewModel, d.currency, 0, d.accountId, onDismiss = { editPayment = null }, editing = p)
    }
    if (confirmTrash) {
        ConfirmDialog(stringResource(R.string.fin_delete_due), stringResource(R.string.fin_delete_due_msg), stringResource(R.string.fin_delete), viewModel::moveToTrash, { confirmTrash = false })
    }
    deletePayment?.let { id ->
        ConfirmDialog(stringResource(R.string.fin_delete_payment), stringResource(R.string.fin_delete_payment_msg), stringResource(R.string.fin_delete), { viewModel.deletePayment(id) }, { deletePayment = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaymentSheet(
    vm: DueDetailViewModel,
    currency: String,
    remaining: Long,
    defaultAccount: String?,
    onDismiss: () -> Unit,
    editing: com.lifora.core.model.finance.DuePayment? = null,
) {
    val cat by vm.catalog.collectAsStateWithLifecycle()
    val digits = Currencies.byCode(currency).minorDigits
    var amount by rememberSaveable {
        mutableStateOf(
            editing?.let { com.lifora.core.common.MoneyInput.fromMinor(it.amountMinor, digits) }
                ?: if (remaining > 0) com.lifora.core.common.MoneyInput.fromMinor(remaining, digits) else "",
        )
    }
    var date by rememberSaveable { mutableStateOf(editing?.paidAt ?: System.currentTimeMillis()) }
    var record by rememberSaveable { mutableStateOf(editing?.let { it.accountId != null } ?: true) }
    var account by rememberSaveable { mutableStateOf(editing?.accountId ?: defaultAccount ?: cat.accounts.firstOrNull { !it.account.archived }?.account?.id) }
    var note by rememberSaveable { mutableStateOf(editing?.note.orEmpty()) }
    var error by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 18.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(if (editing == null) R.string.fin_add_payment else R.string.fin_edit_payment), style = MaterialTheme.typography.headlineSmall)
            AmountField(amount, { amount = it; error = false }, Currencies.byCode(currency).symbol)
            if (error) ErrorText(stringResource(R.string.fin_err_amount))
            DateRow(stringResource(R.string.fin_date), date, { v -> v?.let { date = it } })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fin_record_in_account), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(record, { record = it })
            }
            if (record) ChipSelector(accountChips(cat, account), account, { account = it })
            LiforaTextField(note, { note = it }, stringResource(R.string.fin_note))
            GradientButton(
                stringResource(R.string.fin_save),
                onClick = {
                    val ok = if (editing == null) {
                        vm.addPayment(amount, date, if (record) account else null, note)
                    } else {
                        vm.updatePayment(editing.id, amount, date, if (record) account else null, note)
                    }
                    if (ok) onDismiss() else error = true
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.size(12.dp))
        }
    }
}


/**
 * Goods taken on credit: name × qty @ price rows whose sum becomes the due amount, plus the free note.
 * Both are kept in the due's note (see DueItems).
 */
@Composable
private fun DueItemsCard(loaded: Boolean, note: String, onChange: (String, String) -> Unit) {
    val start = androidx.compose.runtime.remember(loaded) { com.lifora.core.model.finance.DueItems.parse(note) }
    val items = androidx.compose.runtime.remember(loaded) { androidx.compose.runtime.mutableStateListOf(*start.first.toTypedArray()) }
    var rest by androidx.compose.runtime.remember(loaded) { mutableStateOf(start.second) }
    fun push() = onChange(com.lifora.core.model.finance.DueItems.compose(items, rest), com.lifora.core.model.finance.DueItems.sum(items))
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.due_items_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            com.lifora.core.designsystem.component.InfoTip(stringResource(R.string.due_items_title), stringResource(R.string.due_items_info))
        }
        items.forEachIndexed { i, it ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LiforaTextField(it.name, { v -> items[i] = items[i].copy(name = v); push() }, stringResource(R.string.due_item_name), Modifier.weight(2f))
                LiforaTextField(it.qty, { v -> items[i] = items[i].copy(qty = com.lifora.core.common.MoneyInput.sanitize(v)); push() }, stringResource(R.string.due_item_qty), Modifier.weight(1f), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                LiforaTextField(it.price, { v -> items[i] = items[i].copy(price = com.lifora.core.common.MoneyInput.sanitize(v)); push() }, stringResource(R.string.due_item_price), Modifier.weight(1.3f), keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                com.lifora.core.designsystem.component.ActionIcon(androidx.compose.material.icons.Icons.Outlined.Close, stringResource(R.string.due_item_remove), { items.removeAt(i); push() })
            }
        }
        if (items.isNotEmpty()) {
            val total = com.lifora.core.model.finance.DueItems.sum(items)
            if (total.isNotEmpty()) Text(stringResource(R.string.due_items_total, total), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        androidx.compose.material3.TextButton(onClick = { items.add(com.lifora.core.model.finance.DueItem("")) }) { Text(stringResource(R.string.due_item_add)) }
    }
    LiforaTextField(rest, { v -> rest = v; push() }, stringResource(R.string.fin_note), singleLine = false)
}
