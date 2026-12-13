package com.lifora.app.access

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lifora.app.R
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.model.clip.Clip
import com.lifora.core.model.secrets.AutofillMatch
import com.lifora.core.model.secrets.SecretItem
import kotlinx.coroutines.flow.Flow

/** The clips shown by the 📋 button over another app: pinned first, a tap puts one into the field. */
@Composable
internal fun PastePanel(clips: Flow<List<Clip>>, onPick: (Clip) -> Unit, onClose: () -> Unit) {
    LiforaTheme(darkTheme = isSystemInDarkTheme()) {
        val list by clips.collectAsState(initial = null)
        Column(
            Modifier.fillMaxWidth().heightIn(max = 320.dp).shadow(8.dp, RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📋 " + stringResource(R.string.a11y_paste_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text(stringResource(R.string.a11y_close)) }
            }
            val shown = list?.take(50).orEmpty()
            if (list != null && shown.isEmpty()) Text(stringResource(R.string.a11y_paste_empty), style = MaterialTheme.typography.bodyMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(shown, key = { it.id }) { c ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .clickable { onPick(c) }.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text((if (c.pinned) "📌 " else "") + c.label.ifBlank { c.text }, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (c.label.isNotBlank()) Text(c.text, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** The vault's logins for the app (or site) in front: a tap fills username and password. */
@Composable
internal fun VaultPanel(items: List<SecretItem>, onPick: (SecretItem) -> Unit, onOpenVault: () -> Unit, onClose: () -> Unit) {
    LiforaTheme(darkTheme = isSystemInDarkTheme()) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 320.dp).shadow(8.dp, RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔐 " + stringResource(R.string.a11y_vault_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text(stringResource(R.string.a11y_close)) }
            }
            if (items.isEmpty()) {
                Text(stringResource(R.string.a11y_vault_none), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onOpenVault) { Text(stringResource(R.string.a11y_vault_open)) }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(items, key = { it.id }) { s ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .clickable { onPick(s) }.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(s.title.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        AutofillMatch.username(s)?.let { Text(it, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
}
