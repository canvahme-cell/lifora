package com.lifora.core.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How digits are shown. AUTO uses Bangla digits when the app language is Bangla. */
enum class DigitStyle { AUTO, LATIN, BANGLA }

enum class AutoLockTimeout(val millis: Long) {
    IMMEDIATELY(0L),
    SECONDS_30(30_000L),
    MINUTE_1(60_000L),
    MINUTES_5(5 * 60_000L),
    MINUTES_15(15 * 60_000L),
    HOUR_1(60 * 60_000L),
    HOURS_4(4 * 60 * 60_000L),
    /** Once a day: the first time Lifora is opened on a new day (or after 24 hours away). */
    DAILY(24 * 60 * 60_000L),
}

/** Cards on the Home dashboard. Order is user-defined. */
enum class DashboardCard { BRIEF, CASH, AGENDA, BAZAR, INBOX, TODAY, DUES, NET_WORTH, RECENT }

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val digitStyle: DigitStyle = DigitStyle.AUTO,
    val southAsianGrouping: Boolean = true,
    val baseCurrency: String = Currencies.BASE_CODE,
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = true,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.SECONDS_30,
    val secureScreen: Boolean = true,
    val onboardingDone: Boolean = false,
    val reduceMotion: Boolean = false,
    val dashboardOrder: List<DashboardCard> = DashboardCard.entries,
    /** Home cards the user chose to hide. */
    val hiddenCards: Set<DashboardCard> = emptySet()
)

/** Reconciles a stored order with the cards that exist now (new cards are appended). */
fun normalizeDashboardOrder(stored: List<DashboardCard>): List<DashboardCard> {
    val distinct = stored.distinct().toMutableList()
    // The day's brief joins an arranged home screen at the top, above the cash card.
    if (DashboardCard.BRIEF !in distinct && DashboardCard.CASH in distinct) distinct.add(distinct.indexOf(DashboardCard.CASH), DashboardCard.BRIEF)
    // "What's coming" joins an arranged home screen right under the cash card.
    if (DashboardCard.AGENDA !in distinct && DashboardCard.CASH in distinct) distinct.add(distinct.indexOf(DashboardCard.CASH) + 1, DashboardCard.AGENDA)
    // The bazar card joins right after "What's coming".
    if (DashboardCard.BAZAR !in distinct && DashboardCard.AGENDA in distinct) distinct.add(distinct.indexOf(DashboardCard.AGENDA) + 1, DashboardCard.BAZAR)
    return distinct + DashboardCard.entries.filter { it !in distinct }
}
