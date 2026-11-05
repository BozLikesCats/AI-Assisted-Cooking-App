package com.group26.aicooking

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.*
import com.group26.aicooking.data.demo.InMemoryShoppingListRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.repository.ShoppingListRepository
import com.group26.aicooking.ui.preparation.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class PreparationShoppingUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val recipe = Recipe("prep-shopping", "Vegetable soup", "Vegetarian", "British", 15,
        ingredients = listOf(Ingredient("Onion", "1"), Ingredient("Onion", "2 for garnish"), Ingredient("Carrot", "3"),
            Ingredient("Milk", ""), Ingredient("Salt", "1 tsp"), Ingredient(" ", "skip"), Ingredient("Oil", "2 tbsp")),
        rawInstructions = "Chop the onion with a knife.\nHeat the oil.")
    private val repository = InMemoryShoppingListRepository()
    private lateinit var previous: AppDependencies
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var prep: PreparationChecklistViewModel
    private val calls = AtomicInteger()
    @Before fun setup() { previous = AppDependencyProvider.current(); setHardwareKeyboardIme(false) }
    @After fun cleanup() { scenario?.close(); AppDependencyProvider.installForTests(previous) }
    private fun launch(displayed: Recipe = recipe, shopping: ShoppingListRepository = repository,
        checklist: suspend (AiRequest) -> PreparationChecklistDraft = { PreparationChecklistDraft(emptyList()) }) {
        val source = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String) = listOf(displayed)
            override suspend fun getCategories() = listOf("Vegetarian")
            override suspend fun findByIngredient(ingredient: String) = listOf(RecipePreview(displayed.id, displayed.title))
        }
        AppDependencyProvider.installForTests(AppDependencies.fixed(source, shopping = shopping, checklist = { calls.incrementAndGet(); checklist(it) }))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().isNotEmpty() }
        models()
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-${displayed.id}"))
        compose.openRecipeDetails("recipe-card-${displayed.id}")
    }
    private fun models() { scenario!!.onActivity { prep = ViewModelProvider(it)[PreparationChecklistViewModel::class.java] } }
    private fun enterPreparation() {
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("confirm-review").performClick()
        compose.waitUntil { compose.onAllNodesWithTag("preparation-start").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun openPicker() {
        compose.scrollToNode("preparation-screen", hasTestTag("preparation-add-missing"))
        compose.onNodeWithTag("preparation-add-missing")
            .assertTextContains("Add missing ingredients")
            .assertTextContains("Select items to add to Shopping")
        capture("entry")
        compose.onNodeWithTag("preparation-add-missing").assertIsEnabled().performClick()
    }
    private fun pick(entry: ShoppingEntry) {
        compose.onNodeWithTag("preparation-shopping-pick-${entry.id}").performScrollTo().performClick()
    }
    private fun rows() = runBlocking { repository.observe().first() }
    private fun waitCount(count: Int) { compose.waitUntil(10_000) { rows().sumOf { it.entries.size } == count } }
    private fun capture(suffix: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.waitForIdle(300, 5_000)
        val label = InstrumentationRegistry.getArguments().getString("layoutLabel") ?: "phone"
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(instrumentation.targetContext.getExternalFilesDir(null), "preparation-shopping-$label-$suffix.png")
                .outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun selectedOriginalRowReturnsToSameChecklistAndInFlightAiContinues() {
        val gate = CompletableDeferred<Unit>()
        launch(checklist = { request ->
            gate.await()
            val step = request.input.getValue("steps").jsonArray.first().jsonObject
            PreparationChecklistDraft(listOf(PreparationSuggestion(PreparationTaskGroup.EQUIPMENT, PreparationAction.READY_TOOL,
                "Set out a knife", emptyList(), listOf(PreparationSourceReference(
                    step.getValue("id").jsonPrimitive.content, "Chop the onion with a knife.")))))
        })
        enterPreparation()
        compose.scrollToNode("preparation-screen", hasTestTag("preparation-check-ingredient:0"))
        compose.onNodeWithTag("preparation-check-ingredient:0").performClick()
        scenario!!.onActivity { prep.openEditor(); prep.editText("Bring a towel"); prep.saveEditor() }
        val id = prep.state.value.previewId
        val all = shoppingEntries(recipe)
        openPicker()
        compose.onNodeWithTag("preparation-shopping-add-selected").assertIsNotEnabled()
        compose.onNodeWithTag("preparation-shopping-pick-${all.first().id}").assertDoesNotExist()
        compose.onNodeWithText("Bring a towel").assertDoesNotExist()
        pick(all[1])
        scenario!!.recreate(); models()
        compose.onNodeWithTag("preparation-shopping-pick-${all[1].id}").assertIsOn()
        capture("selection")
        compose.onNodeWithTag("preparation-shopping-add-selected").assertTextEquals("Add selected (1)").performClick()
        waitCount(1)
        assertEquals(all[1].id, rows().single().entries.single().id)
        assertEquals("2 for garnish", rows().single().entries.single().amount)
        assertEquals(1, prep.state.value.ready)
        compose.onNodeWithText("View shopping").performClick()
        compose.onNodeWithTag("shopping-screen").assertExists()
        capture("shopping")
        assertEquals(ChecklistGeneration.GENERATING, prep.state.value.generation)
        gate.complete(Unit)
        compose.waitUntil(5000) { prep.state.value.generation == ChecklistGeneration.READY }
        compose.scrollToNode("shopping-screen", hasTestTag("shopping-check-onion"))
        compose.onNodeWithTag("shopping-check-onion").performClick()
        compose.waitUntil { rows().single().purchased }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("preparation-screen").assertExists()
        assertEquals(id, prep.state.value.previewId); assertEquals(1, prep.state.value.ready); assertEquals(1, calls.get())
        assertTrue(prep.state.value.items.any { it.text == "Bring a towel" })
        assertTrue(prep.state.value.items.any { it.text == "Set out a knife" })
        assertFalse(prep.state.value.items.single { it.id == "ingredient:1" }.checked)
        scenario!!.moveToState(Lifecycle.State.CREATED); scenario!!.moveToState(Lifecycle.State.RESUMED)
        assertEquals(id, prep.state.value.previewId)
    }

    @Test fun existingIngredientsAreDisabledWithoutExtraStatusText() {
        launch()
        compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-add-shopping"))
        compose.onNodeWithTag("detail-add-shopping").performClick(); waitCount(6)
        val selected = shoppingEntries(recipe)[1]
        runBlocking {
            repository.change(ShoppingChange.Edit(selected.id, "Shallot", "4"))
            repository.change(ShoppingChange.Add(shoppingEntries(recipe.copy(id = "salad", title = "Salad", ingredients = listOf(Ingredient("Shallot", "1"))))))
            repository.change(ShoppingChange.Purchased("shallot", true))
            repository.change(ShoppingChange.Purchased("milk", true))
        }
        enterPreparation(); openPicker()
        shoppingEntries(recipe).forEach { entry ->
            val row = compose.onNodeWithTag("preparation-shopping-pick-${entry.id}").performScrollTo()
            row.assertIsNotEnabled().assertIsOff().performClick()
            row.assertIsOff()
        }
        compose.onNodeWithText("Already in shopping list").assertDoesNotExist()
        compose.onNodeWithText("Purchased in shopping list").assertDoesNotExist()
        compose.onNodeWithText("Ingredient already on shopping list").assertDoesNotExist()
        compose.onNodeWithTag("preparation-shopping-add-selected").assertTextEquals("Add selected (0)").assertIsNotEnabled()
        capture("disabled")
        scenario!!.recreate(); models()
        compose.onNodeWithTag("preparation-shopping-pick-${selected.id}").assertIsNotEnabled().assertIsOff()
        assertTrue(rows().single { it.key == "shallot" }.purchased)
        assertEquals(7, rows().sumOf { it.entries.size })
        assertEquals("4", rows().flatMap { it.entries }.single { it.id == selected.id }.amount)
        assertTrue(rows().single { it.key == "milk" }.purchased)
        assertEquals(0, prep.state.value.ready)
    }

    @Test fun shoppingChangesClearSelectionAndRemovedIngredientsCanBeSelectedAgain() {
        launch()
        runBlocking { repository.change(ShoppingChange.Add(listOf(manualShoppingEntry(" ONION ", "4")))) }
        enterPreparation(); openPicker()
        val all = shoppingEntries(recipe)
        all.take(2).forEach { compose.onNodeWithTag("preparation-shopping-pick-${it.id}").assertIsNotEnabled().assertIsOff() }
        val milk = all.single { it.name == "Milk" }
        pick(milk)
        runBlocking { repository.change(ShoppingChange.Add(listOf(manualShoppingEntry("Milk", "200 ml")))) }
        compose.waitUntil { prep.state.value.shoppingSelection!!.selectedIds.isEmpty() }
        compose.onNodeWithTag("preparation-shopping-pick-${milk.id}").assertIsNotEnabled().assertIsOff()
        compose.onNodeWithTag("preparation-shopping-add-selected").assertTextEquals("Add selected (0)").assertIsNotEnabled()
        runBlocking { repository.change(ShoppingChange.DeleteGroup("milk")) }
        compose.waitUntil { compose.onAllNodes(hasTestTag("preparation-shopping-pick-${milk.id}") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("preparation-shopping-pick-${milk.id}").assertIsOff()
        pick(milk); scenario!!.recreate(); models()
        compose.onNodeWithTag("preparation-shopping-add-selected").assertTextEquals("Add selected (1)").performClick()
        waitCount(2)
        assertEquals(1, rows().flatMap { it.entries }.count { it.id == milk.id })
        assertEquals(0, prep.state.value.ready)
    }

    @Test fun failedAddOffersFrozenRetryAndKeepsCheckProgress() {
        var fail = true
        val writes = AtomicInteger()
        val flaky = object : ShoppingListRepository {
            override fun observe() = repository.observe()
            override suspend fun change(change: ShoppingChange): Int {
                writes.incrementAndGet(); if (fail) error("Synthetic disk failure")
                return repository.change(change)
            }
        }
        launch(shopping = flaky); enterPreparation()
        compose.scrollToNode("preparation-screen", hasTestTag("preparation-check-ingredient:0"))
        compose.onNodeWithTag("preparation-check-ingredient:0").performClick()
        openPicker(); pick(shoppingEntries(recipe)[1])
        compose.onNodeWithTag("preparation-shopping-add-selected").performClick()
        compose.onNodeWithText("Could not update shopping list").assertExists()
        assertEquals(1, writes.get()); assertEquals(1, prep.state.value.ready); assertTrue(rows().isEmpty())
        fail = false
        compose.onNodeWithText("Retry", useUnmergedTree = true).performClick()
        waitCount(1); assertEquals(2, writes.get()); assertEquals(1, prep.state.value.ready)
        assertEquals(shoppingEntries(recipe)[1].id, rows().single().entries.single().id)
    }

    @Test fun longPickerScrollsAndKeepsAddAndCancelReachable() {
        val longRecipe = recipe.copy(ingredients = (0..11).map { index ->
            Ingredient("Fresh spring onions with long green leaves for the garnish $index",
                "Two generous bunches, keeping white parts separate from green parts")
        })
        val last = shoppingEntries(longRecipe).last()
        val first = shoppingEntries(longRecipe).first()
        launch(displayed = longRecipe)
        runBlocking {
            repository.change(ShoppingChange.Add(listOf(first)))
            repository.change(ShoppingChange.Purchased(first.key, true))
        }
        enterPreparation(); openPicker()
        compose.onNodeWithTag("preparation-shopping-pick-${first.id}").assertIsNotEnabled().assertIsOff()
        pick(last); capture("long-selection")
        compose.onNodeWithTag("preparation-shopping-add-selected").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        scenario!!.recreate(); models()
        compose.onNodeWithTag("preparation-shopping-add-selected").assertTextEquals("Add selected (1)").performClick()
        waitCount(2)
        assertTrue(rows().single { it.key == first.key }.purchased)
        assertEquals(last.id, rows().single { it.key == last.key }.entries.single().id)
        assertEquals(0, prep.state.value.ready)
        compose.onNodeWithTag("preparation-start").assertIsDisplayed()
    }
}
