package com.lifora.feature.life

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lifora.core.model.records.AlertStyle

/** "How it rings": the kind's default, alarm (rings until answered), with sound, or silent. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlertChoice(current: AlertStyle?, onChange: (AlertStyle?) -> Unit) {
    Column {
        Text(stringResource(R.string.alert_how), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(null to R.string.alert_default, AlertStyle.ALARM to R.string.alert_alarm, AlertStyle.POPUP to R.string.alert_popup, AlertStyle.SOUND to R.string.alert_sound, AlertStyle.SILENT to R.string.alert_silent)
                .forEach { (s, l) -> FilterChip(current == s, { onChange(s) }, label = { Text(stringResource(l)) }) }
        }
        // An alarm can only open over other apps with Android's "display over other apps"; offer it here.
        val context = androidx.compose.ui.platform.LocalContext.current
        if (current != AlertStyle.SILENT && current != AlertStyle.SOUND && !com.lifora.core.data.notify.NotificationCenter.canOverlay(context)) {
            androidx.compose.material3.TextButton(onClick = {
                runCatching {
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + context.packageName))
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }) { Text(stringResource(R.string.alert_allow_overlay)) }
        }
    }
}
