package com.group26.aicooking

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.group26.aicooking.domain.model.*
import androidx.lifecycle.ViewModelProvider
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.personal.PersonalRecipesViewModel
import com.group26.aicooking.ui.preferences.systemRegion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersonalRecipesUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var dependencies: AppDependencies
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            previous = AppDependencyProvider.current()
            dependencies = AppDependencies.fixed()
            AppDependencyProvider.installForTests(dependencies)
        }
        override fun after() { AppDependencyProvider.installForTests(previous) }
    }).around(compose)

    private fun rows(): List<PersonalRecipe> = runBlocking {
        dependencies.createPersonalRepository(compose.activity).observeAll().first()
    }
    private fun editName(name: String) {
        compose.scrollToNode("personal-recipe-editor", hasTestTag("personal-name"))
        compose.onNodeWithTag("personal-name").performTextReplacement(name)
        compose.hideKeyboard()
    }
    private fun clickDetail(text: String) {
        compose.scrollToNode("recipe-detail-screen", hasText(text) and hasClickAction())
        compose.onNode(hasText(text) and hasClickAction()).performClick()
    }
    private fun saveAndWait(count: Int) {
        compose.onNodeWithTag("personal-save").assertIsDisplayed().assertIsEnabled().performClick()
        try { compose.waitUntil(5_000) { rows().size == count } }
        catch (e: AssertionError) {
            val state = ViewModelProvider(compose.activity)[PersonalRecipesViewModel::class.java].state.value
            throw AssertionError("Saved rows=${rows().map { it.recipe.title }}; editor=${state.editor?.title}, busy=${state.busy}, error=${state.error}", e)
        }
    }
    private fun openMyRecipes() {
        repeat(5) {
            if (compose.onAllNodesWithTag("nav-personal").fetchSemanticsNodes().isNotEmpty()) return@repeat
            compose.onNodeWithContentDescription("Back").performClick()
            compose.waitForIdle()
        }
        compose.onNodeWithTag("nav-personal").performClick()
        compose.onNodeWithTag("personal-recipes-screen").assertExists()
    }

    @Test fun cuisineRecommendationsRankSavedAndPersonalRecipes() {
        val favorites = dependencies.createFavoriteRepository(compose.activity)
        val personal = dependencies.createPersonalRepository(compose.activity)
        val preferences = dependencies.createPreferencesRepository(compose.activity)
        val savedPreferences = UserPreferences(cuisines = setOf("Egyptian"))
        fun recipe(id: String, cuisine: String) = Recipe(id, "Recipe $id", cuisine = cuisine,
            steps = listOf(Step("cook", "Cook until done.")))

        runBlocking {
            listOf("French", "French", " japanese ", "British", "Spanish", "Thai").forEachIndexed { index, cuisine ->
                favorites.save(recipe("favorite-$index", cuisine), null)
            }
            listOf("Japanese", "Japanese", "Greek").forEachIndexed { index, cuisine ->
                val original = recipe("original-$index", cuisine)
                val edited = original.copy(id = "personal-ranking-$index", title = "My recipe $index",
                    cuisine = cuisine.takeUnless { it == "Greek" }.orEmpty(),
                    steps = listOf(Step("cook", "Simmer on low heat."))).asPersonalContent()
                personal.save(PersonalRecipe(edited, SavedRecipe(original, 0)), create = true)
            }
            preferences.save(savedPreferences)
        }

        compose.onNodeWithTag("nav-preferences").performClick()
        compose.scrollToNode("preferences-screen", hasTestTag("cuisine-search"))
        val cuisineLabels = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
            .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text }
            .filter { it in PreferenceOptions.cuisines }
        val localCuisine = systemRegion(compose.activity)?.let(PreferenceOptions::cuisineForRegion)
        val historyOrder = listOf("Japanese", "French", "British", "Greek", "Spanish", "Thai")
        val recommendations = (listOfNotNull(localCuisine) + historyOrder).distinct().take(5)
        assertEquals((recommendations + "Egyptian").distinct(), cuisineLabels)
        compose.onNodeWithText("Japanese").assertIsOff()
        compose.onNodeWithText("Egyptian").assertIsOn()
        assertEquals(savedPreferences, runBlocking { preferences.get() })

        compose.onNodeWithTag("cuisine-search").performTextInput("Thai")
        compose.onNode(hasText("Thai") and SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)).assertIsOff()
    }

    @Test fun createCopyRenameConflictSearchAndDeleteKeepOriginalSeparate() {
        openMyRecipes()
        compose.onNodeWithTag("empty-state").assertIsDisplayed()
        compose.onNodeWithTag("recipe-search").assertDoesNotExist()
        compose.onNodeWithTag("personal-add-recipe").assertIsDisplayed().assertTextContains("Add a recipe").performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("loading-state").fetchSemanticsNodes().isEmpty() }
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        clickDetail("Create my version")
        editName("My soup A")
        compose.onNodeWithTag("personal-save").performClick()
        compose.scrollToNode("personal-recipe-editor", hasTestTag("personal-error"))
        compose.onNodeWithTag("personal-error").assertTextContains("Make at least one recipe change", substring = true)
        assertTrue(rows().isEmpty())
        compose.scrollToNode("personal-recipe-editor", hasTestTag("edit-soup-1"))
        compose.onNodeWithTag("edit-soup-1").performClick()
        compose.scrollToNode("personal-recipe-editor", hasTestTag("instruction-soup-1"))
        compose.onNodeWithTag("instruction-soup-1").performTextReplacement("Soften two onions slowly.")
        compose.hideKeyboard()
        compose.activityRule.scenario.recreate()
        editName("My soup A")
        saveAndWait(1)
        val first = rows().single()
        assertEquals("Soften two onions slowly.", first.recipe.steps.first().instruction)
        assertEquals("Garden tomato soup", first.original.recipe.title)
        assertTrue(runBlocking { dependencies.createFavoriteRepository(compose.activity).observeAll().first().isEmpty() })

        clickDetail("Save as a new recipe")
        editName("My soup B")
        saveAndWait(2)
        val second = rows().single { it.id != first.id }
        assertEquals("My soup B", second.recipe.title)
        assertEquals(first.original, second.original)
        openMyRecipes()
        compose.onNodeWithTag("recipe-category-filter").assertDoesNotExist()
        compose.onNodeWithTag("recipe-search").performTextReplacement("no matching dish")
        compose.hideKeyboard()
        compose.onNodeWithText("No matching personal recipes").assertExists()
        compose.onNodeWithTag("recipe-search").assertIsDisplayed()
        compose.onNodeWithTag("personal-add-recipe").assertIsDisplayed()
        compose.onNodeWithTag("recipe-search").performTextReplacement("My soup A")
        compose.hideKeyboard()
        compose.scrollToNode("personal-recipes-screen", hasTestTag("recipe-card-${first.id}"))
        compose.openRecipeDetails("recipe-card-${first.id}")
        clickDetail("Rename")
        editName("  my  SOUP b  ")
        assertEquals("my soup b", com.group26.aicooking.domain.model.normalizedPersonalName("  my  SOUP b  "))
        compose.onNodeWithTag("personal-save").performClick()
        assertEquals("Rename must preserve both saved recipes", setOf("My soup A", "My soup B"), rows().map { it.recipe.title }.toSet())
        compose.scrollToNode("personal-recipe-editor", hasTestTag("personal-error"))
        compose.onNodeWithTag("personal-error").assertTextContains("already exists", substring = true)
        compose.scrollToNode("personal-recipe-editor", hasTestTag("personal-name"))
        compose.onNodeWithTag("personal-name").assertTextContains("  my  SOUP b  ")
        assertEquals(setOf("My soup A", "My soup B"), rows().map { it.recipe.title }.toSet())
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Discard changes").performClick()
        clickDetail("Delete personal recipe")
        compose.onNode(hasText("Delete personal recipe") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(5_000) { rows().size == 1 }
        assertEquals(second.id, rows().single().id)
        assertTrue(runBlocking { dependencies.createFavoriteRepository(compose.activity).observeAll().first().isEmpty() })
    }

    @Test fun personalRecipeFeedsPreparationShoppingAndIndependentCookingSnapshot() {
        val original = Recipe("soup", "Original soup", ingredients = listOf(Ingredient("Onion", "1")),
            steps = listOf(Step("cut", "Cut one onion.")), rawInstructions = "Cut one onion.")
        val saved = PersonalRecipe(original.copy(id = "personal-integration", title = "My cooking soup",
            ingredients = listOf(Ingredient("Onion", "3", "onion")),
            steps = listOf(Step("cut", "Dice three onions."))).asPersonalContent(), SavedRecipe(original, 0))
        val repository = dependencies.createPersonalRepository(compose.activity)
        runBlocking { repository.save(saved, true) }
        openMyRecipes()
        compose.scrollToNode("personal-recipes-screen", hasTestTag("recipe-card-${saved.id}"))
        compose.openRecipeDetails("recipe-card-${saved.id}")
        compose.onNodeWithTag("start-cooking").performClick()
        compose.scrollToNode("review-screen", hasTestTag("step-summary-cut"))
        compose.onNodeWithTag("step-summary-cut").assertTextEquals("Dice three onions.")
        compose.onNodeWithTag("confirm-review").performClick()
        compose.onNodeWithTag("preparation-screen").assertExists()
        compose.scrollToNode("preparation-screen", hasTestTag("preparation-check-ingredient:0"))
        compose.onNodeWithText("3").assertExists()
        val preparationCheck = compose.onNodeWithTag("preparation-check-ingredient:0")
        preparationCheck.assertIsOff().performClick()
        preparationCheck.assertIsOn().performClick()
        compose.onNodeWithTag("preparation-add").performClick()
        compose.onNodeWithTag("preparation-task-editor").assertIsDisplayed()
        compose.onNodeWithTag("preparation-save").performClick()
        compose.onNodeWithText("Enter 1–200 characters.").assertIsDisplayed()
        compose.onNodeWithTag("preparation-task-group-EQUIPMENT").assertIsNotSelected().performClick().assertIsSelected()
        val taskText = "Set out a bowl temporarily"
        compose.onNodeWithTag("preparation-task-text").performTextInput(taskText)
        compose.onNodeWithTag("preparation-task-count", useUnmergedTree = true).assertTextEquals("${taskText.length} / 200")
        compose.onNodeWithTag("preparation-save").performClick()
        compose.onNodeWithTag("preparation-task-editor").assertDoesNotExist()
        compose.scrollToNode("preparation-screen", hasContentDescription("Equipment (1)"))
        compose.onNodeWithContentDescription("Equipment (1)").assertIsDisplayed()
        compose.scrollToNode("preparation-screen", hasTestTag("preparation-add-missing"))
        compose.onNodeWithTag("preparation-add-missing").performClick()
        val entry = shoppingEntries(saved.recipe).single()
        compose.onNodeWithTag("preparation-shopping-pick-${entry.id}").performClick()
        compose.onNodeWithTag("preparation-shopping-add-selected").performClick()
        compose.waitUntil(5_000) { runBlocking {
            dependencies.createShoppingRepository(compose.activity).observe().first().isNotEmpty()
        } }
        val shopping = runBlocking { dependencies.createShoppingRepository(compose.activity).observe().first() }
        assertEquals("3", shopping.single().entries.single().amount)
        assertEquals(saved.id, shopping.single().entries.single().recipeId)
        compose.waitUntil(5_000) { compose.onAllNodesWithText("View shopping").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("View shopping").performClick()
        val shoppingCheck = "shopping-check-${shopping.single().key}"
        compose.scrollToNode("shopping-screen", hasTestTag(shoppingCheck))
        compose.onNodeWithTag(shoppingCheck).assertIsOff().performClick()
        compose.waitUntil(5_000) { runBlocking {
            dependencies.createShoppingRepository(compose.activity).observe().first().single().purchased
        } }
        compose.scrollToNode("shopping-screen", hasTestTag(shoppingCheck))
        compose.onNodeWithTag(shoppingCheck).assertIsOn()
        compose.scrollToNode("shopping-screen", hasTestTag("shopping-progress"))
        compose.onNodeWithTag("shopping-progress").assertTextEquals("1 of 1 purchased")
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(saved, runBlocking { repository.get(saved.id) })
        compose.onNodeWithTag("preparation-start").performClick()
        compose.onNodeWithTag("preparation-start-dialog").assertIsDisplayed()
        compose.onNodeWithContentDescription("2 checklist items are not marked ready.").assertIsDisplayed()
        val titleLayout = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Start cooking now?", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleLayout) }
        assertEquals(1, titleLayout.single().lineCount)
        assertFalse(titleLayout.single().hasVisualOverflow)
        compose.onNodeWithTag("preparation-keep-preparing").performClick()
        compose.onNodeWithTag("preparation-start-dialog").assertDoesNotExist()
        compose.onNodeWithTag("preparation-start").performClick()
        compose.onNodeWithTag("preparation-start-close").performClick()
        compose.onNodeWithTag("preparation-start-dialog").assertDoesNotExist()
        compose.startFromPreparationIfPresent()
        compose.scrollToNode("cooking-screen", hasTestTag("step-instruction"))
        compose.onNodeWithTag("step-instruction").assertTextEquals("Dice three onions.")
        val cooking = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
        val snapshotId = cooking.state.value.previewId
        runBlocking {
            repository.save(saved.copy(recipe = saved.recipe.copy(title = "Renamed", steps = listOf(Step("cut", "Different instruction.")))), false)
            repository.remove(saved.id)
        }
        compose.onNodeWithTag("step-instruction").assertTextEquals("Dice three onions.")
        assertEquals(snapshotId, cooking.state.value.previewId)
        assertEquals("1", cooking.state.value.preview!!.originalRecipe!!.ingredients.single().amount)
    }
}
