package com.lifora.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.lifora.core.database.dao.InboxDao
import com.lifora.core.database.dao.SpaceDao
import com.lifora.core.database.entity.InboxItemEntity
import com.lifora.core.database.entity.SpaceEntity

@Database(
    entities = [SpaceEntity::class, InboxItemEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class LiforaDatabase : RoomDatabase() {
    abstract fun spaceDao(): SpaceDao
    abstract fun inboxDao(): InboxDao

    companion object {
        const val NAME = "lifora.db"
    }
}
