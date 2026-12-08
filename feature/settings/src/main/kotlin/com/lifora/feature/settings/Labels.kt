package com.lifora.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.lifora.core.model.AutoLockTimeout
import com.lifora.core.model.Currencies
import com.lifora.core.model.DigitStyle
import com.lifora.core.model.ThemeMode
import com.lifora.core.ui.LocalAppFormatter

@Composable
fun AppLanguage.label(): String = when (this) {
    AppLanguage.SYSTEM -> stringResource(R.string.settings_language_system)
    AppLanguage.ENGLISH -> "English"
    AppLanguage.BANGLA -> "বাংলা"
}

@Composable
fun ThemeMode.label(): String = stringResource(
    when (this) {
        ThemeMode.SYSTEM -> R.string.settings_theme_system
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
    },
)

@Composable
fun DigitStyle.label(): String = stringResource(
    when (this) {
        DigitStyle.AUTO -> R.string.settings_digits_auto
        DigitStyle.LATIN -> R.string.settings_digits_latin
        DigitStyle.BANGLA -> R.string.settings_digits_bangla
    },
)

@Composable
fun AutoLockTimeout.label(): String {
    val f = LocalAppFormatter.current
    return when (this) {
        AutoLockTimeout.IMMEDIATELY -> stringResource(R.string.settings_autolock_immediately)
        AutoLockTimeout.SECONDS_30 -> stringResource(R.string.settings_autolock_seconds, f.number(30))
        AutoLockTimeout.MINUTE_1 -> stringResource(R.string.settings_autolock_minutes, f.number(1))
        AutoLockTimeout.MINUTES_5 -> stringResource(R.string.settings_autolock_minutes, f.number(5))
        AutoLockTimeout.MINUTES_15 -> stringResource(R.string.settings_autolock_minutes, f.number(15))
        AutoLockTimeout.HOUR_1 -> stringResource(R.string.settings_autolock_hours, f.number(1))
        AutoLockTimeout.HOURS_4 -> stringResource(R.string.settings_autolock_hours, f.number(4))
        AutoLockTimeout.DAILY -> stringResource(R.string.settings_autolock_daily)
    }
}

@Composable
fun currencyLabel(code: String): String {
    val c = Currencies.byCode(code)
    return "${c.code} (${c.symbol})"
}
