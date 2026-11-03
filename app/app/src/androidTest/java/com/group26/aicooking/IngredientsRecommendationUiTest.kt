package com.group26.aicooking

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.recipe.RecipeViewModel
import com.group26.aicooking.ui.whatcanicook.IngredientsViewModel
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class IngredientsRecommendationUiTest {
    private class Source : RecipeDataSource {
        var catalog = (1..25).map { index -> Recipe("pantry-ui-$index", "Pantry ${index.toString().padStart(2, '0')}",
            category = "Vegetarian", cuisine = "Italian", minutes = if (index == 2) null else 20,
            ingredients = when (index) {
                3 -> listOf(Ingredient("Tomato"), Ingredient("Chicken"))
                4 -> listOf(Ingredient("Tomato"))
                5 -> emptyList()
                else -> listOf(Ingredient("Tomato"), Ingredient("Salt"))
            }, rawInstructions = "Prepare the ingredients.\nServe the meal.") }
        var failure: String? = null
        val calls = mutableListOf<String>()
        private fun preview(recipe: Recipe) = RecipePreview(recipe.id, recipe.title, category = recipe.category, cuisine = recipe.cuisine)
        override suspend fun getRecipes(query: String, category: String) = emptyList<Recipe>()
        override suspend fun listAreas(): List<String> { calls += "areas"; return listOf("Italian") }
        override suspend fun findByArea(area: String): List<RecipePreview> { calls += "area:$area"; return catalog.map(::preview) }
        override suspend fun findByIngredient(ingredient: String): List<RecipePreview> {
            calls += "ingredient:$ingredient"; return if (ingredient == "tomato") catalog.map(::preview) else emptyList()
        }
        override suspend fun getRecipe(id: String): Recipe? {
            calls += id; delay(5)
            if (failure == id) throw IOException("Scripted detail failure")
            return catalog.find { it.id == id }
        }
    }
    private val source = Source()
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            previous = AppDependencyProvider.current()
            AppDependencyProvider.installForTests(AppDependencies.fixed(source))
        }
        override fun after() { AppDependencyProvider.installForTests(previous) }
    }).around(compose)

    private fun waitForIngredients() {
        compose.waitUntil(30_000) {
            val screen = compose.onAllNodesWithTag("ingredients-screen").fetchSemanticsNodes()
            screen.isNotEmpty() && screen.none { it.config.getOrNull(SemanticsProperties.StateDescription) == "Checking recipes" }
        }
        compose.waitForIdle()
    }
    private fun openIngredients() {
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        waitForIngredients()
        compose.toggleIngredientSuggestion("tomato")
    }
    private fun find() {
        compose.scrollToNode("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        waitForIngredients()
    }
    private fun save(vararg labels: String) {
        compose.onNodeWithTag("nav-preferences").performClick()
        for (label in labels) {
            compose.scrollToNode("preferences-screen", hasText(label)); compose.onNodeWithText(label).performClick()
        }
        compose.scrollToNode("preferences-screen", hasText("Save preferences"))
        compose.onNodeWithText("Save preferences").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        waitForIngredients()
    }
    private fun startCooking() {
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("confirm-review").performClick()
        compose.scrollToNode("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 2")
    }

    @Test fun shuffleButtonOnlyReordersCurrentResultsAndKeepsThemAfterNavigation() {
        openIngredients()
        compose.scrollToNode("ingredients-screen", hasTestTag("refresh-ingredient-recipes"))
        compose.onNodeWithTag("refresh-ingredient-recipes").assertTextEquals("Shuffle recipes").assertIsNotEnabled()
        save("10–30 min", "Vegetarian"); find()
        val vm = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java]
        val original = compose.runOnIdle { vm.state.value }
        assertEquals(17, original.results!!.size)
        assertEquals(2, original.unverified.size)
        val calls = source.calls.toList()
        repeat(2) {
            val before = compose.runOnIdle { vm.state.value }
            compose.scrollToNode("ingredients-screen", hasTestTag("refresh-ingredient-recipes"))
            compose.onNodeWithTag("refresh-ingredient-recipes").assertIsEnabled().performClick()
            compose.runOnIdle {
                val after = vm.state.value
                assertNotEquals(before.results, after.results)
                assertNotEquals(before.unverified, after.unverified)
                assertEquals(original.results.toSet(), after.results!!.toSet())
                assertEquals(original.unverified.toSet(), after.unverified.toSet())
                assertEquals(original.copy(results = after.results, unverified = after.unverified), after)
                assertEquals(calls, source.calls)
            }
        }
        val shuffled = compose.runOnIdle { vm.state.value }
        compose.activityRule.scenario.recreate(); waitForIngredients()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-passed-results"))
        compose.onNodeWithTag("ingredient-passed-results").assertTextEquals("Matches your preferences (17)")
        val firstId = shuffled.results!!.first().recipe.id
        compose.scrollToNode("ingredients-screen", hasTestTag("recipe-card-$firstId"))
        compose.onNodeWithTag("recipe-card-$firstId").openRecipeDetails()
        compose.onNodeWithContentDescription("Back").performClick(); waitForIngredients()
        compose.runOnIdle {
            assertEquals(shuffled, ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value)
            assertEquals(calls, source.calls)
        }
    }

    @Test fun independentFindShowsMissingFoodAndReusesDetailsAfterRecreation() {
        source.catalog = source.catalog.map { recipe ->
            if (recipe.id == "pantry-ui-1") recipe.copy(ingredients = listOf("Tomato", "Thyme", "Olive Oil", "Vegetable Stock").map(::Ingredient))
            else recipe
        }
        openIngredients(); find()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-passed-results"))
        compose.onNodeWithTag("ingredient-passed-results").assertTextEquals("Matches your preferences (19)")
        compose.runOnIdle {
            val browse = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
            assertTrue(source.catalog.all { browse.sourceFor(it) == null })
            assertEquals("pantry-ui-4", ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value.results!!.first().recipe.id)
        }
        compose.scrollToNode("ingredients-screen", hasTestTag("missing-ingredients-pantry-ui-1"))
        compose.onNodeWithTag("missing-ingredients-pantry-ui-1").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("missing-list-pantry-ui-1"))
        compose.onNodeWithTag("missing-list-pantry-ui-1").assertTextEquals("Thyme", "Olive Oil", "Vegetable Stock")
        compose.activityRule.scenario.recreate(); waitForIngredients()
        find()
        compose.runOnIdle { assertEquals(20, source.calls.count { it.startsWith("pantry-ui-") }) }
        compose.scrollToNode("ingredients-screen", hasTestTag("missing-list-pantry-ui-1"))
        compose.onNodeWithTag("missing-list-pantry-ui-1").assertTextEquals("Thyme", "Olive Oil", "Vegetable Stock")
        compose.scrollToNode("ingredients-screen", hasTestTag("missing-ingredients-pantry-ui-1"))
        compose.onNodeWithTag("missing-ingredients-pantry-ui-1").assertTextContains("3").performClick()
        compose.onNodeWithTag("missing-list-pantry-ui-1").assertDoesNotExist()
        compose.scrollToNode("ingredients-screen", hasTestTag("recipe-card-pantry-ui-1"))
        compose.onNodeWithTag("recipe-card-pantry-ui-1").openRecipeDetails()
        startCooking()
        compose.runOnIdle { assertEquals(20, source.calls.count { it.startsWith("pantry-ui-") }) }
    }

    @Test fun savedRulesWaitForFindAndUnknownReasonsContinueIntoCooking() {
        openIngredients(); find()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-input"))
        compose.onNodeWithTag("ingredient-input").performTextReplacement("keep input")
        save("10–30 min", "Vegetarian")
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value
            assertNull(state.results); assertEquals("keep input", state.input)
            assertEquals(20, source.calls.count { it.startsWith("pantry-ui-") })
        }
        find()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-passed-results"))
        compose.onNodeWithTag("ingredient-passed-results").assertTextEquals("Matches your preferences (17)")
        save("Spicy")
        compose.runOnIdle { assertNull(ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value.results) }
        find()
        compose.runOnIdle {
            assertEquals(20, source.calls.count { it.startsWith("pantry-ui-") })
            assertEquals(0, ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value.results!!.size)
        }
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-issues-pantry-ui-2"))
        compose.onNode(hasText("total time is unknown", substring = true) and
            hasAnyAncestor(hasTestTag("ingredient-issues-pantry-ui-2"))).assertIsDisplayed()
        compose.scrollToNode("ingredients-screen", hasTestTag("recipe-card-pantry-ui-2"))
        compose.onNodeWithTag("recipe-card-pantry-ui-2").openRecipeDetails()
        compose.scrollToNode("recipe-detail-screen", hasText("Missing information:", substring = true))
        compose.onNodeWithText("Missing information:", substring = true).assertTextContains("total time is unknown", substring = true)
        startCooking()
        compose.runOnIdle { assertEquals(20, source.calls.count { it.startsWith("pantry-ui-") }) }
    }

    @Test fun ingredientPriorityAndSourcedFactsSurviveFlavorSaveAndDetailNavigation() {
        val fact = RecipeFactSource("https://example.org/recipe", "2026-10-29", "Offline pantry source")
        source.catalog = source.catalog.take(4).map { recipe -> recipe.copy(support = RecipeSupport(
            nutrition = RecipeNutrition(350.0, 25.0, 2.0, "Half the recipe", fact),
            flavors = if (recipe.id == "pantry-ui-2") mapOf("Spicy" to fact) else emptyMap())) }
        openIngredients(); find(); save("Spicy")
        compose.runOnIdle { assertNull(ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value.results) }
        find()
        compose.runOnIdle {
            val results = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value.results!!
            assertEquals(listOf("pantry-ui-2"), results.map { it.recipe.id })
            assertEquals(4, source.calls.count { it.startsWith("pantry-ui-") })
        }
        compose.scrollToNode("ingredients-screen", hasTestTag("recipe-card-pantry-ui-2")); compose.onNodeWithTag("recipe-card-pantry-ui-2").openRecipeDetails()
        compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-calories"))
        compose.onNodeWithTag("detail-calories").assertTextEquals("350 kcal")
        compose.onNodeWithTag("detail-protein").assertTextEquals("25 g")
        startCooking()
        compose.runOnIdle { assertEquals(4, source.calls.count { it.startsWith("pantry-ui-") }) }
    }

    @Test fun failedBatchesRetryWithoutLosingCompletedResults() {
        source.failure = "pantry-ui-1"
        openIngredients(); find()
        compose.scrollToNode("ingredients-screen", hasText("Batch not checked"))
        compose.onNodeWithText("Batch not checked").assertIsDisplayed()
        source.failure = null
        compose.scrollToNode("ingredients-screen", hasText("Try again")); compose.onNodeWithText("Try again").performClick(); waitForIngredients()
        val firstCalls = source.calls.count { it == "pantry-ui-1" }
        source.failure = "pantry-ui-21"
        compose.scrollToNode("ingredients-screen", hasTestTag("continue-ingredient-checking"))
        compose.onNodeWithTag("continue-ingredient-checking").performClick(); waitForIngredients()
        compose.scrollToNode("ingredients-screen", hasText("Batch not checked"))
        compose.onNodeWithText("Batch not checked").assertIsDisplayed()
        compose.runOnIdle { assertEquals(20, ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value.evaluatedCount) }
        source.failure = null
        compose.scrollToNode("ingredients-screen", hasText("Try again")); compose.onNodeWithText("Try again").performClick(); waitForIngredients()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-passed-results"))
        compose.onNodeWithTag("ingredient-passed-results").assertTextEquals("Matches your preferences (24)")
        compose.runOnIdle {
            assertEquals(25, ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value.evaluatedCount)
            assertEquals(firstCalls, source.calls.count { it == "pantry-ui-1" })
        }
        compose.onAllNodesWithTag("continue-ingredient-checking").assertCountEquals(0)
    }

    @Test fun unsupportedCuisinesDoNotFallbackAndExcludedBatchesStillAllowContinuing() {
        source.catalog = source.catalog.map { it.copy(minutes = 20) }
        openIngredients(); save("Mediterranean"); find()
        compose.scrollToNode("ingredients-screen", hasText("No supported cuisines"))
        compose.onNodeWithText("No supported cuisines").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf("areas"), source.calls) }
        save("Mediterranean", "Under 10 min"); find()
        compose.scrollToNode("ingredients-screen", hasText("No matches yet. There are more recipes to check."))
        compose.onNodeWithText("No matches yet. There are more recipes to check.").assertIsDisplayed()
        compose.scrollToNode("ingredients-screen", hasTestTag("continue-ingredient-checking"))
        compose.onNodeWithTag("continue-ingredient-checking").performClick(); waitForIngredients()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-passed-results"))
        compose.onNodeWithTag("ingredient-passed-results").assertTextEquals("Matches your preferences (0)")
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value
            assertEquals(25, state.excludedCount)
            assertEquals(0, state.pendingCount)
        }
    }
}
