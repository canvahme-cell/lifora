package com.lifora.app.access

import com.lifora.core.data.capture.MoneyReconciler
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.records.HabitRepository
import com.lifora.core.data.secrets.SecretsRepository
import com.lifora.core.data.reminders.PrayerSettings
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** What the Accessibility service takes from Lifora's graph (only when a feature that needs it is on). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface A11yEntry {
    fun prayers(): PrayerSettings
    fun habits(): HabitRepository
    fun inbox(): InboxRepository
    fun secrets(): SecretsRepository
    fun moneyReconciler(): MoneyReconciler
}
