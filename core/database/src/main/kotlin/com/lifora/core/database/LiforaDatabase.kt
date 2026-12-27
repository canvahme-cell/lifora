package com.lifora.core.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import com.lifora.core.database.dao.AttachmentDao
import com.lifora.core.database.dao.DueDao
import com.lifora.core.database.dao.LinkDao
import com.lifora.core.database.dao.RecordDao
import com.lifora.core.database.dao.SearchDao
import com.lifora.core.database.dao.FinanceDao
import com.lifora.core.database.dao.InboxDao
import com.lifora.core.database.dao.SecretDao
import com.lifora.core.database.dao.SpaceDao
import com.lifora.core.database.dao.TxnDao
import com.lifora.core.database.entity.AccountEntity
import com.lifora.core.database.entity.AttachmentEntity
import com.lifora.core.database.entity.CollectionDefEntity
import com.lifora.core.database.entity.LinkEntity
import com.lifora.core.database.entity.RecordEntity
import com.lifora.core.database.entity.RecordVersionEntity
import com.lifora.core.database.entity.SearchEntryEntity
import com.lifora.core.database.entity.BusinessUnitEntity
import com.lifora.core.database.entity.CategoryEntity
import com.lifora.core.database.entity.DueEntity
import com.lifora.core.database.entity.DuePaymentEntity
import com.lifora.core.database.entity.FxRateEntity
import com.lifora.core.database.entity.InboxItemEntity
import com.lifora.core.database.entity.PersonEntity
import com.lifora.core.database.entity.SecretItemEntity
import com.lifora.core.database.entity.SecretLogEntity
import com.lifora.core.database.entity.SpaceEntity
import com.lifora.core.database.entity.TxnEntity

@Database(
    entities = [
        SpaceEntity::class, InboxItemEntity::class,
        BusinessUnitEntity::class, AccountEntity::class, CategoryEntity::class, PersonEntity::class,
        TxnEntity::class, DueEntity::class, DuePaymentEntity::class, FxRateEntity::class,
        SecretItemEntity::class, SecretLogEntity::class,
        RecordEntity::class, LinkEntity::class, AttachmentEntity::class, RecordVersionEntity::class,
        CollectionDefEntity::class, SearchEntryEntity::class,
        com.lifora.core.database.entity.ItemEntity::class, com.lifora.core.database.entity.TxnLineEntity::class,
        com.lifora.core.database.entity.RecurringEntity::class, com.lifora.core.database.entity.BudgetEntity::class,
        com.lifora.core.database.entity.FxHistoryEntity::class,
        com.lifora.core.database.entity.ChatThreadEntity::class, com.lifora.core.database.entity.ChatMessageEntity::class,
        com.lifora.core.database.entity.HabitCheckEntity::class,
        com.lifora.core.database.entity.AiUsageEntity::class,
        com.lifora.core.database.entity.ClipItemEntity::class,
        com.lifora.core.database.entity.AiMemoryEntity::class, com.lifora.core.database.entity.AiSkillEntity::class, com.lifora.core.database.entity.AiSkillVersionEntity::class,
    ],
    version = 14,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10), AutoMigration(from = 10, to = 11), AutoMigration(from = 11, to = 12), AutoMigration(from = 12, to = 13), AutoMigration(from = 13, to = 14)],
)
abstract class LiforaDatabase : RoomDatabase() {
    abstract fun spaceDao(): SpaceDao
    abstract fun inboxDao(): InboxDao
    abstract fun financeDao(): FinanceDao
    abstract fun txnDao(): TxnDao
    abstract fun dueDao(): DueDao
    abstract fun secretDao(): SecretDao
    abstract fun recordDao(): RecordDao
    abstract fun linkDao(): LinkDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun searchDao(): SearchDao
    abstract fun salesDao(): com.lifora.core.database.dao.SalesDao
    abstract fun planningDao(): com.lifora.core.database.dao.PlanningDao
    abstract fun chatDao(): com.lifora.core.database.dao.ChatDao
    abstract fun agentDao(): com.lifora.core.database.dao.AgentDao
    abstract fun habitDao(): com.lifora.core.database.dao.HabitDao
    abstract fun aiUsageDao(): com.lifora.core.database.dao.AiUsageDao
    abstract fun clipDao(): com.lifora.core.database.dao.ClipDao

    companion object {
        const val NAME = "lifora.db"
    }
}
