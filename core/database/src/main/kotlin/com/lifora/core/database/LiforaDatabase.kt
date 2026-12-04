package com.lifora.core.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import com.lifora.core.database.dao.DueDao
import com.lifora.core.database.dao.FinanceDao
import com.lifora.core.database.dao.InboxDao
import com.lifora.core.database.dao.SecretDao
import com.lifora.core.database.dao.SpaceDao
import com.lifora.core.database.dao.TxnDao
import com.lifora.core.database.entity.AccountEntity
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
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class LiforaDatabase : RoomDatabase() {
    abstract fun spaceDao(): SpaceDao
    abstract fun inboxDao(): InboxDao
    abstract fun financeDao(): FinanceDao
    abstract fun txnDao(): TxnDao
    abstract fun dueDao(): DueDao
    abstract fun secretDao(): SecretDao

    companion object {
        const val NAME = "lifora.db"
    }
}
