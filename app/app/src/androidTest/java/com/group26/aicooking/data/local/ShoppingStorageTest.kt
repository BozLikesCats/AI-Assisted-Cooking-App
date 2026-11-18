package com.group26.aicooking.data.local

import androidx.room.Room
import androidx.room.withTransaction
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class ShoppingStorageTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val recipe = Recipe("soup", "Soup", ingredients = listOf(Ingredient("Onion", "1"), Ingredient("Milk", "200 ml")))

    @Test fun bothUpgradePathsRetainOldDataAndAllowNewShoppingWrites() = runBlocking {
        for (version in listOf(1, 2)) {
            val name = "shopping-upgrade-${UUID.randomUUID()}"
            try {
                helper.createDatabase(name, version).apply {
                    execSQL("INSERT INTO user_preferences (id,time,flavorsJson,dietsJson,cuisinesJson,requiredIngredientsJson,excludedIngredientsJson,specialRequirementsJson) VALUES (1,'10–30 min','[]','[]','[\"Italian\"]','[]','[]','[]')")
                    execSQL("INSERT INTO favorite_recipes (recipeId,title,savedAtEpochMillis,recipeSnapshotJson) VALUES ('old','Old soup',42,'{\"id\":\"old\",\"title\":\"Old soup\",\"rawInstructions\":\"Cook.\"}')")
                    close()
                }
                helper.runMigrationsAndValidate(name, 5, true, AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5).close()
                val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
                    .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5).build()
                try {
                    assertEquals(setOf("Italian"), RoomUserPreferencesRepository(db.userPreferencesDao()).get().cuisines)
                    assertEquals("Old soup", RoomFavoriteRepository(db.favoriteDao()).getById("old")!!.recipe.title)
                    val repo = RoomShoppingListRepository(db)
                    assertTrue(repo.observe().first().isEmpty())
                    assertEquals(2, repo.change(ShoppingChange.Add(shoppingEntries(recipe))))
                } finally { db.close() }
            } finally { context.deleteDatabase(name) }
        }
    }

    @Test fun concurrentAddsDeduplicateAndEditsPersistAcrossReopen() = runBlocking {
        val name = "shopping-reopen-${UUID.randomUUID()}"
        var db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            var repo = RoomShoppingListRepository(db)
            val added = awaitAll(async { repo.change(ShoppingChange.Add(shoppingEntries(recipe))) },
                async { repo.change(ShoppingChange.Add(shoppingEntries(recipe))) })
            assertEquals(2, added.sum())
            val entry = repo.observe().first().first().entries.first()
            repo.change(ShoppingChange.Edit(entry.id, "Shallot", "3"))
            repo.change(ShoppingChange.Purchased("shallot", true))
            val expected = repo.observe().first()
            db.close()
            db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            repo = RoomShoppingListRepository(db)
            assertEquals(expected, repo.observe().first())
            assertEquals(0, repo.change(ShoppingChange.Add(shoppingEntries(recipe))))
            assertEquals(expected, repo.observe().first())
            repo.change(ShoppingChange.ClearPurchased)
            assertEquals(listOf("milk"), repo.observe().first().map { it.key })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun invalidBatchRollsBackAndForeignKeysCascade() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repo = RoomShoppingListRepository(db)
            repo.change(ShoppingChange.Add(shoppingEntries(recipe)))
            val before = repo.observe().first()
            try {
                repo.change(ShoppingChange.Add(listOf(manualShoppingEntry("Egg", "1"), manualShoppingEntry(" ", "2"))))
                fail("Expected invalid name")
            } catch (_: IllegalArgumentException) { }
            assertEquals(before, repo.observe().first())
            // Exercise a database constraint after a valid insert in the same transaction.
            try {
                db.withTransaction {
                    db.shoppingDao().insertGroups(listOf(ShoppingGroupEntity("rollback", false, 100)))
                    val duplicate = before.first().entries.first()
                    db.shoppingDao().insertEntries(listOf(ShoppingEntryEntity(duplicate.id, "rollback", "Egg", "1", null, null, "Egg", "1", 100)))
                }
                fail("Expected duplicate primary key")
            } catch (_: android.database.sqlite.SQLiteConstraintException) { }
            assertEquals(before, repo.observe().first())
            repo.change(ShoppingChange.DeleteGroup("onion"))
            assertEquals(listOf("milk"), repo.observe().first().map { it.key })
            repo.change(ShoppingChange.ClearAll)
            assertTrue(repo.observe().first().isEmpty())
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM shopping_entries").use { cursor ->
                assertTrue(cursor.moveToFirst()); assertEquals(0, cursor.getInt(0))
            }
        } finally { db.close() }
    }

    @Test fun preparationSelectionReopensPurchasedWithoutDuplicatingAfterDatabaseReopen() = runBlocking {
        val name = "preparation-shopping-${UUID.randomUUID()}"
        var db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            var repo = RoomShoppingListRepository(db)
            val selected = shoppingEntries(recipe, ingredientIndices = setOf(1))
            assertEquals(1, repo.change(ShoppingChange.Add(selected, markToBuy = true)))
            repo.change(ShoppingChange.Edit(selected.single().id, "Oat milk", "100 ml"))
            repo.change(ShoppingChange.Purchased("oat milk", true))
            assertEquals(0, repo.change(ShoppingChange.Add(selected, markToBuy = true)))
            val expected = repo.observe().first()
            assertFalse(expected.single().purchased)
            assertEquals("100 ml", expected.single().entries.single().amount)
            db.close(); db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            repo = RoomShoppingListRepository(db)
            assertEquals(expected, repo.observe().first())
            assertEquals(1, repo.change(ShoppingChange.Add(shoppingEntries(recipe))))
            assertEquals(2, repo.observe().first().sumOf { it.entries.size })
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
