package com.lifora.app.money

import com.lifora.core.data.capture.MoneyReconciler
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.smart.SmartInboxRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** What the money receivers take from Lifora's graph (they have no injection of their own). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface MoneyCaptureEntry {
    fun moneyReconciler(): MoneyReconciler
    fun inbox(): InboxRepository
    fun smart(): SmartInboxRepository
    fun finance(): com.lifora.core.data.finance.FinanceRepository
    fun transactions(): com.lifora.core.data.finance.TransactionRepository
    fun settings(): com.lifora.core.data.settings.SettingsRepository
}
