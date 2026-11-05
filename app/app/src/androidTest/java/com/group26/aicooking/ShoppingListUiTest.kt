package com.group26.aicooking

import android.graphics.Bitmap
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.local.*
import com.group26.aicooking.data.demo.InMemoryFavoriteRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.shopping.shoppingShareIntent
import com.group26.aicooking.ui.whatcanicook.IngredientsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.LocalTime
import java.util.UUID

class ShoppingListUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val recipe = Recipe("shopping-soup", "Shopping tomato soup", "Vegetarian", "British", 15,
        ingredients = listOf(Ingredient("Tomato", "2"), Ingredient("Onion", "1")), rawInstructions = "Chop the vegetables.\nCook and serve.")
    private val source = object : RecipeDataSource {
        override suspend fun getRecipes(query: String, category: String) = listOf(recipe)
        override suspend fun getCategories() = listOf("Vegetarian")
        override suspend fun findByIngredient(ingredient: String) = listOf(RecipePreview(recipe.id, recipe.title))
    }
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var previous: AppDependencies
    private lateinit var db: AppDatabase
    private lateinit var repo: RoomShoppingListRepository
    private val name = "shopping-ui-${UUID.randomUUID()}"
    private var scenario: ActivityScenario<MainActivity>? = null
    @Before fun setup() {
        previous = AppDependencyProvider.current()
        db = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        repo = RoomShoppingListRepository(db)
        setHardwareKeyboardIme(false)
    }
    @After fun cleanup() {
        scenario?.close(); AppDependencyProvider.installForTests(previous)
        db.close(); context.deleteDatabase(name)
    }
    private fun launch(startup: Boolean = false, saved: Boolean = false) {
        val favorites = InMemoryFavoriteRepository()
        if (saved) runBlocking { favorites.save(recipe.copy(ingredients = listOf(Ingredient("Milk", "saved amount")))) }
        AppDependencyProvider.installForTests(AppDependencies.fixed(source, favorites = favorites, shopping = repo,
            startupRecommendationEnabled = startup, localTimeProvider = { LocalTime.NOON }))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(if (startup) "startup-recommendation" else "nav-shopping").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun rows() = runBlocking { repo.observe().first() }
    private fun waitCount(count: Int) { compose.waitUntil(10_000) { rows().sumOf { it.entries.size } == count } }
    private fun scroll(tag: String) { compose.scrollToNode("shopping-screen", hasTestTag(tag)) }
    private fun addFromDetail() {
        compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-add-shopping"))
        compose.onNodeWithTag("detail-add-shopping").assertIsEnabled().performClick()
    }
    private fun capture(suffix: String = "") {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.waitForIdle(300, 5_000)
        val label = InstrumentationRegistry.getArguments().getString("layoutLabel") ?: "phone"
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(context.getExternalFilesDir(null), "shopping-$label$suffix.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun detailsGenerateOnceAndRestartKeepsPurchasedList() {
        launch()
        compose.openRecipeDetails("recipe-card-${recipe.id}")
        addFromDetail(); waitCount(2)
        addFromDetail(); waitCount(2)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("nav-shopping").performClick()
        scroll("shopping-check-tomato"); compose.onNodeWithTag("shopping-check-tomato").performClick()
        compose.waitUntil { rows().single { it.key == "tomato" }.purchased }
        scenario!!.recreate()
        scenario!!.moveToState(Lifecycle.State.CREATED); scenario!!.moveToState(Lifecycle.State.RESUMED)
        assertTrue(rows().single { it.key == "tomato" }.purchased)
        scenario!!.close(); scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitUntil { compose.onAllNodesWithTag("nav-shopping").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-shopping").performClick()
        scroll("shopping-check-tomato"); compose.onNodeWithTag("shopping-check-tomato").assertIsOn()
        assertEquals(2, rows().size)
    }

    @Test fun missingOnlyThenDetailAddsTheRest() {
        launch()
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.toggleIngredientSuggestion("tomato")
        compose.scrollToNode("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        lateinit var ingredients: IngredientsViewModel
        scenario!!.onActivity { ingredients = ViewModelProvider(it)[IngredientsViewModel::class.java] }
        compose.waitUntil(15_000) { ingredients.state.value.results != null && !ingredients.state.value.loading }
        compose.scrollToNode("ingredients-screen", hasTestTag("add-missing-${recipe.id}"))
        compose.onNodeWithTag("add-missing-${recipe.id}").performClick(); waitCount(1)
        assertEquals("Onion", rows().single().name)
        assertEquals("1", rows().single().entries.single().amount)
        compose.scrollToNode("ingredients-screen", hasTestTag("recipe-card-${recipe.id}"))
        compose.openRecipeDetails("recipe-card-${recipe.id}")
        addFromDetail(); waitCount(2)
    }

    @Test fun startupAndSavedDetailsUseTheDisplayedSnapshot() {
        launch(startup = true, saved = true)
        compose.onNodeWithTag("startup-recommendation-open").performClick()
        addFromDetail(); waitCount(2)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("nav-saved").performClick()
        compose.openRecipeDetails("recipe-card-${recipe.id}")
        addFromDetail(); waitCount(3)
        assertEquals("saved amount", rows().single { it.key == "milk" }.entries.single().amount)
    }

    @Test fun manualEditorRotationRenameClearAndShare() {
        launch()
        compose.onNodeWithTag("nav-shopping").performClick()
        compose.onNodeWithTag("shopping-add").performClick()
        compose.onNodeWithTag("shopping-save").performClick()
        compose.onNodeWithText("Enter an ingredient name.").assertExists()
        compose.onNodeWithTag("shopping-name").performTextInput("Egg")
        compose.onNodeWithTag("shopping-amount").performTextInput("2")
        scenario!!.recreate()
        compose.onNodeWithTag("shopping-name").assertTextContains("Egg")
        compose.onNodeWithTag("shopping-save").performClick(); waitCount(1)
        val id = rows().single().entries.single().id
        scroll("shopping-expand-egg")
        compose.onNodeWithTag("shopping-expand-egg").performClick()
        scroll("shopping-edit-$id"); compose.onNodeWithTag("shopping-edit-$id").performClick()
        compose.onNodeWithTag("shopping-name").performTextReplacement("Free range eggs")
        compose.onNodeWithTag("shopping-amount").performTextReplacement("6")
        compose.onNodeWithTag("shopping-save").performClick()
        compose.waitUntil { rows().single().name == "Free range eggs" }
        scroll("shopping-check-free range eggs"); compose.onNodeWithTag("shopping-check-free range eggs").assertIsDisplayed()
        capture()
        val intent = shoppingShareIntent(shoppingShareText(rows()))
        assertEquals(Intent.ACTION_SEND, intent.action); assertEquals("text/plain", intent.type)
        assertTrue(intent.getStringExtra(Intent.EXTRA_TEXT)!!.contains("Manual entry — 6"))
        scroll("shopping-share"); compose.onNodeWithTag("shopping-share").performClick()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitForIdle(); assertEquals(1, rows().size)
        scroll("shopping-check-free range eggs")
        compose.onNodeWithTag("shopping-check-free range eggs").performClick()
        compose.waitUntil { rows().single().purchased }
        compose.scrollToNode("shopping-screen", hasText("Clear purchased")); compose.onNodeWithText("Clear purchased").performClick()
        compose.onNodeWithText("Cancel").performClick(); assertEquals(1, rows().size)
        compose.onNodeWithText("Clear purchased").performClick(); compose.onNodeWithText("Remove", substring = false).performClick()
        waitCount(0); compose.onNodeWithText("Your shopping list is empty").assertExists()
    }

    @Test fun recipeSectionsShowSharedTotalsAndUpdateAfterEdits() {
        val salad = Recipe("shopping-salad", "Shopping salad", ingredients = listOf(Ingredient("Tomato", "3"), Ingredient("Lettuce", "1")))
        runBlocking { repo.change(ShoppingChange.Add(shoppingEntries(recipe) + shoppingEntries(salad))) }
        launch()
        compose.onNodeWithTag("nav-shopping").performClick()
        scroll("shopping-section-false-shared")
        compose.onNodeWithTag("shopping-section-false-shared").assertTextContains("Shared ingredients")
        scroll("shopping-total-tomato"); compose.onNodeWithTag("shopping-total-tomato").assertTextEquals("Needed: 5")
        capture()
        scroll("shopping-section-false-recipe:${recipe.id}")
        compose.onNodeWithTag("shopping-section-false-recipe:${recipe.id}").assertTextContains(recipe.title)
        scroll("shopping-check-onion"); compose.onNodeWithTag("shopping-check-onion").assertIsDisplayed()
        scroll("shopping-section-false-recipe:${salad.id}")
        compose.onNodeWithTag("shopping-section-false-recipe:${salad.id}").assertTextContains(salad.title)
        scroll("shopping-check-lettuce"); compose.onNodeWithTag("shopping-check-lettuce").assertIsDisplayed()
        val tomatoId = shoppingEntries(salad).first().id
        scroll("shopping-expand-tomato"); compose.onNodeWithTag("shopping-expand-tomato").performClick()
        scroll("shopping-edit-$tomatoId"); compose.onNodeWithTag("shopping-edit-$tomatoId").performClick()
        compose.onNodeWithTag("shopping-amount").performTextReplacement("4")
        compose.onNodeWithTag("shopping-save").performClick()
        compose.waitUntil { rows().single { it.key == "tomato" }.amountSummary == "6" }
        scroll("shopping-total-tomato"); compose.onNodeWithTag("shopping-total-tomato").assertTextEquals("Needed: 6")
        scenario!!.recreate()
        scroll("shopping-total-tomato"); compose.onNodeWithTag("shopping-total-tomato").assertTextEquals("Needed: 6")
        scroll("shopping-check-tomato"); compose.onNodeWithTag("shopping-check-tomato").performClick()
        compose.waitUntil { rows().single { it.key == "tomato" }.purchased }
        scroll("shopping-section-true-shared"); compose.onNodeWithTag("shopping-section-true-shared").assertExists()
        scroll("shopping-check-tomato"); compose.onNodeWithTag("shopping-check-tomato").assertIsOn()
        assertFalse(shoppingShareText(rows()).contains("Shared ingredients"))
        // Removing one source moves the remaining requirement back under its recipe.
        runBlocking { repo.change(ShoppingChange.DeleteEntry(tomatoId)) }
        compose.waitUntil { rows().single { it.key == "tomato" }.entries.size == 1 }
        scroll("shopping-section-true-recipe:${recipe.id}")
        compose.onNodeWithTag("shopping-section-true-recipe:${recipe.id}").assertTextContains(recipe.title)
        scroll("shopping-total-tomato"); compose.onNodeWithTag("shopping-total-tomato").assertTextEquals("Needed: 2")
    }

    @Test fun sectionCollapseSurvivesRotationAndNavigationWithoutChangingTheList() {
        val lasagne = Recipe("lasagne", "Vegetable lasagne", ingredients = listOf(
            Ingredient("Tomatoes", "200 g"), Ingredient("Gouda cheese", "100 g"), Ingredient("Pasta sheets", "6")))
        val spaghetti = Recipe("spaghetti", "Spaghetti Bolognese", ingredients = listOf(
            Ingredient("Tomatoes", "300 g"), Ingredient("Onions", "2"), Ingredient("Beef", "300 g")))
        runBlocking { repo.change(ShoppingChange.Add(shoppingEntries(lasagne) + shoppingEntries(spaghetti))) }
        val original = rows()
        val originalShare = shoppingShareText(original)
        launch()
        compose.onNodeWithTag("nav-shopping").performClick()
        val sharedTag = "shopping-section-false-shared"
        val lasagneTag = "shopping-section-false-recipe:lasagne"
        scroll(sharedTag)
        compose.onNodeWithTag(sharedTag).assertTextContains("1 ingredient")
        scroll("shopping-total-tomatoes")
        compose.onNodeWithTag("shopping-total-tomatoes").assertTextEquals("Needed: 500 g")
        capture("-shared")
        scroll(sharedTag); compose.onNodeWithTag(sharedTag).performClick()
        scroll(lasagneTag)
        compose.onNodeWithTag(lasagneTag).assertTextContains("2 ingredients").performClick()
        scenario!!.recreate()
        compose.onNodeWithTag("nav-recipes").performClick()
        compose.onNodeWithTag("nav-shopping").performClick()
        listOf(sharedTag, lasagneTag).forEach { tag ->
            scroll(tag)
            compose.onNodeWithTag(tag).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
        }
        compose.onNodeWithTag("shopping-check-gouda cheese").assertDoesNotExist()
        scroll("shopping-check-onions"); compose.onNodeWithTag("shopping-check-onions").assertIsDisplayed()
        assertEquals(original, rows())
        assertEquals(originalShare, shoppingShareText(rows()))
        scroll(lasagneTag); compose.onNodeWithTag(lasagneTag).performClick()
        scroll("shopping-check-gouda cheese"); compose.onNodeWithTag("shopping-check-gouda cheese").assertIsDisplayed()
        scroll("shopping-check-beef")
        scroll(lasagneTag)
        val headerTop = compose.onNodeWithTag(lasagneTag).fetchSemanticsNode().boundsInRoot.top
        val listTop = compose.onNodeWithTag("shopping-screen").fetchSemanticsNode().boundsInRoot.top
        compose.onNodeWithTag("shopping-screen").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, headerTop - listTop) }
        capture("-sections")
    }

    @Test fun longNamesAndAmountsWrapAndKeepEditingReachable() {
        val longTitle = "Spaghetti Bolognese with roasted vegetables and fresh herbs"
        val longName = "Finely chopped roasted red and yellow peppers"
        val amount = "2 large handfuls, plus a little extra to serve"
        val longRecipe = Recipe("long-shopping", longTitle, ingredients = listOf(Ingredient(longName, amount)))
        runBlocking { repo.change(ShoppingChange.Add(shoppingEntries(longRecipe))) }
        launch()
        compose.onNodeWithTag("nav-shopping").performClick()
        val sectionTag = "shopping-section-false-recipe:${longRecipe.id}"
        scroll(sectionTag)
        fun assertWraps(node: SemanticsNodeInteraction) {
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue(layouts.isNotEmpty())
            layouts.forEach { layout ->
                val text = layout.layoutInput.text.text
                assertFalse("Text height must fit: $text", layout.didOverflowHeight)
                assertFalse("All lines must be laid out: $text", layout.multiParagraph.didExceedMaxLines)
                assertEquals(text.length, layout.getLineEnd(layout.lineCount - 1))
                // A cached paragraph can include unused width. Check the occupied line bounds instead.
                repeat(layout.lineCount) { line ->
                    assertFalse(layout.isLineEllipsized(line))
                    assertTrue("Line must fit horizontally: $text",
                        layout.getLineLeft(line) >= -1f && layout.getLineRight(line) <= layout.size.width + 1f)
                }
            }
        }
        assertWraps(compose.onNodeWithText(longTitle, useUnmergedTree = true))
        val key = rows().single().key
        scroll("shopping-total-$key")
        assertWraps(compose.onNodeWithText(longName))
        assertWraps(compose.onNodeWithTag("shopping-total-$key"))
        capture("-long-content")
        scroll("shopping-expand-$key"); compose.onNodeWithTag("shopping-expand-$key").performClick()
        val editTag = "shopping-edit-${rows().single().entries.single().id}"
        scroll(editTag); compose.onNodeWithTag(editTag).assertIsDisplayed().performClick()
        compose.onNodeWithTag("shopping-amount").assertTextContains(amount)
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(amount, rows().single().amountSummary)
    }

    @Test fun forceStoppedProcessRestoresShoppingList() {
        val phase = InstrumentationRegistry.getArguments().getString("shoppingProbePhase")
        Assume.assumeTrue(phase == "first" || phase == "reopen")
        val probeName = "shopping-process-probe.db"
        val pidFile = File(context.filesDir, "shopping-process-probe.pid")
        if (phase == "first") context.deleteDatabase(probeName)
        val probe = Room.databaseBuilder(context, AppDatabase::class.java, probeName).build()
        try {
            repo = RoomShoppingListRepository(probe)
            if (phase == "first") {
                runBlocking {
                    repo.change(ShoppingChange.Add(shoppingEntries(recipe)))
                    repo.change(ShoppingChange.Purchased("onion", true))
                }
                pidFile.writeText(android.os.Process.myPid().toString())
            } else assertNotEquals(pidFile.readText(), android.os.Process.myPid().toString())
            launch()
            compose.onNodeWithTag("nav-shopping").performClick()
            scroll("shopping-check-onion"); compose.onNodeWithTag("shopping-check-onion").assertIsOn()
            assertEquals(2, rows().size)
        } finally {
            scenario?.close(); scenario = null; probe.close()
            if (phase == "reopen") { context.deleteDatabase(probeName); pidFile.delete() }
        }
    }
}
