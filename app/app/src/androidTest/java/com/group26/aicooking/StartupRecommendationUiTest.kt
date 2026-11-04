package com.group26.aicooking

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository
import com.group26.aicooking.data.demo.InMemoryFavoriteRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.repository.UserPreferencesRepository
import com.group26.aicooking.domain.repository.FavoriteRepository
import com.group26.aicooking.ui.recipe.RecipeViewModel
import java.io.File
import java.io.IOException
import java.time.LocalTime
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

internal fun startupTestRecipes() = listOf(
    Recipe("startup-breakfast", "Breakfast pancake suggestion", "Dessert", "British", 15,
        ingredients = listOf(Ingredient("Egg", "1")), tags = listOf(" Breakfast ", "Desert"),
        rawInstructions = "Mix the egg.\nCook and serve.", imageUrl = "file:///startup-test-missing-image.png"),
    Recipe("startup-soup", "Tomato soup suggestion", "Vegetarian", "Italian",
        ingredients = listOf(Ingredient("Tomato", "2")), rawInstructions = "Chop the tomatoes.\nCook and serve.",
        support = RecipeSupport(estimatedTime = "10–30 min")),
)

internal class StartupTestSource : RecipeDataSource {
    val recipes = startupTestRecipes()
    val calls = AtomicInteger()
    var previewsOnly = false
    var failDetails = false
    var detailCalls = 0
    override suspend fun getRecipes(query: String, category: String): List<Recipe> {
        calls.incrementAndGet()
        return recipes.filter { it.title.contains(query, true) && (category == "All" || it.category == category) }
            .map { if (previewsOnly) it.copy(ingredients = emptyList(), rawInstructions = null) else it }
    }
    override suspend fun getRecipe(id: String): Recipe? {
        detailCalls++
        if (failDetails) throw IOException("Offline")
        return recipes.find { it.id == id }
    }
    override suspend fun getCategories() = recipes.map { it.category }
    override suspend fun listAreas() = listOf("British", "Italian")
    override suspend fun findByArea(area: String) = recipes.filter { it.cuisine == area }.map {
        RecipePreview(it.id, it.title, category = it.category, cuisine = it.cuisine)
    }
}

class StartupRecommendationUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var previous: AppDependencies
    private var scenario: ActivityScenario<MainActivity>? = null
    private val source = StartupTestSource()
    private val clock = AtomicReference(LocalTime.of(8, 0))
    private val clockReads = AtomicInteger()

    @Before fun setup() { previous = AppDependencyProvider.current() }
    @After fun cleanup() {
        scenario?.close()
        AppDependencyProvider.installForTests(previous)
    }

    private fun launch(preferences: UserPreferencesRepository = InMemoryUserPreferencesRepository(),
        favorites: FavoriteRepository = InMemoryFavoriteRepository()) {
        AppDependencyProvider.installForTests(AppDependencies.fixed(source, preferences,
            favorites = favorites, startupRecommendationEnabled = true,
            localTimeProvider = { clockReads.incrementAndGet(); clock.get() }))
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }
    private fun suggested(id: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("startup-recommendation").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("startup-recommendation-title").assertTextEquals(source.recipes.single { it.id == id }.title)
        val title = compose.onNodeWithTag("startup-recommendation-title").getUnclippedBoundsInRoot()
        val content = compose.onNodeWithTag("startup-recommendation-content").getUnclippedBoundsInRoot()
        assertTrue("The recipe name must be visible without scrolling", title.top >= content.top && title.bottom <= content.bottom)
        compose.onNodeWithTag("startup-recommendation-close").assertIsDisplayed()
        compose.onNodeWithTag("startup-recommendation-open").assertIsDisplayed()
    }
    private fun closed() {
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("startup-recommendation").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("startup-recommendation").assertDoesNotExist()
    }
    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation()
            .uiAutomation.executeShellCommand(command)).use { it.readBytes() }
    }
    private fun capture(label: String) {
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        android.os.SystemClock.sleep(500)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        val layout = InstrumentationRegistry.getArguments().getString("layoutLabel") ?: "phone"
        File(instrumentation.targetContext.getExternalFilesDir(null), "startup-$layout-$label.png")
            .outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private val suggestionHeart = hasTestTag("favorite-startup-breakfast") and
        hasAnyAncestor(hasTestTag("startup-recommendation"))

    @Test fun recommendationHeartSavesRemovesAndUndoesWithoutLeavingTheSuggestion() {
        val favorites = InMemoryFavoriteRepository()
        launch(favorites = favorites)
        suggested("startup-breakfast")
        compose.onNode(suggestionHeart).assertIsDisplayed().assertIsOff()
            .assertContentDescriptionEquals("Save Breakfast pancake suggestion").performClick()
        compose.waitUntil(5_000) { runBlocking { favorites.getById("startup-breakfast") } != null }
        compose.onNode(suggestionHeart).assertIsOn()
        val original = runBlocking { favorites.getById("startup-breakfast")!! }
        assertEquals(source.recipes.first().rawInstructions, original.source!!.rawText)
        assertEquals(2, original.recipe.steps.size)
        compose.onNodeWithTag("recipe-detail-screen").assertDoesNotExist()
        capture("favorite-saved")
        scenario!!.recreate()
        suggested("startup-breakfast")
        compose.onNode(suggestionHeart).assertIsOn().performClick()
        compose.onNodeWithText("Removed from saved recipes").assertIsDisplayed()
        compose.onNode(suggestionHeart).assertIsOff()
        compose.onNodeWithText("Undo").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { runBlocking { favorites.getById("startup-breakfast") } != null }
        assertEquals(original, runBlocking { favorites.getById("startup-breakfast") })
        compose.onNodeWithTag("startup-recommendation-close").performClick()
        closed()
        compose.scrollToNode("recipes-screen", hasTestTag("favorite-startup-breakfast"))
        compose.onNodeWithTag("favorite-startup-breakfast").assertIsOn()
        capture("browse-favorite")
        compose.onNodeWithTag("nav-saved").performClick()
        compose.onNodeWithTag("favorite-startup-breakfast").assertIsOn().performClick()
        compose.onNodeWithTag("nav-recipes").performClick()
        compose.scrollToNode("recipes-screen", hasTestTag("favorite-startup-breakfast"))
        compose.onNodeWithTag("favorite-startup-breakfast").assertIsOff()
    }

    @Test fun recommendationWithOnlySummaryCanRetryLoadingBeforeSavingCompleteRecipe() {
        source.previewsOnly = true
        source.failDetails = true
        val favorites = InMemoryFavoriteRepository()
        launch(favorites = favorites)
        suggested("startup-breakfast")
        compose.onNode(suggestionHeart).performClick()
        compose.onNodeWithText("Could not save recipe").assertIsDisplayed()
        compose.onNode(suggestionHeart).assertIsOff().assertIsEnabled()
        assertNull(runBlocking { favorites.getById("startup-breakfast") })
        capture("favorite-retry")
        compose.runOnIdle { source.failDetails = false }
        compose.onNodeWithText("Retry").assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { runBlocking { favorites.getById("startup-breakfast") } != null }
        compose.onNode(suggestionHeart).assertIsOn()
        assertEquals(2, source.detailCalls)
        val saved = runBlocking { favorites.getById("startup-breakfast")!! }
        assertEquals(source.recipes.first().ingredients, saved.recipe.ingredients)
        assertEquals(source.recipes.first().rawInstructions, saved.source!!.rawText)
        compose.onNodeWithTag("startup-recommendation-open").performClick()
        closed()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("start-cooking").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("favorite-startup-breakfast").assertIsOn()
    }

    @Test fun morningIgnoresConflictingPreferencesAndOpensTheExistingRecipeFlow() {
        launch(InMemoryUserPreferencesRepository(UserPreferences(cuisines = setOf("Italian"))))
        suggested("startup-breakfast")
        compose.onNodeWithText("Breakfast suggestion").assertIsDisplayed()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("recipe-image-startup-breakfast") and
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Image unavailable")).fetchSemanticsNodes().isNotEmpty() }
        capture("breakfast")
        compose.onNodeWithTag("startup-recommendation-open").performClick()
        closed()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("start-cooking").fetchSemanticsNodes().isNotEmpty() }
        scenario!!.onActivity {
            assertEquals("startup-breakfast", ViewModelProvider(it)[RecipeViewModel::class.java].detail.value.recipeId)
        }
        compose.onNodeWithTag("favorite-startup-breakfast").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag("favorite-startup-breakfast") and
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
            .fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("confirm-review").performClick()
        compose.onNodeWithTag("complete-step").assertIsDisplayed()
        shell("input keyevent 4")
        closed()
    }

    @Test fun otherTimesShowNonBreakfastAndDismissalSurvivesRecreationAndBackgrounding() {
        clock.set(LocalTime.NOON); launch()
        suggested("startup-soup")
        compose.onNodeWithText("Recipe suggestion").assertIsDisplayed()
        compose.onNodeWithTag("startup-recommendation-content").performScrollToNode(hasTestTag("startup-recommendation-time"))
        compose.onNodeWithTag("startup-recommendation-time").assertTextEquals("Estimated: 10–30 min")
        capture("nonbreakfast")
        compose.onNodeWithTag("startup-recommendation-close").performClick()
        scenario!!.recreate()
        scenario!!.moveToState(Lifecycle.State.CREATED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        closed()
        compose.onNodeWithTag("nav-saved").performClick()
        compose.onNodeWithTag("nav-recipes").performClick()
        closed()
        assertEquals(1, clockReads.get())
    }

    @Test fun anOpenRecommendationKeepsItsRecipeAcrossRotationAndTimeChanges() {
        launch(); suggested("startup-breakfast")
        clock.set(LocalTime.of(10, 5))
        scenario!!.recreate()
        suggested("startup-breakfast")
        assertEquals(1, clockReads.get())
        shell("input keyevent 4")
        closed()
        scenario!!.recreate(); closed()
    }

    @Test fun afternoonAndOvernightLaunchesShowDessertAndKeepTheFrozenPeriod() {
        for (time in listOf(LocalTime.of(15, 0), LocalTime.of(16, 59), LocalTime.of(21, 0),
                LocalTime.MIDNIGHT, LocalTime.of(5, 59))) {
            clock.set(time)
            launch(); suggested("startup-breakfast")
            compose.onNodeWithText("Dessert suggestion").assertIsDisplayed()
            clock.set(LocalTime.of(17, 0))
            scenario!!.recreate()
            suggested("startup-breakfast")
            compose.onNodeWithText("Dessert suggestion").assertIsDisplayed()
            if (time == LocalTime.of(15, 0)) capture("dessert")
            compose.onNodeWithTag("startup-recommendation-close").performClick()
            closed()
            scenario!!.close(); scenario = null
        }
        assertEquals(5, clockReads.get())
    }

    @Test fun tappingOutsideDismissesAndEndingTheTaskCreatesANewLaunchSession() {
        launch(); suggested("startup-breakfast")
        // Stay inside the app window: the status bar is handled by Android, not the dialog.
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        shell("input tap ${metrics.widthPixels / 2} ${metrics.heightPixels - (32 * metrics.density).toInt()}")
        closed()
        scenario!!.close(); scenario = null
        clock.set(LocalTime.of(10, 0))
        launch(); suggested("startup-soup")
        assertEquals(2, clockReads.get())
    }

    @Test fun preferenceLoadingAndRetryGateRecommendationWithoutChangingTheLaunchTime() {
        val memory = InMemoryUserPreferencesRepository()
        val gate = CompletableDeferred<Unit>()
        var failed = true
        val store = object : UserPreferencesRepository by memory {
            override suspend fun get(): UserPreferences {
                gate.await()
                if (failed) throw IOException("Storage unavailable")
                return memory.get()
            }
        }
        launch(store)
        compose.onNodeWithTag("preferences-loading").assertExists()
        assertEquals(0, source.calls.get())
        compose.onNodeWithTag("startup-recommendation").assertDoesNotExist()
        clock.set(LocalTime.of(10, 1))
        gate.complete(Unit)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("preferences-load-retry").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, source.calls.get())
        failed = false
        compose.onNodeWithTag("preferences-load-retry").performClick()
        suggested("startup-breakfast")
        assertEquals(1, clockReads.get())
    }

    /** Invoke the two phases in separate instrumentations with adb force-stop between them. */
    @Test fun aForceStoppedProcessGetsANewRecommendation() {
        val phase = InstrumentationRegistry.getArguments().getString("startupProbePhase")
        assumeTrue(phase == "first" || phase == "reopen")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val processFile = File(context.filesDir, "startup-test-process.txt")
        clock.set(if (phase == "first") LocalTime.of(8, 0) else LocalTime.NOON)
        launch()
        suggested(if (phase == "first") "startup-breakfast" else "startup-soup")
        val pid = android.os.Process.myPid()
        if (phase == "first") {
            compose.onNodeWithTag("startup-recommendation-close").performClick()
            closed()
            processFile.writeText(pid.toString())
            println("STARTUP_PROCESS_FIRST pid=$pid dismissed=true")
        } else {
            val previousPid = processFile.readText().toInt()
            assertNotEquals(previousPid, pid)
            capture("process-reopened")
            println("STARTUP_PROCESS_REOPEN previousPid=$previousPid pid=$pid recipe=startup-soup")
        }
    }
}
