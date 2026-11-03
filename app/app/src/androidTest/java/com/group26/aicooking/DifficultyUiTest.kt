package com.group26.aicooking

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.remote.themealdb.CatalogRecipeDataSource
import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.model.difficulty
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.recipe.RecipeViewModel
import com.group26.aicooking.ui.whatcanicook.IngredientsViewModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import java.io.File

class DifficultyUiTest {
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
    private fun waitForBrowse(difficulty: String? = null) {
        compose.waitUntil(30_000) {
            compose.onAllNodesWithTag("nav-preferences").fetchSemanticsNodes().isNotEmpty() &&
                browse().status == ContentStatus.READY && !browse().batchLoading && browse().pendingCount == 0 &&
                (difficulty == null || browse().savedPreferences.difficulties == setOf(difficulty))
        }
    }

    @Test fun difficultyChoicesRequireSavingFilterBrowseAndIngredientsAndDisplayAllFourBadges() {
        waitForBrowse()
        assertEquals(793, browse().recipes.size)
        var previous: String? = null
        for (difficulty in PreferenceOptions.difficulties) {
            compose.onNodeWithTag("nav-preferences").performClick()
            previous?.let {
                compose.scrollToNode("preferences-screen", hasText(it) and isToggleable())
                compose.onNode(hasText(it) and isToggleable()).performClick()
            }
            compose.scrollToNode("preferences-screen", hasText(difficulty) and isToggleable())
            compose.onNode(hasText(difficulty) and isToggleable()).performClick().assertIsOn()
            if (previous == null) {
                capture("preferences")
                compose.onNodeWithContentDescription("Back").performClick()
                compose.onNodeWithTag("preferences-exit-dialog").assertIsDisplayed()
                assertTrue(browse().savedPreferences.difficulties.isEmpty())
                compose.onNodeWithTag("preferences-keep-editing").performClick()
            }
            compose.scrollToNode("preferences-screen", hasTestTag("preferences-save"))
            compose.onNodeWithTag("preferences-save").performClick()
            compose.onNodeWithContentDescription("Back").performClick()
            waitForBrowse(difficulty)
            assertEquals(793, browse().evaluatedCount)
            assertTrue(browse().unverified.isEmpty())
            assertTrue(browse().recipes.isNotEmpty())
            assertTrue(browse().recipes.all { it.difficulty().label == difficulty })
            val recipe = browse().recipes.first()
            compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-${recipe.id}"))
            compose.onNodeWithTag("recipe-card-${recipe.id}").openRecipeDetails()
            compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-difficulty"))
            compose.onNodeWithTag("detail-difficulty").assertIsDisplayed().assertTextEquals(difficulty)
            compose.onNodeWithText("Difficulty (estimated)").assertIsDisplayed()
            capture(difficulty.lowercase())
            compose.onNodeWithContentDescription("Back").performClick()
            previous = difficulty
        }
        compose.activityRule.scenario.recreate()
        waitForBrowse("Hard")
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-input"))
        compose.onNodeWithTag("ingredient-input").performTextReplacement("salt")
        compose.onNodeWithTag("add-ingredient").performClick()
        compose.hideKeyboard()
        compose.scrollToNode("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        val ingredients = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java]
        compose.waitUntil(30_000) { ingredients.state.value.let { it.results != null && !it.loading && it.pendingCount == 0 } }
        assertTrue(ingredients.state.value.results!!.isNotEmpty())
        assertTrue(ingredients.state.value.results!!.all { it.recipe.support.estimatedDifficulty?.label == "Hard" })
    }

    private fun capture(page: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        android.os.SystemClock.sleep(500)
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        val label = InstrumentationRegistry.getArguments().getString("layoutLabel") ?: "phone"
        val target = File(instrumentation.targetContext.getExternalFilesDir(null), "difficulty-$label-$page.png")
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
