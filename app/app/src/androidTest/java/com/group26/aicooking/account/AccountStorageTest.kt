package com.group26.aicooking.account

import androidx.room.Room
import androidx.room.withTransaction
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.local.*
import com.group26.aicooking.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class AccountStorageTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)
    private val recipe = Recipe("soup", "Soup", ingredients = listOf(Ingredient("Onion", "1")), rawInstructions = "Cut the onion.")

    @Test fun allOldVersionsUpgradeWithoutClaimingOrLosingLegacyData() = runBlocking {
        for (version in 1..3) {
            val name = "account-upgrade-${UUID.randomUUID()}"
            try {
                helper.createDatabase(name, version).apply {
                    execSQL("INSERT INTO user_preferences (id,time,flavorsJson,dietsJson,cuisinesJson,requiredIngredientsJson,excludedIngredientsJson,specialRequirementsJson) VALUES (1,'10–30 min','[]','[]','[\"Italian\"]','[]','[]','[]')")
                    execSQL("INSERT INTO favorite_recipes (recipeId,title,savedAtEpochMillis,recipeSnapshotJson) VALUES ('soup','Soup',42,'{\"id\":\"soup\",\"title\":\"Soup\",\"rawInstructions\":\"Cut.\"}')")
                    close()
                }
                helper.runMigrationsAndValidate(name, 4, true, AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4).close()
                val db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
                try {
                    val a = AccountRepositories(db, "a")
                    assertEquals(1, a.legacySummary()!!.favorites)
                    assertTrue(a.legacySummary()!!.preferences)
                    assertTrue(a.favorites.observeAll().first().isEmpty())
                    assertNull(db.accountDao().legacyImport())
                } finally { db.close() }
            } finally { context.deleteDatabase(name) }
        }
    }

    @Test fun accountReadsWritesDeletesAndPendingOperationsStayIsolated() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val a = AccountRepositories(db, "a"); val b = AccountRepositories(db, "b")
            a.favorites.save(recipe)
            a.preferences.save(UserPreferences(cuisines = setOf("Italian")))
            a.shopping.change(ShoppingChange.Add(shoppingEntries(recipe)))
            assertTrue(b.favorites.observeAll().first().isEmpty())
            assertEquals(UserPreferences(), b.preferences.get())
            assertTrue(b.shopping.observe().first().isEmpty())
            b.favorites.save(recipe.copy(title = "Another snapshot"))
            b.shopping.change(ShoppingChange.Add(shoppingEntries(recipe)))
            a.favorites.remove(recipe.id)
            a.shopping.change(ShoppingChange.ClearAll)
            assertEquals("Another snapshot", b.favorites.getById(recipe.id)!!.recipe.title)
            assertEquals(1, b.shopping.observe().first().size)
            assertTrue(db.accountDao().pending("a").all { it.ownerId == "a" })
            assertTrue(db.accountDao().pending("b").all { it.ownerId == "b" })
        } finally { db.close() }
    }

    @Test fun offlineChangesSurviveReopenAndLateRemoteDataDoesNotOverwritePendingEdits() = runBlocking {
        val name = "account-offline-${UUID.randomUUID()}"
        var db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            AccountRepositories(db, "a").preferences.save(UserPreferences(time = "Under 10 min"))
            val operation = db.accountDao().pending("a").single()
            db.close()
            db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            val a = AccountRepositories(db, "a")
            assertEquals(operation.operationId, db.accountDao().pending("a").single().operationId)
            db.accountDao().put(AccountRecord("a", "preferences", "settings",
                accountJson.encodeToJsonElement(UserPreferences(time = "Over 1 hour")).toString(), 1))
            assertEquals("Under 10 min", a.preferences.get().time)
            a.preferences.save(UserPreferences(time = "30–60 min"))
            db.withTransaction {
                db.accountDao().put(AccountRecord("a", "preferences", "settings", operation.payload, 2))
                db.accountDao().acknowledge("a", operation.operationId)
            }
            assertEquals("30–60 min", a.preferences.get().time)
            assertEquals(1, db.accountDao().pending("a").size)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun legacyImportIsAtomicSingleOwnerAndPreservesExistingAccountValues() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            RoomFavoriteRepository(db.favoriteDao()).save(recipe)
            RoomUserPreferencesRepository(db.userPreferencesDao()).save(UserPreferences(cuisines = setOf("Italian")))
            RoomShoppingListRepository(db).change(ShoppingChange.Add(shoppingEntries(recipe)))
            val a = AccountRepositories(db, "a"); val b = AccountRepositories(db, "b")
            try { a.importLegacy(); fail("Requires initial synchronization") } catch (_: IllegalStateException) { }
            assertNull(db.accountDao().legacyImport())
            db.accountDao().setSync(AccountSync("a", lastSuccess = 1))
            a.preferences.save(UserPreferences(cuisines = setOf("Chinese")))
            a.importLegacy()
            val pending = db.accountDao().pending("a")
            a.importLegacy(); b.importLegacy()
            assertEquals(pending, db.accountDao().pending("a"))
            assertTrue(db.accountDao().pending("b").isEmpty())
            assertEquals("a", db.accountDao().legacyImport()!!.ownerId)
            assertEquals(setOf("Chinese"), a.preferences.get().cuisines)
            assertEquals(1, a.favorites.observeAll().first().size)
            assertTrue(pending.filter { it.kind != "preferences" }.all { it.insertOnly })
            assertNotNull(RoomFavoriteRepository(db.favoriteDao()).getById(recipe.id))
        } finally { db.close() }
    }

    @Test fun encryptedVaultRestoresSessionAndRevocationWithoutPlaintextTokens() {
        val name = "account-test-${UUID.randomUUID()}"
        try {
            val vault = SessionVault(context, name)
            val session = AccountSession("a", "cook@example.com", "secret-token", System.currentTimeMillis() / 1000 + 100)
            vault.write(VaultContents(session, listOf("revocation-secret")))
            val restored = SessionVault(context, name).read()
            assertEquals(session.token, restored.session!!.token)
            assertEquals(listOf("revocation-secret"), restored.revocations)
            val stored = context.getSharedPreferences(name, 0).all.toString()
            assertFalse(stored.contains("secret-token")); assertFalse(stored.contains("revocation-secret"))
        } finally { context.deleteSharedPreferences(name) }
    }
}
