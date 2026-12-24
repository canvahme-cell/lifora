package com.lifora.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.runtime.collectAsState
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lifora.core.designsystem.component.SectionHeader
import com.lifora.core.model.AutoLockTimeout
import com.lifora.core.model.Currencies
import com.lifora.core.model.DigitStyle
import com.lifora.core.model.ThemeMode
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.feature.lock.PinSetupMode
import com.lifora.feature.lock.canUseBiometric
import com.lifora.core.ui.R as UiR

private enum class SettingsDialog { LANGUAGE, THEME, DIGITS, CURRENCY, AUTOLOCK }

/** Shortcuts to finance and vault management screens. */
class SettingsLinks(
    val accounts: () -> Unit = {},
    val businessUnits: () -> Unit = {},
    val categories: () -> Unit = {},
    val rates: () -> Unit = {},
    val secrets: () -> Unit = {},
    val account: () -> Unit = {},
    val notifications: () -> Unit = {},
    val clipboard: () -> Unit = {},
    val phoneLock: () -> Unit = {},
    val accessibility: () -> Unit = {},
)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onPinSetup: (PinSetupMode) -> Unit,
    links: SettingsLinks = SettingsLinks(),
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val accountVm: AccountViewModel = hiltViewModel()
    val sync by accountVm.status.collectAsStateWithLifecycle()
    val s = state.settings
    val context = LocalContext.current
    val formatter = LocalAppFormatter.current
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    val language = remember(dialog) { AppLanguage.current() }
    val biometricHardware = remember { canUseBiometric(context) }

    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(
            title = stringResource(UiR.string.section_settings),
            onBack = onBack,
            backDescription = stringResource(UiR.string.action_back),
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            SectionHeader(stringResource(R.string.acc_title))
            Group(5) {
                ValueRow(
                    Icons.Outlined.CloudSync, G_BLUE, stringResource(R.string.acc_title),
                    sync.email.ifBlank { stringResource(R.string.acc_not_signed_in) }, onClick = links.account,
                )
            }

            SectionHeader(stringResource(R.string.settings_group_general))
            Group(0) {
                ValueRow(Icons.Outlined.Language, G_BLUE, stringResource(R.string.settings_language), language.label()) {
                    dialog = SettingsDialog.LANGUAGE
                }
                ValueRow(Icons.Outlined.DarkMode, G_VIOLET, stringResource(R.string.settings_theme), s.themeMode.label()) {
                    dialog = SettingsDialog.THEME
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SwitchRow(
                        Icons.Outlined.Palette, G_PINK,
                        stringResource(R.string.settings_dynamic_color),
                        stringResource(R.string.settings_dynamic_color_desc),
                        s.dynamicColor,
                        viewModel::setDynamicColor,
                    )
                }
                // Main color and card size (Home and everywhere).
                val accent by com.lifora.core.designsystem.theme.Appearance.accent.collectAsState()
                val compact by com.lifora.core.designsystem.theme.Appearance.compact.collectAsState()
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.bodyLarge)
                    if (s.dynamicColor) Text(stringResource(R.string.settings_accent_dynamic), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        com.lifora.core.designsystem.theme.Accent.entries.forEach { a ->
                            val on = a == accent
                            androidx.compose.foundation.layout.Box(
                                Modifier.size(if (on) 38.dp else 32.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(androidx.compose.ui.graphics.Brush.linearGradient(a.hero.map { androidx.compose.ui.graphics.Color(it) }))
                                    .clickable(onClickLabel = a.name) { com.lifora.core.designsystem.theme.Appearance.setAccent(context, a) },
                                contentAlignment = Alignment.Center,
                            ) { if (on) Text("✓", color = androidx.compose.ui.graphics.Color.White) }
                        }
                    }
                }
                SwitchRow(
                    Icons.Outlined.Palette, G_BLUE,
                    stringResource(R.string.settings_compact),
                    stringResource(R.string.settings_compact_desc),
                    compact,
                    { com.lifora.core.designsystem.theme.Appearance.setCompact(context, it) },
                )
                SwitchRow(
                    Icons.Outlined.Animation, G_AMBER,
                    stringResource(R.string.settings_reduce_motion),
                    stringResource(R.string.settings_reduce_motion_desc),
                    s.reduceMotion,
                    viewModel::setReduceMotion,
                )
            }

            SectionHeader(stringResource(R.string.nf_title))
            Group(6) {
                ValueRow(Icons.Outlined.NotificationsActive, G_AMBER, stringResource(R.string.nf_title), stringResource(R.string.nf_row), onClick = links.notifications)
                // The clipboard history and how copies from other apps are taken (its own page).
                ValueRow(Icons.Outlined.Sms, G_GREEN, stringResource(R.string.settings_clip), stringResource(R.string.settings_clip_desc), onClick = links.clipboard)
                // The phone locks itself after a while or at set times.
                ValueRow(Icons.Outlined.LockClock, G_BLUE, stringResource(R.string.lk_title), stringResource(R.string.lk_desc), onClick = links.phoneLock)
                // Lifora's Accessibility helper: what it does, how to turn it on, a switch per feature.
                ValueRow(Icons.Outlined.TouchApp, G_VIOLET, stringResource(R.string.settings_a11y), stringResource(R.string.settings_a11y_desc), onClick = links.accessibility)
            }

            VoiceSection(7)

            SectionHeader(stringResource(R.string.settings_group_numbers))
            Group(1) {
                ValueRow(Icons.Outlined.Numbers, G_TEAL, stringResource(R.string.settings_digits), s.digitStyle.label()) {
                    dialog = SettingsDialog.DIGITS
                }
                SwitchRow(
                    Icons.Outlined.Pin, G_GREEN,
                    stringResource(R.string.settings_grouping),
                    stringResource(R.string.settings_grouping_example, formatter.number(1_234_567)),
                    s.southAsianGrouping,
                    viewModel::setSouthAsianGrouping,
                )
                ValueRow(
                    Icons.Outlined.CurrencyExchange, G_AMBER,
                    stringResource(R.string.settings_base_currency),
                    currencyLabel(s.baseCurrency),
                    supporting = stringResource(R.string.settings_base_currency_desc),
                ) { dialog = SettingsDialog.CURRENCY }
            }

            SectionHeader(stringResource(R.string.settings_group_finance))
            Group(2) {
                ValueRow(Icons.Outlined.Storefront, G_GREEN, stringResource(R.string.settings_business_units), null, onClick = links.businessUnits)
                ValueRow(Icons.Outlined.AccountBalanceWallet, G_TEAL, stringResource(R.string.settings_accounts), null, onClick = links.accounts)
                ValueRow(Icons.Outlined.Category, G_AMBER, stringResource(R.string.settings_categories), null, onClick = links.categories)
                ValueRow(Icons.Outlined.CurrencyExchange, G_VIOLET, stringResource(R.string.settings_rates), null, onClick = links.rates)
            }

            SectionHeader(stringResource(R.string.settings_group_security))
            Group(2) {
                SwitchRow(
                    Icons.Outlined.Lock, G_VIOLET,
                    stringResource(R.string.settings_app_lock),
                    stringResource(R.string.settings_app_lock_desc),
                    state.lockOn,
                    onChange = { enable -> onPinSetup(if (enable) PinSetupMode.CREATE else PinSetupMode.DISABLE) },
                )
                if (state.lockOn) {
                    ValueRow(Icons.Outlined.Password, G_BLUE, stringResource(R.string.settings_change_pin), null) {
                        onPinSetup(PinSetupMode.CHANGE)
                    }
                    SwitchRow(
                        Icons.Outlined.Fingerprint, G_PINK,
                        stringResource(R.string.settings_biometric),
                        stringResource(
                            if (biometricHardware) R.string.settings_biometric_desc else R.string.settings_biometric_unavailable,
                        ),
                        s.biometricEnabled && biometricHardware,
                        viewModel::setBiometric,
                        enabled = biometricHardware,
                    )
                    ValueRow(
                        Icons.Outlined.LockClock, G_TEAL, stringResource(R.string.settings_autolock), s.autoLockTimeout.label(),
                        supporting = stringResource(R.string.settings_autolock_secure),
                    ) {
                        dialog = SettingsDialog.AUTOLOCK
                    }
                }
                SwitchRow(
                    Icons.Outlined.VisibilityOff, G_SLATE,
                    stringResource(R.string.settings_secure_screen),
                    stringResource(R.string.settings_secure_screen_desc),
                    s.secureScreen,
                    viewModel::setSecureScreen,
                )
            }

            Group(4) {
                ValueRow(Icons.Outlined.Key, G_PINK, stringResource(R.string.settings_secrets), stringResource(R.string.settings_secrets_desc), onClick = links.secrets)
            }

            SectionHeader(stringResource(R.string.settings_group_about))
            Group(3) {
                ValueRow(
                    Icons.Outlined.Info, G_SLATE,
                    stringResource(R.string.settings_version),
                    formatter.digits(appVersion(context)),
                    onClick = null,
                )
            }
        }
    }

    when (dialog) {
        SettingsDialog.LANGUAGE -> ChoiceDialog(
            title = stringResource(R.string.settings_language),
            options = AppLanguage.entries,
            selected = language,
            label = { it.label() },
            onSelect = { AppLanguage.apply(it) },
            onDismiss = { dialog = null },
        )
        SettingsDialog.THEME -> ChoiceDialog(
            stringResource(R.string.settings_theme), ThemeMode.entries, s.themeMode, { it.label() },
            viewModel::setThemeMode,
        ) { dialog = null }
        SettingsDialog.DIGITS -> ChoiceDialog(
            stringResource(R.string.settings_digits), DigitStyle.entries, s.digitStyle, { it.label() },
            viewModel::setDigitStyle,
        ) { dialog = null }
        SettingsDialog.CURRENCY -> ChoiceDialog(
            stringResource(R.string.settings_base_currency), Currencies.all.map { it.code }, s.baseCurrency,
            { currencyLabel(it) }, viewModel::setBaseCurrency,
        ) { dialog = null }
        SettingsDialog.AUTOLOCK -> ChoiceDialog(
            stringResource(R.string.settings_autolock), AutoLockTimeout.entries, s.autoLockTimeout, { it.label() },
            viewModel::setAutoLock,
        ) { dialog = null }
        null -> Unit
    }
}

internal val G_BLUE = listOf(Color(0xFF3B82F6), Color(0xFF6366F1))
internal val G_VIOLET = listOf(Color(0xFF8B5CF6), Color(0xFFC084FC))
internal val G_PINK = listOf(Color(0xFFEC4899), Color(0xFFF472B6))
internal val G_TEAL = listOf(Color(0xFF14B8A6), Color(0xFF06B6D4))
internal val G_GREEN = listOf(Color(0xFF22C55E), Color(0xFF14B8A6))
internal val G_AMBER = listOf(Color(0xFFF59E0B), Color(0xFFF97316))
internal val G_SLATE = listOf(Color(0xFF64748B), Color(0xFF94A3B8))

@Composable
internal fun Group(index: Int, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(
        Modifier.fillMaxWidth().reveal(index),
        contentPadding = PaddingValues(vertical = 6.dp),
        content = content,
    )
}

@Composable
internal fun RowShell(
    icon: ImageVector,
    colors: List<Color>,
    title: String,
    supporting: String?,
    onClick: (() -> Unit)?,
    enabled: Boolean = true,
    role: Role = Role.Button,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, role = role, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradientIcon(icon, colors, size = 38.dp, iconSize = 20.dp, shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing()
    }
}

@Composable
internal fun ValueRow(
    icon: ImageVector,
    colors: List<Color>,
    title: String,
    value: String?,
    supporting: String? = null,
    onClick: (() -> Unit)?,
) {
    val text = listOfNotNull(value, supporting).joinToString("\n").ifEmpty { null }
    RowShell(icon, colors, title, text, onClick) {
        if (onClick != null) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SwitchRow(
    icon: ImageVector,
    colors: List<Color>,
    title: String,
    supporting: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    RowShell(icon, colors, title, supporting, onClick = { onChange(!checked) }, enabled = enabled, role = Role.Switch) {
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

private fun appVersion(context: Context): String = runCatching {
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0)
    }
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else {
        @Suppress("DEPRECATION")
        info.versionCode.toLong()
    }
    "${info.versionName} ($code)"
}.getOrDefault("")
