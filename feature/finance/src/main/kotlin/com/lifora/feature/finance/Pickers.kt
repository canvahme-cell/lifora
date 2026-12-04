package com.lifora.feature.finance

import androidx.compose.runtime.Composable
import com.lifora.core.data.finance.FinanceCatalog
import com.lifora.core.model.finance.CategoryKind
import com.lifora.core.ui.ChipOption
import com.lifora.core.ui.FinanceIcons
import com.lifora.core.ui.PickItem
import com.lifora.core.ui.label

/** Categories of one kind as a tree: each parent followed by its children. */
@Composable
internal fun categoryItems(cat: FinanceCatalog, kind: CategoryKind, includeArchived: Boolean = false): List<PickItem<String>> {
    val all = cat.categories.filter { it.kind == kind && (includeArchived || !it.archived) }
    val parents = all.filter { it.parentId == null }
    return parents.flatMap { p ->
        listOf(PickItem(p.id, p.label(), icon = FinanceIcons.of(p.icon), colors = FinanceIcons.gradient(p.color))) +
            all.filter { it.parentId == p.id }.map { c ->
                PickItem(c.id, c.label(), subtitle = p.label(), icon = FinanceIcons.of(c.icon), colors = FinanceIcons.gradient(c.color), indent = true)
            }
    }
}

@Composable
internal fun accountChips(cat: FinanceCatalog, keep: String? = null): List<ChipOption<String>> =
    cat.accounts.filter { !it.account.archived || it.account.id == keep }.map {
        ChipOption(it.account.id, it.account.label(), FinanceIcons.of(it.account.type), FinanceIcons.accountColor(it.account.type))
    }

@Composable
internal fun businessChips(cat: FinanceCatalog, keep: String? = null): List<ChipOption<String>> =
    cat.businessUnits.filter { !it.archived || it.id == keep }.map { ChipOption(it.id, it.label(), FinanceIcons.of(it.icon), it.color) }

@Composable
internal fun personItems(cat: FinanceCatalog): List<PickItem<String>> =
    cat.people.map { PickItem(it.id, it.name, subtitle = listOf(it.relationship, it.phone).filter { s -> s.isNotBlank() }.joinToString(" · ").ifEmpty { null }) }
