package com.group26.aicooking

import android.graphics.Bitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.demo.InMemoryFavoriteRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.recipe.RecipeViewModel
import com.group26.aicooking.ui.whatcanicook.IngredientsViewModel
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class RecipePreviewUiTest {
    private val first = favoriteUiRecipe().copy(title = "Tomato soup", support = RecipeSupport(
        estimatedTime = "10–30 min", estimatedDifficulty = RecipeDifficulty.EASY,
        flavors = mapOf("Salty" to RecipeFactSource("https://example.com/soup", "2026-11-03", estimated = true))))
    private val second = first.copy(id = "themealdb-90002", title = "Pepper salad", cuisine = "Greek",
        ingredients = listOf(Ingredient("Pepper", "1")), support = first.support.copy(estimatedDifficulty = RecipeDifficulty.BEGINNER))
    private val source = object : RecipeDataSource {
        var calls = 0
        var gate: CompletableDeferred<Unit>? = null
        var failed = false
        override suspend fun getRecipes(query: String, category: String) = listOf(first, second)
            .map { it.copy(ingredients = emptyList(), rawInstructions = null) }
        override suspend fun getRecipe(id: String): Recipe? {
            calls++
            // Deliberately ignore cancellation to exercise stale-response protection.
            if (id == first.id) gate?.let { withContext(NonCancellable) { it.await() } }
            if (failed) throw IOException("Preview lookup failed")
            return listOf(first, second).find { it.id == id }
        }
        override suspend fun findByIngredient(ingredient: String) = listOf(first, second).map {
            RecipePreview(it.id, it.title, category = it.category, cuisine = it.cuisine)
        }
    }
    private val favorites = InMemoryFavoriteRepository()
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            previous = AppDependencyProvider.current()
            AppDependencyProvider.installForTests(AppDependencies.fixed(source, favorites = favorites))
        }
        override fun after() {
            source.gate?.complete(Unit)
            AppDependencyProvider.installForTests(previous)
        }
    }).around(compose)

    private fun ready() {
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("nav-saved").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }
    private fun preview(id: String) = compose.onNodeWithTag("recipe-preview-$id")
    private fun openPreview(id: String, list: String = "recipes-screen") {
        compose.scrollToNode(list, hasTestTag("recipe-preview-image-$id"))
        compose.onNodeWithTag("recipe-preview-image-$id")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performTouchInput { click() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("recipe-preview-$id").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun closePreview() {
        compose.onNodeWithTag("recipe-preview-close").assertIsDisplayed().performTouchInput { click() }
        preview(first.id).assertDoesNotExist()
        preview(second.id).assertDoesNotExist()
    }
    private fun assertIngredients(value: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("detail-main-ingredients").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("detail-main-ingredients").assertTextEquals(value)
    }

    @Test fun imageTapOpensInformationAndSupportsCloseBackAndViewRecipe() {
        ready()
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-preview-image-${first.id}"))
        compose.onNodeWithTag("recipe-preview-image-${first.id}").performMouseInput { moveTo(center) }
        preview(first.id).assertDoesNotExist()
        compose.onRoot().performMouseInput { exit() }
        openPreview(first.id)
        assertIngredients("Tomato")
        compose.onNodeWithTag("detail-time").assertTextEquals("10–30 min")
        compose.onNodeWithTag("detail-cuisine").assertTextEquals("Italian")
        compose.onNodeWithTag("detail-difficulty").assertTextEquals("Easy")
        compose.onNodeWithTag("detail-flavor-Salty").assertExists()
        compose.onNodeWithTag("recipe-detail-screen").assertDoesNotExist()
        assertNull(ViewModelProvider(compose.activity)[RecipeViewModel::class.java].detail.value.recipeId)
        capture("first")
        val scroll = compose.onNodeWithTag("recipe-preview-content").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
        if (scroll.maxValue() > 0) {
            compose.onNodeWithTag("recipe-preview-content").performTouchInput { swipeUp() }
            compose.waitForIdle()
            assertTrue("Touch swipes scroll the preview", scroll.value() > 0)
            compose.onNodeWithTag("detail-main-ingredients").performScrollTo().assertIsDisplayed()
            capture("scrolled")
        }
        closePreview()
        openPreview(second.id)
        assertIngredients("Pepper")
        preview(first.id).assertDoesNotExist()
        compose.onNodeWithTag("detail-cuisine").assertTextEquals("Greek")
        compose.onNodeWithTag("detail-difficulty").assertTextEquals("Beginner")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        preview(second.id).assertDoesNotExist()
        openPreview(first.id)
        assertIngredients("Tomato")
        compose.onNodeWithTag("recipe-preview-open").assertIsDisplayed().performTouchInput { click() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("recipe-detail-screen").fetchSemanticsNodes().isNotEmpty() }
        preview(first.id).assertDoesNotExist()
    }

    @Test fun closedSlowPreviewCannotReplaceNewRecipeAndFailuresCanRetry() {
        ready()
        val gate = CompletableDeferred<Unit>()
        compose.runOnIdle { source.gate = gate }
        openPreview(first.id)
        compose.onNodeWithText("Loading recipe…").assertExists()
        compose.onNodeWithTag("recipe-preview-open").assertIsNotEnabled()
        closePreview()
        openPreview(second.id)
        assertIngredients("Pepper")
        compose.runOnIdle { gate.complete(Unit); source.gate = null }
        compose.waitForIdle()
        assertIngredients("Pepper")
        preview(first.id).assertDoesNotExist()
        closePreview()
        compose.runOnIdle { source.failed = true }
        openPreview(second.id)
        compose.onNodeWithText("Preview unavailable").assertExists()
        compose.onNodeWithTag("detail-main-ingredients").assertDoesNotExist()
        compose.runOnIdle { source.failed = false }
        compose.onNodeWithText("Try again").performTouchInput { click() }
        assertIngredients("Pepper")
        closePreview()
    }

    @Test fun ingredientsAndSavedPreviewUseTheirOwnSnapshotsWithoutDetailRequests() {
        ready()
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.toggleIngredientSuggestion("tomato")
        compose.scrollToNode("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        val ingredients = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java]
        compose.waitUntil(10_000) { !ingredients.state.value.loading && ingredients.state.value.results != null }
        val calls = source.calls
        compose.runOnIdle { source.failed = true }
        openPreview(first.id, "ingredients-screen")
        assertIngredients("Tomato")
        assertEquals(calls, source.calls)
        capture("ingredients")
        closePreview()
        val saved = first.copy(title = "Saved original soup", ingredients = listOf(Ingredient("Original tomato", "2")))
        runBlocking { favorites.save(saved, null) }
        compose.onNodeWithTag("nav-saved").performClick()
        openPreview(first.id, "saved-screen")
        assertIngredients("Original tomato")
        assertEquals(calls, source.calls)
        capture("saved")
        closePreview()
        compose.onNodeWithTag("favorite-${first.id}").performTouchInput { click() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("No saved recipes yet").fetchSemanticsNodes().isNotEmpty() }
        preview(first.id).assertDoesNotExist()
        assertEquals(calls, source.calls)
    }

    @Test fun recreationClearsPreviewAndTappingCardTextStillOpensDetails() {
        ready()
        runBlocking { favorites.save(first, null); favorites.save(second, null) }
        compose.onNodeWithTag("nav-saved").performClick()
        openPreview(second.id, "saved-screen")
        assertIngredients("Pepper")
        compose.activityRule.scenario.recreate()
        ready()
        preview(first.id).assertDoesNotExist()
        preview(second.id).assertDoesNotExist()
        assertEquals(0, source.calls)
        compose.onNodeWithText(second.title, useUnmergedTree = true).performTouchInput { click() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("recipe-detail-screen").fetchSemanticsNodes().isNotEmpty() }
        preview(second.id).assertDoesNotExist()
    }

    private fun capture(page: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        android.os.SystemClock.sleep(500)
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        val label = InstrumentationRegistry.getArguments().getString("layoutLabel") ?: "phone"
        val target = File(instrumentation.targetContext.getExternalFilesDir(null), "preview-$label-$page.png")
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
