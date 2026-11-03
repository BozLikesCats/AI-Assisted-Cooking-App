package com.group26.aicooking.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.SpecialRequirement
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.data.local.entity.FavoriteEntity
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomLocalStorageTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun favoriteSourceAndUndoKeepOriginalVersionTimestampAndOrdering() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            var clock = 10L
            val favorites = RoomFavoriteRepository(db.favoriteDao()) { clock++ }
            val original = RecipeSourceInput.fromRecipe(recipe("themealdb-undo"))
            favorites.save(original.recipe, original.metadata())
            favorites.save(recipe("themealdb-second"))
            val saved = favorites.getById(original.recipe.id)!!
            assertEquals(original, RecipeSourceInput.fromSaved(saved))
            favorites.remove(original.recipe.id)
            assertTrue(favorites.restore(saved))
            assertEquals(saved, favorites.getById(original.recipe.id))
            assertEquals(listOf("themealdb-second", original.recipe.id), favorites.observeAll().first().map { it.recipe.id })
            favorites.remove(original.recipe.id)
            favorites.save(original.recipe.copy(title = "Updated original"), original.metadata().copy(version = "new-version"))
            assertFalse(favorites.restore(saved))
            assertEquals("Updated original", favorites.getById(original.recipe.id)!!.recipe.title)
            assertEquals("new-version", favorites.getById(original.recipe.id)!!.source!!.version)
        } finally { db.close() }
    }

    @Test fun legacyFavoriteJsonRemainsReadableAndCorruptionDoesNotEraseRecords() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val favorites = RoomFavoriteRepository(db.favoriteDao())
            val legacy = FavoriteEntity("legacy", "Old soup", null, null, null, 42L,
                """{"id":"legacy","title":"Old soup","rawInstructions":"Serve the soup."}""")
            db.favoriteDao().insert(legacy)
            val saved = favorites.getById("legacy")!!
            assertNull(saved.source)
            assertEquals("Serve the soup.", RecipeSourceInput.fromSaved(saved).rawText)
            favorites.save(recipe("healthy"))
            val broken = legacy.copy(recipeId = "broken", recipeSnapshotJson = "{invalid-json")
            db.favoriteDao().insert(broken)
            assertTrue(runCatching { favorites.observeAll().first() }.isFailure)
            assertEquals(broken, db.favoriteDao().getByRecipeId("broken"))
            assertEquals(legacy, db.favoriteDao().getByRecipeId("legacy"))
            assertNotNull(favorites.getById("healthy"))
        } finally { db.close() }
    }

    @Test fun multipleFavoritesKeepFullSnapshotsWithoutDuplicates() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            var clock = 100L
            val favorites = RoomFavoriteRepository(db.favoriteDao()) { clock++ }
            val first = recipe("themealdb-1")
            val second = recipe("themealdb-2").copy(title = "Second recipe")

            assertTrue(favorites.save(first))
            assertTrue(favorites.save(second))
            assertFalse(favorites.save(first.copy(title = "Changed remotely")))
            assertEquals(listOf(second, first), favorites.observeAll().first().map { it.recipe })
            assertEquals(100L, favorites.getById(first.id)!!.savedAtEpochMillis)
            assertTrue(favorites.observeIsFavorite(first.id).first())

            assertTrue(favorites.remove(first.id))
            assertFalse(favorites.remove(first.id))
            assertFalse(favorites.observeIsFavorite(first.id).first())
            assertNull(favorites.getById(first.id))
            assertEquals(listOf(second), favorites.observeAll().first().map { it.recipe })
        } finally {
            db.close()
        }
    }

    @Test fun preferencesSaveReplaceAndClear() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val preferences = RoomUserPreferencesRepository(db.userPreferencesDao())
            assertEquals(UserPreferences(), preferences.get())
            val selected = UserPreferences(
                time = "10–30 min",
                flavors = setOf("Sweet", "Spicy"),
                diets = setOf("Vegetarian", "Low calorie"),
                cuisines = setOf("Italian", "Indian"),
                defaultCategory = "Seafood",
                defaultArea = "Japanese",
                requiredIngredients = listOf("garlic", "tomato"),
                excludedIngredients = listOf("mushroom"),
                specialRequirements = setOf(SpecialRequirement.ALCOHOL_FREE, SpecialRequirement.VEGAN),
            )
            preferences.save(selected)
            assertEquals(selected, preferences.observe().first())
            preferences.save(UserPreferences(specialRequirements = setOf(SpecialRequirement.DAIRY_FREE)))
            assertEquals(setOf(SpecialRequirement.DAIRY_FREE), preferences.get().specialRequirements)
            assertEquals(emptySet<String>(), preferences.get().diets)
            preferences.clear()
            assertEquals(UserPreferences(), preferences.observe().first())
        } finally {
            db.close()
        }
    }

    @Test fun favoritesAndPreferencesSurviveDatabaseReopen() = runBlocking {
        val name = "local-storage-test-${UUID.randomUUID()}.db"
        val expectedRecipe = recipe("themealdb-3")
        val expectedPreferences = UserPreferences(
            time = "10–30 min",
            flavors = setOf("Sweet", "Spicy"),
            diets = setOf("Vegetarian", "Low calorie"),
            cuisines = setOf("Italian", "Indian"),
            excludedIngredients = listOf("pork"),
            specialRequirements = setOf(SpecialRequirement.HALAL_FRIENDLY),
        )
        try {
            Room.databaseBuilder(context, AppDatabase::class.java, name).build().let { db ->
                try {
                    RoomFavoriteRepository(db.favoriteDao()) { 500L }.save(expectedRecipe)
                    RoomUserPreferencesRepository(db.userPreferencesDao()).save(expectedPreferences)
                } finally {
                    db.close()
                }
            }
            Room.databaseBuilder(context, AppDatabase::class.java, name).build().let { db ->
                try {
                    assertEquals(expectedRecipe, RoomFavoriteRepository(db.favoriteDao()).getById(expectedRecipe.id)?.recipe)
                    assertEquals(expectedPreferences, RoomUserPreferencesRepository(db.userPreferencesDao()).get())
                } finally {
                    db.close()
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun corruptedPreferenceJsonIsNotReplacedAndFavoritesRemainIntact() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val favorites = RoomFavoriteRepository(db.favoriteDao())
            val savedRecipe = recipe("corruption-test")
            favorites.save(savedRecipe)
            val preferences = RoomUserPreferencesRepository(db.userPreferencesDao())
            preferences.save(UserPreferences(time = "30–60 min", flavors = setOf("Sour")))
            val corrupted = db.userPreferencesDao().get()!!.copy(flavorsJson = "[not valid JSON]")
            db.userPreferencesDao().upsert(corrupted)
            val failure = runCatching { preferences.get() }.exceptionOrNull()
            assertTrue(failure is kotlinx.serialization.SerializationException)
            assertEquals(corrupted, db.userPreferencesDao().get())
            assertEquals(savedRecipe, favorites.getById(savedRecipe.id)?.recipe)
        } finally { db.close() }
    }

    private fun recipe(id: String) = Recipe(
        id = id,
        title = "Tomato soup",
        category = "Vegetarian",
        cuisine = "Italian",
        minutes = 30,
        description = "Warm soup",
        ingredients = listOf(Ingredient("tomato", "2 cups", "17", description = "Fresh tomatoes")),
        steps = listOf(Step("step-1", "Simmer the tomatoes.", "Use low heat.", 60, "The soup is simmering.")),
        alternateTitle = "Soup",
        country = "Italy",
        imageUrl = "https://example.com/soup.jpg",
        tags = listOf("Soup", "Vegetarian"),
        rawInstructions = "Simmer the tomatoes for one minute.",
        youtubeUrl = "https://example.com/video",
        sourceUrl = "https://example.com/recipe",
        imageSourceUrl = "https://example.com/image",
        creativeCommonsConfirmed = "Yes",
        dateModified = "2026-10-28",
    )
}
