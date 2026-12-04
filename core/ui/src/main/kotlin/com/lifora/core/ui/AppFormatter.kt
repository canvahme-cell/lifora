package com.lifora.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import com.lifora.core.common.Digits
import com.lifora.core.common.NumberFormat
import com.lifora.core.common.NumberStyle
import com.lifora.core.model.Currencies
import com.lifora.core.model.DigitStyle
import com.lifora.core.model.UserSettings
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Formats numbers, money and dates according to the app language and the user's digit settings. */
@Immutable
data class AppFormatter(
    val locale: Locale,
    val numberStyle: NumberStyle,
) {
    val isBangla: Boolean get() = locale.language == "bn"

    fun digits(text: String): String = if (numberStyle.banglaDigits) Digits.toBangla(text) else Digits.toLatin(text)

    fun number(value: Long): String = NumberFormat.formatInteger(value, numberStyle)

    fun money(amountMinor: Long, currencyCode: String = Currencies.BASE_CODE): String {
        val currency = Currencies.byCode(currencyCode)
        val amount = NumberFormat.formatMinor(kotlin.math.abs(amountMinor), currency.minorDigits, numberStyle)
        val sign = if (amountMinor < 0) "−" else ""
        return "$sign${currency.symbol} $amount"
    }

    fun date(millis: Long, style: FormatStyle = FormatStyle.MEDIUM): String =
        digits(DateTimeFormatter.ofLocalizedDate(style).withLocale(locale).format(toZoned(millis)))

    fun dateTime(millis: Long): String =
        digits(
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(locale)
                .format(toZoned(millis)),
        )

    fun pattern(millis: Long, pattern: String): String =
        digits(DateTimeFormatter.ofPattern(pattern, locale).format(toZoned(millis)))

    private fun toZoned(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

    companion object {
        fun from(settings: UserSettings, locale: Locale): AppFormatter {
            val bangla = when (settings.digitStyle) {
                DigitStyle.AUTO -> locale.language == "bn"
                DigitStyle.BANGLA -> true
                DigitStyle.LATIN -> false
            }
            return AppFormatter(locale, NumberStyle(banglaDigits = bangla, southAsianGrouping = settings.southAsianGrouping))
        }
    }
}

val LocalAppFormatter = staticCompositionLocalOf { AppFormatter(Locale.ENGLISH, NumberStyle()) }

@Composable
fun rememberAppFormatter(settings: UserSettings): AppFormatter {
    val locale = LocalConfiguration.current.locales[0]
    return remember(settings.digitStyle, settings.southAsianGrouping, locale) { AppFormatter.from(settings, locale) }
}
