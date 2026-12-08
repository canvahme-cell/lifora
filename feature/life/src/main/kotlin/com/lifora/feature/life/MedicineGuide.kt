package com.lifora.feature.life

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lifora.core.designsystem.component.GlassCard
import com.lifora.core.model.records.GuideMed
import com.lifora.core.model.records.HealthTip
import com.lifora.core.model.records.MedGuide
import com.lifora.core.ui.LiforaTextField

/** State of the guide tab, kept by the Health screen so it survives switching tabs. */
internal class GuideState(
    val showTips: MutableState<Boolean>,
    val query: MutableState<String>,
    val group: MutableState<String>,
    val open: MutableState<String>,
)

@Composable
private fun bn(): Boolean = LocalConfiguration.current.locales[0].language == "bn"

@Composable
private fun groupLabel(g: String): String = stringResource(
    when (g) {
        MedGuide.PAIN -> R.string.mg_g_pain
        MedGuide.STOMACH -> R.string.mg_g_stomach
        MedGuide.ALLERGY -> R.string.mg_g_allergy
        MedGuide.ANTIBIOTIC -> R.string.mg_g_antibiotic
        MedGuide.DIABETES -> R.string.mg_g_diabetes
        MedGuide.HEART -> R.string.mg_g_heart
        MedGuide.VITAMIN -> R.string.mg_g_vitamin
        else -> R.string.mg_g_other
    },
)

/**
 * The medicine guide: common medicines (what they are for, how they work, what to watch for), the family's own
 * medicines first, searchable by generic or brand name; and health tips. General information, not a prescription.
 */
internal fun LazyListScope.medicineGuide(
    st: GuideState,
    familyMeds: List<String>,
    own: List<com.lifora.core.model.records.Record> = emptyList(),
    onOpenOwn: (String) -> Unit = {},
) {
    fun data(r: com.lifora.core.model.records.Record) =
        runCatching { r.typed<com.lifora.core.model.records.GuideEntryData>() }.getOrDefault(com.lifora.core.model.records.GuideEntryData())
    val ownTips = own.filter { data(it).type == com.lifora.core.model.records.GuideEntryData.TIP }.sortedByDescending { it.updatedAt }
    val ownMeds = own.filter { data(it).type == com.lifora.core.model.records.GuideEntryData.MED }.sortedBy { it.title.lowercase() }
    item(key = "guide-head") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!st.showTips.value, { st.showTips.value = false }, label = { Text("💊 " + stringResource(R.string.mg_medicines)) })
                FilterChip(st.showTips.value, { st.showTips.value = true }, label = { Text("💡 " + stringResource(R.string.mg_tips)) })
            }
            if (!st.showTips.value) {
                LiforaTextField(st.query.value, { st.query.value = it }, stringResource(R.string.mg_search), leading = Icons.Outlined.Search)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(st.group.value.isEmpty(), { st.group.value = "" }, label = { Text(stringResource(R.string.mg_all)) })
                    MedGuide.groups.forEach { g -> FilterChip(st.group.value == g, { st.group.value = if (st.group.value == g) "" else g }, label = { Text(groupLabel(g)) }) }
                }
            }
            Text(stringResource(R.string.mg_disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (st.showTips.value) {
        // How to bring tips in from anywhere, then the user's own (newest first), then the built-in ones.
        item(key = "tip-how") { BringTipsHint() }
        items(ownTips, key = { "own-tip-" + it.id }) { r -> OwnTipCard(r, data(r)) { onOpenOwn(r.id) } }
        items(MedGuide.tips, key = { "tip-" + it.titleEn }) { t -> TipCard(t) }
        return
    }
    val q = st.query.value.trim().lowercase()
    val mine = MedGuide.forNames(familyMeds).map { it.id }.toSet()
    val shown = MedGuide.medicines
        .filter { st.group.value.isEmpty() || it.group == st.group.value }
        .filter { m -> q.isEmpty() || listOf(m.generic, m.brands, m.useBn, m.useEn).any { it.lowercase().contains(q) } }
        .sortedByDescending { it.id in mine }
    // The user's own medicines first, searchable like the rest.
    val ownShown = ownMeds.filter { r ->
        val d = data(r)
        (st.group.value.isEmpty() || d.group == st.group.value) && (q.isEmpty() || listOf(r.title, d.brands, d.use).any { it.lowercase().contains(q) })
    }
    items(ownShown, key = { "own-med-" + it.id }) { r -> OwnMedCard(r, data(r)) { onOpenOwn(r.id) } }
    if (shown.isEmpty() && ownShown.isEmpty()) item(key = "guide-none") {
        Text(stringResource(R.string.mg_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    items(shown, key = { "med-" + it.id }) { m -> GuideCard(m, m.id in mine, st.open.value == m.id) { st.open.value = if (st.open.value == m.id) "" else m.id } }
}

@Composable
private fun GuideCard(m: GuideMed, mine: Boolean, open: Boolean, onToggle: () -> Unit) {
    val b = bn()
    GlassCard(Modifier.fillMaxWidth(), onClick = onToggle, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("💊", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(m.generic, style = MaterialTheme.typography.titleMedium)
                if (m.brands.isNotBlank()) Text(stringResource(R.string.mg_brands, m.brands), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (b) m.useBn else m.useEn, style = MaterialTheme.typography.bodySmall, maxLines = if (open) 6 else 2)
            }
            Column(horizontalAlignment = Alignment.End) {
                if (mine) Text("✓ " + stringResource(R.string.mg_yours), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                if (m.rx) Text("℞ " + stringResource(R.string.mg_rx), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            Text("⚙️ " + stringResource(R.string.mg_how), style = MaterialTheme.typography.labelLarge)
            Text(if (b) m.howBn else m.howEn, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Text("⚠️ " + stringResource(R.string.mg_caution), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            Text(if (b) m.cautionBn else m.cautionEn, style = MaterialTheme.typography.bodyMedium)
        } else {
            TextButton(onClick = onToggle, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.mg_more)) }
        }
    }
}

@Composable
private fun TipCard(t: HealthTip) {
    val b = bn()
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(t.icon, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(end = 10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (b) t.titleBn else t.titleEn, style = MaterialTheme.typography.titleSmall)
                Text(if (b) t.bn else t.en, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Interaction warnings for one person's medicines (names as written), or nothing. */
@Composable
internal fun InteractionCard(names: List<String>, who: String? = null) {
    val ids = MedGuide.forNames(names).map { it.id }.toSet()
    val found = MedGuide.interactionsFor(ids)
    if (found.isEmpty()) return
    val b = bn()
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Text("⚠️ " + stringResource(R.string.mg_together) + (who?.let { " · $it" } ?: ""), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
        found.forEach { i -> Text("• " + (if (b) i.bn else i.en), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
        Text(stringResource(R.string.mg_together_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

/** On a medicine's page: what the guide says about it (if it knows it), and warnings with the person's other medicines. */
@Composable
internal fun GuideForMedicine(name: String, others: List<String>) {
    val m = MedGuide.medicines.firstOrNull { it.matches(name) }
    if (m != null) {
        var open by androidx.compose.runtime.saveable.rememberSaveable(name) { androidx.compose.runtime.mutableStateOf(false) }
        Column {
            Text("📘 " + stringResource(R.string.hh_tab_guide).removePrefix("📘 ") + " · " + m.generic, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 4.dp))
            GuideCard(m, mine = false, open = open) { open = !open }
        }
    }
    InteractionCard((others + name).distinct())
}

/** "Share a health tip from any app, or copy it, and keep it here." */
@Composable
private fun BringTipsHint() {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text("📥", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(end = 10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.mg_bring_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.mg_bring_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A tip the user kept (written, shared or copied in), marked as theirs; tap to open. */
@Composable
private fun OwnTipCard(r: com.lifora.core.model.records.Record, d: com.lifora.core.model.records.GuideEntryData, onOpen: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(14.dp), strong = true) {
        Row(verticalAlignment = Alignment.Top) {
            Text(d.icon.ifBlank { "💡" }, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(end = 10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text("★ " + stringResource(R.string.mg_mine), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
                if (r.body.isNotBlank()) Text(r.body, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (d.source.isNotBlank()) {
                    Text("🔗 " + runCatching { android.net.Uri.parse(d.source).host }.getOrNull().orEmpty().removePrefix("www."), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** A medicine the user added to the guide, marked as theirs; tap to open. */
@Composable
private fun OwnMedCard(r: com.lifora.core.model.records.Record, d: com.lifora.core.model.records.GuideEntryData, onOpen: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onOpen, contentPadding = PaddingValues(14.dp), strong = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("💊", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.titleMedium)
                if (d.brands.isNotBlank()) Text(stringResource(R.string.mg_brands, d.brands), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (d.use.isNotBlank()) Text(d.use, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("★ " + stringResource(R.string.mg_mine), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                if (d.rx) Text("℞ " + stringResource(R.string.mg_rx), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** The name of a medicine group, for the guide editor and pages. */
@Composable
internal fun guideGroupLabel(g: String): String = groupLabel(g)
