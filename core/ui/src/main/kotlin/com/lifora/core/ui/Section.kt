package com.lifora.core.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Diamond
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material.icons.outlined.ViewTimeline
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.ui.graphics.Color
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
    private val from: Long,
    private val to: Long,
) {

    BAZAR("bazar", Icons.Outlined.ShoppingCart, R.string.section_bazar, R.string.section_bazar_desc, null, 0xFF16A34A, 0xFF0EA5E9),
    AGENDA("agenda", Icons.Outlined.ViewTimeline, R.string.section_agenda, R.string.section_agenda_desc, null, 0xFF6366F1, 0xFF14B8A6),
    FINANCE("finance", Icons.Outlined.AccountBalanceWallet, R.string.section_finance, R.string.section_finance_desc, null, 0xFF10B981, 0xFF06B6D4),
    LEDGER("ledger", Icons.Outlined.Handshake, R.string.section_ledger, R.string.section_ledger_desc, null, 0xFFF59E0B, 0xFFF97316),
    TASKS("tasks", Icons.Outlined.CheckCircle, R.string.section_tasks, R.string.section_tasks_desc, null, 0xFF6366F1, 0xFF8B5CF6),
    PROJECTS("projects", Icons.Outlined.Folder, R.string.section_projects, R.string.section_projects_desc, null, 0xFF3B82F6, 0xFF6366F1),
    NOTES("notes", Icons.AutoMirrored.Outlined.MenuBook, R.string.section_notes, R.string.section_notes_desc, null, 0xFFF59E0B, 0xFFEAB308),
    HEALTH("health", Icons.Outlined.MonitorHeart, R.string.section_health, R.string.section_health_desc, null, 0xFFF43F5E, 0xFFEC4899),
    PRICE_BOOK("price_book", Icons.Outlined.Sell, R.string.section_price_book, R.string.section_price_book_desc, null, 0xFF14B8A6, 0xFF22C55E),
    VAULT("vault", Icons.Outlined.Shield, R.string.section_vault, R.string.section_vault_desc, null, 0xFF7C3AED, 0xFFC026D3),
    PEOPLE("people", Icons.Outlined.People, R.string.section_people, R.string.section_people_desc, null, 0xFF0EA5E9, 0xFF6366F1),
    CALENDAR("calendar", Icons.Outlined.CalendarMonth, R.string.section_calendar, R.string.section_calendar_desc, null, 0xFFEF4444, 0xFFF97316),
    PRAYER("prayer", Icons.Outlined.Mosque, R.string.section_prayer, R.string.section_prayer_desc, null, 0xFF0F766E, 0xFF6366F1),
    HABITS("habits", Icons.Outlined.LocalFireDepartment, R.string.section_habits, R.string.section_habits_desc, null, 0xFF10B981, 0xFF84CC16),
    ASSETS("assets", Icons.Outlined.Diamond, R.string.section_assets, R.string.section_assets_desc, null, 0xFF0EA5E9, 0xFF14B8A6),
    ZAKAT("zakat", Icons.Outlined.VolunteerActivism, R.string.section_zakat, R.string.section_zakat_desc, null, 0xFF059669, 0xFFCA8A04),
    GOALS("goals", Icons.Outlined.Flag, R.string.section_goals, R.string.section_goals_desc, null, 0xFFF59E0B, 0xFFEF4444),
    COLLECTIONS("collections", Icons.Outlined.ViewModule, R.string.section_collections, R.string.section_collections_desc, null, 0xFF8B5CF6, 0xFFEC4899),
    ASSISTANT("assistant", Icons.Outlined.AutoAwesome, R.string.section_assistant, R.string.section_assistant_desc, null, 0xFF6366F1, 0xFFEC4899),
    SECRETS("secrets", Icons.Outlined.Key, R.string.section_secrets, R.string.section_secrets_desc, null, 0xFF7C3AED, 0xFFEC4899),
    INBOX("inbox", Icons.Outlined.Inbox, R.string.section_inbox, R.string.section_inbox_desc, null, 0xFF818CF8, 0xFFC084FC),
    LINKS("links", Icons.Outlined.Link, R.string.section_links, R.string.section_links_desc, null, 0xFFEF4444, 0xFF0EA5E9),
    CLIPBOARD("clipboard", Icons.Outlined.ContentPaste, R.string.section_clipboard, R.string.section_clipboard_desc, null, 0xFF0EA5E9, 0xFF22C55E),
    TOOLS("tools", Icons.Outlined.Handyman, R.string.section_tools, R.string.section_tools_desc, null, 0xFFF97316, 0xFF8B5CF6),
    TRASH("trash", Icons.Outlined.Delete, R.string.section_trash, R.string.section_trash_desc, null, 0xFF64748B, 0xFF94A3B8),
    SETTINGS("settings", Icons.Outlined.Settings, R.string.section_settings, R.string.section_settings_desc, null, 0xFF475569, 0xFF6366F1),
    ;

    /** Each section has its own gradient so it is recognisable at a glance. */
    val gradient: List<Color> get() = listOf(Color(from), Color(to))

    companion object {
        fun fromKey(key: String): Section = entries.firstOrNull { it.key == key } ?: SETTINGS
    }
}
