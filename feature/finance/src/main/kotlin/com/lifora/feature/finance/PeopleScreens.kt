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
    val shown = cat.people.filter { query.isBlank() || it.name.contains(query, true) || it.phone.contains(query) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            LiforaTopBar(stringResource(R.string.fin_people), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (cat.people.size > 5) item { LiforaTextField(query, { query = it }, stringResource(UiR.string.form_search), leading = Icons.Outlined.Search) }
                if (cat.people.isEmpty()) {
                    item { EmptyState(Icons.Outlined.People, stringResource(R.string.fin_people), stringResource(UiR.string.section_people_desc), actionLabel = stringResource(R.string.fin_add_person), onAction = { adding = true }) }
                }
                itemsIndexed(shown, key = { _, p -> p.id }) { i, p ->
                    val (rec, pay) = balances(dues, cat, p.id)
                    GlassCard(Modifier.fillMaxWidth().reveal(i), onClick = { onOpen(p.id) }, contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(p.name)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = listOf(p.relationship, p.phone).filter { it.isNotBlank() }.joinToString(" · ")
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
    viewModel: PersonDetailViewModel = hiltViewModel(),
) {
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
                                if (person.relationship.isNotBlank()) Text(person.relationship, style = MaterialTheme.typography.bodyMedium)
                                if (person.phone.isNotBlank()) Text(f.digits(person.phone), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (person.note.isNotBlank()) Text(person.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                val other = txns.filter { it.dueId == null }
                if (other.isNotEmpty()) {
                    item { Text(stringResource(R.string.fin_tab_txns), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 6.dp)) }
                    items(other.take(50), key = { it.id }) { t -> TxnRow(t, cat, onClick = { onOpenTxn(t.id) }) }
                }
            }
        }
        GradientButton(stringResource(R.string.fin_add_due), { onAddDue(viewModel.personId) }, icon = Icons.Filled.Add, modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp))
    }
    if (editing && person != null) PersonEditDialog(person, viewModel::save) { editing = false }
    if (confirm) ConfirmDialog(stringResource(R.string.fin_delete) + "?", stringResource(UiR.string.section_trash_desc), stringResource(R.string.fin_delete), viewModel::moveToTrash, { confirm = false })
}

@Composable
private fun PersonEditDialog(person: Person, onSave: (Person) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(person.name) }
    var phone by rememberSaveable { mutableStateOf(person.phone) }
    var relation by rememberSaveable { mutableStateOf(person.relationship) }
    var note by rememberSaveable { mutableStateOf(person.note) }
    FormSheet(
        onDismissRequest = onDismiss,
        containerColor = LiforaThemeExtras.colors.glassFillStrong,
        title = { Text(person.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiforaTextField(name, { name = it }, stringResource(R.string.fin_person_name))
                LiforaTextField(phone, { phone = it }, stringResource(R.string.fin_person_phone), keyboardType = KeyboardType.Phone)
                LiforaTextField(relation, { relation = it }, stringResource(R.string.fin_relationship))
                LiforaTextField(note, { note = it }, stringResource(R.string.fin_note), singleLine = false)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(person.copy(name = name, phone = phone, relationship = relation, note = note))
                onDismiss()
            }, enabled = name.isNotBlank()) { Text(stringResource(UiR.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(UiR.string.action_cancel)) } },
    )
}
