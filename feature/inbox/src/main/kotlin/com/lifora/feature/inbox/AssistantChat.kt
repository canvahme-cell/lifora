package com.lifora.feature.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val Violet = Color(0xFF8B5CF6)

/** The talk as a screen of its own. [recent]: talks to go back to, shown before the first words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantChat(vm: CaptureFlowViewModel, onOpenVault: () -> Unit, modifier: Modifier = Modifier, recent: @Composable () -> Unit = {}) {
    val talk by vm.talk.collectAsStateWithLifecycle()
    Box(modifier.fillMaxSize().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
        if (talk.started) {
            TalkScreen(vm, onOpenVault, full = true)
            return@Box
        }
        val skills by vm.skills.collectAsStateWithLifecycle()
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Orb(64.dp)
                    Text(stringResource(R.string.chat_hello), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Text(stringResource(R.string.chat_hello_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                listOf(R.string.chat_s1, R.string.chat_s2, R.string.chat_s3, R.string.chat_s4).chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { Idea(stringResource(it), Modifier.weight(1f)) { t -> vm.send(t) } } }
                }
                if (skills.isNotEmpty()) {
                    Text(stringResource(R.string.chat_skills), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        skills.take(6).forEach { s -> AssistChip(onClick = { vm.runSkill(s) }, label = { Text(s.name) }, leadingIcon = { Icon(Icons.Outlined.AutoFixHigh, null, tint = Violet, modifier = Modifier.size(18.dp)) }) }
                    }
                }
                recent()
            }
            Composer(vm, busy = false)
        }
    }
}

@Composable
private fun Idea(text: String, modifier: Modifier, onClick: (String) -> Unit) {
    Box(
        modifier.heightIn(min = 72.dp).clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(Violet.copy(alpha = 0.14f), Indigo.copy(alpha = 0.06f)))).clickable(role = Role.Button) { onClick(text) }.padding(14.dp),
        contentAlignment = Alignment.CenterStart,
    ) { Text(text, style = MaterialTheme.typography.bodyMedium) }
}
