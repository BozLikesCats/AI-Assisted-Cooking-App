package com.group26.aicooking

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.remote.themealdb.CatalogRecipeDataSource
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.ui.preferences.PreferencesViewModel
import com.group26.aicooking.ui.preferences.mergeInto
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.recipe.RecipeViewModel
import com.group26.aicooking.ui.whatcanicook.IngredientsViewModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import java.io.File

/** Full production catalogue with isolated preferences and fixed AI/device dependencies. */
class CatalogPreferencesUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            previous = AppDependencyProvider.current()
            AppDependencyProvider.installForTests(AppDependencies.fixed(CatalogRecipeDataSource()))
        }
        override fun after() { AppDependencyProvider.installForTests(previous) }
    }).around(compose)

    private fun browse() = ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value
    private fun waitForBrowse(expected: UserPreferences? = null) {
        compose.waitUntil(30_000) {
            compose.onAllNodesWithTag("nav-preferences").fetchSemanticsNodes().isNotEmpty() &&
                (expected == null || browse().savedPreferences == expected) &&
                browse().status == ContentStatus.READY && !browse().batchLoading && browse().pendingCount == 0
        }
        compose.waitForIdle()
    }
    private fun save() {
        val preferences = ViewModelProvider(compose.activity)[PreferencesViewModel::class.java].state.value
        val expected = preferences.draft.mergeInto(preferences.saved)
        compose.scrollToNode("preferences-screen", hasTestTag("preferences-save"))
        compose.onNodeWithTag("preferences-save").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        waitForBrowse(expected)
    }
    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        // UI Automator screenshots can otherwise contain the previous rendered frame.
        android.os.SystemClock.sleep(500)
        val target = File(instrumentation.targetContext.filesDir, "screenshots/catalog-20261030/$name.png")
        target.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun timeAndFlavorCheckAllRecipesAndNewCuisineCanBeSearchedAndSaved() {
        waitForBrowse()
        assertEquals(793, browse().recipes.size)
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-category-filter"))
        compose.onNodeWithTag("recipe-category-filter").performClick()
        compose.onNodeWithTag("recipe-category-All").assertIsSelected()
        capture("category-options")
        compose.onNodeWithTag("recipe-category-Vegetarian").performScrollTo().performClick()
        waitForBrowse()
        assertTrue(browse().visibleRecipes.isNotEmpty())
        assertTrue(browse().visibleRecipes.all { it.category == "Vegetarian" })
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-category-filter"))
        compose.onNodeWithTag("recipe-category-filter").assertTextEquals("Vegetarian").performClick()
        compose.onNodeWithTag("recipe-category-Vegetarian").assertIsSelected()
        compose.onNodeWithTag("recipe-category-All").performScrollTo().performClick()
        waitForBrowse()
        assertEquals(793, browse().visibleRecipes.size)
        compose.onNodeWithTag("nav-preferences").performClick()
        compose.scrollToNode("preferences-screen", hasText("10–30 min"))
        compose.onNodeWithText("10–30 min").performClick()
        compose.scrollToNode("preferences-screen", hasText("Spicy"))
        compose.onNodeWithText("Spicy").performClick()
        save()
        assertEquals(793, browse().evaluatedCount)
        assertTrue(browse().unverified.isEmpty())
        assertTrue(browse().recipes.isNotEmpty())
        assertTrue(browse().recipes.all { it.support.matchedFlavors(setOf("Spicy")).isNotEmpty() })
        compose.scrollToNode("recipes-screen", hasTestTag("passed-results"))
        capture("time-flavor-results")
        val estimated = browse().recipes.first { it.support.estimatedTime != null }
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-${estimated.id}"))
        compose.onNodeWithTag("recipe-card-${estimated.id}").openRecipeDetails()
        compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-time"))
        compose.onNodeWithTag("detail-time").assertTextEquals(checkNotNull(estimated.support.estimatedTime))
        capture("estimated-detail")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("nav-preferences").performClick()
        compose.scrollToNode("preferences-screen", hasTestTag("cuisine-search"))
        compose.onNodeWithTag("cuisine-search").performTextReplacement("Japanese")
        compose.hideKeyboard()
        compose.scrollToNode("preferences-screen", hasText("Japanese") and isToggleable())
        compose.onNode(hasText("Japanese") and isToggleable()).assertIsDisplayed().performClick().assertIsOn()
        capture("cuisine-search")
        save()
        assertEquals(listOf("Japanese"), browse().appliedCuisines)
        assertEquals(9, browse().evaluatedCount)
        assertTrue(browse().recipes.all { it.cuisine == "Japanese" })
        compose.activityRule.scenario.recreate()
        waitForBrowse()
        assertEquals(setOf("Japanese"), browse().savedPreferences.cuisines)
    }

    @Test fun ingredientFindAutomaticallyChecksTheFullLocalCandidateSet() {
        waitForBrowse()
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-input"))
        compose.onNodeWithTag("ingredient-input").performTextReplacement("salt")
        compose.onNodeWithTag("add-ingredient").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        fun state() = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java].state.value
        compose.waitUntil(30_000) { state().results != null && !state().loading && state().pendingCount == 0 }
        assertTrue(state().evaluatedCount > 60)
        assertEquals(state().totalCandidateCount, state().evaluatedCount)
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-passed-results"))
        compose.onNodeWithTag("ingredient-passed-results").assertTextEquals("Matches your preferences (${state().results!!.size})")
        capture("full-ingredient-results")
    }

    @Test fun refreshButtonReordersTheSameCatalogueAndSearchResults() {
        waitForBrowse()
        fun shuffleAndCheck() {
            val before = browse()
            assertTrue(before.visibleRecipes.size > 1)
            compose.scrollToNode("recipes-screen", hasTestTag("refresh-recipes"))
            compose.onNodeWithContentDescription("Shuffle recipes").performClick()
            compose.runOnIdle {
                val after = browse()
                assertNotEquals(before.visibleRecipes, after.visibleRecipes)
                assertEquals(before.visibleRecipes.toSet(), after.visibleRecipes.toSet())
                assertEquals(before, after.copy(recipes = before.recipes))
            }
            compose.scrollToNode("recipes-screen", hasTestTag("recipe-count"))
            compose.onNodeWithTag("recipe-count").assertTextEquals("Recipes: ${before.visibleRecipes.size}")
        }
        shuffleAndCheck()
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-category-filter"))
        compose.onNodeWithTag("recipe-category-filter").performClick()
        compose.onNodeWithTag("recipe-category-Chicken").performScrollTo().performClick()
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithTag("recipe-search").performTextReplacement("chicken")
        compose.hideKeyboard()
        waitForBrowse()
        shuffleAndCheck()
        val reordered = browse()
        compose.activityRule.scenario.recreate()
        waitForBrowse()
        compose.runOnIdle { assertEquals(reordered, browse()) }
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-count"))
        capture("shuffled-search-results")
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-${reordered.visibleRecipes.first().id}"))
        compose.onNodeWithTag("recipe-card-${reordered.visibleRecipes.first().id}").openRecipeDetails()
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        waitForBrowse()
        compose.runOnIdle { assertEquals(reordered, browse()) }
    }

    @Test fun ingredientPickerSearchSelectionAndLimitSurviveRecreation() {
        waitForBrowse()
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        val vm = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java]
        fun openPicker() {
            compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-picker-button"))
            compose.onNodeWithTag("ingredient-picker-button").performClick()
        }
        fun search(name: String) {
            compose.onNodeWithTag("ingredient-picker-search").performTextReplacement(name)
            compose.hideKeyboard()
        }
        openPicker()
        capture("ingredient-picker")
        for (name in listOf("tomato", "chicken", "egg", "rice", "lemon", "soy sauce")) {
            search(name.uppercase())
            compose.onNodeWithTag("suggestion-$name").assertIsNotSelected().performClick().assertIsSelected()
        }
        compose.onNodeWithTag("ingredient-picker-count").assertTextEquals("6 / 12 selected")
        capture("ingredient-picker-search")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("ingredient-picker-dialog").assertIsDisplayed()
        compose.onNodeWithTag("ingredient-picker-search").assertTextContains("SOY SAUCE")
        compose.onNodeWithTag("suggestion-soy sauce").assertIsSelected().performClick().assertIsNotSelected()
        search("no-such-ingredient")
        compose.onNodeWithTag("ingredient-picker-empty").assertIsDisplayed()
        compose.onNodeWithTag("ingredient-picker-done").performClick()
        compose.onNodeWithTag("ingredient-picker-dialog").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("tomato", "chicken", "egg", "rice", "lemon"), vm.state.value.ingredients) }
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-tomato"))
        compose.onNodeWithTag("ingredient-tomato").performClick()
        openPicker()
        search("tomato")
        compose.onNodeWithTag("suggestion-tomato").assertIsNotSelected()
        for (name in listOf("tomato", "garlic", "onion", "carrot", "potato", "mushroom", "broccoli", "spinach")) {
            search(name)
            compose.onNodeWithTag("suggestion-$name").performClick()
        }
        compose.onNodeWithTag("ingredient-picker-count").assertTextEquals("12 / 12 selected")
        search("cabbage")
        compose.onNodeWithTag("suggestion-cabbage").assertIsNotEnabled()
        search("garlic")
        compose.onNodeWithTag("suggestion-garlic").assertIsEnabled().performClick()
        search("cabbage")
        compose.onNodeWithTag("suggestion-cabbage").assertIsEnabled().performClick().assertIsSelected()
        compose.onNodeWithTag("ingredient-picker-done").performClick()
        compose.runOnIdle {
            assertEquals(12, vm.state.value.ingredients.size)
            assertEquals(12, vm.state.value.ingredients.toSet().size)
        }
        compose.scrollToNode("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").assertIsEnabled()
    }

    @Test fun recipeInformationAndSourceLinksSurviveRecreation() {
        waitForBrowse()
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-themealdb-52764"))
        compose.onNodeWithTag("recipe-card-themealdb-52764").openRecipeDetails()
        compose.scrollToNode("recipe-detail-screen", hasTestTag("recipe-information"))
        capture("recipe-information")
        compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-time"))
        compose.onNodeWithTag("detail-time").assertTextEquals("30–60 min")
        compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-flavor-Salty"))
        compose.onNodeWithTag("detail-flavor-Salty").assertIsDisplayed()
        compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-nutrition-unavailable"))
        compose.onNodeWithTag("detail-nutrition-unavailable").assertIsDisplayed()
        compose.onNodeWithText("Cooking time and flavor are estimates.").assertDoesNotExist()
        compose.onNodeWithTag("detail-data-sources").assertDoesNotExist()
        compose.onNodeWithTag("detail-source-toggle").assertDoesNotExist()
        compose.openRecipeSource()
        compose.onNodeWithText("themealdb.com").assertIsDisplayed()
        compose.onAllNodesWithTag("detail-data-source-link").assertCountEquals(1)
        compose.onNodeWithTag("detail-data-source-link").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithTag("detail-data-sources-toggle").assertDoesNotExist()
        compose.onNodeWithText("Filter criteria").assertDoesNotExist()
        compose.onNodeWithText("Data date:", substring = true).assertDoesNotExist()
        capture("recipe-data-sources")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("recipe-source-dialog").assertIsDisplayed()
        compose.onNodeWithTag("detail-data-source-link").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithTag("recipe-source-close").performClick()
        compose.onNodeWithTag("detail-data-sources").assertDoesNotExist()
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
    }
}
