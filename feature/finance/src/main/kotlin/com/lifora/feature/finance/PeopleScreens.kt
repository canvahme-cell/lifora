package com.lifora.feature.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Search
import com.lifora.core.ui.FormSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.data.finance.DueState
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GlassIconButton
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.Person
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.label
import com.lifora.core.ui.R as UiR
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.ui.graphics.vector.ImageVector
import com.lifora.core.model.finance.PersonRole

private fun balances(dues: List<DueState>, cat: FinanceCatalog, personId: String): Pair<Long, Long> {
    val open = dues.filter { it.due.personId == personId && !it.settled }
    val rec = open.filter { it.due.direction == DueDirection.RECEIVABLE }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 }
    val pay = open.filter { it.due.direction == DueDirection.PAYABLE }.sumOf { cat.toBase(it.remainingMinor, it.due.currency) ?: 0 }
    return rec to pay
}

@Composable
private fun Avatar(name: String, size: Int = 42) {
    Box(
        Modifier.size(size.dp).background(Brush.linearGradient(listOf(Color(0xFF0EA5E9), Color(0xFF8B5CF6))), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).uppercase(), style = if (size > 50) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium, color = Color.White)
    }
}

@Composable
fun PeopleScreen(onBack: () -> Unit, onOpen: (String) -> Unit, viewModel: PeopleViewModel = hiltViewModel()) {
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val dues by viewModel.dues.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var query by rememberSaveable { mutableStateOf("") }
    var adding by rememberSaveable { mutableStateOf(false) }
    var role by rememberSaveable { mutableStateOf<String?>(null) }
    // 0 = A–Z, 1 = most owed to me, 2 = most I owe; [withDues] shows only people with open dues.
    var sort by rememberSaveable { mutableStateOf(0) }
    var withDues by rememberSaveable { mutableStateOf(false) }
    val bal = cat.people.associate { it.id to balances(dues, cat, it.id) }
    val shown = cat.people.filter {
        (query.isBlank() || it.name.contains(query, true) || it.phone.contains(query) || it.altPhone.contains(query) || it.address.contains(query, true)) &&
            (role == null || it.roles.any { r -> r.name == role }) &&
            (!withDues || bal[it.id].let { b -> b != null && (b.first > 0 || b.second > 0) })
    }.let { l ->
        when (sort) {
            1 -> l.sortedByDescending { bal[it.id]?.first ?: 0 }
            2 -> l.sortedByDescending { bal[it.id]?.second ?: 0 }
            else -> l.sortedBy { it.name.lowercase() }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.fin_people), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (cat.people.isNotEmpty()) item { LiforaTextField(query, { query = it }, stringResource(R.string.fin_people_search), leading = Icons.Outlined.Search) }
                if (cat.people.size > 1) item {
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item { androidx.compose.material3.FilterChip(withDues, { withDues = !withDues }, label = { Text(stringResource(R.string.fin_people_with_dues)) }) }
                        listOf(R.string.fin_people_sort_name, R.string.fin_people_sort_owed, R.string.fin_people_sort_owe).forEachIndexed { i, l ->
                            item { androidx.compose.material3.FilterChip(sort == i, { sort = i }, label = { Text(stringResource(l)) }) }
                        }
                    }
                }
                if (cat.people.any { it.roles.isNotEmpty() }) {
                    item {
                        com.lifora.core.ui.ChipSelector(
                            listOf(com.lifora.core.ui.ChipOption("", stringResource(R.string.fin_all))) +
                                PersonRole.entries.map { com.lifora.core.ui.ChipOption(it.name, stringResource(it.labelRes())) },
                            role ?: "",
                            { role = it.ifEmpty { null } },
                        )
                    }
                }
                item {
                    Text(
                        stringResource(R.string.fin_people_count, f.number(shown.size.toLong()), f.number(cat.people.size.toLong())) + " · " + stringResource(R.string.fin_people_explain),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                if (cat.people.isEmpty()) {
                    item { EmptyState(Icons.Outlined.People, stringResource(R.string.fin_people), stringResource(UiR.string.section_people_desc), actionLabel = stringResource(R.string.fin_add_person), onAction = { adding = true }) }
                }
                itemsIndexed(shown, key = { _, p -> p.id }) { i, p ->
                    val (rec, pay) = bal[p.id] ?: (0L to 0L)
                    GlassCard(Modifier.fillMaxWidth().reveal(i), onClick = { onOpen(p.id) }, contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(p.name)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = (p.roles.map { stringResource(it.labelRes()) } + listOf(p.relationship, p.phone)).filter { it.isNotBlank() }.joinToString(" · ")
                                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                if (rec > 0) Text("+" + f.money(rec), style = MaterialTheme.typography.titleSmall, color = ext.income)
                                if (pay > 0) Text("−" + f.money(pay), style = MaterialTheme.typography.titleSmall, color = ext.expense)
                            }
                        }
                    }
                }
            }
        }
        GradientButton(stringResource(R.string.fin_add_person), { adding = true }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    if (adding) AddPersonDialog(onSave = viewModel::addPerson, onDismiss = { adding = false })
}

@Composable
fun PersonDetailScreen(
    onBack: () -> Unit,
    onOpenDue: (String) -> Unit,
    onOpenTxn: (String) -> Unit,
    onAddDue: (personId: String) -> Unit,
    onNewDoc: (kind: String, personId: String) -> Unit = { _, _ -> },
    viewModel: PersonDetailViewModel = hiltViewModel(),
) {
    val payments by viewModel.payments.collectAsStateWithLifecycle()
    val docs by viewModel.docs.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var statement by rememberSaveable { mutableStateOf(false) }
    val cat by viewModel.catalog.collectAsStateWithLifecycle()
    val dues by viewModel.dues.collectAsStateWithLifecycle()
    val txns by viewModel.transactions.collectAsStateWithLifecycle(emptyList())
    val trashed by viewModel.trashed.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(trashed) { if (trashed) onBack() }
    val person = cat.personById[viewModel.personId]
    val now = System.currentTimeMillis()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(person?.name.orEmpty(), onBack = onBack, backDescription = stringResource(UiR.string.action_back)) {
                GlassIconButton(Icons.Outlined.Edit, stringResource(UiR.string.action_edit), { editing = true })
                GlassIconButton(Icons.Outlined.Delete, stringResource(R.string.fin_delete), { confirm = true })
            }
            if (person == null) return@Column
            val (rec, pay) = balances(dues, cat, person.id)
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    GlassCard(Modifier.fillMaxWidth().reveal(0)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(person.name, 60)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                val tags = person.roles.map { stringResource(it.labelRes()) } + listOf(person.relationship).filter { it.isNotBlank() }
                                if (tags.isNotEmpty()) Text(tags.joinToString(" · "), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                listOf(person.phone, person.altPhone).filter { it.isNotBlank() }.forEach {
                                    Text(f.digits(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (person.address.isNotBlank()) Text(person.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (person.note.isNotBlank()) Text(person.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (person.phone.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ContactButton(Icons.Outlined.Call, stringResource(R.string.fin_call)) { contact(context, "tel:${person.phone}") }
                                ContactButton(Icons.AutoMirrored.Outlined.Chat, "WhatsApp") { contact(context, "https://wa.me/${waNumber(person.phone)}") }
                                ContactButton(Icons.Outlined.Sms, stringResource(R.string.fin_sms)) { contact(context, "sms:${person.phone}") }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth()) {
                            SummaryCell(stringResource(R.string.fin_receivable), f.money(rec), ext.income, Modifier.weight(1f))
                            SummaryCell(stringResource(R.string.fin_payable), f.money(pay), ext.expense, Modifier.weight(1f))
                            SummaryCell(stringResource(R.string.fin_net), f.money(rec - pay), if (rec >= pay) ext.income else ext.expense, Modifier.weight(1f))
                        }
                    }
                }
                item {
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item { ActionTile(Icons.Outlined.PointOfSale, stringResource(R.string.fin_new_sale), listOf(Color(0xFF0EA5E9), Color(0xFF22D3EE))) { onNewDoc("SALE", person.id) } }
                        item { ActionTile(Icons.Outlined.ShoppingCart, stringResource(R.string.fin_new_purchase), listOf(Color(0xFFF59E0B), Color(0xFFF97316))) { onNewDoc("PURCHASE", person.id) } }
                        item { ActionTile(Icons.Outlined.Handshake, stringResource(R.string.fin_add_due), listOf(Color(0xFF10B981), Color(0xFF34D399))) { onAddDue(person.id) } }
                        item { ActionTile(Icons.Outlined.IosShare, stringResource(R.string.fin_statement), listOf(Color(0xFF6366F1), Color(0xFF8B5CF6))) { statement = true } }
                    }
                }
                if (docs.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.fin_sales_purchases)) }
                    items(docs.take(30), key = { "d" + it.txn.id }) { d -> TxnRow(d.txn, cat, onClick = { onOpenTxn(d.txn.id) }) }
                }
                // Open dues grouped by business, then settled ones.
                val byBusiness = dues.groupBy { it.due.businessUnitId }
                byBusiness.forEach { (bu, list) ->
                    item(key = "h$bu") {
                        Text(
                            bu?.let { cat.businessById[it]?.label() } ?: stringResource(R.string.fin_no_business),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                        )
                    }
                    items(list.sortedBy { it.settled }, key = { it.due.id }) { d -> DueCard(d, cat, now) { onOpenDue(d.due.id) } }
                }
                val other = txns.filter { it.dueId == null && it.docKind == null }
                if (other.isNotEmpty()) {
                    item { Text(stringResource(R.string.fin_tab_txns), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 6.dp)) }
                    items(other.take(50), key = { it.id }) { t -> TxnRow(t, cat, onClick = { onOpenTxn(t.id) }) }
                }
            }
        }
    }
    if (editing && person != null) PersonEditDialog(person, viewModel::save) { editing = false }
    if (statement && person != null) {
        val balanceTemplate = stringResource(R.string.fin_st_balance, "%1\$s")
        val labels = StatementLabels(
            title = stringResource(R.string.fin_statement),
            theyOwe = stringResource(R.string.fin_st_they_owe),
            youOwe = stringResource(R.string.fin_st_you_owe),
            theyPaid = stringResource(R.string.fin_st_they_paid),
            youPaid = stringResource(R.string.fin_st_you_paid),
            balanceLine = { v -> balanceTemplate.replace("%1\$s", v) },
            footer = stringResource(R.string.fin_st_footer),
        )
        val (lines, total) = statementLines(statementRows(dues, payments, labels), labels, { f.date(it) }, { m, c -> f.money(m, c) })
        com.lifora.core.ui.PickerSheet(
            title = stringResource(R.string.fin_statement),
            items = listOf(
                com.lifora.core.ui.PickItem("wa", stringResource(R.string.fin_share_whatsapp), icon = Icons.AutoMirrored.Outlined.Chat),
                com.lifora.core.ui.PickItem("img", stringResource(R.string.fin_share_image), icon = Icons.Outlined.Image),
                com.lifora.core.ui.PickItem("pdf", stringResource(R.string.fin_share_pdf), icon = Icons.Outlined.PictureAsPdf),
            ),
            selected = null,
            onPick = { how ->
                runCatching {
                    when (how) {
                        "wa" -> shareText(context, statementText(person.name, labels, lines, total), whatsApp = true)
                        "img" -> shareImage(context, person.name, labels, lines, total)
                        else -> sharePdf(context, person.name, labels, lines, total)
                    }
                }
            },
            onDismiss = { statement = false },
            searchable = false,
        )
    }
    if (confirm) ConfirmDialog(stringResource(R.string.fin_delete) + "?", stringResource(UiR.string.section_trash_desc), stringResource(R.string.fin_delete), viewModel::moveToTrash, { confirm = false })
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PersonEditDialog(person: Person, onSave: (Person) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(person.name) }
    var phone by rememberSaveable { mutableStateOf(person.phone) }
    var relation by rememberSaveable { mutableStateOf(person.relationship) }
    var note by rememberSaveable { mutableStateOf(person.note) }
    var alt by rememberSaveable { mutableStateOf(person.altPhone) }
    var address by rememberSaveable { mutableStateOf(person.address) }
    var roles by rememberSaveable { mutableStateOf(person.roles.map { it.name }) }
    FormSheet(
        onDismissRequest = onDismiss,
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        title = { Text(person.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(name, { name = it }, stringResource(R.string.fin_person_name))
                LiforaTextField(phone, { phone = it }, stringResource(R.string.fin_person_phone), keyboardType = KeyboardType.Phone)
                LiforaTextField(alt, { alt = it }, stringResource(R.string.fin_alt_phone), keyboardType = KeyboardType.Phone)
                LiforaTextField(address, { address = it }, stringResource(R.string.fin_address), singleLine = false)
                Text(stringResource(R.string.fin_roles), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PersonRole.entries.forEach { r ->
                        androidx.compose.material3.FilterChip(
                            selected = r.name in roles,
                            onClick = { roles = if (r.name in roles) roles - r.name else roles + r.name },
                            label = { Text(stringResource(r.labelRes())) },
                        )
                    }
                }
                LiforaTextField(relation, { relation = it }, stringResource(R.string.fin_relationship))
                LiforaTextField(note, { note = it }, stringResource(R.string.fin_note), singleLine = false)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    person.copy(
                        name = name, phone = phone, relationship = relation, note = note, altPhone = alt, address = address,
                        roles = roles.mapNotNull { n -> PersonRole.entries.firstOrNull { it.name == n } }.toSet(),
                    ),
                )
                onDismiss()
            }, enabled = name.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}


@Composable
private fun ContactButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    androidx.compose.material3.AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { androidx.compose.material3.Icon(icon, null, Modifier.size(18.dp)) },
    )
}

private fun contact(context: android.content.Context, uri: String) {
    runCatching {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(uri)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** WhatsApp wants the number with country code and no "+": 01712… becomes 8801712…. */
internal fun waNumber(phone: String): String {
    val d = phone.filter { it.isDigit() }
    return when {
        d.startsWith("880") -> d
        d.startsWith("0") && d.length == 11 -> "88$d"
        else -> d
    }
}

@androidx.annotation.StringRes
internal fun PersonRole.labelRes(): Int = when (this) {
    PersonRole.CUSTOMER -> R.string.role_customer
    PersonRole.SUPPLIER -> R.string.role_supplier
    PersonRole.FAMILY -> R.string.role_family
    PersonRole.FRIEND -> R.string.role_friend
    PersonRole.STAFF -> R.string.role_staff
    PersonRole.DOCTOR -> R.string.role_doctor
    PersonRole.SHOP -> R.string.role_shop
    PersonRole.OTHER -> R.string.role_other
}
