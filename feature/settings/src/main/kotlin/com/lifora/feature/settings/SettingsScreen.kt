package com.lifora.feature.settings

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onPinSetup: (PinSetupMode) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val s = state.settings
    val context = LocalContext.current
    val formatter = LocalAppFormatter.current
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    val language = remember(dialog) { AppLanguage.current() }
    val biometricHardware = remember { canUseBiometric(context) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            androidx.compose.material3.LargeTopAppBar(
                title = { Text(stringResource(UiR.string.section_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(UiR.string.action_back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            SectionHeader(stringResource(R.string.settings_group_general))
            ValueRow(Icons.Outlined.Language, stringResource(R.string.settings_language), language.label()) {
                dialog = SettingsDialog.LANGUAGE
            }
            ValueRow(Icons.Outlined.DarkMode, stringResource(R.string.settings_theme), s.themeMode.label()) {
                dialog = SettingsDialog.THEME
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SwitchRow(
                    Icons.Outlined.Palette,
                    stringResource(R.string.settings_dynamic_color),
                    stringResource(R.string.settings_dynamic_color_desc),
                    s.dynamicColor,
                    viewModel::setDynamicColor,
                )
            }

            SectionHeader(stringResource(R.string.settings_group_numbers))
            ValueRow(Icons.Outlined.Numbers, stringResource(R.string.settings_digits), s.digitStyle.label()) {
                dialog = SettingsDialog.DIGITS
            }
            SwitchRow(
                Icons.Outlined.Pin,
                stringResource(R.string.settings_grouping),
                stringResource(R.string.settings_grouping_example, formatter.number(1_234_567)),
                s.southAsianGrouping,
                viewModel::setSouthAsianGrouping,
            )
            ValueRow(
                Icons.Outlined.CurrencyExchange,
                stringResource(R.string.settings_base_currency),
                currencyLabel(s.baseCurrency),
                supporting = stringResource(R.string.settings_base_currency_desc),
            ) { dialog = SettingsDialog.CURRENCY }

            SectionHeader(stringResource(R.string.settings_group_security))
            SwitchRow(
                Icons.Outlined.Lock,
                stringResource(R.string.settings_app_lock),
                stringResource(R.string.settings_app_lock_desc),
                state.lockOn,
                onChange = { enable -> onPinSetup(if (enable) PinSetupMode.CREATE else PinSetupMode.DISABLE) },
            )
            if (state.lockOn) {
                ValueRow(Icons.Outlined.Password, stringResource(R.string.settings_change_pin), null) {
                    onPinSetup(PinSetupMode.CHANGE)
                }
                SwitchRow(
                    Icons.Outlined.Fingerprint,
                    stringResource(R.string.settings_biometric),
                    stringResource(
                        if (biometricHardware) R.string.settings_biometric_desc else R.string.settings_biometric_unavailable,
                    ),
                    s.biometricEnabled && biometricHardware,
                    viewModel::setBiometric,
                    enabled = biometricHardware,
                )
                ValueRow(Icons.Outlined.LockClock, stringResource(R.string.settings_autolock), s.autoLockTimeout.label()) {
                    dialog = SettingsDialog.AUTOLOCK
                }
            }
            SwitchRow(
                Icons.Outlined.VisibilityOff,
                stringResource(R.string.settings_secure_screen),
                stringResource(R.string.settings_secure_screen_desc),
                s.secureScreen,
                viewModel::setSecureScreen,
            )

            SectionHeader(stringResource(R.string.settings_group_about))
            ValueRow(
                Icons.Outlined.Info,
                stringResource(R.string.settings_version),
                formatter.digits(appVersion(context)),
                onClick = null,
            )
            HorizontalDivider()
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

@Composable
private fun ValueRow(
    icon: ImageVector,
    title: String,
    value: String?,
    supporting: String? = null,
    onClick: (() -> Unit)?,
) {
    ListItem(
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        leadingContent = { Icon(icon, null) },
        headlineContent = { Text(title) },
        supportingContent = when {
            value != null && supporting != null -> ({ Text("$value\n$supporting") })
            value != null -> ({ Text(value) })
            supporting != null -> ({ Text(supporting) })
            else -> null
        },
    )
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    supporting: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    ListItem(
        modifier = Modifier.clickable(enabled = enabled) { onChange(!checked) },
        leadingContent = { Icon(icon, null) },
        headlineContent = { Text(title) },
        supportingContent = supporting?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    )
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
