package com.lifora.feature.life

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.lifora.core.data.notify.EmergencyCard
import com.lifora.core.data.notify.EmergencyInfo
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.InfoTip
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.model.records.HealthData
import com.lifora.core.model.records.RecordKind
import com.lifora.core.ui.LiforaTextField
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable data object EmergencyRoute

@HiltViewModel
class EmergencyViewModel @Inject constructor(records: RecordRepository) : ViewModel() {
    /** Medicines with reminders, to fill the card in one tap. */
    val currentMedicines: StateFlow<String> = records.observeKind(RecordKind.HEALTH).map { l ->
        l.flatMap { r -> runCatching { r.typed<HealthData>().medicines }.getOrDefault(emptyList()) }
            .filter { it.remind && it.name.isNotBlank() }.map { listOf(it.name, it.dose).filter { s -> s.isNotBlank() }.joinToString(" ") }.distinct().joinToString(", ")
    }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
}

/** Blood group, allergies, conditions, medicines and who to call — optionally readable on the lock screen. */
@Composable
fun EmergencyScreen(onBack: () -> Unit, viewModel: EmergencyViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val meds by viewModel.currentMedicines.collectAsStateWithLifecycle()
    var info by remember { mutableStateOf(EmergencyCard.load(context)) }
    var saved by remember { mutableStateOf(false) }
    fun set(i: EmergencyInfo) { info = i; saved = false }
    Column(Modifier.fillMaxSize().imePadding()) {
        LiforaTopBar(stringResource(R.string.em_screen), onBack = onBack, backDescription = stringResource(R.string.idea_back), actions = {
            InfoTip(stringResource(R.string.em_screen), stringResource(R.string.em_info))
        })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LiforaTextField(info.name, { set(info.copy(name = it)) }, stringResource(R.string.em_name))
            LiforaTextField(info.bloodGroup, { set(info.copy(bloodGroup = it.take(5))) }, stringResource(R.string.em_blood_label))
            LiforaTextField(info.allergies, { set(info.copy(allergies = it)) }, stringResource(R.string.em_allergies_label))
            LiforaTextField(info.conditions, { set(info.copy(conditions = it)) }, stringResource(R.string.em_conditions_label))
            LiforaTextField(info.medicines, { set(info.copy(medicines = it)) }, stringResource(R.string.em_medicines_label))
            if (meds.isNotBlank() && info.medicines != meds) TextButton(onClick = { set(info.copy(medicines = meds)) }) { Text(stringResource(R.string.em_fill_meds)) }
            Text(stringResource(R.string.em_contacts), style = MaterialTheme.typography.titleSmall)
            (0 until 3).forEach { i ->
                val c = info.contacts.getOrNull(i) ?: ("" to "")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiforaTextField(c.first, { v -> set(info.copy(contacts = edit(info.contacts, i, v to c.second))) }, stringResource(R.string.em_contact_name), Modifier.weight(1f))
                    LiforaTextField(c.second, { v -> set(info.copy(contacts = edit(info.contacts, i, c.first to v))) }, stringResource(R.string.em_contact_phone), Modifier.weight(1f))
                }
            }
            LiforaTextField(info.note, { set(info.copy(note = it)) }, stringResource(R.string.em_note), singleLine = false)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.em_lock), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.em_lock_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(info.onLockScreen, { set(info.copy(onLockScreen = it)) })
            }
            if (saved) Text(stringResource(R.string.em_saved), color = MaterialTheme.colorScheme.primary)
        }
        GradientButton(stringResource(R.string.em_save), { EmergencyCard.save(context, info); saved = true }, modifier = Modifier.fillMaxWidth().padding(16.dp))
    }
}

private fun edit(l: List<Pair<String, String>>, i: Int, v: Pair<String, String>): List<Pair<String, String>> =
    (0 until 3).map { j -> if (j == i) v else l.getOrNull(j) ?: ("" to "") }
