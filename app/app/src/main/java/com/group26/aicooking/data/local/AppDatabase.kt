package com.group26.aicooking.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.group26.aicooking.data.local.dao.FavoriteDao
import com.group26.aicooking.data.local.dao.UserPreferencesDao
import com.group26.aicooking.data.local.entity.FavoriteEntity
import com.group26.aicooking.data.local.entity.UserPreferencesEntity

@Database(
    entities = [FavoriteEntity::class, UserPreferencesEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun userPreferencesDao(): UserPreferencesDao

    companion object {
        const val DATABASE_NAME = "ai-cooking.db"
        @Volatile private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DATABASE_NAME,
            ).build().also { instance = it }
        }
    }
}
