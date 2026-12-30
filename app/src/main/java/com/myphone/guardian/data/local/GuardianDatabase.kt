package com.myphone.guardian.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.myphone.guardian.data.local.dao.AlertDao
import com.myphone.guardian.data.local.dao.BlockedCallDao
import com.myphone.guardian.data.local.dao.ScanHistoryDao
import com.myphone.guardian.data.local.entity.AlertEntity
import com.myphone.guardian.data.local.entity.BlockedCallEntity
import com.myphone.guardian.data.local.entity.ScanHistoryEntity

@Database(
    entities = [
        BlockedCallEntity::class,
        ScanHistoryEntity::class,
        AlertEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class GuardianDatabase : RoomDatabase() {
    abstract fun blockedCallDao(): BlockedCallDao
    abstract fun scanHistoryDao(): ScanHistoryDao
    abstract fun alertDao(): AlertDao

    companion object {
        @Volatile
        private var INSTANCE: GuardianDatabase? = null

        fun getInstance(context: Context): GuardianDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GuardianDatabase::class.java,
                    "guardian_db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
