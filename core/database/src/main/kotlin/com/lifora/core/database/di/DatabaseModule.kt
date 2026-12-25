package com.lifora.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.database.dao.DueDao
import com.lifora.core.database.dao.FinanceDao
import com.lifora.core.database.dao.InboxDao
import com.lifora.core.database.dao.SecretDao
import com.lifora.core.database.dao.TxnDao
import com.lifora.core.database.dao.SpaceDao
import com.lifora.core.database.entity.SpaceEntity
import com.lifora.core.security.DatabasePassphrase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        passphrase: DatabasePassphrase,
    ): LiforaDatabase {
        System.loadLibrary("sqlcipher")
        val factory = SupportOpenHelperFactory(passphrase.get())
        return Room.databaseBuilder(context, LiforaDatabase::class.java, LiforaDatabase.NAME)
            .openHelperFactory(factory)
            .addCallback(SeedCallback)
            .addCallback(SyncCallback)
            .build()
    }

    @Provides
    fun provideHabitDao(db: LiforaDatabase): com.lifora.core.database.dao.HabitDao = db.habitDao()

    @Provides
    fun provideChatDao(db: LiforaDatabase): com.lifora.core.database.dao.ChatDao = db.chatDao()

    @Provides
    fun provideAiUsageDao(db: LiforaDatabase): com.lifora.core.database.dao.AiUsageDao = db.aiUsageDao()

    @Provides
    fun provideClipDao(db: LiforaDatabase): com.lifora.core.database.dao.ClipDao = db.clipDao()

    @Provides
    fun providePlanningDao(db: LiforaDatabase): com.lifora.core.database.dao.PlanningDao = db.planningDao()

    @Provides
    fun provideAgentDao(db: LiforaDatabase): com.lifora.core.database.dao.AgentDao = db.agentDao()

    @Provides
    fun provideSalesDao(db: LiforaDatabase): com.lifora.core.database.dao.SalesDao = db.salesDao()

    @Provides
    fun provideRecordDao(db: LiforaDatabase): com.lifora.core.database.dao.RecordDao = db.recordDao()

    @Provides
    fun provideLinkDao(db: LiforaDatabase): com.lifora.core.database.dao.LinkDao = db.linkDao()

    @Provides
    fun provideAttachmentDao(db: LiforaDatabase): com.lifora.core.database.dao.AttachmentDao = db.attachmentDao()

    @Provides
    fun provideSearchDao(db: LiforaDatabase): com.lifora.core.database.dao.SearchDao = db.searchDao()

    @Provides
    fun provideInboxDao(db: LiforaDatabase): InboxDao = db.inboxDao()

    @Provides
    fun provideSpaceDao(db: LiforaDatabase): SpaceDao = db.spaceDao()

    @Provides
    fun provideFinanceDao(db: LiforaDatabase): FinanceDao = db.financeDao()

    @Provides
    fun provideTxnDao(db: LiforaDatabase): TxnDao = db.txnDao()

    @Provides
    fun provideDueDao(db: LiforaDatabase): DueDao = db.dueDao()

    @Provides
    fun provideSecretDao(db: LiforaDatabase): SecretDao = db.secretDao()

    /** Change tracking for cloud sync (triggers are created once; this is cheap on later opens). */
    private object SyncCallback : RoomDatabase.Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) = com.lifora.core.database.SyncSchema.install(db)
    }

    /** Creates the personal space when the database is first created. */
    private object SeedCallback : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            val now = System.currentTimeMillis()
            db.execSQL(
                "INSERT OR IGNORE INTO space (id, name, is_personal, owner_id, created_at, updated_at, deleted_at, server_rev, dirty) " +
                    "VALUES (?, 'Personal', 1, NULL, ?, ?, NULL, 0, 1)",
                arrayOf<Any>(SpaceEntity.PERSONAL_SPACE_ID, now, now),
            )
        }
    }
}
