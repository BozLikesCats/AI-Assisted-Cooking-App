package com.group26.aicooking.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.domain.model.RecipeDifficulty
import com.group26.aicooking.domain.model.difficulty
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class DifficultyMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun versionOneUpgradeKeepsPreferencesAndFavoritesThenPersistsDifficulty() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "difficulty-migration-${UUID.randomUUID()}.db"
        val snapshot = """{"id":"legacy","title":"Old bread","rawInstructions":"Knead the dough. Bake."}"""
        try {
            helper.createDatabase(name, 1).apply {
                execSQL("INSERT INTO user_preferences VALUES (1, '10–30 min', '[\"Salty\"]', '[]', '[\"Italian\"]', NULL, NULL, '[]', '[]', '[]')")
                execSQL("INSERT INTO favorite_recipes (recipeId, title, imageUrl, category, cuisine, savedAtEpochMillis, recipeSnapshotJson) VALUES (?, ?, NULL, NULL, NULL, ?, ?)",
                    arrayOf<Any>("legacy", "Old bread", 42L, snapshot))
                close()
            }
            helper.runMigrationsAndValidate(name, 2, true, AppDatabase.MIGRATION_1_2).close()
            var db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3).build()
            try {
                val preferences = RoomUserPreferencesRepository(db.userPreferencesDao())
                val old = preferences.get()
                assertEquals("10–30 min", old.time)
                assertEquals(setOf("Salty"), old.flavors)
                assertEquals(setOf("Italian"), old.cuisines)
                assertTrue(old.difficulties.isEmpty())
                assertEquals(snapshot, db.favoriteDao().getByRecipeId("legacy")!!.recipeSnapshotJson)
                val saved = RoomFavoriteRepository(db.favoriteDao()).getById("legacy")!!
                assertEquals(42L, saved.savedAtEpochMillis)
                assertEquals(RecipeDifficulty.MEDIUM, saved.recipe.difficulty())
                val expected = old.copy(difficulties = setOf("Beginner", "Easy"))
                preferences.save(expected)
                db.close()
                db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3).build()
                assertEquals(expected, RoomUserPreferencesRepository(db.userPreferencesDao()).get())
                assertEquals(saved, RoomFavoriteRepository(db.favoriteDao()).getById("legacy"))
            } finally { db.close() }
        } finally { context.deleteDatabase(name) }
    }
}
