package com.lifora.feature.secrets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.ActionIcon
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.secrets.VaultPlacer
import com.lifora.core.model.secrets.VaultSpot
import com.lifora.core.ui.GlassSelect
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.PasteSecretButton
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.secretFieldLabel
import com.lifora.core.ui.R as UiR

/**
 * Logins on their way into the unlocked Vault: for each one its place (a project and a section in it, found by the phone
 * and free to change), its values, and what they replace. Nothing is saved before the button is tapped.
 */
@Composable
fun VaultIntakeScreen(onBack: () -> Unit, onSaved: (String?) -> Unit, viewModel: VaultIntakeViewModel = hiltViewModel()) {
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    LaunchedEffect(saved) { saved?.let { onSaved(it.ifEmpty { null }) } }
    val list = cards ?: return
    // Nothing is staged any more (the screen was made again after the app was closed).
    LaunchedEffect(list.isEmpty()) { if (list.isEmpty()) onBack() }
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(title = stringResource(R.string.vi_title), onBack = onBack, backDescription = stringResource(UiR.string.action_back))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.vi_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            list.forEachIndexed { i, c -> IntakeCardView(i, c, viewModel) }
            Spacer(Modifier.height(4.dp))
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
            GradientButton(
                stringResource(R.string.vi_save), viewModel::save, icon = Icons.Outlined.Lock, modifier = Modifier.fillMaxWidth(),
                enabled = list.isNotEmpty() && list.all { it.ready },
            )
        }
    }
}

@Composable
private fun IntakeCardView(i: Int, c: IntakeCard, vm: VaultIntakeViewModel) {
    val d = c.intake.draft
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val target = c.placed.item
    val section = c.placed.sectionId?.let { id -> target.sections.firstOrNull { it.id == id } }
    val newSection = section != null && c.before?.sections?.any { it.id == section.id } != true
    GlassCard(Modifier.fillMaxWidth(), strong = true) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GradientIcon(target.templateEnum.icon(), target.templateEnum.colors(), size = 40.dp, iconSize = 20.dp, shape = RoundedCornerShape(12.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(listOfNotNull(target.title, section?.let { s -> s.title.ifBlank { s.templateEnum.label() } }).joinToString(" › "), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        stringResource(
                            when {
                                c.before == null && section != null -> R.string.vi_new_project
                                c.before == null -> R.string.vi_new_entry
                                newSection -> R.string.vi_new_section
                                else -> R.string.vi_update
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    )
                }
                ActionIcon(Icons.Outlined.Close, stringResource(R.string.vi_remove), { vm.remove(i) })
            }
            if (c.askEntry || c.askPart) Text(stringResource(R.string.vi_ask), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            val fresh = stringResource(R.string.vi_new)
            GlassSelect(
                label = stringResource(R.string.vi_where),
                items = listOf(PickItem<String?>(null, fresh, icon = Icons.Outlined.Add)) + c.entries.map { PickItem<String?>(it.id, it.title, it.templateEnum.label(), it.templateEnum.icon(), it.templateEnum.colors()) },
                // Not picked yet: the user has to say which.
                selected = if (c.askEntry) "" else c.spot.item, onSelect = { vm.chooseEntry(i, it) }, icon = Icons.Outlined.Folder, placeholder = stringResource(R.string.vi_choose),
            )
            if (c.before == null) LiforaTextField(d.project.ifBlank { d.title }, { vm.setProject(i, it) }, stringResource(if (d.project.isBlank()) R.string.sec_title_label else R.string.vi_project_name))
            if (section != null || c.before?.sections?.isNotEmpty() == true) {
                val own = stringResource(R.string.vi_own)
                val another = stringResource(R.string.vi_section_new)
                GlassSelect(
                    label = stringResource(R.string.vi_section),
                    items = listOf(PickItem<VaultSpot.Part>(VaultSpot.Part.New, another, icon = Icons.Outlined.Add), PickItem<VaultSpot.Part>(VaultSpot.Part.Own, own)) +
                        c.before?.sections.orEmpty().map { s -> PickItem<VaultSpot.Part>(VaultSpot.Part.Existing(s.id), s.title.ifBlank { s.templateEnum.label() }, s.templateEnum.label()) },
                    selected = c.spot.part.takeIf { !c.askPart }, placeholder = stringResource(R.string.vi_choose), onSelect = { vm.choosePart(i, it) }, icon = Icons.Outlined.Layers,
                )
            }
            if (newSection) LiforaTextField(d.title, { vm.setTitle(i, it) }, stringResource(R.string.vi_section_name))
            d.fields.forEachIndexed { n, f ->
                val label = secretFieldLabel(f.label)
                val before = c.placed.changes.firstOrNull { it.index == n }?.before
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (f.type.hidden) {
                        SecretTextField(f.value, { vm.setValue(i, n, it) }, label, singleLine = f.type != FieldType.SECRET, startVisible = f.value.isNotEmpty())
                        if (f.value.isEmpty()) PasteSecretButton { vm.setValue(i, n, it) }
                    } else LiforaTextField(f.value, { vm.setValue(i, n, it) }, label)
                    if (before != null) {
                        val keep = n in c.intake.keep
                        Text(
                            stringResource(R.string.vi_before, before), style = MaterialTheme.typography.bodySmall, color = soft, fontFamily = if (f.type.hidden) FontFamily.Monospace else null,
                            textDecoration = if (keep) null else TextDecoration.LineThrough, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!keep, { vm.keepOld(i, n, false) }, label = { Text(stringResource(R.string.vi_use_new)) })
                            FilterChip(keep, { vm.keepOld(i, n, true) }, label = { Text(stringResource(R.string.vi_keep_old)) })
                        }
                    }
                }
            }
            if (d.note.isNotBlank()) Text(stringResource(R.string.sec_notes) + ": " + d.note, style = MaterialTheme.typography.bodyMedium, color = soft)
        }
    }
}
