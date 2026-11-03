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
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.IOException

/** Real navigation with an explicit source; no device, model or network operations. */
@RunWith(AndroidJUnit4::class)
class PreferenceFilteringUiTest {
    private class Source : RecipeDataSource {
        var catalog = (1..25).map { index -> Recipe("offline-$index", "Candidate ${index.toString().padStart(2, '0')}",
            category = "Vegetarian", cuisine = "Italian", minutes = if (index == 2) null else 20,
            ingredients = listOf(Ingredient(if (index == 3) "Chicken" else "Tomato")),
            rawInstructions = "Prepare the ingredients.\nServe the meal.") }
        var failure: String? = null
        val lookups = mutableListOf<String>()
        override suspend fun getRecipes(query: String, category: String) = emptyList<Recipe>()
        override suspend fun listAreas() = listOf("Italian")
        override suspend fun findByArea(area: String) = catalog.map { RecipePreview(it.id, it.title, category = it.category, cuisine = it.cuisine) }
        override suspend fun getRecipe(id: String): Recipe? {
            lookups += id
            if (id == failure) throw IOException("Scripted detail failure")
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

    private fun waitForResults() {
        compose.waitUntil(30_000) {
            compose.onAllNodesWithTag("loading-state").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().none {
                    it.config.getOrNull(SemanticsProperties.StateDescription) == "Loading recipes"
                }
        }
        compose.waitForIdle()
    }
    private fun savePreferences(time: String = "10–30 min") {
        waitForResults()
        compose.onNodeWithTag("nav-preferences").performClick()
        for (label in listOf(time, "Vegetarian", "Italian")) {
            compose.scrollToNode("preferences-screen", hasText(label))
            compose.onNodeWithText(label).performClick()
        }
        compose.scrollToNode("preferences-screen", hasText("Save preferences"))
        compose.onNodeWithText("Save preferences").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        waitForResults()
    }
    private fun openAndCook(id: String) {
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-$id"))
        compose.onNodeWithTag("recipe-card-$id").openRecipeDetails()
        compose.onNodeWithTag("start-cooking").assertIsDisplayed().performClick()
        compose.onNodeWithTag("confirm-review").performClick()
        compose.scrollToNode("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 2")
    }

    @Test fun sourcedNutritionAndFlavorAreVisibleInResultsAndTheSameDetail() {
        val fact = RecipeFactSource("https://example.org/recipe", "2026-10-29", "Offline UI source")
        source.catalog = source.catalog.take(3).mapIndexed { index, recipe -> recipe.copy(
            support = if (index == 2) RecipeSupport() else RecipeSupport(
                timeSource = fact, nutrition = RecipeNutrition(400.0, 20.0, 2.0, "Half the recipe", fact),
                flavors = if (index == 1) mapOf("Spicy" to fact) else emptyMap())) }
        waitForResults()
        compose.onNodeWithTag("nav-preferences").performClick()
        for (label in listOf("Italian", "High protein", "Low calorie", "Spicy")) {
            compose.scrollToNode("preferences-screen", hasText(label)); compose.onNodeWithText(label).performClick()
        }
        compose.scrollToNode("preferences-screen", hasText("Save preferences")); compose.onNodeWithText("Save preferences").performClick()
        compose.onNodeWithContentDescription("Back").performClick(); waitForResults()
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value
            assertEquals(listOf("offline-2"), state.recipes.map { it.id })
            assertEquals(listOf("offline-1", "offline-3"), state.unverified.map { it.id })
        }
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-offline-2"))
        compose.onNodeWithTag("nutrition-offline-2", useUnmergedTree = true).assertTextEquals("Per serving: 400 kcal · 20g protein")
        compose.onNodeWithTag("flavor-offline-2", useUnmergedTree = true).assertTextEquals("Flavor match: Spicy")
        compose.activityRule.scenario.recreate(); waitForResults()
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-offline-2")); compose.onNodeWithTag("recipe-card-offline-2").openRecipeDetails()
        compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-calories"))
        compose.onNodeWithTag("detail-calories").assertTextEquals("400 kcal")
        compose.onNodeWithTag("detail-protein").assertTextEquals("20 g")
        compose.openRecipeSource()
        compose.onNodeWithText("example.org").assertIsDisplayed()
        compose.onNodeWithText("Offline UI source").assertDoesNotExist()
        compose.onNodeWithTag("detail-estimate-note").assertDoesNotExist()
        compose.onAllNodesWithTag("detail-data-source-link").assertCountEquals(1)
        compose.onNodeWithTag("recipe-source-close").performClick()
        compose.onNodeWithTag("start-cooking").performClick(); compose.onNodeWithTag("confirm-review").performClick()
        compose.scrollToNode("cooking-screen", hasTestTag("step-counter")); compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 2")
        compose.runOnIdle { assertEquals(3, source.lookups.size) }
    }

    @Test fun passedResultsAndNavigationSurviveRecreationWithoutMoreLookups() {
        savePreferences()
        compose.scrollToNode("recipes-screen", hasTestTag("passed-results"))
        compose.onNodeWithTag("passed-results").assertTextEquals("Matches your preferences (18)")
        val vm = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
        repeat(2) {
            val before = vm.state.value
            compose.scrollToNode("recipes-screen", hasTestTag("refresh-recipes"))
            compose.onNodeWithContentDescription("Shuffle recipes").performClick()
            compose.runOnIdle {
                val after = vm.state.value
                assertNotEquals(before.recipes, after.recipes)
                assertEquals(before.recipes.toSet(), after.recipes.toSet())
                assertEquals(before, after.copy(recipes = before.recipes))
                assertEquals(20, source.lookups.size)
            }
        }
        val reordered = vm.state.value
        compose.activityRule.scenario.recreate()
        waitForResults()
        compose.runOnIdle {
            assertEquals(reordered, vm.state.value)
            assertEquals(20, source.lookups.size)
        }
        openAndCook("offline-1")
        compose.runOnIdle { assertEquals(20, source.lookups.size) }
    }

    @Test fun uncertainReasonRemainsVisibleInDetailsAndCanEnterCooking() {
        savePreferences()
        compose.scrollToNode("recipes-screen", hasTestTag("unverified-results"))
        compose.onNodeWithTag("unverified-results").assertTextEquals("Missing information (1)")
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-offline-2"))
        compose.onNodeWithTag("recipe-issues-offline-2", useUnmergedTree = true)
            .assertIsDisplayed().assertTextContains("total time is unknown", substring = true)
        compose.onNodeWithTag("recipe-card-offline-2").openRecipeDetails()
        compose.scrollToNode("recipe-detail-screen", hasText("Missing information:", substring = true))
        compose.onNodeWithText("Missing information:", substring = true).assertTextContains("total time is unknown", substring = true)
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("confirm-review").performClick()
        compose.scrollToNode("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 2")
        compose.runOnIdle { assertEquals(20, source.lookups.size) }
    }

    @Test fun firstAndLaterBatchErrorsRetryWithoutLosingCompletedResults() {
        source.failure = "offline-1"
        savePreferences()
        compose.scrollToNode("recipes-screen", hasText("Try again"))
        compose.runOnIdle { assertEquals(0, ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value.evaluatedCount) }
        source.failure = null
        compose.onNodeWithText("Try again").performClick(); waitForResults()
        compose.runOnIdle { assertEquals(20, ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value.evaluatedCount) }
        val firstCalls = source.lookups.count { it == "offline-1" }
        source.failure = "offline-21"
        compose.scrollToNode("recipes-screen", hasTestTag("continue-checking"))
        compose.onNodeWithTag("continue-checking").performClick(); waitForResults()
        compose.scrollToNode("recipes-screen", hasText("Batch not checked"))
        compose.onNodeWithText("Batch not checked").assertIsDisplayed()
        compose.runOnIdle { assertEquals(20, ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value.evaluatedCount) }
        source.failure = null
        compose.scrollToNode("recipes-screen", hasText("Try again"))
        compose.onNodeWithText("Try again").performClick(); waitForResults()
        compose.runOnIdle {
            assertEquals(25, ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value.evaluatedCount)
            assertEquals(firstCalls, source.lookups.count { it == "offline-1" })
        }
        compose.onAllNodesWithTag("continue-checking").assertCountEquals(0)
    }

    @Test fun allExcludedBatchStillOffersRemainingCandidates() {
        source.catalog = source.catalog.map { it.copy(minutes = 20) }
        savePreferences("Under 10 min")
        compose.scrollToNode("recipes-screen", hasText("No matches yet. There are more recipes to check."))
        compose.onNodeWithText("No matches yet. There are more recipes to check.").assertIsDisplayed()
        compose.scrollToNode("recipes-screen", hasTestTag("continue-checking"))
        compose.onNodeWithTag("continue-checking").performClick(); waitForResults()
        compose.scrollToNode("recipes-screen", hasText("No recipes match your preferences. Try changing your choices."))
        compose.onNodeWithText("No recipes match your preferences. Try changing your choices.").assertIsDisplayed()
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value
            assertEquals(25, state.excludedCount)
            assertEquals(0, state.pendingCount)
        }
    }
}
