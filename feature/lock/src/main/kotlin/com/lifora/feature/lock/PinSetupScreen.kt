package com.lifora.feature.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.PinDots
import com.lifora.core.designsystem.component.PinPad
import com.lifora.core.security.PinHasher
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.R as UiR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinSetupScreen(
    onDone: () -> Unit,
    onBack: () -> Unit,
    viewModel: PinSetupViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val formatter = LocalAppFormatter.current

    LaunchedEffect(state.finished) { if (state.finished) onDone() }

    val title = when (state.mode) {
        PinSetupMode.CREATE -> R.string.pin_setup_title_create
        PinSetupMode.CHANGE -> R.string.pin_setup_title_change
        PinSetupMode.DISABLE -> R.string.pin_setup_title_disable
    }
    val prompt = when (state.step) {
        PinStep.CURRENT -> R.string.pin_setup_enter_current
        PinStep.NEW -> R.string.pin_setup_enter_new
        PinStep.CONFIRM -> R.string.pin_setup_confirm_new
    }
    val error = when (state.error) {
        PinSetupError.WRONG_CURRENT -> stringResource(R.string.pin_setup_wrong_current)
        PinSetupError.MISMATCH -> stringResource(R.string.pin_setup_mismatch)
        PinSetupError.LOCKED_OUT -> stringResource(R.string.pin_setup_locked_out)
        null -> ""
    }
    val dotCount = when (state.step) {
        PinStep.CURRENT -> state.currentLength
        PinStep.CONFIRM -> state.newPin.length
        PinStep.NEW -> state.entered.length.coerceIn(4, 8)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(UiR.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(stringResource(prompt), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (state.step == PinStep.NEW) {
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.pin_setup_length_hint, formatter.digits("4"), formatter.digits("8")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
            PinDots(length = dotCount, filled = state.entered.length, isError = state.error != null)
            Spacer(Modifier.height(12.dp))
            Text(
                error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.height(44.dp),
            )
            PinPad(
                onDigit = viewModel::onDigit,
                onBackspace = viewModel::onBackspace,
                digitLabel = { formatter.digits(it.toString()) },
                backspaceDescription = stringResource(R.string.lock_backspace),
                enabled = !state.busy,
            )
            Spacer(Modifier.height(24.dp))
            if (state.step == PinStep.NEW) {
                Button(onClick = viewModel::onNext, enabled = PinHasher.isValidPin(state.entered)) {
                    Text(stringResource(UiR.string.action_continue))
                }
            }
        }
    }
}
