package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import com.group26.aicooking.data.local.*
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.ui.preferences.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ai.FixedAiGatewayClient
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LocalPersistenceStateTest {
    @get:Rule val main = MainDispatcherRule()
    private class Store : LocalDataDao {
        var value = PreferenceRecord(flavors = setOf("Sweet"))
        var readFailure = false
        var writeFailure = false
        var writeGate: CompletableDeferred<Unit>? = null
        override suspend fun preferences(): PreferenceRecord {
            check(!readFailure); return value
        }
        override suspend fun savePreferences(value: PreferenceRecord) {
            writeGate?.await(); check(!writeFailure); this.value = value
        }
        override fun savedRecipes() = flowOf(emptyList<SavedRecipeRecord>())
        override suspend fun saveRecipe(value: SavedRecipeRecord) = Unit
        override suspend fun removeRecipe(recipeId: String) = Unit
    }

    @Test fun readFailurePreventsOverwritingStoredPreferencesAndCanRetry() = runTest {
        val store = Store().apply { readFailure = true }
        val vm = PreferencesViewModel(store)
        try {
            assertTrue(vm.state.value.loadFailed)
            vm.onEvent(PreferencesEvent.Reset)
            vm.onEvent(PreferencesEvent.Save)
            assertEquals(setOf("Sweet"), store.value.flavors)
            store.readFailure = false
            vm.onEvent(PreferencesEvent.Retry)
            assertFalse(vm.state.value.loadFailed)
            assertEquals(store.value.flavors, vm.state.value.draft.flavors)
        } finally { vm.viewModelScope.cancel() }
    }

    @Test fun failedWriteKeepsDraftAndEditingDuringWriteDoesNotLoseNewChanges() = runTest {
        val store = Store()
        val vm = PreferencesViewModel(store)
        try {
            vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.FLAVOR, "Spicy"))
            store.writeFailure = true
            vm.onEvent(PreferencesEvent.Save)
            assertEquals(setOf("Sweet"), vm.state.value.saved.flavors)
            assertTrue(vm.state.value.hasChanges)
            assertTrue(vm.state.value.message!!.contains("Could not save"))
            store.writeFailure = false
            store.writeGate = CompletableDeferred()
            vm.onEvent(PreferencesEvent.Save)
            vm.onEvent(PreferencesEvent.Reset)
            store.writeGate!!.complete(Unit)
            assertEquals(setOf("Sweet", "Spicy"), store.value.flavors)
            assertTrue(vm.state.value.draft.flavors.isEmpty())
            assertTrue(vm.state.value.hasChanges)
            vm.onEvent(PreferencesEvent.Save)
            assertTrue(store.value.flavors.isEmpty())
            assertFalse(vm.state.value.hasChanges)
        } finally { vm.viewModelScope.cancel() }
    }

    @Test fun savedSnapshotRetainsOriginalEditedStepsTimersAndSourceIdentity() {
        val source = RecipeSourceInput.sample(PrototypeFixtures.recipe(DemoRecipeDataSource.recipes.first()))
        val review = RecipeReviewViewModel(FixedAiGatewayClient())
        review.open(source.reviewSource())
        val step = review.state.value.steps.first().stepId
        review.instruction(step, "My edit: stir gently, then check. 新步骤")
        review.reminder(step, "37")
        review.condition(step, "Only when simmering")
        val preview = checkNotNull(review.beginSubmission())
        val original = SavedRecipeSnapshot(source, preview)
        val restored = LocalSnapshots.decode(LocalSnapshots.encode(original))
        assertEquals(original, restored)
        assertEquals(source.key, restored.source.key)
        assertEquals(source.rawText, restored.reviewSource().rawText)
        assertEquals(preview.recipe.steps, restored.reviewSource().recipe.steps)
        assertEquals(source.reviewSource().originals, restored.reviewSource().originals)
        assertEquals(setOf("Sweet, sour", "辣"), LocalConverters().decodeSet(LocalConverters().encodeSet(setOf("Sweet, sour", "辣"))))
    }
}
