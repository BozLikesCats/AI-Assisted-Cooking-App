package com.group26.aicooking

import androidx.lifecycle.ViewModelStore
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.usecase.recipesMatchingPreferences
import com.group26.aicooking.ui.planner.mealRecommendations
import com.group26.aicooking.ui.startup.*
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class StartupRecommendationTest {
    @get:Rule val main = MainDispatcherRule()

    @Test fun mealRecommendationsFilterPreferencesBeforeRankingTheSelectedMeal() {
        val eligible = Recipe("base", "Main dish", cuisine = "Italian", ingredients = listOf(Ingredient("tomato", "2")))
        val morning = eligible.copy(id = "morning", title = "Breakfast toast", category = "Breakfast")
        val lunch = eligible.copy(id = "lunch", title = "Lunch bowl", tags = listOf("Lunch"))
        val dinner = eligible.copy(id = "dinner", title = "Dinner pasta", tags = listOf("Dinner"))
        val excluded = morning.copy(id = "excluded", cuisine = "British")
        val missingIngredients = morning.copy(id = "incomplete", ingredients = emptyList())
        val catalog = listOf(eligible, morning, lunch, dinner, excluded, missingIngredients)
        val preferences = UserPreferences(cuisines = setOf("Italian"))
        val signals = RecommendationSignals(favoriteIds = setOf(excluded.id, eligible.id))
        assertEquals(morning, mealRecommendations(catalog, preferences, Meal.BREAKFAST, signals).first())
        assertEquals(lunch, mealRecommendations(catalog, preferences, Meal.LUNCH, signals).first())
        assertEquals(dinner, mealRecommendations(catalog, preferences, Meal.DINNER, signals).first())
        assertEquals(setOf(eligible, morning, lunch, dinner),
            mealRecommendations(catalog, preferences, Meal.BREAKFAST, signals).toSet())
    }
    private val breakfast = Recipe("breakfast", "Morning toast", category = "Breakfast", cuisine = "Italian", minutes = 15,
        ingredients = listOf(Ingredient("Tomato", "1")), steps = listOf(Step("s", "Slice and serve.")),
        support = RecipeSupport(flavors = mapOf("Sweet" to RecipeFactSource("https://example.com/recipe", "2026-10-30")),
            estimatedDifficulty = RecipeDifficulty.EASY, flavorAssessmentComplete = true))
    private val dinner = breakfast.copy(id = "dinner", title = "Evening bowl", category = "Vegetarian")

    @Test fun firstRecommendationCapturesTheEqualCandidatePoolForItsReason() = runBlocking {
        val store = ViewModelStore()
        var reads = 0
        val source = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String): List<Recipe> {
                reads++
                return listOf(dinner, dinner.copy(id = "other"))
            }
        }
        val vm = StartupRecommendationViewModel(source, now = { LocalTime.NOON })
        store.put("startup", vm)
        try {
            vm.load(UserPreferences())
            val result = withTimeout(5_000) { vm.state.first { it.status == StartupRecommendationStatus.READY } }
            assertEquals(2, result.equivalentCount)
            vm.load(UserPreferences(), RecommendationSignals(lastViewed = mapOf(dinner.id to 10L),
                cookingHistory = mapOf(dinner.id to CookingHistory(lastCompletedAt = 20L))))
            assertEquals(1, reads)
            assertEquals(result, vm.state.value)
        } finally { store.clear() }
    }

    @Test fun allEditableAccountPreferencesAreCheckedBeforeTimeSelection() {
        val preferences = UserPreferences(time = "10–30 min", cuisines = setOf("Italian"), flavors = setOf("Sweet"),
            diets = setOf("Vegetarian"), difficulties = setOf("Easy"))
        val rejected = listOf(breakfast.copy(id = "wrong-cuisine", cuisine = "Chinese"),
            breakfast.copy(id = "too-slow", minutes = 90),
            breakfast.copy(id = "wrong-flavor", support = breakfast.support.copy(flavors = emptyMap())),
            breakfast.copy(id = "meat", ingredients = listOf(Ingredient("Chicken", "1"))),
            breakfast.copy(id = "too-hard", support = breakfast.support.copy(estimatedDifficulty = RecipeDifficulty.HARD)),
            breakfast.copy(id = "unknown-flavor", support = RecipeSupport()))
        assertEquals(listOf(breakfast), recipesMatchingPreferences(rejected + breakfast, preferences))
        val allowed = recipesMatchingPreferences(listOf(breakfast.copy(cuisine = "Chinese"), dinner), preferences)
        assertEquals(dinner, selectStartupRecipe(allowed, LocalTime.of(7, 0), Random(1)))
    }

    @Test fun matchingTimeWinsAndMissingTimeFallsBackOnlyWithinPreferencePool() {
        val dessert = breakfast.copy(id = "dessert", category = "Dessert")
        val recipes = listOf(breakfast, dinner, dessert)
        for (hour in 0..23) {
            val expected = when (hour) { in 6..9 -> breakfast; in 0..5, in 15..16, in 21..23 -> dessert; else -> null }
            val selected = selectStartupRecipe(recipes, LocalTime.of(hour, 30), Random(4))!!
            if (expected != null) assertEquals(expected, selected) else assertNotEquals(breakfast.id, selected.id)
        }
        assertEquals(dinner, selectStartupRecipe(listOf(dinner, dinner), LocalTime.of(8, 0)))
        assertNull(selectStartupRecipe(emptyList(), LocalTime.NOON))
    }

    @Test fun missingMatchesShowGentlePromptAndDismissalStaysConsumed() = runBlocking {
        val store = ViewModelStore()
        val vm = StartupRecommendationViewModel(DemoRecipeDataSource(), now = { LocalTime.NOON }).also { store.put("startup", it) }
        try {
            val preferences = UserPreferences(time = "Under 10 min")
            vm.load(preferences)
            withTimeout(5_000) { vm.state.first { it.status == StartupRecommendationStatus.NO_MATCH } }
            assertNull(vm.state.value.recipe)
            assertNull(vm.dismiss())
            vm.load(UserPreferences())
            assertEquals(StartupRecommendationStatus.FINISHED, vm.state.value.status)
        } finally { store.clear() }
    }

    @Test fun fallbackHasNeutralTitleAndLoadsOnlyOnceForSamePreferences() = runBlocking {
        var reads = 0
        val source = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String): List<Recipe> { reads++; return listOf(dinner) }
        }
        val store = ViewModelStore()
        val vm = StartupRecommendationViewModel(source, now = { LocalTime.of(7, 0) }).also { store.put("startup", it) }
        try {
            vm.load(UserPreferences())
            withTimeout(5_000) { vm.state.first { it.status == StartupRecommendationStatus.READY } }
            assertEquals(dinner, vm.state.value.recipe)
            assertEquals(StartupRecommendationKind.PREFERENCES, vm.state.value.kind)
            vm.load(UserPreferences())
            assertEquals(1, reads)
        } finally { store.clear() }
    }

    @Test fun manualRecommendationUsesTheCurrentTimeAndKeepsTheOnlyEligibleRecipe() = runBlocking {
        var time = LocalTime.of(7, 0)
        var recipes = listOf(breakfast, dinner, dinner.copy(id = "other", cuisine = "Chinese"))
        val source = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String) = recipes
        }
        val store = ViewModelStore()
        val vm = StartupRecommendationViewModel(source, now = { time }).also { store.put("startup", it) }
        val preferences = UserPreferences(cuisines = setOf("Italian"))
        try {
            vm.load(preferences)
            assertEquals(breakfast, withTimeout(5_000) { vm.state.first { it.status == StartupRecommendationStatus.READY } }.recipe)
            time = LocalTime.NOON
            vm.recommendAnother(preferences)
            val next = withTimeout(5_000) { vm.state.first { it.status == StartupRecommendationStatus.READY } }
            assertEquals(dinner, next.recipe)
            assertEquals(StartupRecommendationKind.GENERAL, next.kind)
            recipes = recipes.drop(1)
            vm.recommendAnother(preferences)
            val only = withTimeout(5_000) { vm.state.first { it.status == StartupRecommendationStatus.NO_ALTERNATIVE } }
            assertEquals(dinner, only.recipe)
        } finally { store.clear() }
    }

    @Test fun anotherPickIsTimeFirstAndNeverRepeatsOrRelaxesSavedRestrictions() = runBlocking {
        val saved = breakfast.copy(id = "saved")
        val viewed = dinner.copy(id = "viewed")
        val anotherBreakfast = breakfast.copy(id = "second-breakfast")
        val downranked = breakfast.copy(id = "downranked")
        val meat = breakfast.copy(id = "meat", ingredients = listOf(Ingredient("Chicken", "1")))
        val noIngredientDetails = breakfast.copy(id = "unknown", ingredients = emptyList())
        val recipes = listOf(saved, viewed, breakfast, anotherBreakfast, dinner, downranked, meat, noIngredientDetails)
        val signals = RecommendationSignals(favoriteIds = setOf(saved.id), lastViewed = mapOf(viewed.id to 10L),
            cookingHistory = mapOf(meat.id to CookingHistory(lastCompletedAt = 20L)), lessRecommendedIds = setOf(downranked.id))
        val source = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String) = recipes
        }
        val store = ViewModelStore()
        val vm = StartupRecommendationViewModel(source, now = { LocalTime.of(8, 0) }, random = Random(10))
            .also { store.put("startup", it) }
        val preferences = UserPreferences(specialRequirements = setOf(SpecialRequirement.VEGETARIAN))
        suspend fun ready() = withTimeout(5_000) { vm.state.first { it.status == StartupRecommendationStatus.READY } }
        suspend fun another(): StartupRecommendationState {
            vm.recommendAnother(preferences, signals)
            return ready()
        }
        try {
            vm.load(preferences, signals)
            val morning = listOf(ready(), another())
            assertEquals(setOf(breakfast, anotherBreakfast), morning.map { it.recipe }.toSet())
            assertTrue(morning.all { it.kind == StartupRecommendationKind.BREAKFAST })
            val other = listOf(another(), another())
            assertEquals(setOf(viewed, dinner), other.map { it.recipe }.toSet())
            assertTrue(other.all { it.kind == StartupRecommendationKind.PREFERENCES })
            repeat(2) {
                vm.recommendAnother(preferences, signals)
                val finished = withTimeout(5_000) { vm.state.first { it.status != StartupRecommendationStatus.LOADING } }
                assertEquals(StartupRecommendationStatus.NO_ALTERNATIVE, finished.status)
                assertEquals(other.last().recipe, finished.recipe)
            }
            vm.load(preferences.copy(time = "10–30 min"), signals)
            assertTrue(ready().recipe in setOf(breakfast, anotherBreakfast))
        } finally { store.clear() }
    }

    @Test fun favoriteUpdateDuringAnotherPickKeepsTheRequestAndDoesNotResetShownRecipes() = runBlocking {
        val inFlight = CompletableDeferred<Unit>()
        val newlySaved = dinner.copy(id = "saved")
        var reads = 0
        val source = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String): List<Recipe> {
                if (++reads == 2) inFlight.await()
                return listOf(breakfast, newlySaved, dinner)
            }
        }
        val initialSignals = RecommendationSignals()
        val updatedSignals = initialSignals.copy(favoriteIds = setOf(newlySaved.id))
        val preferences = UserPreferences()
        val store = ViewModelStore()
        val vm = StartupRecommendationViewModel(source, now = { LocalTime.of(8, 0) }).also { store.put("startup", it) }
        suspend fun ready() = withTimeout(5_000) { vm.state.first { it.status == StartupRecommendationStatus.READY } }
        try {
            vm.load(preferences, initialSignals)
            assertEquals(breakfast, ready().recipe)
            vm.recommendAnother(preferences, initialSignals)
            vm.load(preferences, updatedSignals)
            assertEquals(dinner, ready().recipe)
            vm.recommendAnother(preferences, updatedSignals)
            val finished = withTimeout(5_000) { vm.state.first { it.status != StartupRecommendationStatus.LOADING } }
            assertEquals(StartupRecommendationStatus.NO_ALTERNATIVE, finished.status)
            assertEquals(dinner, finished.recipe)
        } finally { store.clear() }
    }

    @Test fun changedSavedPreferencesCancelStaleSelectionAndLoadFailuresAreNotNoMatches() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var reads = 0
        val source = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String): List<Recipe> {
                if (++reads == 1) gate.await()
                return listOf(breakfast)
            }
        }
        val store = ViewModelStore()
        val vm = StartupRecommendationViewModel(source).also { store.put("startup", it) }
        try {
            vm.load(UserPreferences())
            vm.load(UserPreferences(cuisines = setOf("Chinese")))
            gate.complete(Unit)
            withTimeout(5_000) { vm.state.first { it.status == StartupRecommendationStatus.NO_MATCH } }
            assertNull(vm.state.value.recipe)
            val failed = StartupRecommendationViewModel(object : RecipeDataSource {
                override suspend fun getRecipes(query: String, category: String): List<Recipe> = error("Catalogue unavailable")
            }).also { store.put("failed", it) }
            failed.load(UserPreferences())
            assertEquals(StartupRecommendationStatus.FINISHED, failed.state.value.status)
        } finally { store.clear() }
    }
}
