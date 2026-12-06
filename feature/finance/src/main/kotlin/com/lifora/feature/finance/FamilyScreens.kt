package com.lifora.feature.finance

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.EmptyState
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.common.MoneyInput
import com.lifora.core.model.finance.SharedExpense
import com.lifora.core.sync.family.FamilyException
import com.lifora.core.sync.family.FamilyRepository
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable data object FamilyBooksRoute
@Serializable data class FamilyBookRoute(val id: String)

@HiltViewModel
class FamilyViewModel @Inject constructor(val repo: FamilyRepository) : ViewModel()

/** Turns an invite into a QR picture. */
internal fun qr(text: String, size: Int = 640): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
    for (x in 0 until size) for (y in 0 until size) bmp.setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    return bmp
}

@Composable
private fun errorText(e: Throwable): String = stringResource(
    when ((e as? FamilyException)?.kind) {
        FamilyException.Kind.SIGNED_OUT -> R.string.fam_err_signed_out
        FamilyException.Kind.BAD_INVITE -> R.string.fam_err_invite
        FamilyException.Kind.NETWORK -> R.string.fam_err_network
        else -> R.string.fam_err_other
    },
)

/** The family books on this phone; make one, or join by scanning a member's QR code (or pasting the invite). */
@Composable
fun FamilyBooksScreen(onBack: () -> Unit, onOpen: (String) -> Unit, viewModel: FamilyViewModel = hiltViewModel()) {
    val books by viewModel.repo.books.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var creating by rememberSaveable { mutableStateOf(false) }
    var joining by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(stringResource(R.string.fam_title), onBack = onBack, backDescription = stringResource(R.string.cf_back), actions = {
            InfoTip(stringResource(R.string.fam_title), stringResource(R.string.fam_info))
        })
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (books.isEmpty()) item { EmptyState(Icons.Outlined.FamilyRestroom, stringResource(R.string.fam_empty_title), stringResource(R.string.fam_empty_msg)) }
            items(books, key = { it.id }) { b ->
                GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(b.id) }) {
                    Text(b.name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.fam_you_are, b.myName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            error?.let { e -> item { Text(errorText(e), color = MaterialTheme.colorScheme.error) } }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = {
                // Google's scanner: no camera permission needed; the picture never leaves the phone.
                com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(context).startScan()
                    .addOnSuccessListener { code -> code.rawValue?.let { joining = it } }
            }) { Text(stringResource(R.string.fam_scan)) }
            TextButton(onClick = { joining = "" }) { Text(stringResource(R.string.fam_paste)) }
            Box(Modifier.weight(1f))
            GradientButton(stringResource(R.string.fam_new), { creating = true }, icon = Icons.Outlined.Add)
        }
    }
    if (creating) {
        var name by remember { mutableStateOf("") }
        var me by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text(stringResource(R.string.fam_new)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(40) }, label = { Text(stringResource(R.string.fam_book_name)) }, singleLine = true)
                    OutlinedTextField(me, { me = it.take(30) }, label = { Text(stringResource(R.string.fam_my_name)) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && me.isNotBlank(), onClick = {
                    creating = false
                    scope.launch { runCatching { viewModel.repo.create(name, me) }.onFailure { error = it }.onSuccess { error = null } }
                }) { Text(stringResource(R.string.fam_make)) }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text(stringResource(R.string.rv_cancel)) } },
        )
    }
    joining?.let { start ->
        var code by remember(start) { mutableStateOf(start) }
        var me by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { joining = null },
            title = { Text(stringResource(R.string.fam_join)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(code, { code = it.trim() }, label = { Text(stringResource(R.string.fam_invite_code)) })
                    OutlinedTextField(me, { me = it.take(30) }, label = { Text(stringResource(R.string.fam_my_name)) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(enabled = code.isNotBlank() && me.isNotBlank(), onClick = {
                    joining = null
                    scope.launch { runCatching { viewModel.repo.join(code, me) }.onFailure { error = it }.onSuccess { error = null; onOpen(it.id) } }
                }) { Text(stringResource(R.string.fam_join)) }
            },
            dismissButton = { TextButton(onClick = { joining = null }) { Text(stringResource(R.string.rv_cancel)) } },
        )
    }
}

/** One book: who paid what, each member's balance, the fewest payments to settle, and the invite QR. */
@Composable
fun FamilyBookScreen(id: String, onBack: () -> Unit, viewModel: FamilyViewModel = hiltViewModel()) {
    val state by remember(id) { viewModel.repo.state(id) }.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val ext = LiforaThemeExtras.colors
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var error by remember { mutableStateOf<Throwable?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var showQr by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SharedExpense?>(null) }
    var forgetting by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var newItem by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(id) { runCatching { viewModel.repo.refresh(id) }.onFailure { error = it } }
    val s = state ?: return
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(s.book.name, onBack = onBack, backDescription = stringResource(R.string.cf_back), actions = {
            ActionIcon(Icons.Outlined.Refresh, stringResource(R.string.fam_refresh), { scope.launch { runCatching { viewModel.repo.refresh(id) }.onFailure { error = it }.onSuccess { error = null } } })
            ActionIcon(Icons.Outlined.QrCode2, stringResource(R.string.fam_invite), { showQr = true })
        })
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            error?.let { e -> item { Text(errorText(e), color = MaterialTheme.colorScheme.error) } }
            if (s.pending > 0) item { Text(stringResource(R.string.fam_pending, s.pending), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item {
                com.lifora.core.ui.SegmentedTabs(
                    listOf(stringResource(R.string.fam_tab_money), stringResource(R.string.fam_tab_shop) + if (s.shopping.any { !it.checked }) " (" + f.number(s.shopping.count { !it.checked }.toLong()) + ")" else ""),
                    tab, { tab = it },
                )
            }
            if (tab == 1) {
                item {
                    com.lifora.core.ui.LiforaTextField(newItem, { newItem = it }, stringResource(R.string.fam_shop_add), trailing = {
                        TextButton(enabled = newItem.isNotBlank(), onClick = {
                            val n = newItem; newItem = ""
                            scope.launch { viewModel.repo.saveShop(id, com.lifora.core.sync.family.ShopItem("", n, s.book.myName, false, System.currentTimeMillis())) }
                        }) { Text("+") }
                    })
                }
                if (s.shopping.isEmpty()) item { Text(stringResource(R.string.fam_shop_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(s.shopping, key = { "s" + it.id }) { it2 ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(it2.checked, { c -> scope.launch { viewModel.repo.saveShop(id, it2.copy(checked = c)) } })
                            Column(Modifier.weight(1f)) {
                                Text(it2.name, style = MaterialTheme.typography.bodyLarge, textDecoration = if (it2.checked) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                                Text(stringResource(R.string.fam_shop_by, it2.addedBy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            ActionIcon(Icons.Outlined.Delete, stringResource(R.string.fam_delete), { scope.launch { viewModel.repo.saveShop(id, it2, deleted = true) } })
                        }
                    }
                }
                item { Text(stringResource(R.string.fam_shop_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (tab == 0) item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.fam_balances), style = MaterialTheme.typography.titleSmall)
                    s.balances.forEach { (m, v) ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(m, Modifier.weight(1f))
                            Text((if (v >= 0) "+" else "−") + f.money(kotlin.math.abs(v)), color = if (v >= 0) ext.income else ext.expense)
                        }
                    }
                    if (s.transfers.isNotEmpty()) {
                        Text(stringResource(R.string.fam_settle), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                        s.transfers.forEach { t -> Text(stringResource(R.string.fam_pays, t.from, t.to, f.money(t.amountMinor)), style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
            if (tab == 0) items(s.entries, key = { it.id }) { e ->
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.note.ifBlank { "—" }, style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.fam_paid_by, e.paidBy) + " · " + f.date(e.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(f.money(e.amountMinor), style = MaterialTheme.typography.titleSmall)
                        ActionIcon(Icons.Outlined.Delete, stringResource(R.string.fam_delete), { deleting = e })
                    }
                }
            }
            item { TextButton(onClick = { forgetting = true }) { Text(stringResource(R.string.fam_forget), color = MaterialTheme.colorScheme.error) } }
        }
        if (tab == 0) Box(Modifier.fillMaxWidth().padding(16.dp)) {
            GradientButton(stringResource(R.string.fam_add), { adding = true }, icon = Icons.Outlined.Add, modifier = Modifier.fillMaxWidth())
        }
    }
    if (adding) {
        var amount by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var payer by remember { mutableStateOf(s.book.myName) }
        // Who shares it, and optionally how much each (otherwise even).
        var among by remember { mutableStateOf(s.members.toSet()) }
        var custom by remember { mutableStateOf(false) }
        var parts by remember { mutableStateOf(mapOf<String, String>()) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.fam_add)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(amount, { amount = MoneyInput.sanitize(it) }, label = { Text(stringResource(R.string.fam_amount)) }, singleLine = true)
                    OutlinedTextField(note, { note = it.take(80) }, label = { Text(stringResource(R.string.fam_note)) }, singleLine = true)
                    Text(stringResource(R.string.fam_who_paid), style = MaterialTheme.typography.labelLarge)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        s.members.forEach { m -> FilterChip(payer == m, { payer = m }, label = { Text(m) }) }
                    }
                    Text(stringResource(R.string.fam_shared_by), style = MaterialTheme.typography.labelLarge)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        s.members.forEach { m -> FilterChip(m in among, { among = if (m in among) among - m else among + m }, label = { Text(m) }) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.fam_custom_split), Modifier.weight(1f))
                        androidx.compose.material3.Switch(custom, { custom = it })
                    }
                    if (custom) {
                        among.forEach { m ->
                            OutlinedTextField(parts[m].orEmpty(), { v -> parts = parts + (m to MoneyInput.sanitize(v)) }, label = { Text(m) }, singleLine = true)
                        }
                        val total = MoneyInput.toMinor(amount) ?: 0
                        val sum = among.sumOf { MoneyInput.toMinor(parts[it].orEmpty()) ?: 0 }
                        if (total > 0 && sum != total) Text(stringResource(R.string.fam_split_left, f.money(total - sum)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    } else {
                        Text(stringResource(R.string.fam_split_even), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = (MoneyInput.toMinor(amount) ?: 0) > 0 && among.isNotEmpty(), onClick = {
                    adding = false
                    val shares = if (custom) among.associateWith { MoneyInput.toMinor(parts[it].orEmpty()) ?: 0 }.filterValues { it > 0 } else emptyMap()
                    val who = if (among.size == s.members.size) emptyList() else among.toList()
                    scope.launch { viewModel.repo.save(id, SharedExpense("", payer, MoneyInput.toMinor(amount)!!, note, System.currentTimeMillis(), who, shares = shares)) }
                }) { Text(stringResource(R.string.rv_save)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.rv_cancel)) } },
        )
    }
    if (showQr) {
        val invite = remember(id) { viewModel.repo.invite(id).orEmpty() }
        val bmp = remember(invite) { qr(invite).asImageBitmap() }
        AlertDialog(
            onDismissRequest = { showQr = false },
            title = { Text(stringResource(R.string.fam_invite)) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.background(Color.White).padding(8.dp)) { Image(bmp, stringResource(R.string.fam_invite), Modifier.size(240.dp)) }
                    Text(stringResource(R.string.fam_invite_hint), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, invite), null)) }
                }) { Text(stringResource(R.string.fam_share_code)) }
            },
            dismissButton = { TextButton(onClick = { showQr = false }) { Text(stringResource(R.string.fam_close)) } },
        )
    }
    deleting?.let { e ->
        ConfirmDialog(stringResource(R.string.fam_delete_q), e.note + " · " + f.money(e.amountMinor), stringResource(R.string.fam_delete), { scope.launch { viewModel.repo.delete(id, e) } }, { deleting = null })
    }
    if (forgetting) {
        ConfirmDialog(stringResource(R.string.fam_forget_q), stringResource(R.string.fam_forget_msg), stringResource(R.string.fam_forget), { scope.launch { viewModel.repo.forget(id); onBack() } }, { forgetting = false })
    }
}
