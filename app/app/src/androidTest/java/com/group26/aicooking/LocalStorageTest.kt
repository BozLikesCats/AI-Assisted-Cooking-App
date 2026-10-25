package com.group26.aicooking

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.local.*
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class LocalStorageTest {
    @Test fun diskReopenPreservesPreferencesAndOneCompleteSnapshotPerRecipe() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "storage-test-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, CookingDatabase::class.java, name).build()
        var db = open()
        try {
            val preference = PreferenceRecord(time = "10–30 min", flavors = setOf("Spicy", "Sweet"),
                diets = setOf("Vegetarian"), cuisines = setOf("Chinese"))
            val source = RecipeSourceInput.sample(PrototypeFixtures.recipe(DemoRecipeDataSource.recipes.first()))
            val record = SavedRecipeRecord(source.recipe.id, source.recipe.title, LocalSnapshots.encode(SavedRecipeSnapshot(source)), 1)
            db.localData().savePreferences(preference)
            db.localData().saveRecipe(record)
            db.localData().saveRecipe(record.copy(savedAt = 2))
            db.close()
            db = open()
            assertEquals(preference, db.localData().preferences())
            val restored = db.localData().savedRecipes().first().single()
            assertEquals(2L, restored.savedAt)
            assertEquals(source, LocalSnapshots.decode(restored.snapshot).source)
            db.localData().removeRecipe(source.recipe.id)
            db.localData().savePreferences(PreferenceRecord())
            db.close()
            db = open()
            assertTrue(db.localData().savedRecipes().first().isEmpty())
            assertEquals(PreferenceRecord(), db.localData().preferences())
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
