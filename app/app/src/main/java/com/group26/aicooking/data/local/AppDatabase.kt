package com.group26.aicooking.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.group26.aicooking.data.local.dao.FavoriteDao
import com.group26.aicooking.data.local.dao.UserPreferencesDao
import com.group26.aicooking.data.local.entity.FavoriteEntity
import com.group26.aicooking.data.local.entity.UserPreferencesEntity

@Database(
    entities = [FavoriteEntity::class, UserPreferencesEntity::class, ShoppingGroupEntity::class, ShoppingEntryEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun shoppingDao(): ShoppingDao
    abstract fun userPreferencesDao(): UserPreferencesDao

    companion object {
        const val DATABASE_NAME = "ai-cooking.db"
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_preferences ADD COLUMN difficultiesJson TEXT NOT NULL DEFAULT '[]'")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS shopping_groups (`key` TEXT NOT NULL, purchased INTEGER NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(`key`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS shopping_entries (id TEXT NOT NULL, groupKey TEXT NOT NULL, name TEXT NOT NULL, amount TEXT NOT NULL, recipeId TEXT, recipeTitle TEXT, originalName TEXT NOT NULL, originalAmount TEXT NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(groupKey) REFERENCES shopping_groups(`key`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_shopping_entries_groupKey ON shopping_entries(groupKey)")
            }
        }
        @Volatile private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DATABASE_NAME,
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
        }
    }
}
