package com.group26.aicooking

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.recipe.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnlineRecipeStateTest {
    private val dispatcher = StandardTestDispatcher()
    private fun recipe(name: String) = Recipe("themealdb-$name", name, category = "Chicken",
        rawInstructions = "Prepare $name.\r\n\r\nFollow the original instructions.")

    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun searchIsDebouncedAndOlderResponsesCannotReplaceNewResults() = runTest(dispatcher) {
        val requests = mutableListOf<String>()
        val vm = RecipeViewModel(object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String): List<Recipe> {
                requests += query
                if (query == "slow") withContext(NonCancellable) { delay(1_000) }
                return listOf(recipe(query.ifEmpty { "initial" }))
            }
            override suspend fun getCategories() = listOf("Chicken", "Seafood")
        })
        advanceUntilIdle()
        assertEquals(listOf("All", "Chicken", "Seafood"), vm.state.value.categories)
        vm.onEvent(RecipeEvent.Search("s")); advanceTimeBy(150)
        vm.onEvent(RecipeEvent.Search("slow")); advanceTimeBy(300); runCurrent()
        vm.onEvent(RecipeEvent.Search("latest")); advanceUntilIdle()
        assertEquals(listOf("", "slow", "latest"), requests)
        assertEquals("latest", vm.state.value.visibleRecipes.single().title)
        assertEquals(ContentStatus.READY, vm.state.value.status)
        assertTrue(vm.state.value.recipes.none { it.id.startsWith("demo-") })
        assertEquals(listOf("initial", "latest"), listOf("initial", "slow", "latest")
            .mapNotNull { vm.sourceFor(recipe(it))?.recipe?.title })
    }

    @Test fun networkFailureRetriesTheSameQueryWithoutSampleFallback() = runTest(dispatcher) {
        var fail = true
        val vm = RecipeViewModel(object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String): List<Recipe> {
                if (fail) throw java.io.IOException("offline")
                return if (query == "missing") emptyList() else listOf(recipe(query))
            }
        })
        advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, vm.state.value.status)
        assertTrue(vm.state.value.recipes.isEmpty())
        vm.onEvent(RecipeEvent.Search("chicken")); advanceUntilIdle()
        fail = false
        vm.onEvent(RecipeEvent.Retry); advanceUntilIdle()
        assertEquals("chicken", vm.state.value.visibleRecipes.single().title)
        vm.onEvent(RecipeEvent.Search("missing")); advanceUntilIdle()
        assertEquals(ContentStatus.READY, vm.state.value.status)
        assertTrue(vm.state.value.visibleRecipes.isEmpty())
    }

    @Test fun previewDetailCanRetryAndReviewPreservesTheSourceWithoutInventingTimes() = runTest(dispatcher) {
        var fail = true
        val full = recipe("pie")
        val vm = RecipeViewModel(object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String) = listOf(full.copy(rawInstructions = null))
            override suspend fun getRecipe(id: String): Recipe {
                if (fail) throw java.io.IOException("offline")
                return full
            }
        })
        advanceUntilIdle()
        assertNull(vm.sourceFor(full))
        vm.loadDetail(full.id); advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, vm.detail.value.status)
        assertNull(vm.detail.value.source)
        fail = false
        vm.loadDetail(full.id, retry = true); advanceUntilIdle()
        val source = requireNotNull(vm.detail.value.source)
        assertEquals(full.rawInstructions, source.rawText)
        assertEquals(2, source.reviewSource().recipe.steps.size)
        assertEquals("Prepare pie.", source.reviewSource().recipe.steps.first().instruction)
        assertNull(source.recipe.minutes)
        assertTrue(source.recipe.steps.all { it.timerSeconds == null && it.startCondition == null })
        assertEquals(source.key, vm.source(source.key)?.key)
        assertEquals(source.recipe, vm.sourceFor(full)?.recipe)
        assertEquals(source.version, RecipeSourceInput.fromRecipe(full).version)
        assertNotEquals(source.version, RecipeSourceInput.fromRecipe(full.copy(rawInstructions = "Changed.")).version)
    }
}
