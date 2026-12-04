package com.lifora.core.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Every section of the app. [milestone] is where it gets built; null means it is available now.
 */
enum class Section(
    val key: String,
    val icon: ImageVector,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val milestone: String?,
) {
    FINANCE("finance", Icons.Outlined.AccountBalanceWallet, R.string.section_finance, R.string.section_finance_desc, "1B"),
    LEDGER("ledger", Icons.Outlined.Handshake, R.string.section_ledger, R.string.section_ledger_desc, "1B"),
    TASKS("tasks", Icons.Outlined.CheckCircle, R.string.section_tasks, R.string.section_tasks_desc, "1D"),
    PROJECTS("projects", Icons.Outlined.Folder, R.string.section_projects, R.string.section_projects_desc, "1D"),
    NOTES("notes", Icons.AutoMirrored.Outlined.MenuBook, R.string.section_notes, R.string.section_notes_desc, "1D"),
    HEALTH("health", Icons.Outlined.MonitorHeart, R.string.section_health, R.string.section_health_desc, "1D"),
    PRICE_BOOK("price_book", Icons.Outlined.Sell, R.string.section_price_book, R.string.section_price_book_desc, "1C"),
    VAULT("vault", Icons.Outlined.Shield, R.string.section_vault, R.string.section_vault_desc, "1D"),
    PEOPLE("people", Icons.Outlined.People, R.string.section_people, R.string.section_people_desc, "1B"),
    CALENDAR("calendar", Icons.Outlined.CalendarMonth, R.string.section_calendar, R.string.section_calendar_desc, "3A"),
    COLLECTIONS("collections", Icons.Outlined.ViewModule, R.string.section_collections, R.string.section_collections_desc, "1D"),
    ASSISTANT("assistant", Icons.Outlined.AutoAwesome, R.string.section_assistant, R.string.section_assistant_desc, "2A"),
    INBOX("inbox", Icons.Outlined.Inbox, R.string.section_inbox, R.string.section_inbox_desc, null),
    TRASH("trash", Icons.Outlined.Delete, R.string.section_trash, R.string.section_trash_desc, null),
    SETTINGS("settings", Icons.Outlined.Settings, R.string.section_settings, R.string.section_settings_desc, null),
    ;

    companion object {
        fun fromKey(key: String): Section = entries.firstOrNull { it.key == key } ?: SETTINGS
    }
}
