package com.lifora.core.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lifora.core.model.AutoLockTimeout
import com.lifora.core.model.DashboardCard
import com.lifora.core.model.DigitStyle
import com.lifora.core.model.ThemeMode
import com.lifora.core.model.UserSettings
import com.lifora.core.model.normalizeDashboardOrder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val store get() = context.settingsStore

    val settings: Flow<UserSettings> = store.data.map { it.toSettings() }.distinctUntilChanged()

    suspend fun currentBaseCurrency(): String = settings.first().baseCurrency

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[THEME] = mode.name }
    }
    suspend fun setDynamicColor(enabled: Boolean) {
        store.edit { it[DYNAMIC_COLOR] = enabled }
    }
    suspend fun setDigitStyle(style: DigitStyle) {
        store.edit { it[DIGITS] = style.name }
    }
    suspend fun setSouthAsianGrouping(enabled: Boolean) {
        store.edit { it[GROUPING] = enabled }
    }
    suspend fun setBaseCurrency(code: String) {
        store.edit { it[CURRENCY] = code }
    }
    suspend fun setAppLockEnabled(enabled: Boolean) {
        store.edit { it[LOCK_ENABLED] = enabled }
    }
    suspend fun setBiometricEnabled(enabled: Boolean) {
        store.edit { it[BIOMETRIC] = enabled }
    }
    suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        store.edit { it[TIMEOUT] = timeout.name }
    }
    suspend fun setSecureScreen(enabled: Boolean) {
        store.edit { it[SECURE_SCREEN] = enabled }
    }
    suspend fun setReduceMotion(enabled: Boolean) {
        store.edit { it[REDUCE_MOTION] = enabled }
    }
    suspend fun setOnboardingDone(done: Boolean) {
        store.edit { it[ONBOARDING_DONE] = done }
    }
    suspend fun setHiddenCards(hidden: Set<DashboardCard>) {
        store.edit { it[DASHBOARD_HIDDEN] = hidden.joinToString(",") { c -> c.name } }
    }

    suspend fun setDashboardOrder(order: List<DashboardCard>) {
        store.edit { it[DASHBOARD_ORDER] = order.joinToString(",") { c -> c.name } }
    }

    private fun Preferences.toSettings(): UserSettings {
        val d = UserSettings()
        return UserSettings(
            themeMode = enumOr(this[THEME], d.themeMode),
            dynamicColor = this[DYNAMIC_COLOR] ?: d.dynamicColor,
            digitStyle = enumOr(this[DIGITS], d.digitStyle),
            southAsianGrouping = this[GROUPING] ?: d.southAsianGrouping,
            baseCurrency = this[CURRENCY] ?: d.baseCurrency,
            appLockEnabled = this[LOCK_ENABLED] ?: d.appLockEnabled,
            biometricEnabled = this[BIOMETRIC] ?: d.biometricEnabled,
            autoLockTimeout = enumOr(this[TIMEOUT], d.autoLockTimeout),
            secureScreen = this[SECURE_SCREEN] ?: d.secureScreen,
            onboardingDone = this[ONBOARDING_DONE] ?: d.onboardingDone,
            reduceMotion = this[REDUCE_MOTION] ?: d.reduceMotion,
            dashboardOrder = this[DASHBOARD_ORDER]
                ?.split(',')
                ?.mapNotNull { name -> DashboardCard.entries.firstOrNull { it.name == name } }
                ?.let(::normalizeDashboardOrder)
                ?: d.dashboardOrder,
            hiddenCards = this[DASHBOARD_HIDDEN]?.split(',')?.mapNotNull { n -> DashboardCard.entries.firstOrNull { it.name == n } }?.toSet() ?: d.hiddenCards,
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val DIGITS = stringPreferencesKey("digit_style")
        val GROUPING = booleanPreferencesKey("south_asian_grouping")
        val CURRENCY = stringPreferencesKey("base_currency")
        val LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val BIOMETRIC = booleanPreferencesKey("biometric_enabled")
        val TIMEOUT = stringPreferencesKey("auto_lock_timeout")
        val SECURE_SCREEN = booleanPreferencesKey("secure_screen")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val DASHBOARD_ORDER = stringPreferencesKey("dashboard_order")
        val DASHBOARD_HIDDEN = stringPreferencesKey("dashboard_hidden")
    }
}
