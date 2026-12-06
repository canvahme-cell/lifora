package com.lifora.feature.kit

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.lifora.core.common.MoneyInput
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal val zone: ZoneId get() = ZoneId.systemDefault()
internal fun Long.toDate(): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
internal fun LocalDate.millis(): Long = atStartOfDay(zone).toInstant().toEpochMilli()
internal fun money(text: String): Long = MoneyInput.toMinor(text) ?: 0
internal fun moneyText(minor: Long): String = if (minor == 0L) "" else MoneyInput.fromMinor(minor)

@Composable
internal fun SaveButton(enabled: Boolean = true, onClick: () -> Unit) = TextButton(onClick = onClick, enabled = enabled) { Text(stringResource(R.string.kt_save)) }

@Composable
internal fun CancelButton(onClick: () -> Unit) = TextButton(onClick = onClick) { Text(stringResource(R.string.kt_cancel)) }
