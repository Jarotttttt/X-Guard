package com.xguard.app.data.local.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.xguard.app.data.local.dao.EvidenceFileDao
import com.xguard.app.data.local.dao.IntrusionEventDao
import com.xguard.app.data.local.entity.EvidenceFileEntity
import com.xguard.app.data.local.entity.IntrusionEventEntity

@Database(
    entities = [
        IntrusionEventEntity::class,
        EvidenceFileEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class XGuardDatabase : RoomDatabase() {
    abstract fun intrusionEventDao(): IntrusionEventDao
    abstract fun evidenceFileDao(): EvidenceFileDao

    companion object {
        const val DATABASE_NAME = "xguard.db"
    }
}
