package com.lifora.core.data.di

import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.LedgerRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.secrets.SecretsRepository
import com.lifora.core.data.trash.TrashSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
    @IntoSet
    abstract fun inboxTrashSource(repo: InboxRepository): TrashSource

    @Binds
    @IntoSet
    abstract fun personTrashSource(repo: FinanceRepository): TrashSource

    @Binds
    @IntoSet
    abstract fun txnTrashSource(repo: TransactionRepository): TrashSource

    @Binds
    @IntoSet
    abstract fun dueTrashSource(repo: LedgerRepository): TrashSource

    @Binds
    @IntoSet
    abstract fun accountTrashSource(repo: com.lifora.core.data.finance.FinanceToolsRepository): TrashSource

    @Binds
    @IntoSet
    abstract fun secretTrashSource(repo: SecretsRepository): TrashSource

    @Binds
    @IntoSet
    abstract fun recordTrashSource(repo: com.lifora.core.data.records.RecordRepository): TrashSource
}
