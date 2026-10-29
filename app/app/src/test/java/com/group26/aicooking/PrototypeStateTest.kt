package com.group26.aicooking

import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.preferences.*
import com.group26.aicooking.ui.recipe.*
import com.group26.aicooking.ui.whatcanicook.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PrototypeStateTest {
    private val dispatcher = StandardTestDispatcher()
    private val soup = DemoRecipeDataSource.recipes.first()

    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun searchAndCategoryAreCombined() = runTest(dispatcher) {
        val vm = RecipeViewModel(DemoRecipeDataSource())
        advanceUntilIdle()
        vm.onEvent(RecipeEvent.Search("  TOMATO  "))
        assertEquals(listOf(soup), vm.state.value.visibleRecipes)
        vm.onEvent(RecipeEvent.SelectCategory("Chicken"))
        assertTrue(vm.state.value.visibleRecipes.isEmpty())
        vm.onEvent(RecipeEvent.SelectCategory("All"))
        assertEquals(1, vm.state.value.visibleRecipes.size)
    }

    @Test fun loadFailureCanBeRetriedWithoutLosingSearch() = runTest(dispatcher) {
        var fail = true
        val vm = RecipeViewModel(object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String) = if (fail) error("fixture failure") else DemoRecipeDataSource.recipes
        })
        advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, vm.state.value.status)
        vm.onEvent(RecipeEvent.Search("pasta"))
        fail = false
        vm.onEvent(RecipeEvent.Retry)
        advanceUntilIdle()
        assertEquals(ContentStatus.READY, vm.state.value.status)
        assertEquals("demo-mushroom-pasta", vm.state.value.visibleRecipes.single().id)
    }

    @Test fun previewErrorCancelsAnInFlightLoad() = runTest(dispatcher) {
        val vm = RecipeViewModel(DemoRecipeDataSource())
        vm.onEvent(RecipeEvent.PreviewError)
        advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, vm.state.value.status)
        vm.onEvent(RecipeEvent.Retry)
        advanceUntilIdle()
        assertEquals(ContentStatus.READY, vm.state.value.status)
    }

    @Test fun ingredientNormalizationDeduplicationAndRemoval() = runTest(dispatcher) {
        val vm = IngredientsViewModel(com.group26.aicooking.ai.FixedAiGatewayClient(), DemoRecipeDataSource())
        vm.onEvent(IngredientsEvent.Input("  ToMaTo  "))
        vm.onEvent(IngredientsEvent.Add)
        vm.onEvent(IngredientsEvent.AddSuggestion("tomato"))
        assertEquals(listOf("tomato"), vm.state.value.ingredients)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(soup.id, vm.state.value.results!!.single().recipe.id)
        vm.onEvent(IngredientsEvent.Remove("tomato"))
        assertTrue(vm.state.value.ingredients.isEmpty())
        assertNull(vm.state.value.results)
    }

    @Test fun emptyAndUnmatchedIngredientsAreExplicit() = runTest(dispatcher) {
        val vm = IngredientsViewModel(com.group26.aicooking.ai.FixedAiGatewayClient(), DemoRecipeDataSource())
        vm.onEvent(IngredientsEvent.Add)
        assertNotNull(vm.state.value.message)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertNull(vm.state.value.results)
        vm.onEvent(IngredientsEvent.AddSuggestion("unlisted ingredient"))
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertTrue(vm.state.value.results!!.isEmpty())
    }

    @Test fun preferenceDraftIsOnlySavedOnExplicitSave() = runTest(dispatcher) {
        val vm = PreferencesViewModel(com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository())
        runCurrent()
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.FLAVOR, "Spicy"))
        assertTrue(vm.state.value.saved.flavors.isEmpty())
        vm.onEvent(PreferencesEvent.Save)
        runCurrent()
        assertTrue("Spicy" in vm.state.value.saved.flavors)
        vm.onEvent(PreferencesEvent.Reset)
        assertTrue(vm.state.value.draft.flavors.isEmpty())
        assertTrue("Spicy" in vm.state.value.saved.flavors)
        vm.onEvent(PreferencesEvent.Save)
        runCurrent()
        assertTrue(vm.state.value.saved.flavors.isEmpty())
    }

    private fun preview(recipe: com.group26.aicooking.domain.model.Recipe) = RecipeReviewViewModel(com.group26.aicooking.ai.FixedAiGatewayClient()).run {
        open(PrototypeFixtures.recipe(recipe)); checkNotNull(beginSubmission())
    }
    private fun cooking() = CookingViewModel(com.group26.aicooking.ai.FixedAiGatewayClient()) { dispatcher.scheduler.currentTime }.also { it.acceptPreview(preview(soup)) }

    @Test fun stepNeedsConfirmationAndDuplicateConfirmationDoesNothing() {
        val vm = cooking()
        vm.onEvent(CookingEvent.Next)
        assertEquals(0, vm.state.value.stepIndex)
        vm.onEvent(CookingEvent.Dismiss)
        vm.onEvent(CookingEvent.Confirm)
        assertEquals(0, vm.state.value.stepIndex)
        vm.onEvent(CookingEvent.Next)
        vm.onEvent(CookingEvent.Confirm)
        vm.onEvent(CookingEvent.Confirm)
        assertEquals(1, vm.state.value.stepIndex)
    }

    @Test fun questionsRepeatAndExplainNeverAdvanceOrStartTimers() = runTest(dispatcher) {
        val vm = cooking()
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        vm.onEvent(CookingEvent.Explain); advanceUntilIdle(); vm.onEvent(CookingEvent.Repeat)
        vm.onEvent(CookingEvent.Question("What is the next step?")); vm.onEvent(CookingEvent.Send)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.stepIndex)
        assertNull(vm.state.value.timer)
        assertEquals(5, vm.state.value.messages.size)
    }

    @Test fun timerNeedsAConditionConfirmationAndEndingDoesNotAdvance() = runTest(dispatcher) {
        val vm = cooking()
        vm.onEvent(CookingEvent.StartTimer)
        assertNull(vm.state.value.pending)
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        vm.onEvent(CookingEvent.StartTimer)
        assertNull(vm.state.value.timer)
        vm.onEvent(CookingEvent.Confirm)
        assertEquals(com.group26.aicooking.domain.model.TimerStatus.RUNNING, vm.state.value.timer?.status)
        vm.onEvent(CookingEvent.StartTimer)
        assertNull(vm.state.value.pending)
        runCurrent()
        advanceTimeBy(vm.state.value.step!!.timerSeconds!!.toLong() * 1000)
        runCurrent()
        vm.onCookingVisible(); runCurrent()
        assertEquals(1, vm.state.value.stepIndex)
        assertEquals(com.group26.aicooking.domain.model.TimerStatus.FINISHED, vm.state.value.timer?.status)
        assertEquals(1, vm.state.value.messages.size)
    }

    @Test fun snapshotChangesResetContextButDuplicateSubmissionDoesNot() {
        val vm = cooking()
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        vm.acceptPreview(vm.state.value.preview!!)
        assertEquals(1, vm.state.value.stepIndex)
        vm.onEvent(CookingEvent.Explain)
        vm.acceptPreview(preview(DemoRecipeDataSource.recipes[1]), vm.state.value.previewId)
        assertEquals(0, vm.state.value.stepIndex)
        assertTrue(vm.state.value.messages.isEmpty())
        assertNull(vm.state.value.timer)
    }

    @Test fun previousCannotGoBeforeFirstStepAndNeedsConfirmation() {
        val vm = cooking()
        vm.onEvent(CookingEvent.Previous)
        assertNull(vm.state.value.pending)
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        vm.onEvent(CookingEvent.Previous)
        assertEquals(1, vm.state.value.stepIndex)
        vm.onEvent(CookingEvent.Confirm)
        assertEquals(0, vm.state.value.stepIndex)
    }

    @Test fun finalStepNeedsConfirmationAndCanRestart() {
        val vm = cooking()
        repeat(2) { vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm) }
        vm.onEvent(CookingEvent.Next)
        assertFalse(vm.state.value.completed)
        vm.onEvent(CookingEvent.Confirm)
        assertTrue(vm.state.value.completed)
        vm.onEvent(CookingEvent.Restart)
        assertFalse(vm.state.value.completed)
        assertEquals(0, vm.state.value.stepIndex)
    }
}
