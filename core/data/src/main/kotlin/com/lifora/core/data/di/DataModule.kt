package com.lifora.core.data.di

import com.lifora.core.data.inbox.InboxRepository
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
}
