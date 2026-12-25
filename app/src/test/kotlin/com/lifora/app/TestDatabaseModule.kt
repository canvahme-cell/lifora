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
    fun pHabitDao(db: LiforaDatabase): com.lifora.core.database.dao.HabitDao = db.habitDao()

    @Provides
    fun pAgentDao(db: LiforaDatabase): com.lifora.core.database.dao.AgentDao = db.agentDao()

    @Provides
    fun pChatDao(db: LiforaDatabase): com.lifora.core.database.dao.ChatDao = db.chatDao()

    @Provides
    fun pAiUsageDao(db: LiforaDatabase): com.lifora.core.database.dao.AiUsageDao = db.aiUsageDao()

    @Provides
    fun pClipDao(db: LiforaDatabase): com.lifora.core.database.dao.ClipDao = db.clipDao()

    @Provides
    fun pPlanningDao(db: LiforaDatabase): com.lifora.core.database.dao.PlanningDao = db.planningDao()

    @Provides
    fun pSalesDao(db: LiforaDatabase): com.lifora.core.database.dao.SalesDao = db.salesDao()

    @Provides
    fun pRecordDao(db: LiforaDatabase): com.lifora.core.database.dao.RecordDao = db.recordDao()

    @Provides
    fun pLinkDao(db: LiforaDatabase): com.lifora.core.database.dao.LinkDao = db.linkDao()

    @Provides
    fun pAttachmentDao(db: LiforaDatabase): com.lifora.core.database.dao.AttachmentDao = db.attachmentDao()

    @Provides
    fun pSearchDao(db: LiforaDatabase): com.lifora.core.database.dao.SearchDao = db.searchDao()

    @Provides
    fun inbox(db: LiforaDatabase): InboxDao = db.inboxDao()

    @Provides
    fun space(db: LiforaDatabase): SpaceDao = db.spaceDao()

    @Provides
    fun finance(db: LiforaDatabase): com.lifora.core.database.dao.FinanceDao = db.financeDao()

    @Provides
    fun txn(db: LiforaDatabase): com.lifora.core.database.dao.TxnDao = db.txnDao()

    @Provides
    fun due(db: LiforaDatabase): com.lifora.core.database.dao.DueDao = db.dueDao()

    @Provides
    fun secret(db: LiforaDatabase): com.lifora.core.database.dao.SecretDao = db.secretDao()
}
