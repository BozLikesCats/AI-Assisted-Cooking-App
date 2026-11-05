package com.group26.aicooking

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.*
import com.group26.aicooking.data.demo.InMemoryFavoriteRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.preparation.*
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalTime
import java.util.concurrent.atomic.AtomicInteger

/** Formal navigation with offline recipes and AI. No preparation bypass or real service switches. */
class PreparationChecklistUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val recipe = Recipe("preparation-soup", "Onion and carrot soup", "Vegetarian", "British", 15,
        ingredients = listOf(Ingredient("Onion", "2"), Ingredient("Onion", "1 for garnish"), Ingredient("Carrot", "")),
        rawInstructions = "Chop the onion using a knife.\nHeat the oil.")
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var previous: AppDependencies
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var prep: PreparationChecklistViewModel
    private lateinit var review: RecipeReviewViewModel
    private lateinit var cooking: CookingViewModel
    private val calls = AtomicInteger()
    @Before fun setup() { previous = AppDependencyProvider.current(); setHardwareKeyboardIme(false) }
    @After fun cleanup() { scenario?.close(); AppDependencyProvider.installForTests(previous) }
    private fun draft(request: AiRequest): PreparationChecklistDraft {
        val step = request.input.getValue("steps").jsonArray.first().jsonObject
        val source = listOf(PreparationSourceReference(step.getValue("id").jsonPrimitive.content, step.getValue("instruction").jsonPrimitive.content))
        return PreparationChecklistDraft(listOf(
            PreparationSuggestion(PreparationTaskGroup.PREPARATION, PreparationAction.CUT, "Chop the onion", listOf("ingredient:0"), source),
            PreparationSuggestion(PreparationTaskGroup.EQUIPMENT, PreparationAction.READY_TOOL, "Set out the knife", emptyList(), source)))
    }
    private fun launch(displayed: Recipe = recipe, startup: Boolean = false, saved: Boolean = false,
        suggestions: suspend (AiRequest) -> PreparationChecklistDraft = ::draft) {
        val source = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String) = listOf(displayed)
            override suspend fun getCategories() = listOf("Vegetarian")
            override suspend fun findByIngredient(ingredient: String) = listOf(RecipePreview(displayed.id, displayed.title))
        }
        val favorites = InMemoryFavoriteRepository()
        if (saved) runBlocking { favorites.save(displayed.copy(ingredients = listOf(Ingredient("Saved onion", "saved amount")))) }
        AppDependencyProvider.installForTests(AppDependencies.fixed(source, favorites = favorites,
            startupRecommendationEnabled = startup, localTimeProvider = { LocalTime.NOON },
            checklist = { request -> calls.incrementAndGet(); suggestions(request) }))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(if (startup) "startup-recommendation" else "nav-shopping").fetchSemanticsNodes().isNotEmpty() }
        models()
    }
    private fun models() { scenario!!.onActivity {
        prep = ViewModelProvider(it)[PreparationChecklistViewModel::class.java]
        review = ViewModelProvider(it)[RecipeReviewViewModel::class.java]
        cooking = ViewModelProvider(it)[CookingViewModel::class.java]
    } }
    private fun openReview() {
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-${recipe.id}"))
        compose.openRecipeDetails("recipe-card-${recipe.id}")
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("confirm-review").assertTextContains("Continue to preparation")
    }
    private fun enterPreparation() {
        compose.onNodeWithTag("confirm-review").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("preparation-start").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun settled() { compose.waitUntil(10_000) { prep.state.value.generation != ChecklistGeneration.GENERATING } }
    private fun scroll(tag: String) = compose.scrollToNode("preparation-screen", hasTestTag(tag))
    private fun check(id: String) { scroll("preparation-check-$id"); compose.onNodeWithTag("preparation-check-$id").performClick() }
    private fun capture(suffix: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.waitForIdle(300, 5_000)
        val layout = InstrumentationRegistry.getArguments().getString("layoutLabel") ?: "phone"
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(context.getExternalFilesDir(null), "preparation-$layout-$suffix.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun editsSourcesAndExplicitStartUseFormalRouteWithoutChangingRecipe() {
        launch(); openReview(); enterPreparation(); settled()
        assertNull(cooking.state.value.previewId)
        compose.onNodeWithTag("preparation-progress").assertTextEquals("0 of 5 ready")
        capture("ingredients")
        check("ingredient:0"); check("ingredient:1")
        scroll("preparation-check-ingredient:2"); compose.onNodeWithText("Amount not specified").assertExists()
        val ai = prep.state.value.items.first { it.originalSuggestion != null }
        check(ai.id); scroll("preparation-edit-${ai.id}"); compose.onNodeWithTag("preparation-edit-${ai.id}").performClick()
        compose.onNodeWithTag("preparation-task-text").performTextReplacement("Finely chop the onion")
        scenario!!.recreate(); models()
        compose.onNodeWithTag("preparation-task-text").assertTextContains("Finely chop the onion")
        compose.onNodeWithTag("preparation-save").performClick()
        scroll("preparation-check-${ai.id}"); compose.onNodeWithTag("preparation-check-${ai.id}").assertIsOff()
        scroll("preparation-source-${ai.id}"); compose.onNodeWithTag("preparation-source-${ai.id}").performClick()
        compose.onNodeWithText("AI suggested · Edited by you").assertExists()
        compose.onNodeWithText("Original suggestion: Chop the onion").assertExists()
        capture("source")
        compose.onNodeWithTag("preparation-add").performClick()
        compose.onNodeWithText("Equipment", useUnmergedTree = true).performClick()
        compose.onNodeWithTag("preparation-task-text").performTextInput("Bring a towel")
        compose.onNodeWithTag("preparation-save").performClick()
        val manual = prep.state.value.items.last()
        assertEquals(ChecklistGroup.EQUIPMENT, manual.group)
        scroll("preparation-delete-${manual.id}"); compose.onNodeWithTag("preparation-delete-${manual.id}").performClick()
        assertEquals(5, prep.state.value.items.size)
        assertEquals("Chop the onion using a knife.", prep.state.value.snapshot!!.recipe.steps.first().instruction)
        compose.onNodeWithTag("preparation-start").performClick()
        compose.onNodeWithText("3 checklist items are not marked ready.").assertExists()
        compose.onNodeWithText("Keep preparing").performClick(); assertNull(cooking.state.value.previewId)
        compose.onNodeWithTag("preparation-start").performClick(); compose.onNodeWithTag("preparation-start-anyway").performClick()
        compose.onNodeWithTag("cooking-screen").assertExists()
        val original = cooking.state.value.preview!!.originalRecipe!!
        assertEquals(recipe.ingredients, original.ingredients)
        assertEquals(recipe.rawInstructions, original.rawInstructions)
        assertEquals("Chop the onion using a knife.", original.steps.first().instruction)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("preparation-screen").assertDoesNotExist()
        compose.onNodeWithTag("confirm-review").assertTextContains("Continue cooking")
        assertEquals(1, calls.get())
    }

    @Test fun rotationBackgroundAndReturningWithoutEditKeepOneRequestButEditCreatesNewChecklist() {
        val gate = CompletableDeferred<PreparationChecklistDraft>()
        launch(suggestions = { gate.await() }); openReview(); enterPreparation()
        check("ingredient:0")
        val id = prep.state.value.previewId
        scenario!!.recreate(); models()
        scenario!!.moveToState(Lifecycle.State.CREATED); scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithContentDescription("Back").performClick(); enterPreparation()
        assertEquals(id, prep.state.value.previewId); assertEquals(1, calls.get())
        assertTrue(prep.state.value.items.first().checked)
        gate.complete(PreparationChecklistDraft(emptyList())); settled()
        compose.onNodeWithContentDescription("Back").performClick()
        scenario!!.onActivity { review.instruction(review.state.value.steps.first().stepId, "Slice the onion using a knife.") }
        enterPreparation(); settled()
        assertNotEquals(id, prep.state.value.previewId); assertEquals(0, prep.state.value.ready); assertEquals(2, calls.get())
        assertEquals("Slice the onion using a knife.", prep.state.value.snapshot!!.recipe.steps.first().instruction)
    }

    @Test fun allReadyStartsDirectlyAndReplacingCookingWaitsForFinalConfirmation() {
        launch(suggestions = { PreparationChecklistDraft(emptyList()) }); openReview()
        scenario!!.onActivity {
            val step = review.state.value.steps.first().stepId
            review.reminder(step, "600"); review.condition(step, "Synthetic timer test")
        }
        enterPreparation(); settled()
        prep.state.value.items.toList().forEach { check(it.id) }
        compose.onNodeWithTag("preparation-start").performClick()
        compose.onNodeWithTag("preparation-start-anyway").assertDoesNotExist()
        scenario!!.onActivity { cooking.onEvent(CookingEvent.StartTimer); cooking.onEvent(CookingEvent.Confirm) }
        val oldId = cooking.state.value.previewId
        val timer = cooking.state.value.timer!!.timerId
        compose.onNodeWithContentDescription("Back").performClick()
        scenario!!.onActivity { review.instruction(review.state.value.steps.first().stepId, "Slice the onion.") }
        enterPreparation(); settled(); check("ingredient:0")
        assertEquals(oldId, cooking.state.value.previewId); assertEquals(timer, cooking.state.value.timer!!.timerId)
        compose.onNodeWithTag("preparation-start").performClick(); compose.onNodeWithTag("preparation-start-anyway").performClick()
        compose.onNodeWithText("Replace the current cooking session?").assertExists()
        compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
        assertEquals(oldId, cooking.state.value.previewId); assertEquals(timer, cooking.state.value.timer!!.timerId)
        assertEquals(1, prep.state.value.ready)
        compose.onNodeWithTag("preparation-start").performClick(); compose.onNodeWithTag("preparation-start-anyway").performClick()
        compose.onNodeWithText("Replace & start", useUnmergedTree = true).performClick()
        assertNotEquals(oldId, cooking.state.value.previewId); assertNull(cooking.state.value.timer)
    }

    @Test fun failedGenerationCanBeCompletedManuallyAndRestoredRouteWithoutSessionExpires() {
        launch(suggestions = { throw AiFailure("NETWORK", "Offline fixture", true) }); openReview(); enterPreparation(); settled()
        check("ingredient:0")
        scroll("preparation-generate"); compose.onNodeWithTag("preparation-generate").performClick(); settled()
        assertEquals(2, calls.get()); assertEquals(1, prep.state.value.ready)
        compose.onNodeWithTag("preparation-start").performClick()
        compose.onNodeWithText("AI preparation suggestions are not available. Continue with your current checklist?").assertExists()
        compose.onNodeWithText("Keep preparing").performClick()
        // Simulate loss of all in-memory session owners while Navigation restores the old route.
        scenario!!.onActivity { it.viewModelStore.clear() }; scenario!!.recreate()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("expired-preview").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("preparation-start").assertDoesNotExist()
    }

    @Test fun startupAndSavedEntryUseTheirOwnSnapshot() {
        launch(startup = true, saved = true, suggestions = { PreparationChecklistDraft(emptyList()) })
        compose.onNodeWithTag("startup-recommendation-open").performClick()
        compose.onNodeWithTag("start-cooking").performClick(); enterPreparation(); settled()
        assertEquals(recipe.ingredients, prep.state.value.snapshot!!.recipe.ingredients)
        repeat(3) { compose.onNodeWithContentDescription("Back").performClick() }
        compose.onNodeWithTag("nav-saved").performClick(); compose.openRecipeDetails("recipe-card-${recipe.id}")
        compose.onNodeWithTag("start-cooking").performClick()
        if (compose.onAllNodesWithText("Discard & open").fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithText("Discard & open", useUnmergedTree = true).performClick()
        enterPreparation(); settled()
        assertEquals(listOf(Ingredient("Saved onion", "saved amount")), prep.state.value.snapshot!!.recipe.ingredients)
        assertEquals("saved amount", prep.state.value.snapshot!!.originalRecipe!!.ingredients.single().amount)
    }

    @Test fun longTextAndFixedActionsRemainReachableAtCurrentDeviceConfiguration() {
        val title = "Slow prepared onion and carrot soup with fresh herbs and a very long recipe title"
        val name = "Fresh finely selected spring onions with long green stems and leaves for the garnish"
        val amount = "Two generous bunches, keeping the white parts separate from the green parts"
        launch(recipe.copy(title = title, ingredients = listOf(Ingredient(name, amount))))
        openReview(); enterPreparation(); settled()
        fun wraps(text: String) {
            compose.scrollToNode("preparation-screen", hasText(text))
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue(layouts.isNotEmpty())
            layouts.forEach { layout ->
                assertFalse(layout.didOverflowHeight)
                for (line in 0 until layout.lineCount) {
                    assertFalse(layout.isLineEllipsized(line))
                    assertTrue(layout.getLineRight(line) <= layout.size.width + 1f)
                    assertTrue(layout.getLineLeft(line) >= -1f)
                }
                assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1))
            }
        }
        wraps(title); capture("long-title")
        wraps(name); wraps(amount); capture("long-ingredient")
        compose.onNodeWithTag("preparation-add").assertIsDisplayed().performClick()
        compose.onNodeWithTag("preparation-task-text").performTextInput("Prepare a clean dry kitchen towel")
        compose.onNodeWithTag("preparation-save").assertIsDisplayed().performClick()
        compose.onNodeWithTag("preparation-start").assertIsDisplayed().performClick()
        capture("start-confirmation")
        compose.onNodeWithTag("preparation-start-anyway").assertIsDisplayed().performClick()
        compose.onNodeWithTag("cooking-screen").assertExists()
    }
}
