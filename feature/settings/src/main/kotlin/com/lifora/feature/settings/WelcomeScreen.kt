package com.lifora.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

/** First-run screen: pick a language, see what Lifora is, optionally set a PIN. */
@Composable
fun WelcomeScreen(
    onFinished: (setPin: Boolean) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val shownLocale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    var language by remember {
        mutableStateOf(
            AppLanguage.current().takeIf { it != AppLanguage.SYSTEM }
                ?: if (shownLocale.language == "bn") AppLanguage.BANGLA else AppLanguage.ENGLISH,
        )
    }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(32.dp))
            Text(
                stringResource(R.string.welcome_title),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.welcome_subtitle),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(AppLanguage.BANGLA, AppLanguage.ENGLISH).forEach { option ->
                    FilterChip(
                        selected = language == option,
                        onClick = {
                            language = option
                            AppLanguage.apply(option)
                        },
                        label = { Text(option.label(), style = MaterialTheme.typography.titleMedium) },
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
            Feature(Icons.Outlined.Hub, R.string.welcome_point_connected)
            Feature(Icons.Outlined.CloudOff, R.string.welcome_point_offline)
            Feature(Icons.Outlined.Lock, R.string.welcome_point_private)
            Feature(Icons.Outlined.AutoAwesome, R.string.welcome_point_ai)
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = {
                    viewModel.finishOnboarding()
                    onFinished(true)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.welcome_set_pin)) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    viewModel.finishOnboarding()
                    onFinished(false)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.welcome_later)) }
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, text: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.size(16.dp))
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
    }
}
