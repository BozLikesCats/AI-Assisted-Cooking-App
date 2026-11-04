package com.group26.aicooking

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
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
    private var first = favoriteUiRecipe().copy(title = "Tomato soup", support = RecipeSupport(
        estimatedTime = "10–30 min", estimatedDifficulty = RecipeDifficulty.EASY,
        flavors = mapOf("Salty" to RecipeFactSource("https://example.com/soup", "2026-11-03", estimated = true))))
    private var second = first.copy(id = "themealdb-90002", title = "Pepper salad", cuisine = "Greek",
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
            first = first.copy(imageUrl = imageFixture("wide", 400, 200))
            second = second.copy(imageUrl = imageFixture("tall", 200, 400))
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
        compose.scrollToNode(list, hasTestTag("recipe-card-$id"))
        compose.onNodeWithTag("recipe-card-title-$id", useUnmergedTree = true)
            .performScrollTo().performTouchInput { click() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("recipe-preview-$id").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("recipe-detail-screen").assertDoesNotExist()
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

    @Test fun cardTextOpensInformationAndRequiresConfirmationToViewRecipe() {
        ready()
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-image-button-${first.id}"))
        compose.onNodeWithTag("recipe-image-button-${first.id}").performMouseInput { moveTo(center) }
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
        assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation
            .performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("recipe-preview-${second.id}").fetchSemanticsNodes().isEmpty() }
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
        openImage(first.id, "ingredients-screen")
        assertEquals(calls, source.calls)
        closeImage()
        openPreview(first.id, "ingredients-screen")
        assertIngredients("Tomato")
        assertEquals(calls, source.calls)
        capture("ingredients")
        closePreview()
        val saved = first.copy(title = "Saved original soup", ingredients = listOf(Ingredient("Original tomato", "2")))
        runBlocking { favorites.save(saved, null) }
        compose.onNodeWithTag("nav-saved").performClick()
        openImage(first.id, "saved-screen")
        assertEquals(calls, source.calls)
        closeImage()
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

    @Test fun recreationClearsDialogsAndCardTextStillRequiresConfirmation() {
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
        openImage(second.id, "saved-screen")
        compose.onNodeWithTag("recipe-image-zoom-in").performClick()
        compose.activityRule.scenario.recreate()
        ready()
        compose.onNodeWithTag("recipe-image-viewer-${second.id}").assertDoesNotExist()
        openPreview(second.id, "saved-screen")
        assertIngredients("Pepper")
        compose.onNodeWithTag("recipe-preview-open").performTouchInput { click() }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("recipe-detail-screen").fetchSemanticsNodes().isNotEmpty() }
        preview(second.id).assertDoesNotExist()
    }

    private fun openImage(id: String, list: String = "recipes-screen") {
        compose.scrollToNode(list, hasTestTag("recipe-image-button-$id"))
        compose.onNodeWithTag("recipe-image-button-$id")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performTouchInput { click() }
        compose.onNodeWithTag("recipe-image-viewer-$id").assertIsDisplayed()
        preview(id).assertDoesNotExist()
        compose.onNodeWithTag("recipe-detail-screen").assertDoesNotExist()
    }

    private fun closeImage() { compose.onNodeWithTag("recipe-image-close").performTouchInput { click() } }
    private fun zoomPercent(): Int = compose.onNodeWithTag("recipe-image-viewport").fetchSemanticsNode()
        .config[SemanticsProperties.StateDescription].removeSuffix("%").toInt()

    @Test fun imageFitsScreenAndSupportsPinchPanZoomControlsAndReset() {
        ready()
        openImage(first.id)
        assertEquals(0, source.calls)
        assertNull(ViewModelProvider(compose.activity)[RecipeViewModel::class.java].detail.value.recipeId)
        assertFittedImage(first.id, 2f)
        capture("image-fit")
        compose.onNodeWithTag("recipe-image-zoom-out").assertIsNotEnabled().assertContentDescriptionEquals("Zoom out")
        compose.onNodeWithTag("recipe-image-zoom-in").assertContentDescriptionEquals("Zoom in").performTouchInput { click() }
        assertEquals(150, zoomPercent())
        compose.onNodeWithTag("recipe-image-zoom-out").performTouchInput { click() }
        assertEquals(100, zoomPercent())
        val viewport = compose.onNodeWithTag("recipe-image-viewport")
        viewport.performTouchInput {
            pinch(center - Offset(width * .1f, 0f), center - Offset(width * .3f, 0f),
                center + Offset(width * .1f, 0f), center + Offset(width * .3f, 0f))
        }
        val zoomed = zoomPercent()
        assertTrue("Pinching out zooms in", zoomed > 200)
        val before = viewport.captureToImage().toPixelMap()
        val beforeCenter = before[before.width / 2, before.height / 2]
        viewport.performTouchInput { swipe(center, center + Offset(width * .3f, 0f)) }
        val after = viewport.captureToImage().toPixelMap()
        assertNotEquals("Dragging moves the zoomed image", beforeCenter, after[after.width / 2, after.height / 2])
        capture("image-zoomed")
        viewport.performTouchInput {
            pinch(center - Offset(width * .3f, 0f), center - Offset(width * .1f, 0f),
                center + Offset(width * .3f, 0f), center + Offset(width * .1f, 0f))
        }
        assertTrue("Pinching in zooms out", zoomPercent() < zoomed)
        compose.onNodeWithTag("recipe-image-fit").performTouchInput { click() }
        assertFittedImage(first.id, 2f)
        repeat(5) { compose.onNodeWithTag("recipe-image-zoom-in").performClick() }
        assertEquals(500, zoomPercent())
        compose.onNodeWithTag("recipe-image-zoom-in").assertIsNotEnabled()
        compose.onNodeWithTag("recipe-image-fit").performClick()
        viewport.performTouchInput { doubleClick(center) }
        assertEquals(200, zoomPercent())
        viewport.performTouchInput { doubleClick(center) }
        assertEquals(100, zoomPercent())
        closeImage()
        compose.onNodeWithTag("recipe-image-viewer-${first.id}").assertDoesNotExist()
        openImage(second.id)
        assertFittedImage(second.id, .5f)
        capture("image-tall")
        assertTrue(InstrumentationRegistry.getInstrumentation().uiAutomation
            .performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("recipe-image-viewer-${second.id}").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("recipe-image-viewer-${second.id}").assertDoesNotExist()
        openImage(first.id)
        assertEquals(100, zoomPercent())
        closeImage()
        assertEquals(0, source.calls)
    }

    @Test fun missingImageStillHasWorkingCloseAndDoesNotNavigate() {
        second = second.copy(imageUrl = null)
        runBlocking { favorites.save(second, null) }
        ready()
        compose.onNodeWithTag("nav-saved").performClick()
        openImage(second.id, "saved-screen")
        compose.onNodeWithTag("recipe-image-close").assertIsDisplayed()
        closeImage()
        compose.onNodeWithTag("recipe-card-${second.id}").assertIsDisplayed()
        assertEquals(0, source.calls)
    }

    private fun assertFittedImage(id: String, aspect: Float) {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasTestTag("recipe-image-$id") and
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Image loaded"), useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(100, zoomPercent())
        val pixels = compose.onNodeWithTag("recipe-image-viewport").captureToImage().toPixelMap()
        val width = minOf(pixels.width.toFloat(), pixels.height * aspect)
        val height = width / aspect
        // All four coloured corners of the non-square fixture must remain visible, without cropping.
        listOf(Triple(.05f, .05f, Color.RED), Triple(.95f, .05f, Color.GREEN),
            Triple(.05f, .95f, Color.BLUE), Triple(.95f, .95f, Color.YELLOW)).forEach { (x, y, color) ->
            val actual = pixels[((pixels.width - width) / 2 + width * x).toInt(),
                ((pixels.height - height) / 2 + height * y).toInt()]
            assertEquals(androidx.compose.ui.graphics.Color(color), actual)
        }
    }

    private fun imageFixture(name: String, width: Int, height: Int): String {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height) { i ->
            val x = i % width; val y = i / width
            when {
                x < width / 10 && y < height / 10 -> Color.RED
                x >= width * 9 / 10 && y < height / 10 -> Color.GREEN
                x < width / 10 && y >= height * 9 / 10 -> Color.BLUE
                x >= width * 9 / 10 && y >= height * 9 / 10 -> Color.YELLOW
                else -> Color.rgb(80 + x * 150 / width, 60 + y * 150 / height, 100)
            }
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "preview-$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file.toURI().toString()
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
