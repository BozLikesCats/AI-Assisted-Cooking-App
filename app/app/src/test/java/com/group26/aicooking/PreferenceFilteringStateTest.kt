package com.group26.aicooking

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.recipe.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PreferenceFilteringStateTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }
    private fun recipe(index: Int) = Recipe("themealdb-$index", "Recipe ${index.toString().padStart(3, '0')}",
        "Vegetarian", "Italian", 20, ingredients = listOf(Ingredient("tomato")), rawInstructions = "Original $index. Serve.")
    private inner class Source(size: Int = 65) : RecipeDataSource {
        var catalog = (1..size).map(::recipe)
        var baseFull = false
        var failure: String? = null
        var missing: String? = null
        var slow: String? = null
        val calls = mutableListOf<String>()
        override suspend fun getRecipes(query: String, category: String): List<Recipe> {
            calls += "base:$query:$category"
            return if (baseFull) catalog.filter { it.title.contains(query, true) && (category == "All" || it.category == category) } else emptyList()
        }
        override suspend fun listAreas(): List<String> { calls += "areas"; return listOf("Italian") }
        override suspend fun findByArea(area: String): List<RecipePreview> {
            calls += "area:$area"
            return catalog.map { RecipePreview(it.id, it.title, category = it.category, cuisine = it.cuisine) }
        }
        override suspend fun findByName(name: String) = catalog.filter { it.title.contains(name, true) }.map { RecipePreview(it.id, it.title) }
        override suspend fun findByCategory(category: String) = catalog.filter { it.category == category }.map { RecipePreview(it.id, it.title) }
        override suspend fun getRecipe(id: String): Recipe? {
            calls += id
            val result = catalog.find { it.id == id }
            if (id == slow) withContext(NonCancellable) { delay(1_000) } else delay(1)
            if (id == failure) throw IOException("Detail failure")
            return result.takeUnless { id == missing }
        }
    }
    private val selected = UserPreferences(cuisines = setOf("Italian"), diets = setOf("Vegetarian"))

    @Test fun quickFavoriteKeepsCompleteSnapshotsAndRetriesMissingAssessedDetails() = runTest(dispatcher) {
        val source = Source(2).apply { missing = "themealdb-1" }
        val vm = RecipeViewModel(source, selected)
        advanceUntilIdle()
        val before = vm.state.value
        assertEquals(ContentStatus.READY, before.status)
        val calls = source.calls.toList()
        source.catalog = source.catalog.map { it.copy(rawInstructions = "New instructions for ${it.id}.") }
        val assessed = vm.favoriteSource(before.recipes.single())
        assertEquals(recipe(2).rawInstructions, assessed.rawText)
        assertEquals(calls, source.calls)
        source.missing = null
        val recovered = vm.favoriteSource(before.unverified.single())
        assertEquals(source.catalog.first().rawInstructions, recovered.rawText)
        assertEquals(calls + "themealdb-1", source.calls)
        // Startup recommendations can already carry their own complete displayed version.
        assertEquals(source.catalog.last().rawInstructions, vm.favoriteSource(source.catalog.last()).rawText)
        assertEquals(before, vm.state.value)
        assertNull(vm.detail.value.source)
    }

    @Test fun shuffleOnlyReordersCurrentResultsAndKeepsSearchAndCategory() = runTest(dispatcher) {
        val source = Source(5).apply { baseFull = true }
        val vm = RecipeViewModel(source)
        val loading = vm.state.value
        vm.onEvent(RecipeEvent.Shuffle)
        assertEquals(loading, vm.state.value)
        advanceUntilIdle()

        fun checkShuffle() {
            val before = vm.state.value
            val calls = source.calls.toList()
            vm.onEvent(RecipeEvent.Shuffle)
            val after = vm.state.value
            assertEquals(before.recipes.toSet(), after.recipes.toSet())
            assertEquals(before, after.copy(recipes = before.recipes))
            if (before.visibleRecipes.size > 1) assertNotEquals(before.visibleRecipes, after.visibleRecipes)
            else assertEquals(before, after)
            assertEquals(calls, source.calls)
        }

        repeat(5) { checkShuffle() }
        vm.onEvent(RecipeEvent.SelectCategory("Vegetarian"))
        vm.onEvent(RecipeEvent.Search("Recipe 00")); advanceUntilIdle()
        vm.registerSource(RecipeSourceInput.fromRecipe(recipe(99).copy(category = "Seafood")))
        checkShuffle()
        vm.onEvent(RecipeEvent.Search("Recipe 001")); advanceUntilIdle()
        checkShuffle()
        vm.onEvent(RecipeEvent.Search("missing")); advanceUntilIdle()
        checkShuffle()
    }

    @Test fun shuffleKeepsAssessedGroupsProgressAndCachedDetailsWithoutRequests() = runTest(dispatcher) {
        val source = Source(25).apply { catalog = catalog.mapIndexed { index, recipe ->
            if (index < 2) recipe.copy(minutes = null) else recipe
        } }
        val vm = RecipeViewModel(source, selected.copy(time = "10–30 min"))
        advanceUntilIdle()
        assertEquals(18, vm.state.value.recipes.size)
        assertEquals(2, vm.state.value.unverified.size)
        assertEquals(5, vm.state.value.pendingCount)
        val calls = source.calls.toList()
        repeat(5) {
            val before = vm.state.value
            vm.onEvent(RecipeEvent.Shuffle)
            val after = vm.state.value
            assertNotEquals(before.recipes, after.recipes)
            assertNotEquals(before.unverified, after.unverified)
            assertEquals(before.recipes.toSet(), after.recipes.toSet())
            assertEquals(before.unverified.toSet(), after.unverified.toSet())
            assertEquals(before, after.copy(recipes = before.recipes, unverified = before.unverified))
            assertEquals(calls, source.calls)
        }
        vm.loadDetail("themealdb-3"); advanceUntilIdle()
        assertEquals(source.catalog[2].rawInstructions, vm.detail.value.source!!.rawText)
        assertEquals(calls, source.calls)
        vm.onEvent(RecipeEvent.ContinueChecking); runCurrent()
        val checking = vm.state.value
        assertTrue(checking.batchLoading)
        vm.onEvent(RecipeEvent.Shuffle)
        assertEquals(checking, vm.state.value)
        advanceUntilIdle()
    }

    @Test fun batchesAreManualBoundedAndDoNotPolluteLoadedSources() = runTest(dispatcher) {
        val source = Source()
        val vm = RecipeViewModel(source); advanceUntilIdle()
        vm.onBrowseVisible(selected); advanceUntilIdle()
        assertEquals(20, vm.state.value.evaluatedCount)
        assertEquals(40, vm.state.value.pendingCount)
        assertEquals(65, vm.state.value.totalCandidateCount)
        assertEquals(20, source.calls.count { it.startsWith("themealdb-") })
        assertTrue(source.catalog.all { vm.sourceFor(it) == null })
        vm.onEvent(RecipeEvent.ContinueChecking); vm.onEvent(RecipeEvent.ContinueChecking)
        advanceUntilIdle()
        assertEquals(40, vm.state.value.evaluatedCount)
        vm.onEvent(RecipeEvent.ContinueChecking); advanceUntilIdle()
        vm.onEvent(RecipeEvent.ContinueChecking); advanceUntilIdle()
        assertEquals(60, vm.state.value.evaluatedCount)
        assertEquals(0, vm.state.value.pendingCount)
        assertEquals(60, source.calls.count { it.startsWith("themealdb-") })
        assertEquals(1, source.calls.count { it == "areas" })
        assertEquals(1, source.calls.count { it == "area:Italian" })
        assertTrue(source.catalog.all { vm.sourceFor(it) == null })
        vm.loadDetail("themealdb-1"); advanceUntilIdle()
        assertEquals(1, source.calls.count { it == "themealdb-1" })
        assertEquals(listOf("themealdb-1"), source.catalog.filter { vm.sourceFor(it) != null }.map { it.id })
    }

    @Test fun savedChangesWaitForBrowseAndReuseDetailsForTimeAndFlavorEdits() = runTest(dispatcher) {
        val source = Source(25)
        val vm = RecipeViewModel(source); advanceUntilIdle()
        val before = source.calls.toList()
        vm.onPreferencesSaved(selected); advanceUntilIdle()
        assertEquals(before, source.calls)
        vm.onBrowseVisible(selected); advanceUntilIdle()
        val after = source.calls.toList()
        vm.onBrowseHidden()
        val changed = selected.copy(time = "30–60 min")
        vm.onPreferencesSaved(changed); advanceUntilIdle()
        assertEquals(after, source.calls)
        vm.onBrowseVisible(changed); advanceUntilIdle()
        assertEquals(20, vm.state.value.excludedCount)
        assertEquals(5, vm.state.value.pendingCount)
        assertEquals(after, source.calls)
        vm.onPreferencesSaved(changed.copy(flavors = setOf("Spicy"), requiredIngredients = listOf("beef")))
        advanceUntilIdle()
        assertEquals(after, source.calls)
        assertEquals(20, vm.state.value.evaluatedCount)
        vm.onBrowseHidden(); vm.onBrowseVisible(vm.state.value.savedPreferences)
        vm.onPreferencesSaved(vm.state.value.savedPreferences); advanceUntilIdle()
        assertEquals(after, source.calls)
    }

    @Test fun firstAndLaterBatchFailuresCommitNothingAndRetryOnlyTheFailedBatch() = runTest(dispatcher) {
        val source = Source(45)
        val vm = RecipeViewModel(source); advanceUntilIdle()
        source.failure = "themealdb-3"
        vm.onBrowseVisible(selected); advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, vm.state.value.status)
        assertEquals(0, vm.state.value.evaluatedCount)
        assertTrue(vm.state.value.recipes.isEmpty()); assertTrue(vm.state.value.unverified.isEmpty())
        source.failure = null
        vm.onEvent(RecipeEvent.Retry); vm.onEvent(RecipeEvent.Retry); advanceUntilIdle()
        assertEquals(20, vm.state.value.evaluatedCount)
        val firstBatchCalls = source.calls.count { it == "themealdb-1" }
        source.failure = "themealdb-23"
        vm.onEvent(RecipeEvent.ContinueChecking); advanceUntilIdle()
        assertEquals(ContentStatus.READY, vm.state.value.status)
        assertEquals(20, vm.state.value.recipes.size)
        assertEquals(20, vm.state.value.evaluatedCount)
        assertNotNull(vm.state.value.batchError)
        source.failure = null
        vm.onEvent(RecipeEvent.Retry); advanceUntilIdle()
        assertEquals(40, vm.state.value.evaluatedCount)
        assertNull(vm.state.value.batchError)
        assertEquals(firstBatchCalls, source.calls.count { it == "themealdb-1" })
        assertEquals(1, source.calls.count { it == "areas" })
        assertEquals(1, source.calls.count { it == "area:Italian" })
    }

    @Test fun cancelledNonCooperativeDetailsCannotCommitResultsOrSeedANewBatchCache() = runTest(dispatcher) {
        val source = Source(3)
        val vm = RecipeViewModel(source); advanceUntilIdle()
        source.slow = "themealdb-1"
        vm.onBrowseVisible(selected); runCurrent()
        vm.onPreferencesSaved(selected.copy(diets = setOf("High protein")))
        advanceUntilIdle()
        assertEquals(3, vm.state.value.unverified.size)
        assertTrue(vm.state.value.recipes.isEmpty())
        assertTrue(source.catalog.all { vm.sourceFor(it) == null })
        source.slow = null
        vm.onPreferencesSaved(selected); advanceUntilIdle()
        assertEquals(2, source.calls.count { it == "themealdb-1" })
        assertEquals(3, vm.state.value.recipes.size)
    }

    @Test fun timeOnlyUsesBaseCandidatesAndClearingRestoresOrdinaryBrowse() = runTest(dispatcher) {
        val source = Source(3).apply { baseFull = true }
        val vm = RecipeViewModel(source); advanceUntilIdle()
        val original = vm.state.value.recipes
        vm.onBrowseVisible(UserPreferences(time = "Under 10 min")); advanceUntilIdle()
        assertEquals(3, vm.state.value.excludedCount)
        assertEquals(1, source.calls.size)
        vm.onPreferencesSaved(UserPreferences()); advanceUntilIdle()
        assertEquals(original, vm.state.value.recipes)
        assertFalse(vm.state.value.evaluationActive)
        assertEquals(1, source.calls.size)
    }

    @Test fun flavorOnlyUsesBatchesAndChangingFlavorReusesCandidatesAndDetails() = runTest(dispatcher) {
        val fact = RecipeFactSource("https://example.org/source", "2026-10-29")
        val source = Source().apply { catalog = catalog.mapIndexed { index, recipe -> recipe.copy(
            support = RecipeSupport(flavors = when (index) {
                19, 64 -> mapOf("Spicy" to fact)
                20 -> mapOf("Sweet" to fact)
                else -> emptyMap()
            })) } }
        val vm = RecipeViewModel(source); advanceUntilIdle()
        val spicy = UserPreferences(cuisines = setOf("Italian"), flavors = setOf("Spicy"))
        vm.onBrowseVisible(spicy); advanceUntilIdle()
        assertEquals("themealdb-20", vm.state.value.recipes.first().id)
        assertEquals(20, vm.state.value.evaluatedCount); assertEquals(40, vm.state.value.pendingCount)
        assertEquals(RecipeDataCoverage(20, 0, 1), vm.state.value.dataCoverage)
        assertEquals(19, vm.state.value.unverified.size)
        assertEquals(1, vm.state.value.recipes.size)
        assertEquals(20, source.calls.count { it.startsWith("themealdb-") })
        val before = source.calls.toList()
        vm.onBrowseHidden(); vm.onPreferencesSaved(spicy.copy(flavors = setOf("Sweet"))); advanceUntilIdle()
        assertEquals(before, source.calls)
        vm.onBrowseVisible(vm.state.value.savedPreferences); advanceUntilIdle()
        assertEquals(before, source.calls)
        vm.onEvent(RecipeEvent.ContinueChecking); advanceUntilIdle()
        assertEquals("themealdb-21", vm.state.value.recipes.first().id)
        assertEquals(40, source.calls.count { it.startsWith("themealdb-") })
        assertEquals(1, source.calls.count { it == "area:Italian" })
        assertTrue(source.catalog.all { vm.sourceFor(it) == null })
        vm.onEvent(RecipeEvent.Refresh); advanceUntilIdle()
        assertEquals(20, vm.state.value.evaluatedCount)
        assertEquals(60, source.calls.count { it.startsWith("themealdb-") })
    }

    @Test fun nutritionReadsOneBatchAndUnknownOptionsRemainExplicitWhenOpeningCachedDetails() = runTest(dispatcher) {
        val source = Source(23)
        val vm = RecipeViewModel(source); advanceUntilIdle()
        vm.onBrowseVisible(selected.copy(time = "Unknown time", diets = setOf("High protein", "Low calorie", "Unknown diet")))
        advanceUntilIdle()
        assertEquals(20, vm.state.value.unverified.size)
        assertEquals(3, vm.state.value.pendingCount)
        assertEquals(20, source.calls.count { it.startsWith("themealdb-") })
        vm.loadDetail("themealdb-1"); advanceUntilIdle()
        assertEquals(4, vm.detail.value.preferenceIssues.size)
        assertEquals(ContentStatus.READY, vm.detail.value.status)
        assertEquals(20, source.calls.count { it.startsWith("themealdb-") })
    }

    @Test fun explicitConflictsDoNotAppearAsUnknownAndMoreCandidatesRemainAvailable() = runTest(dispatcher) {
        val source = Source(25).apply { catalog = catalog.map { it.copy(minutes = null, ingredients = listOf(Ingredient("chicken"))) } }
        val vm = RecipeViewModel(source); advanceUntilIdle()
        vm.onBrowseVisible(selected.copy(time = "Under 10 min", diets = selected.diets + "High protein")); advanceUntilIdle()
        assertEquals(20, vm.state.value.excludedCount)
        assertTrue(vm.state.value.recipes.isEmpty()); assertTrue(vm.state.value.unverified.isEmpty())
        assertEquals(5, vm.state.value.pendingCount)
    }

    @Test fun refreshUsesNewAssessedVersionAndRegistrationCannotBypassTimeFilters() = runTest(dispatcher) {
        val source = Source(1)
        val vm = RecipeViewModel(source); advanceUntilIdle()
        vm.onBrowseVisible(selected); advanceUntilIdle()
        vm.loadDetail("themealdb-1"); advanceUntilIdle()
        val old = vm.detail.value.source!!
        source.catalog = source.catalog.map { it.copy(rawInstructions = "New original. Serve differently.", minutes = 25) }
        vm.onEvent(RecipeEvent.Refresh); advanceUntilIdle()
        vm.loadDetail("themealdb-1"); advanceUntilIdle()
        assertNotEquals(old.version, vm.detail.value.source!!.version)
        assertEquals(source.catalog.single().rawInstructions, vm.detail.value.source!!.rawText)
        assertEquals(2, source.calls.count { it == "themealdb-1" })
        assertEquals(2, source.calls.count { it == "areas" })
        vm.onPreferencesSaved(UserPreferences(time = "Under 10 min")); advanceUntilIdle()
        vm.registerSource(RecipeSourceInput.fromRecipe(recipe(99)))
        assertTrue(vm.state.value.recipes.isEmpty())
    }
}
