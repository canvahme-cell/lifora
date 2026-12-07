package com.lifora.feature.life

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.model.records.DocRenewal

/** On a document's page: what renewal needs, ticked off as it is ready (kept on this phone), and the official site. */
@Composable
internal fun RenewalChecklist(docId: String, docType: String) {
    val plan = DocRenewal.plan(docType) ?: return
    val context = LocalContext.current
    val bn = LocalConfiguration.current.locales[0].language == "bn"
    val prefs = remember { context.getSharedPreferences("doc_checklists", Context.MODE_PRIVATE) }
    var done by remember(docId) { mutableStateOf(prefs.getStringSet(docId, emptySet()).orEmpty()) }
    val items = if (bn) plan.bn else plan.en
    GlassCard(Modifier.fillMaxWidth()) {
        Text("🗂️ " + stringResource(R.string.dr_title) + "  " + done.size + "/" + items.size, style = MaterialTheme.typography.titleSmall)
        items.forEachIndexed { i, t ->
            val key = i.toString()
            Row(Modifier.fillMaxWidth().clickable {
                done = if (key in done) done - key else done + key
                prefs.edit().putStringSet(docId, done).apply()
            }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(key in done, null)
                Text(t, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 4.dp))
            }
        }
        if (plan.site.isNotBlank()) TextButton(onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(plan.site)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }) { Text("🌐 " + plan.site.removePrefix("https://")) }
        Text(stringResource(R.string.dr_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
