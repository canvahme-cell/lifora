package com.lifora.feature.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaBackground
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras
import com.lifora.core.designsystem.component.PinDots
import com.lifora.core.designsystem.component.PinPad
import com.lifora.core.ui.LocalAppFormatter

@Composable
fun LockScreen(viewModel: LockViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lockoutRemaining by viewModel.lockoutRemaining.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val formatter = LocalAppFormatter.current

    val biometricTitle = stringResource(R.string.lock_biometric_title)
    val biometricSubtitle = stringResource(R.string.lock_biometric_subtitle)
    val usePin = stringResource(R.string.lock_use_pin)
    val biometricAvailable = state.biometricEnabled && canUseBiometric(context)
    val launchBiometric: (() -> Unit)? = if (biometricAvailable) {
        {
            context.findFragmentActivity()?.let {
                showBiometricPrompt(it, biometricTitle, biometricSubtitle, usePin, viewModel::onBiometricSuccess)
            }
        }
    } else {
        null
    }

    LaunchedEffect(biometricAvailable) {
        if (biometricAvailable) launchBiometric?.invoke()
    }

    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state.errorCount) {
        if (state.errorCount > 0) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    LiforaBackground(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            GradientIcon(
                Icons.Outlined.Lock,
                LiforaThemeExtras.colors.heroGradient,
                size = 76.dp,
                iconSize = 36.dp,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier.reveal(),
            )
            Spacer(Modifier.height(18.dp))
            Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.lock_enter_pin),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(28.dp))
            PinDots(
                length = state.pinLength,
                filled = state.entered.length,
                isError = state.error != null,
                errorKey = state.errorCount.takeIf { it > 0 },
            )
            Spacer(Modifier.height(12.dp))
            val message = when {
                lockoutRemaining > 0 -> stringResource(
                    R.string.lock_locked_out,
                    formatter.number((lockoutRemaining + 999) / 1000),
                )
                state.error is LockError.Wrong -> stringResource(
                    R.string.lock_wrong_pin,
                    formatter.number((state.error as LockError.Wrong).attemptsLeft.toLong()),
                )
                else -> ""
            }
            Text(
                message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.height(44.dp),
            )
            Spacer(Modifier.height(8.dp))
            PinPad(
                onDigit = viewModel::onDigit,
                onBackspace = viewModel::onBackspace,
                digitLabel = { formatter.digits(it.toString()) },
                onBiometric = launchBiometric,
                biometricDescription = biometricTitle,
                backspaceDescription = stringResource(R.string.lock_backspace),
                enabled = lockoutRemaining <= 0 && !state.checking,
            )
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.lock_forgot_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
