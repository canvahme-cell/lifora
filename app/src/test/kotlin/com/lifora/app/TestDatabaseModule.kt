package com.lifora.app

import android.content.Context
import androidx.room.Room
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.database.dao.InboxDao
import com.lifora.core.database.dao.SpaceDao
import com.lifora.core.database.di.DatabaseModule
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/** SQLCipher's native library cannot load on the JVM, so tests use plain in-memory Room. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseModule::class])
object TestDatabaseModule {
    @Provides
    @Singleton
    fun db(@ApplicationContext context: Context): LiforaDatabase =
        Room.inMemoryDatabaseBuilder(context, LiforaDatabase::class.java).allowMainThreadQueries().build()

    @Provides
    fun inbox(db: LiforaDatabase): InboxDao = db.inboxDao()

    @Provides
    fun space(db: LiforaDatabase): SpaceDao = db.spaceDao()
}
