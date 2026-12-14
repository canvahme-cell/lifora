package com.lifora.app.money

import com.lifora.core.data.capture.MoneyReconciler
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** What the SMS money receiver takes from Lifora's graph (it has no injection of its own). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface MoneyCaptureEntry {
    fun moneyReconciler(): MoneyReconciler
}
