package com.lifora.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.designsystem.component.GradientIcon
import com.lifora.core.designsystem.component.LiforaTopBar
import com.lifora.core.designsystem.component.reveal
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape

/** Placeholder for a section that a later milestone builds. */
@Composable
fun ComingSoonScreen(
    section: Section,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val formatter = LocalAppFormatter.current
    Column(modifier.fillMaxSize()) {
        LiforaTopBar(
            title = stringResource(section.title),
            onBack = onBack,
            backDescription = stringResource(R.string.action_back),
        )
        Box(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            GlassCard(Modifier.fillMaxWidth().reveal(), contentPadding = androidx.compose.foundation.layout.PaddingValues(28.dp)) {
                GradientIcon(
                    section.icon,
                    section.gradient,
                    size = 84.dp,
                    iconSize = 40.dp,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    stringResource(R.string.coming_soon_title, formatter.digits(section.milestone ?: "")),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(section.description),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(4.dp))
            }
        }
    }
}
