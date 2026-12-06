package com.lifora.feature.kit

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.model.records.DayHealth
import com.lifora.core.model.records.FoodData
import com.lifora.core.model.records.FoodItem
import com.lifora.core.model.records.KitTool
import com.lifora.core.model.records.LentData
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.SleepWaterData
import com.lifora.core.ui.ConfirmDialog
import com.lifora.core.ui.DateRow
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate

// ---------------- Sleep & water ----------------

@Composable
internal fun SleepWaterScreen(onBack: () -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val r = all.firstOrNull { it.status == KitTool.SLEEP_WATER.name }
    val d = r?.let { viewModel.data(it, SleepWaterData()) } ?: SleepWaterData()
    val todayDate = LocalDate.now()
    val today = d.day(todayDate)
    var sleepEdit by rememberSaveable { mutableStateOf(false) }
    fun put(nd: SleepWaterData) = scope.launch { viewModel.saveNow((r ?: KitViewModel.new(KitTool.SLEEP_WATER, "Sleep & water")).withData(SleepWaterData.serializer(), nd)) }
    val week = (6 downTo 0).map { todayDate.minusDays(it.toLong()) }.map { d.day(it) }
    ToolScaffold(stringResource(R.string.kt_sleep), onBack) {
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("💧 " + stringResource(R.string.kt_water_today), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.kt_glasses, f.number(today.glasses.toLong()), f.number(d.glassGoal.toLong())), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Text("🥛".repeat(today.glasses.coerceAtMost(12)) + "▫️".repeat((d.glassGoal - today.glasses).coerceIn(0, 12)), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    FilledTonalButton(onClick = { put(d.with(today.copy(glasses = today.glasses + 1))) }) { Text("+ " + stringResource(R.string.kt_glass)) }
                    OutlinedButton(onClick = { put(d.with(today.copy(glasses = (today.glasses - 1).coerceAtLeast(0)))) }, enabled = today.glasses > 0) { Text("−") }
                    TextButton(onClick = { put(d.copy(glassGoal = if (d.glassGoal >= 12) 6 else d.glassGoal + 1)) }) { Text(stringResource(R.string.kt_goal, f.number(d.glassGoal.toLong()))) }
                }
            }
        }
        item {
            val h = SleepWaterData.hours(today.sleptAt, today.wokeAt)
            GlassCard(Modifier.fillMaxWidth(), onClick = { sleepEdit = true }) {
                Text("😴 " + stringResource(R.string.kt_sleep_last), style = MaterialTheme.typography.titleMedium)
                Text(h?.let { stringResource(R.string.kt_hours, "%.1f".format(it)) } ?: stringResource(R.string.kt_sleep_tap), style = MaterialTheme.typography.headlineSmall,
                    color = if (h != null && h < d.sleepGoalHours - 1) LiforaThemeExtras.colors.expense else MaterialTheme.colorScheme.primary)
                if (today.sleptAt.isNotBlank()) Text(today.sleptAt + " → " + today.wokeAt, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.kt_week), style = MaterialTheme.typography.titleMedium)
                val hs = week.mapNotNull { SleepWaterData.hours(it.sleptAt, it.wokeAt) }
                StatLine(stringResource(R.string.kt_sleep_avg), if (hs.isEmpty()) "—" else stringResource(R.string.kt_hours, "%.1f".format(hs.average())))
                StatLine(stringResource(R.string.kt_water_avg), f.number(week.sumOf { it.glasses }.toLong() / 7))
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    week.forEach { w ->
                        val hrs = SleepWaterData.hours(w.sleptAt, w.wokeAt) ?: 0.0
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            androidx.compose.foundation.layout.Box(
                                Modifier.width(18.dp).height((hrs * 8).dp.coerceAtLeast(2.dp))
                                    .padding(0.dp).then(Modifier.androidxBackground(if (hrs >= d.sleepGoalHours) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)),
                            )
                            Text(LocalDate.parse(w.date).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        item { Text(stringResource(R.string.kt_sleep_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (sleepEdit) {
        var a by remember { mutableStateOf(today.sleptAt.ifBlank { "23:00" }) }
        var b by remember { mutableStateOf(today.wokeAt.ifBlank { "06:30" }) }
        AlertDialog(
            onDismissRequest = { sleepEdit = false },
            title = { Text(stringResource(R.string.kt_sleep_last)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(a, { a = it.filter { c -> c.isDigit() || c == ':' }.take(5) }, stringResource(R.string.kt_slept_at), keyboardType = KeyboardType.Number)
                    LiforaTextField(b, { b = it.filter { c -> c.isDigit() || c == ':' }.take(5) }, stringResource(R.string.kt_woke_at), keyboardType = KeyboardType.Number)
                }
            },
            confirmButton = {
                SaveButton(SleepWaterData.hours(a.padStart(5, '0'), b.padStart(5, '0')) != null) {
                    put(d.with(today.copy(sleptAt = a.padStart(5, '0'), wokeAt = b.padStart(5, '0')))); sleepEdit = false
                }
            },
            dismissButton = { CancelButton { sleepEdit = false } },
        )
    }
}

private fun Modifier.androidxBackground(c: androidx.compose.ui.graphics.Color) = this.then(
    androidx.compose.ui.Modifier.background(c, androidx.compose.foundation.shape.RoundedCornerShape(6.dp)),
)

// ---------------- Lent items ----------------

@Composable
internal fun LentScreen(onBack: () -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val list = all.filter { it.status == KitTool.LENT.name }.sortedWith(compareBy<Record> { it.doneAt != null }.thenBy { it.dueAt ?: Long.MAX_VALUE })
    var adding by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Record?>(null) }
    val today = LocalDate.now().millis()
    ToolScaffold(stringResource(R.string.kt_lent), onBack, stringResource(R.string.kt_lent_new), { adding = true }) {
        if (list.isEmpty()) item { EmptyTool("📦", stringResource(R.string.kt_lent_empty), stringResource(R.string.kt_lent_empty_msg)) }
        items(list, key = { it.id }) { r ->
            val d = viewModel.data(r, LentData())
            val back = r.doneAt != null
            val late = !back && (r.dueAt ?: Long.MAX_VALUE) < today
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.titleMedium, textDecoration = if (back) TextDecoration.LineThrough else null)
                        Text(listOfNotNull(
                            "👤 " + d.person,
                            r.startAt?.let { stringResource(R.string.kt_lent_on, f.date(it)) },
                            r.dueAt?.let { stringResource(R.string.kt_lent_by, f.date(it)) },
                        ).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        viewModel.save(r.copy(doneAt = if (back) null else System.currentTimeMillis()))
                        if (!back) viewModel.deleteTask(d.taskId)
                    }) { Text(stringResource(if (back) R.string.kt_lent_undo else R.string.kt_lent_returned)) }
                    ActionIcon(Icons.Outlined.Close, stringResource(R.string.kt_delete), { deleting = r })
                }
            }
        }
    }
    if (adding) {
        var item by remember { mutableStateOf("") }
        var person by remember { mutableStateOf("") }
        var by by remember { mutableStateOf<Long?>(LocalDate.now().plusDays(14).millis()) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.kt_lent_new)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(item, { item = it }, stringResource(R.string.kt_lent_item))
                    LiforaTextField(person, { person = it }, stringResource(R.string.kt_lent_person))
                    DateRow(stringResource(R.string.kt_lent_return_by), by, { by = it }, clearable = true)
                    Text(stringResource(R.string.kt_lent_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                SaveButton(item.isNotBlank() && person.isNotBlank()) {
                    scope.launch {
                        val task = by?.let { viewModel.reminder(ctx.getString(R.string.kt_lent_task, item.trim(), person.trim()), it.toDate()) }.orEmpty()
                        viewModel.saveNow(KitViewModel.new(KitTool.LENT, item.trim()).copy(startAt = System.currentTimeMillis(), dueAt = by)
                            .withData(LentData.serializer(), LentData(person = person.trim(), taskId = task)))
                    }
                    adding = false
                }
            },
            dismissButton = { CancelButton { adding = false } },
        )
    }
    deleting?.let { r ->
        ConfirmDialog(stringResource(R.string.kt_delete_q), r.title, stringResource(R.string.kt_delete), {
            viewModel.deleteTask(viewModel.data(r, LentData()).taskId); viewModel.delete(r)
        }, { deleting = null })
    }
}

// ---------------- Food & calories ----------------

@Composable
internal fun FoodScreen(onBack: () -> Unit, viewModel: KitViewModel = hiltViewModel()) {
    val all by viewModel.all.collectAsStateWithLifecycle()
    val f = LocalAppFormatter.current
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<FoodData?>(null) }
    var failed by remember { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    val date = LocalDate.ofEpochDay(day)
    val meals = all.filter { it.status == KitTool.FOOD.name && (it.startAt ?: it.createdAt).toDate() == date }.sortedBy { it.startAt }
    val total = meals.sumOf { viewModel.data(it, FoodData()).kcal }
    fun analyze(bytes: ByteArray?) {
        if (bytes == null) return
        busy = true; failed = false
        scope.launch {
            val r = viewModel.foodFromPhoto(bytes)
            busy = false
            if (r == null) failed = true else result = r
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp: Bitmap? ->
        bmp?.let { b -> analyze(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()) }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { u -> scope.launch { analyze(withContext(Dispatchers.IO) { scaledJpeg(ctx, u) }) } }
    }
    ToolScaffold(stringResource(R.string.kt_food), onBack, stringResource(R.string.kt_food_manual), { manual = true }) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { day -= 1 }) { Text("‹") }
                Text(f.date(date.millis()), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                TextButton(onClick = { day += 1 }, enabled = date.isBefore(LocalDate.now())) { Text("›") }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.kt_kcal_total, f.number(total.toLong())), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.kt_food_photo_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.padding(4.dp)); Text(stringResource(R.string.kt_food_reading)) }
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { runCatching { camera.launch(null) } }) {
                        androidx.compose.material3.Icon(Icons.Outlined.PhotoCamera, null); Text(" " + stringResource(R.string.kt_food_camera))
                    }
                    OutlinedButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        androidx.compose.material3.Icon(Icons.Outlined.PhotoLibrary, null); Text(" " + stringResource(R.string.kt_food_gallery))
                    }
                }
                if (failed) Text(stringResource(R.string.kt_food_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        if (meals.isEmpty()) item { EmptyTool("🍛", stringResource(R.string.kt_food_empty), stringResource(R.string.kt_food_empty_msg)) }
        items(meals, key = { it.id }) { r ->
            val d = viewModel.data(r, FoodData())
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.pattern(r.startAt ?: r.createdAt, "h:mm a") + if (d.byAi) " · " + stringResource(R.string.kt_food_ai) else "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        d.items.forEach { Text("• ${it.name} — ${f.number(it.kcal.toLong())} kcal", style = MaterialTheme.typography.bodyMedium) }
                    }
                    Text(f.number(d.kcal.toLong()), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    ActionIcon(Icons.Outlined.Close, stringResource(R.string.kt_delete), { viewModel.delete(r) })
                }
            }
        }
        item { Text(stringResource(R.string.kt_food_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    result?.let { food ->
        // Check and correct what the AI saw before it is saved.
        var rows by remember { mutableStateOf(food.items.ifEmpty { listOf(FoodItem("", 0)) }) }
        AlertDialog(
            onDismissRequest = { result = null },
            title = { Text(stringResource(R.string.kt_food_check)) },
            text = { FoodRows(rows) { rows = it } },
            confirmButton = {
                SaveButton(rows.any { it.name.isNotBlank() }) {
                    viewModel.save(KitViewModel.new(KitTool.FOOD, rows.first().name).copy(startAt = if (date == LocalDate.now()) System.currentTimeMillis() else date.atTime(13, 0).atZone(zone).toInstant().toEpochMilli())
                        .withData(FoodData.serializer(), FoodData(rows.filter { it.name.isNotBlank() }, byAi = food.byAi)))
                    result = null
                }
            },
            dismissButton = { CancelButton { result = null } },
        )
    }
    if (manual) {
        result = FoodData(listOf(FoodItem("", 0)))
        manual = false
    }
}

@Composable
private fun FoodRows(rows: List<FoodItem>, onChange: (List<FoodItem>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEachIndexed { i, it ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LiforaTextField(it.name, { v -> onChange(rows.mapIndexed { j, o -> if (j == i) o.copy(name = v) else o }) }, stringResource(R.string.kt_food_item), Modifier.weight(2f))
                LiforaTextField(if (it.kcal == 0) "" else it.kcal.toString(), { v -> onChange(rows.mapIndexed { j, o -> if (j == i) o.copy(kcal = v.filter(Char::isDigit).take(5).toIntOrNull() ?: 0) else o }) }, "kcal", Modifier.weight(1f), keyboardType = KeyboardType.Number)
                ActionIcon(Icons.Outlined.Close, stringResource(R.string.kt_delete), { onChange(rows.filterIndexed { j, _ -> j != i }) })
            }
        }
        TextButton(onClick = { onChange(rows + FoodItem("", 0)) }) { Text(stringResource(R.string.kt_food_add_row)) }
    }
}

/** The picked photo as a JPEG no larger than 1280 px, so the AI call stays small. */
private fun scaledJpeg(ctx: android.content.Context, uri: android.net.Uri): ByteArray? = runCatching {
    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    var s = 1
    while (o.outWidth / s > 1280 || o.outHeight / s > 1280) s *= 2
    val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = s })
    ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}.getOrNull()
