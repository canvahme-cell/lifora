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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.lifora.core.designsystem.component.GlassButton
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientButton
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.designsystem.theme.LiforaThemeExtras

/** First-run screen: pick a language, see what Lifora is, optionally set a PIN. */
@Composable
fun WelcomeScreen(
    onFinished: (setPin: Boolean) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val c = LiforaThemeExtras.colors
    val shownLocale = LocalConfiguration.current.locales[0]
    var language by remember {
        mutableStateOf(
            AppLanguage.current().takeIf { it != AppLanguage.SYSTEM }
                ?: if (shownLocale.language == "bn") AppLanguage.BANGLA else AppLanguage.ENGLISH,
        )
    }
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(28.dp))
        GradientIcon(
            Icons.Outlined.Spa,
            c.heroGradient,
            size = 92.dp,
            iconSize = 46.dp,
            shape = RoundedCornerShape(30.dp),
            modifier = Modifier.reveal(0),
        )
        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.welcome_title),
            style = MaterialTheme.typography.displaySmall.copy(brush = Brush.linearGradient(c.accentGradient), letterSpacing = 0.sp),
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().reveal(1),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.welcome_subtitle),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.reveal(2),
        )
        Spacer(Modifier.height(26.dp))
        Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.labelLarge, modifier = Modifier.reveal(3))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.reveal(3)) {
            listOf(AppLanguage.BANGLA, AppLanguage.ENGLISH).forEach { option ->
                GlassButton(
                    text = option.label(),
                    selected = language == option,
                    onClick = {
                        language = option
                        AppLanguage.apply(option)
                    },
                    modifier = Modifier.width(132.dp),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        GlassCard(Modifier.fillMaxWidth().reveal(4)) {
            Feature(Icons.Outlined.Hub, R.string.welcome_point_connected, listOf(Color(0xFF6366F1), Color(0xFF8B5CF6)))
            Feature(Icons.Outlined.CloudOff, R.string.welcome_point_offline, listOf(Color(0xFF0EA5E9), Color(0xFF6366F1)))
            Feature(Icons.Outlined.Lock, R.string.welcome_point_private, listOf(Color(0xFF7C3AED), Color(0xFFC026D3)))
            Feature(Icons.Outlined.AutoAwesome, R.string.welcome_point_ai, listOf(Color(0xFFEC4899), Color(0xFFF59E0B)))
        }
        Spacer(Modifier.height(28.dp))
        GradientButton(
            stringResource(R.string.welcome_set_pin),
            onClick = {
                viewModel.finishOnboarding()
                onFinished(true)
            },
            icon = Icons.Outlined.Lock,
            modifier = Modifier.fillMaxWidth().reveal(5),
        )
        Spacer(Modifier.height(12.dp))
        GlassButton(
            stringResource(R.string.welcome_later),
            onClick = {
                viewModel.finishOnboarding()
                onFinished(false)
            },
            modifier = Modifier.fillMaxWidth().reveal(6),
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Feature(icon: ImageVector, text: Int, colors: List<Color>) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientIcon(icon, colors, size = 40.dp, iconSize = 20.dp, shape = RoundedCornerShape(13.dp))
        Spacer(Modifier.size(14.dp))
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
    }
}
