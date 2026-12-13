package com.lifora.feature.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.lifora.core.designsystem.component.Pill
import com.lifora.core.designsystem.component.reveal
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.core.ui.Section

/** Sections that are not on the bottom bar. */
val MoreSections = listOf(
    Section.AGENDA, Section.BAZAR, Section.TASKS, Section.INBOX, Section.LINKS, Section.CLIPBOARD, Section.TOOLS, Section.LEDGER, Section.PEOPLE, Section.SECRETS, Section.PROJECTS, Section.NOTES, Section.HEALTH, Section.PRICE_BOOK,
    Section.VAULT, Section.CALENDAR, Section.PRAYER, Section.ASSETS, Section.ZAKAT, Section.HABITS, Section.GOALS, Section.COLLECTIONS, Section.ASSISTANT,
    Section.TRASH, Section.SETTINGS,
)

@Composable
fun MoreScreen(onOpen: (Section) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        LiforaTopBar(title = stringResource(R.string.more_title))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 104.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(MoreSections, key = { _, s -> s.key }) { index, section ->
                SectionTile(section, Modifier.reveal(index)) { onOpen(section) }
            }
        }
    }
}

@Composable
private fun SectionTile(section: Section, modifier: Modifier, onClick: () -> Unit) {
    val formatter = LocalAppFormatter.current
    GlassCard(
        modifier.fillMaxWidth(),
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 16.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            GradientIcon(section.icon, section.gradient, size = 50.dp, iconSize = 26.dp, shape = RoundedCornerShape(17.dp))
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(section.title),
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            Spacer(Modifier.height(4.dp))
            Box(Modifier.height(20.dp), contentAlignment = Alignment.Center) {
                section.milestone?.let {
                    Pill(
                        formatter.digits(it),
                        container = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                        content = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

