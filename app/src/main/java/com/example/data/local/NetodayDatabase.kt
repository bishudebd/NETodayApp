package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CachedArticleEntity::class,
        CachedCategoryEntity::class,
        RecentSearchEntity::class,
        NotificationHistoryEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class NetodayDatabase : RoomDatabase() {
    abstract fun cachedArticleDao(): CachedArticleDao
    abstract fun cachedCategoryDao(): CachedCategoryDao
    abstract fun recentSearchDao(): RecentSearchDao
    abstract fun notificationHistoryDao(): NotificationHistoryDao

    companion object {
        @Volatile
        private var instance: NetodayDatabase? = null

        fun getInstance(context: Context): NetodayDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NetodayDatabase::class.java,
                    "netoday_offline_cache.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
