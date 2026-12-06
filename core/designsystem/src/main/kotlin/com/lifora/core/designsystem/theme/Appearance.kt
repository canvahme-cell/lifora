package com.lifora.core.designsystem.theme

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The app's main color (buttons, highlights, hero cards). INDIGO is Lifora's own. */
enum class Accent(val light: Long, val lightContainer: Long, val dark: Long, val darkContainer: Long, val hero: List<Long>) {
    INDIGO(0xFF6366F1, 0xFFE0E7FF, 0xFFA5B4FC, 0xFF3730A3, listOf(0xFF6366F1, 0xFF9333EA, 0xFFDB2777)),
    EMERALD(0xFF059669, 0xFFD1FAE5, 0xFF6EE7B7, 0xFF065F46, listOf(0xFF10B981, 0xFF14B8A6, 0xFF0EA5E9)),
    ROSE(0xFFE11D48, 0xFFFFE4E6, 0xFFFDA4AF, 0xFF9F1239, listOf(0xFFF43F5E, 0xFFEC4899, 0xFFF97316)),
    AMBER(0xFFD97706, 0xFFFEF3C7, 0xFFFCD34D, 0xFF92400E, listOf(0xFFF59E0B, 0xFFF97316, 0xFFEF4444)),
    OCEAN(0xFF0284C7, 0xFFE0F2FE, 0xFF7DD3FC, 0xFF075985, listOf(0xFF0EA5E9, 0xFF3B82F6, 0xFF6366F1)),
    VIOLET(0xFF7C3AED, 0xFFEDE9FE, 0xFFC4B5FD, 0xFF5B21B6, listOf(0xFF8B5CF6, 0xFFA855F7, 0xFFEC4899)),
}

/** Look of the app chosen in Settings → Appearance; kept on the phone and applied at once. */
object Appearance {
    private val _accent = MutableStateFlow(Accent.INDIGO)
    private val _compact = MutableStateFlow(false)
    val accent: StateFlow<Accent> = _accent.asStateFlow()
    /** Smaller padding inside cards, so more fits on a screen. */
    val compact: StateFlow<Boolean> = _compact.asStateFlow()
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        _accent.value = Accent.entries.firstOrNull { it.name == p.getString("accent", "") } ?: Accent.INDIGO
        _compact.value = p.getBoolean("compact", false)
    }

    fun setAccent(c: Context, a: Accent) { prefs(c).edit().putString("accent", a.name).apply(); _accent.value = a }
    fun setCompact(c: Context, on: Boolean) { prefs(c).edit().putBoolean("compact", on).apply(); _compact.value = on }

    internal fun apply(s: ColorScheme, a: Accent, dark: Boolean): ColorScheme = if (a == Accent.INDIGO) s else s.copy(
        primary = Color(if (dark) a.dark else a.light),
        onPrimary = if (dark) Color(a.darkContainer) else Color.White,
        primaryContainer = Color(if (dark) a.darkContainer else a.lightContainer),
        onPrimaryContainer = if (dark) Color(a.lightContainer) else Color(a.darkContainer),
    )
}

/** True when cards should use compact padding. */
val LocalCompactCards = staticCompositionLocalOf { false }
