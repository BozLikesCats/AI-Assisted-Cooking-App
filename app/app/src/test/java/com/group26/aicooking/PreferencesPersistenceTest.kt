package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.SavedRecipe
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.repository.UserPreferencesRepository
import com.group26.aicooking.ui.preferences.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class PreferencesPersistenceTest {
    @get:Rule val main = MainDispatcherRule()
    private val models = mutableListOf<PreferencesViewModel>()
    private class Store(val memory: InMemoryUserPreferencesRepository = InMemoryUserPreferencesRepository()) :
        UserPreferencesRepository by memory {
        var reads = 0
        var writes = 0
        var readGate: CompletableDeferred<Unit>? = null
        var writeGate: CompletableDeferred<Unit>? = null
        var readError: Exception? = null
        var writeError: Exception? = null
        override suspend fun get(): UserPreferences {
            reads++; readGate?.await(); readError?.let { throw it }; return memory.get()
        }
        override suspend fun save(preferences: UserPreferences) {
            writes++; writeGate?.await(); writeError?.let { throw it }; memory.save(preferences)
        }
        override suspend fun clear() = error("The preference editor must not delete the stored row")
    }
    private fun model(store: Store) = PreferencesViewModel(store).also(models::add)
    @After fun cleanup() { models.forEach { it.viewModelScope.cancel() } }

    @Test fun explicitSearchTasteSaveMergesOnlyTastesAndKeepsTheEditorDraft() = runTest {
        val base = UserPreferences(time = "10–30 min", flavors = setOf("Sweet"), cuisines = setOf("Italian"),
            excludedIngredients = listOf("peanut"))
        val store = Store()
        store.memory.save(base)
        val vm = model(store)
        vm.onEvent(PreferencesEvent.SelectTime("Under 10 min"))
        var saved = false
        vm.saveSearchFlavors(setOf("Spicy")) { saved = it }
        assertTrue(saved)
        assertEquals(base.copy(flavors = setOf("Spicy")), store.memory.get())
        assertEquals("Under 10 min", vm.state.value.draft.time)
        assertEquals(setOf("Spicy"), vm.state.value.draft.flavors)
    }

    @Test fun failedSearchTasteSaveCanRetryWithoutReplacingSavedChoices() = runTest {
        val store = Store().apply { writeError = IOException("Offline storage") }
        store.memory.save(UserPreferences(flavors = setOf("Sweet")))
        val vm = model(store)
        var result = true
        vm.saveSearchFlavors(setOf("Spicy")) { result = it }
        assertFalse(result)
        assertEquals(setOf("Sweet"), store.memory.get().flavors)
        assertNotNull(vm.state.value.saveError)
        store.writeError = null
        vm.saveSearchFlavors(setOf("Spicy")) { result = it }
        assertTrue(result)
        assertEquals(setOf("Spicy"), store.memory.get().flavors)
    }

    @Test fun regionalCuisineComesFirstAndRemainingCuisinesFollowRecipeHistory() {
        val saved = listOf("Japanese", "Japanese", "French", "Thai").mapIndexed { index, cuisine ->
            SavedRecipe(Recipe("recipe-$index", "Recipe $index", cuisine = cuisine), 0)
        }
        assertEquals(listOf("Chinese", "Japanese", "French", "Thai", "Italian"),
            recommendedCuisines(saved, emptyList(), "CN"))
        assertEquals(listOf("French", "Japanese", "Thai", "Italian", "Indian"),
            recommendedCuisines(saved, emptyList(), "FR"))
        val historyRanking = listOf("Japanese", "French", "Thai", "Italian", "Indian")
        assertEquals(historyRanking, recommendedCuisines(saved, emptyList(), null))
        assertEquals(historyRanking, recommendedCuisines(saved, emptyList(), "AQ"))
    }

    @Test fun remoteUpdatesRefreshCleanEditorAndAppliedPreferences() = runTest {
        val store = Store()
        val vm = model(store)
        val remote = UserPreferences(time = "Under 10 min", cuisines = setOf("Chinese"))
        store.memory.save(remote)
        assertEquals(remote, vm.state.value.saved)
        assertEquals(remote.toPreferenceValues(), vm.state.value.draft)
        assertFalse(vm.state.value.hasChanges)
    }

    @Test fun remoteUpdatesKeepUnsavedDraftUntilUserDiscardsOrSaves() = runTest {
        val store = Store()
        val vm = model(store)
        vm.onEvent(PreferencesEvent.SelectTime("Over 1 hour"))
        store.memory.save(UserPreferences(time = "Under 10 min"))
        assertEquals("Under 10 min", vm.state.value.saved.time)
        assertEquals("Over 1 hour", vm.state.value.draft.time)
        assertTrue(vm.state.value.hasChanges)
        vm.onEvent(PreferencesEvent.DiscardChanges)
        assertEquals("Under 10 min", vm.state.value.draft.time)
    }

    @Test fun loadingBlocksEditsAndWritesAndEmptyStorageDoesNotCreateARow() = runTest {
        val gate = CompletableDeferred<Unit>()
        val store = Store().apply { readGate = gate }
        val vm = model(store)
        assertEquals(PreferencesLoadStatus.LOADING, vm.state.value.loadStatus)
        vm.onEvent(PreferencesEvent.SelectTime("Over 1 hour"))
        vm.onEvent(PreferencesEvent.Save); vm.onEvent(PreferencesEvent.RetryLoad)
        assertEquals(1, store.reads); assertEquals(0, store.writes)
        gate.complete(Unit)
        assertEquals(PreferencesLoadStatus.READY, vm.state.value.loadStatus)
        assertEquals(UserPreferences(), vm.state.value.saved)
        vm.onEvent(PreferencesEvent.Save)
        assertEquals(0, store.writes)
    }

    @Test fun readFailureRetainsStorageAndOnlyExplicitRetryRecovers() = runTest {
        val expected = UserPreferences(time = "30–60 min", cuisines = setOf("Indian"))
        val store = Store(InMemoryUserPreferencesRepository(expected)).apply { readError = IOException() }
        val vm = model(store)
        assertEquals(PreferencesLoadStatus.ERROR, vm.state.value.loadStatus)
        assertNotNull(vm.state.value.loadError)
        vm.onEvent(PreferencesEvent.Reset); vm.onEvent(PreferencesEvent.Save)
        assertEquals(0, store.writes); assertEquals(expected, store.memory.get())
        val gate = CompletableDeferred<Unit>(); store.readGate = gate; store.readError = null
        vm.onEvent(PreferencesEvent.RetryLoad); vm.onEvent(PreferencesEvent.RetryLoad)
        assertEquals(2, store.reads)
        gate.complete(Unit)
        assertEquals(expected, vm.state.value.saved)
        assertEquals(expected.toPreferenceValues(), vm.state.value.draft)
        vm.onEvent(PreferencesEvent.RetryLoad)
        assertEquals(2, store.reads)
    }

    @Test fun onlyCommittedSaveChangesSharedPreferencesAndDuplicateClicksDoNotWrite() = runTest {
        val gate = CompletableDeferred<Unit>()
        val store = Store().apply { writeGate = gate }
        val vm = model(store)
        vm.onEvent(PreferencesEvent.SelectTime("Over 1 hour")); vm.onEvent(PreferencesEvent.Save)
        assertTrue(vm.state.value.isSaving)
        assertEquals(UserPreferences(), vm.state.value.saved)
        assertEquals(UserPreferences(), store.memory.get())
        vm.onEvent(PreferencesEvent.Save); vm.onEvent(PreferencesEvent.Reset)
        vm.onEvent(PreferencesEvent.DiscardChanges)
        vm.onEvent(PreferencesEvent.SelectTime("Under 10 min"))
        assertEquals(1, store.writes); assertEquals("Over 1 hour", vm.state.value.draft.time)
        gate.complete(Unit)
        assertFalse(vm.state.value.isSaving)
        assertEquals("Over 1 hour", vm.state.value.saved.time)
        assertEquals(vm.state.value.saved, store.memory.get())
        assertEquals("Preferences saved.", vm.state.value.message)
        assertFalse(vm.state.value.hasChanges)
        vm.onEvent(PreferencesEvent.Save)
        assertEquals(1, store.writes)
    }

    @Test fun failedSaveKeepsDraftAndAppliedValueThenRetryCommits() = runTest {
        val initial = UserPreferences(time = "10–30 min", flavors = setOf("Sweet"))
        val store = Store(InMemoryUserPreferencesRepository(initial)).apply { writeError = IOException() }
        val vm = model(store)
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.CUISINE, "Indian"))
        val draft = vm.state.value.draft
        vm.onEvent(PreferencesEvent.Save)
        assertEquals(initial, vm.state.value.saved); assertEquals(initial, store.memory.get())
        assertEquals(draft, vm.state.value.draft); assertNotNull(vm.state.value.saveError)
        assertFalse(vm.state.value.isSaving); assertNull(vm.state.value.message)
        store.writeError = null
        vm.onEvent(PreferencesEvent.Save)
        assertEquals(initial.copy(cuisines = setOf("Indian")), store.memory.get())
        assertNull(vm.state.value.saveError); assertEquals(2, store.writes)
    }

    @Test fun newViewModelRestoresOnlySavedChoicesAndReenterDoesNotReloadDraft() = runTest {
        val store = Store()
        val first = model(store)
        first.onEvent(PreferencesEvent.Toggle(PreferenceGroup.FLAVOR, "Spicy"))
        first.onEvent(PreferencesEvent.Save)
        val committed = first.state.value.saved
        first.onEvent(PreferencesEvent.SelectTime("Over 1 hour"))
        first.onEvent(PreferencesEvent.RetryLoad)
        assertEquals(1, store.reads); assertEquals("Over 1 hour", first.state.value.draft.time)
        first.viewModelScope.cancel()
        val restored = model(store)
        assertEquals(committed, restored.state.value.saved)
        assertEquals(committed.toPreferenceValues(), restored.state.value.draft)
        assertFalse(restored.state.value.hasChanges)
    }

    @Test fun cancelledLoadAndSaveAreNotReportedAsStorageErrors() = runTest {
        val reading = model(Store().apply { readGate = CompletableDeferred() })
        reading.viewModelScope.cancel()
        assertNull(reading.state.value.loadError)
        val store = Store().apply { writeGate = CompletableDeferred() }
        val writing = model(store)
        writing.onEvent(PreferencesEvent.SelectTime("Over 1 hour")); writing.onEvent(PreferencesEvent.Save)
        writing.viewModelScope.cancel()
        assertNull(writing.state.value.saveError)
        assertEquals(UserPreferences(), store.memory.get())
    }
}
