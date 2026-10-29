package com.group26.aicooking

import com.group26.aicooking.ai.FixedAiGatewayClient
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.recipe.*
import com.group26.aicooking.ui.whatcanicook.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class CuisineRecipeStateTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    private fun recipe(id: String, title: String, cuisine: String, category: String = "Vegetarian") =
        Recipe("themealdb-$id", title, category, cuisine, ingredients = listOf(Ingredient("tomato", "1")),
            rawInstructions = "Prepare $title.\nServe it.")

    private inner class Source : RecipeDataSource {
        var catalog = listOf(recipe("it", "Italian soup", "Italian"), recipe("gb", "British soup", "British"),
            recipe("ch", "Chinese soup", "Chinese"))
        var areas = listOf(" Italian ", "British")
        val requests = mutableListOf<String>()
        var failure: String? = null
        var slow: String? = null
        private suspend fun request(value: String) {
            requests += value
            if (value == slow) withContext(NonCancellable) { delay(1_000) }
            if (value == failure) throw IOException("Scripted failure")
        }
        override suspend fun getRecipes(query: String, category: String): List<Recipe> {
            request("browse:$query:$category")
            return catalog.filter { it.cuisine == "Chinese" && it.title.contains(query, true) && (category == "All" || category == it.category) }
        }
        override suspend fun getCategories(): List<String> { request("categories"); return listOf("Vegetarian") }
        override suspend fun listAreas(): List<String> { request("areas"); return areas }
        override suspend fun findByArea(area: String): List<RecipePreview> {
            request("area:$area")
            return catalog.filter { it.cuisine == area }.map { RecipePreview(it.id, it.title) }
        }
        override suspend fun findByName(name: String): List<RecipePreview> {
            request("name:$name")
            return catalog.filter { it.title.contains(name, true) }.map { RecipePreview(it.id, it.title) }
        }
        override suspend fun findByCategory(category: String): List<RecipePreview> {
            request("category:$category")
            return catalog.filter { it.category == category }.map { RecipePreview(it.id, it.title) }
        }
        override suspend fun getRecipe(id: String): Recipe? { request("detail:$id"); return catalog.find { it.id == id } }
    }

    @Test fun savedCuisinesWaitForBrowseAndPreviewsOnlyLoadDetailsOnSelection() = runTest(dispatcher) {
        val source = Source()
        val vm = RecipeViewModel(source)
        advanceUntilIdle()
        val preferences = UserPreferences(cuisines = setOf(" italian ", "British"))
        val previous = source.requests.toList()
        vm.onPreferencesSaved(preferences)
        advanceUntilIdle()
        assertEquals(previous, source.requests)
        vm.onBrowseVisible(preferences)
        advanceUntilIdle()
        assertEquals(listOf("British", "Italian"), vm.state.value.appliedCuisines)
        assertEquals(listOf("British soup", "Italian soup"), vm.state.value.visibleRecipes.map { it.title })
        assertEquals(listOf("themealdb-ch"), vm.state.value.loadedRecipes.map { it.id })
        assertTrue(vm.state.value.recipes.all { it.rawInstructions == null && it.ingredients.isEmpty() && it.steps.isEmpty() && it.minutes == null })
        assertTrue(source.requests.none { it.startsWith("detail:") })
        val count = source.requests.size
        vm.onBrowseHidden(); vm.onBrowseVisible(preferences); vm.onPreferencesSaved(preferences)
        advanceUntilIdle()
        assertEquals(count, source.requests.size)
        vm.loadDetail("themealdb-it"); advanceUntilIdle()
        assertEquals("themealdb-it", vm.detail.value.source?.recipe?.id)
        assertEquals(source.catalog.first().rawInstructions, vm.detail.value.source?.rawText)
        assertEquals(1, source.requests.count { it == "detail:themealdb-it" })
        vm.registerSource(RecipeSourceInput.fromRecipe(recipe("extra", "Extra", "Chinese")))
        assertTrue(vm.state.value.recipes.none { it.id == "themealdb-extra" })
    }

    @Test fun partialAndEntirelyUnsupportedSelectionsNeverBroadenTheSearch() = runTest(dispatcher) {
        val source = Source()
        val vm = RecipeViewModel(source)
        advanceUntilIdle(); source.requests.clear()
        vm.onBrowseVisible(UserPreferences(cuisines = setOf("Italian", "Mediterranean", "Unknown")))
        advanceUntilIdle()
        assertEquals(listOf("Mediterranean", "Unknown"), vm.state.value.unsupportedCuisines)
        assertEquals(listOf("Italian soup"), vm.state.value.visibleRecipes.map { it.title })
        assertEquals(listOf("areas", "area:Italian"), source.requests)
        source.requests.clear()
        vm.onPreferencesSaved(UserPreferences(cuisines = setOf("Mediterranean")))
        advanceUntilIdle()
        assertEquals(ContentStatus.READY, vm.state.value.status)
        assertTrue(vm.state.value.recipes.isEmpty())
        assertEquals(listOf("Mediterranean"), vm.state.value.unsupportedCuisines)
        assertTrue(source.requests.isEmpty())
    }

    @Test fun searchAndCategoryCombineWithCuisineAndClearSearchKeepsThePreference() = runTest(dispatcher) {
        val source = Source()
        val vm = RecipeViewModel(source)
        advanceUntilIdle()
        vm.onBrowseVisible(UserPreferences(cuisines = setOf("Italian", "British")))
        advanceUntilIdle(); source.requests.clear()
        vm.onEvent(RecipeEvent.SelectCategory("Vegetarian"))
        vm.onEvent(RecipeEvent.Search("Italian"))
        advanceUntilIdle()
        assertEquals(listOf("Italian soup"), vm.state.value.visibleRecipes.map { it.title })
        assertEquals("Vegetarian", vm.state.value.recipes.single().category)
        assertEquals(1, source.requests.count { it == "name:Italian" })
        assertEquals(1, source.requests.count { it == "category:Vegetarian" })
        vm.onEvent(RecipeEvent.ClearFilters); advanceUntilIdle()
        assertEquals(2, vm.state.value.visibleRecipes.size)
        assertEquals(setOf("Italian", "British"), vm.state.value.savedPreferences.cuisines)
        vm.onEvent(RecipeEvent.Search("missing")); advanceUntilIdle()
        assertEquals(ContentStatus.READY, vm.state.value.status)
        assertTrue(vm.state.value.recipes.isEmpty())
    }

    @Test fun clearingCuisinesPreservesNameAndCategoryAndReturnsToBasicBrowse() = runTest(dispatcher) {
        val source = Source()
        val vm = RecipeViewModel(source)
        advanceUntilIdle()
        vm.onBrowseVisible(UserPreferences(cuisines = setOf("Italian")))
        vm.onEvent(RecipeEvent.Search("Chinese"))
        vm.onEvent(RecipeEvent.SelectCategory("Vegetarian"))
        advanceUntilIdle()
        vm.onPreferencesSaved(UserPreferences())
        advanceUntilIdle()
        assertEquals(listOf("Chinese soup"), vm.state.value.visibleRecipes.map { it.title })
        assertEquals("browse:Chinese:Vegetarian", source.requests.last())
        assertTrue(vm.state.value.appliedCuisines.isEmpty())
    }

    @Test fun unappliedPreferencesUpdateWithoutRequestsAndIngredientResultsInvalidateOnlyOnChange() = runTest(dispatcher) {
        val source = Source()
        val vm = RecipeViewModel(source)
        advanceUntilIdle()
        val selected = UserPreferences(cuisines = setOf("Italian"))
        vm.onBrowseVisible(selected); advanceUntilIdle()
        val previous = source.requests.toList()
        val updated = selected.copy(time = "Under 10 min", diets = setOf("Vegetarian", "High protein"),
            flavors = setOf("Spicy"), excludedIngredients = listOf("egg"))
        vm.onPreferencesSaved(updated); advanceUntilIdle()
        assertEquals(previous, source.requests)
        assertTrue(vm.state.value.unappliedPreferences.any { it.contains("High protein") })
        assertTrue(vm.state.value.unappliedPreferences.any { it.contains("Under 10 min") })
        assertTrue(vm.state.value.unappliedPreferences.any { it.contains("Spicy") })
        assertTrue(vm.state.value.unappliedPreferences.any { it.contains("egg") })
        val ingredients = IngredientsViewModel(FixedAiGatewayClient())
        ingredients.onEvent(IngredientsEvent.AddSuggestion("tomato"))
        ingredients.onEvent(IngredientsEvent.Input("new input"))
        ingredients.onEvent(IngredientsEvent.Description("my description"))
        ingredients.onEvent(IngredientsEvent.Find(source.catalog))
        assertNotNull(ingredients.state.value.results)
        ingredients.onPreferencesSaved(updated)
        assertNull(ingredients.state.value.results)
        assertEquals(listOf("tomato"), ingredients.state.value.ingredients)
        assertEquals("new input", ingredients.state.value.input)
        assertEquals("my description", ingredients.state.value.description)
        ingredients.onEvent(IngredientsEvent.Find(source.catalog))
        ingredients.onPreferencesSaved(updated)
        assertEquals(source.catalog, ingredients.state.value.results)
    }

    @Test fun unsupportedIsDifferentFromNetworkFailureAndRetryRefreshesTheAreaList() = runTest(dispatcher) {
        val source = Source()
        val vm = RecipeViewModel(source)
        advanceUntilIdle()
        source.failure = "areas"
        vm.onBrowseVisible(UserPreferences(cuisines = setOf("Italian", "British")))
        advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, vm.state.value.status)
        assertTrue(vm.state.value.errorMessage!!.contains("Cuisine list"))
        source.failure = "area:Italian"
        vm.onEvent(RecipeEvent.Retry); vm.onEvent(RecipeEvent.Retry)
        advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, vm.state.value.status)
        assertTrue(vm.state.value.appliedCuisines.isEmpty())
        assertTrue(vm.state.value.errorMessage!!.contains("Cuisine search"))
        assertEquals(2, source.requests.count { it == "areas" })
        source.failure = null
        vm.onEvent(RecipeEvent.Retry); advanceUntilIdle()
        assertEquals(ContentStatus.READY, vm.state.value.status)
        assertEquals(3, source.requests.count { it == "areas" })
        source.areas = emptyList()
        vm.onEvent(RecipeEvent.Retry); advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, vm.state.value.status)
    }

    @Test fun aLateAreaOrAreaListResponseCannotOverwriteNewConditionsOrCache() = runTest(dispatcher) {
        val source = Source()
        val vm = RecipeViewModel(source)
        advanceUntilIdle()
        source.slow = "areas"
        vm.onBrowseVisible(UserPreferences(cuisines = setOf("Italian")))
        runCurrent()
        source.slow = null
        vm.onPreferencesSaved(UserPreferences(cuisines = setOf("British")))
        advanceUntilIdle()
        assertEquals(listOf("British soup"), vm.state.value.recipes.map { it.title })
        assertTrue(source.requests.none { it == "area:Italian" })
        source.slow = "area:Italian"
        vm.onPreferencesSaved(UserPreferences(cuisines = setOf("Italian")))
        runCurrent()
        vm.onPreferencesSaved(UserPreferences(cuisines = setOf("British")))
        advanceUntilIdle()
        assertEquals(listOf("British soup"), vm.state.value.recipes.map { it.title })
        assertEquals(listOf("themealdb-ch"), vm.state.value.loadedRecipes.map { it.id })
    }

    @Test fun resultsAreStablySortedAndCappedWithoutDetailFanOut() = runTest(dispatcher) {
        val source = Source()
        source.catalog = (65 downTo 1).map { recipe(it.toString().padStart(2, '0'), "Same title", "Italian") }
        val vm = RecipeViewModel(source)
        advanceUntilIdle()
        vm.onBrowseVisible(UserPreferences(cuisines = setOf("Italian")))
        advanceUntilIdle()
        assertEquals(65, vm.state.value.totalCandidateCount)
        assertEquals(60, vm.state.value.recipes.size)
        assertEquals("themealdb-01", vm.state.value.recipes.first().id)
        assertEquals("themealdb-60", vm.state.value.recipes.last().id)
        assertTrue(vm.state.value.loadedRecipes.isEmpty())
        assertTrue(source.requests.none { it.startsWith("detail:") })
    }
}
