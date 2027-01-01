package com.notifilm.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.notifilm.app.data.local.dao.NotificationEventDao
import com.notifilm.app.data.local.dao.TrackedFranchiseDao
import com.notifilm.app.data.local.entity.FranchiseEntryEntity
import com.notifilm.app.data.local.entity.NotificationEventEntity
import com.notifilm.app.data.local.entity.TrackedFranchiseEntity

@Database(
    entities = [
        TrackedFranchiseEntity::class,
        FranchiseEntryEntity::class,
        NotificationEventEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class NotifilmDatabase : RoomDatabase() {
    abstract fun trackedFranchiseDao(): TrackedFranchiseDao
    abstract fun notificationEventDao(): NotificationEventDao

    companion object {
        private const val DATABASE_NAME = "notifilm.db"

        fun create(context: Context): NotifilmDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                NotifilmDatabase::class.java,
                DATABASE_NAME,
            ).build()
        }
    }
}
