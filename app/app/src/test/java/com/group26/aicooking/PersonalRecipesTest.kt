package com.group26.aicooking

import androidx.lifecycle.ViewModelStore
import com.group26.aicooking.data.demo.InMemoryPersonalRecipeRepository
import com.group26.aicooking.data.local.PersonalRecipeCodec
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.PersonalRecipeRepository
import com.group26.aicooking.ui.personal.*
import com.group26.aicooking.ui.prototype.StepTimerInput
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ai.FixedAiGatewayClient
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PersonalRecipesTest {
    @get:Rule val main = MainDispatcherRule()
    private val original = Recipe("themealdb-1", "Original soup", ingredients = listOf(Ingredient("Onion", "1")),
        steps = listOf(Step("s1", "Cut the onion.")), rawInstructions = "Cut the onion.")
    private fun personal(title: String = "My soup", id: String = "personal-1") = PersonalRecipe(
        original.copy(id = id, title = title, ingredients = listOf(Ingredient("Onion", "2", "row-1"))).asPersonalContent(), SavedRecipe(original, 0), createdAt = 1)

    @Test fun substantiveChangesExcludeNamesIdsFormattingAndRevertedEdits() {
        assertEquals("my soup", normalizedPersonalName("\u3000MY\u00a0\u0085SOUP\u3000"))
        assertFalse(hasRecipeChanges(original.copy(id = "another", title = "Renamed", ingredients = listOf(Ingredient(" Onion ", "1", "row"))), original))
        assertTrue(hasRecipeChanges(personal().recipe, original))
        assertTrue(hasRecipeChanges(original.copy(steps = listOf(Step("s1", "Cut the onion.", timerSeconds = 5, startCondition = "Ready"))), original))
        assertFalse(hasRecipeChanges(personal().recipe.copy(ingredients = original.ingredients), original))
    }

    @Test fun repositoryEnforcesGlobalNamesButAllowsSameRecordRenameAndCopies() = runTest {
        val repo = InMemoryPersonalRecipeRepository()
        repo.save(personal(), true)
        try { repo.save(personal(" MY  SOUP ", "personal-2"), true); fail("Duplicate accepted") }
        catch (e: IllegalArgumentException) { assertEquals("PERSONAL_RECIPE_NAME_CONFLICT", e.message) }
        repo.save(personal("My soup"), false)
        repo.save(personal("Other soup", "personal-2"), true)
        repo.remove("personal-1")
        repo.save(personal("My soup", "personal-3"), true)
        assertNotNull(repo.get("personal-3"))
    }

    @Test fun codecAndReviewUseModifiedStepsWhileKeepingFavoriteOriginal() {
        val edited = original.steps.single().copy(heatSetting = "Low heat", completionCue = "Onions are translucent")
        val changed = personal().copy(recipe = original.copy(id = "personal-1", title = "My soup",
            ingredients = listOf(Ingredient("Onion", "1", "row-1")), steps = listOf(edited)).asPersonalContent())
        changed.validate()
        val restored = PersonalRecipeCodec.decode(PersonalRecipeCodec.encode(changed))
        assertEquals(edited, restored.recipe.steps.single())
        assertEquals(edited, PersonalEditor(restored.id, restored, restored.original, restored.recipe).content().steps.single())
        val input = RecipeSourceInput.fromPersonal(restored)
        assertEquals("Cut the onion.", input.rawText)
        val store = ViewModelStore()
        val review = RecipeReviewViewModel(FixedAiGatewayClient()).also { store.put("review", it) }
        try {
            review.open(input.reviewSource())
            val snapshot = review.beginSubmission(input)!!
            assertEquals(edited, snapshot.recipe.steps.single())
            assertEquals(original, snapshot.originalRecipe)
            assertNull(snapshot.originalSource)
            assertEquals(restored.id, snapshot.personal!!.id)
            assertTrue(review.accepted(snapshot.previewId))
            val personalSnapshot = review.beginSubmission(input, forPersonal = true)!!
            assertEquals(edited, personalSnapshot.recipe.steps.single())
            assertNull(review.state.value.pending)
            assertEquals(snapshot.previewId, review.state.value.acceptedId)
        } finally { store.clear() }
    }

    @Test fun timerPartsKeepExactDurationsAndRejectZeroOrOverflow() {
        assertEquals(90, StepTimerInput("1", "30").duration)
        assertEquals(Int.MAX_VALUE, StepTimerInput.from(Int.MAX_VALUE).duration)
        assertNull(StepTimerInput("0", "0").duration)
        assertNull(StepTimerInput("1", "60").duration)
        assertNull(StepTimerInput(Int.MAX_VALUE.toString(), "1").duration)
        assertFalse(StepTimerInput().configured)
    }

    @Test fun searchUsesPersonalAndOriginalNamesAndFailedSaveKeepsDraft() = runTest {
        val repo = InMemoryPersonalRecipeRepository()
        repo.save(personal(), true)
        val store = ViewModelStore()
        val vm = PersonalRecipesViewModel(repo).also { store.put("personal", it) }
        try {
            advanceUntilIdle()
            vm.search("ORIGINAL")
            assertEquals(1, vm.state.value.visible.size)
            vm.search("missing")
            assertTrue(vm.state.value.visible.isEmpty())
            vm.open(RecipeSourceInput.fromRecipe(original))
            vm.edit { it.copy(title = "Changed title") }
            vm.save { fail("Unchanged recipe saved") }
            assertEquals("CHANGE_REQUIRED", vm.state.value.error)
            assertEquals("Changed title", vm.state.value.editor!!.title)
        } finally { store.clear() }
    }

    @Test fun personalShoppingUsesStableRowsAndExplicitUpdatePreservesOtherSources() {
        val first = shoppingEntries(personal().recipe)
        val other = shoppingEntries(original)
        val before = changeShoppingList(emptyList(), ShoppingChange.Add(first + other), 1)
        val renamed = personal().recipe.copy(title = "Renamed", ingredients = listOf(Ingredient("Onion", "3", "row-1")))
        val next = shoppingEntries(renamed)
        assertEquals(first.single().id, next.single().id)
        assertNull(shoppingItemFor(next.single(), before))
        val after = changeShoppingList(before, ShoppingChange.ReplaceRecipeEntries(renamed.id, next, true), 2)
        assertEquals(2, after.single().entries.size)
        assertEquals(setOf("1", "3"), after.single().entries.map { it.amount }.toSet())
    }

    @Test fun failedDeleteKeepsTheRecipeAndCanBeRetried() = runTest {
        val saved = InMemoryPersonalRecipeRepository()
        val recipe = personal()
        saved.save(recipe, true)
        var failDelete = true
        val repository = object : PersonalRecipeRepository by saved {
            override suspend fun remove(id: String) {
                if (failDelete) error("Storage unavailable")
                saved.remove(id)
            }
        }
        val store = ViewModelStore()
        val model = PersonalRecipesViewModel(repository).also { store.put("personal", it) }
        try {
            advanceUntilIdle()
            model.remove(recipe.id) { fail("Deletion did not succeed") }
            advanceUntilIdle()
            assertEquals(listOf(recipe), model.state.value.recipes)
            assertEquals(PERSONAL_RECIPE_DELETE_FAILED, model.state.value.error)
            assertFalse(model.state.value.busy)

            failDelete = false
            model.remove(recipe.id)
            advanceUntilIdle()
            assertTrue(model.state.value.recipes.isEmpty())
            assertNull(model.state.value.error)
            assertNull(saved.get(recipe.id))
        } finally { store.clear() }
    }

    @Test fun importedSourceWithoutStepsGetsCompleteEditableOriginalAndRequiresAChange() = runTest {
        val repo = InMemoryPersonalRecipeRepository()
        val store = ViewModelStore()
        val vm = PersonalRecipesViewModel(repo).also { store.put("personal", it) }
        try {
            val input = RecipeSourceInput(original.copy(steps = emptyList()), "TheMealDB", "import-v1",
                "https://fixture.invalid/source", null, "Cut the onion.\n\nCook gently.")
            assertTrue(vm.open(input))
            assertEquals(listOf("Cut the onion.", "Cook gently."), vm.state.value.editor!!.steps.map { it.instruction })
            vm.save { fail("Unchanged import saved") }
            assertEquals("CHANGE_REQUIRED", vm.state.value.error)
            vm.edit { it.copy(ingredients = it.ingredients.map { row -> row.copy(amount = "3") }) }
            vm.save { }
            advanceUntilIdle()
            val saved = repo.observeAll().value.single()
            assertEquals(input.rawText, saved.original.source!!.rawText)
            assertEquals(2, saved.original.recipe.steps.size)
            assertEquals("1", saved.original.recipe.ingredients.single().amount)
        } finally { store.clear() }
    }
}
