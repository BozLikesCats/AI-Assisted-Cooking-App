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
import com.group26.aicooking.account.*

@Database(
    entities = [FavoriteEntity::class, UserPreferencesEntity::class, ShoppingGroupEntity::class, ShoppingEntryEntity::class,
        AccountRecord::class, PendingOperation::class, AccountSync::class, LegacyImport::class],
    version = 5,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun shoppingDao(): ShoppingDao
    abstract fun userPreferencesDao(): UserPreferencesDao

    companion object {
        const val DATABASE_NAME = "ai-cooking.db"
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE account_outbox ADD COLUMN blockedReason TEXT")
                db.execSQL("ALTER TABLE account_sync ADD COLUMN syncVersion INTEGER NOT NULL DEFAULT 1")
            }
        }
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
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS account_records (ownerId TEXT NOT NULL, kind TEXT NOT NULL, recordId TEXT NOT NULL, payload TEXT, version INTEGER NOT NULL, PRIMARY KEY(ownerId,kind,recordId))")
                db.execSQL("CREATE TABLE IF NOT EXISTS account_outbox (sequence INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, ownerId TEXT NOT NULL, operationId TEXT NOT NULL, kind TEXT NOT NULL, recordId TEXT NOT NULL, payload TEXT, insertOnly INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_account_outbox_ownerId_operationId ON account_outbox(ownerId,operationId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_account_outbox_ownerId_kind_recordId ON account_outbox(ownerId,kind,recordId)")
                db.execSQL("CREATE TABLE IF NOT EXISTS account_sync (ownerId TEXT NOT NULL PRIMARY KEY, cursor INTEGER NOT NULL, lastSuccess INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS legacy_import (id INTEGER NOT NULL PRIMARY KEY, ownerId TEXT NOT NULL)")
            }
        }
        @Volatile private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DATABASE_NAME,
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build().also { instance = it }
        }
    }
}
