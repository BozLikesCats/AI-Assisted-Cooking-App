package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import com.group26.aicooking.data.demo.InMemoryFavoriteRepository
import com.group26.aicooking.data.local.RecipeSnapshotCodec
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.FavoriteRepository
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.saved.FavoritesViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class FavoritesTest {
    private val models = mutableListOf<FavoritesViewModel>()
    private val recipe = Recipe("themealdb-1", "Tomato soup", "Vegetarian", "Italian", 20,
        ingredients = listOf(Ingredient("Tomato", "2")), rawInstructions = "Cut tomatoes.\nSimmer and serve.",
        sourceUrl = "https://example.com/original", tags = listOf("Soup"))
    private val input get() = RecipeSourceInput.fromRecipe(recipe)

    private class Store : FavoriteRepository {
        private var clock = 100L
        val memory = InMemoryFavoriteRepository { clock++ }
        var gate: CompletableDeferred<Unit>? = null
        var failRead = false
        var failWrite = false
        var writes = 0
        var reads = 0
        override fun observeAll() = flow {
            if (failRead) throw IOException()
            emitAll(memory.observeAll())
        }
        override fun observeIsFavorite(recipeId: String) = memory.observeIsFavorite(recipeId)
        override suspend fun getById(recipeId: String): SavedRecipe? {
            reads++
            if (failRead) throw IOException()
            return memory.getById(recipeId)
        }
        override suspend fun save(recipe: Recipe, source: RecipeSourceMetadata?): Boolean {
            writes++; gate?.await()
            if (failWrite) throw IOException()
            return memory.save(recipe, source)
        }
        override suspend fun remove(recipeId: String): Boolean {
            if (failWrite) throw IOException()
            return memory.remove(recipeId)
        }
        override suspend fun restore(savedRecipe: SavedRecipe): Boolean {
            if (failWrite) throw IOException()
            return memory.restore(savedRecipe)
        }
    }

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun cleanup() { models.forEach { it.viewModelScope.cancel() }; Dispatchers.resetMain() }
    private fun model(store: FavoriteRepository) = FavoritesViewModel(store).also(models::add)

    @Test fun duplicateTapsAreBlockedAndFailedWritesCanBeRetried() = runTest {
        val store = Store().apply { gate = CompletableDeferred(); failWrite = true }
        val vm = model(store)
        vm.toggle(input.recipe, input.metadata()); vm.toggle(input.recipe, input.metadata())
        assertEquals(1, store.writes)
        assertFalse(vm.state.value.isFavorite(recipe.id))
        assertFalse(vm.state.value.canChange(recipe.id))
        store.gate!!.complete(Unit)
        assertEquals("Retry", vm.state.value.message!!.actionLabel)
        assertTrue(vm.state.value.canChange(recipe.id))
        store.failWrite = false
        vm.actOnMessage(vm.state.value.message!!.id)
        assertTrue(vm.state.value.isFavorite(recipe.id))
        assertEquals(input.metadata(), store.getById(recipe.id)!!.source)
        store.failWrite = true
        vm.remove(recipe.id)
        assertTrue(vm.state.value.isFavorite(recipe.id))
        store.failWrite = false
        vm.actOnMessage(vm.state.value.message!!.id)
        assertFalse(vm.state.value.isFavorite(recipe.id))
    }

    @Test fun loadingSnapshotBlocksDuplicateTapsAndRemovalDoesNotLoadItAgain() = runTest {
        val store = Store()
        val vm = model(store)
        val gate = CompletableDeferred<Unit>()
        var loads = 0
        val load: suspend () -> RecipeSourceInput = { loads++; gate.await(); input }
        vm.toggle(recipe.id, load)
        vm.toggle(recipe.id, load)
        assertEquals(1, loads)
        assertEquals(0, store.writes)
        assertFalse(vm.state.value.canChange(recipe.id))
        gate.complete(Unit)
        assertEquals(input.recipe, store.getById(recipe.id)!!.recipe)
        assertEquals(input.metadata(), store.getById(recipe.id)!!.source)
        assertEquals(1, store.writes)
        val saved = store.getById(recipe.id)
        vm.toggle(recipe.id) { error("Removing must work without a catalogue lookup") }
        assertFalse(vm.state.value.isFavorite(recipe.id))
        vm.actOnMessage(vm.state.value.message!!.id)
        assertEquals(saved, store.getById(recipe.id))
    }

    @Test fun failedSnapshotLoadCanRetryAndNeverSavesADifferentRecipe() = runTest {
        val store = Store()
        val vm = model(store)
        var attempt = 0
        vm.toggle(recipe.id) {
            when (++attempt) {
                1 -> throw IOException("Offline")
                2 -> RecipeSourceInput.fromRecipe(recipe.copy(id = "wrong-recipe"))
                else -> input
            }
        }
        assertEquals("Could not save recipe", vm.state.value.message!!.text)
        assertTrue(vm.state.value.canChange(recipe.id))
        vm.actOnMessage(vm.state.value.message!!.id)
        assertEquals(0, store.writes)
        assertFalse(vm.state.value.isFavorite(recipe.id))
        vm.actOnMessage(vm.state.value.message!!.id)
        assertEquals(1, store.writes)
        assertTrue(vm.state.value.isFavorite(recipe.id))
    }

    @Test fun undoRestoresTimestampAndOrderButDoesNotOverwriteANewerSave() = runTest {
        val store = Store()
        store.save(recipe, input.metadata())
        store.save(recipe.copy(id = "themealdb-2"), null)
        val original = store.getById(recipe.id)!!
        val vm = model(store)
        vm.remove(recipe.id)
        vm.actOnMessage(vm.state.value.message!!.id)
        assertEquals(original, store.getById(recipe.id))
        assertEquals(listOf("themealdb-2", recipe.id), vm.state.value.recipes.map { it.recipe.id })
        vm.remove(recipe.id)
        val undo = vm.state.value.message!!.id
        store.save(recipe.copy(title = "New original"), null)
        vm.actOnMessage(undo)
        assertEquals("New original", store.getById(recipe.id)!!.recipe.title)
        assertTrue(store.getById(recipe.id)!!.savedAtEpochMillis > original.savedAtEpochMillis)
    }

    @Test fun failedListReadKeepsExistingItemsAndRetryRecoversWithoutDeleting() = runTest {
        val store = Store()
        store.save(recipe, null)
        val vm = model(store)
        store.failRead = true; vm.retryLoad()
        assertEquals(ContentStatus.ERROR, vm.state.value.status)
        assertEquals(1, vm.state.value.recipes.size)
        vm.remove(recipe.id)
        assertNotNull(store.memory.getById(recipe.id))
        store.failRead = false; vm.retryLoad()
        assertEquals(ContentStatus.READY, vm.state.value.status)
        assertEquals(1, vm.state.value.recipes.size)
    }

    @Test fun savedDetailsUseExactSnapshotAndRemainOpenAfterRemoval() = runTest {
        val store = Store()
        store.save(input.recipe, input.metadata())
        val vm = model(store)
        vm.loadDetail(recipe.id, "entry-1")
        assertEquals(input, vm.detail.value.source)
        vm.remove(recipe.id)
        val reads = store.reads
        vm.loadDetail(recipe.id, "entry-1")
        assertEquals(reads, store.reads)
        assertEquals(input, vm.detail.value.source)
        assertEquals(input, vm.source(input.key))
        vm.loadDetail(recipe.id, "entry-2")
        assertEquals(ContentStatus.ERROR, vm.detail.value.status)
        assertEquals("This recipe is no longer saved", vm.detail.value.errorMessage)
    }

    @Test fun failedDetailReadRecoversAndOldRecordsRebuildWithoutCatalogue() = runTest {
        val store = Store()
        store.save(recipe.copy(rawInstructions = null, steps = listOf(Step("old-step", "Serve the soup."))), null)
        val vm = model(store)
        store.failRead = true; vm.loadDetail(recipe.id, "entry")
        assertEquals(ContentStatus.ERROR, vm.detail.value.status)
        store.failRead = false; vm.loadDetail(recipe.id, "entry", retry = true)
        assertEquals("Serve the soup.", vm.detail.value.source!!.rawText)
        assertEquals("old-step", vm.detail.value.source!!.recipe.steps.single().id)
    }

    @Test fun sourceIdentitySurvivesJsonRoundTripAndLegacyJsonStillLoads() {
        val original = input
        val saved = RecipeSnapshotCodec.decodeSaved(RecipeSnapshotCodec.encode(original.recipe, original.metadata()), 123L)
        assertEquals(original, RecipeSourceInput.fromSaved(saved))
        assertEquals(original.key, RecipeSourceInput.fromSaved(saved).key)
        val old = RecipeSnapshotCodec.decodeSaved("""{"id":"old","title":"Old soup","rawInstructions":"Serve soup."}""", 10L)
        assertNull(old.source)
        assertEquals("Serve soup.", RecipeSourceInput.fromSaved(old).rawText)
        assertEquals(1, RecipeSourceInput.fromSaved(old).recipe.steps.size)
    }
}
