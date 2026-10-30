package com.group26.aicooking

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.graphics.Bitmap
import java.io.File
import com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.*
import com.group26.aicooking.ui.preferences.*
import com.group26.aicooking.ui.recipe.RecipeViewModel
import com.group26.aicooking.ui.whatcanicook.IngredientsViewModel
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Real Activity/navigation, injected storage and recipes; no network or production database. */
@RunWith(AndroidJUnit4::class)
class PreferencesPersistenceUiTest {
    private val initial = UserPreferences(time = "10–30 min", flavors = setOf("Spicy"),
        diets = setOf("Vegetarian"), cuisines = setOf("Indian"), excludedIngredients = listOf("peanut"))
    private class Store(val memory: InMemoryUserPreferencesRepository) : UserPreferencesRepository by memory {
        val reads = AtomicInteger()
        val writes = AtomicInteger()
        var readGate = CompletableDeferred<Unit>()
        var writeGate: CompletableDeferred<Unit>? = null
        var failRead = false
        var failWrite = false
        override suspend fun get(): UserPreferences {
            reads.incrementAndGet(); readGate.await()
            if (failRead) throw IOException("Scripted read failure")
            return memory.get()
        }
        override suspend fun save(preferences: UserPreferences) {
            writes.incrementAndGet(); writeGate?.await()
            if (failWrite) throw IOException("Scripted write failure")
            memory.save(preferences)
        }
    }
    private class Source : RecipeDataSource {
        val calls = CopyOnWriteArrayList<String>()
        private val recipe = Recipe("persist-ui-1", "Preference tomato", "Vegetarian", "Indian", 20,
            ingredients = listOf(Ingredient("Tomato")), rawInstructions = "Prepare the tomato.\nServe.")
        private fun preview() = RecipePreview(recipe.id, recipe.title, category = recipe.category, cuisine = recipe.cuisine)
        override suspend fun getRecipes(query: String, category: String): List<Recipe> { calls += "default-browse"; return listOf(recipe) }
        override suspend fun listAreas(): List<String> { calls += "areas"; return listOf("Indian", "Italian") }
        override suspend fun findByArea(area: String): List<RecipePreview> { calls += "area:$area"; return listOf(preview()) }
        override suspend fun findByIngredient(ingredient: String): List<RecipePreview> { calls += "ingredient:$ingredient"; return listOf(preview()) }
        override suspend fun getRecipe(id: String): Recipe { calls += "detail:$id"; return recipe }
    }
    private val store = Store(InMemoryUserPreferencesRepository(initial))
    private val source = Source()
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            previous = AppDependencyProvider.current()
            AppDependencyProvider.installForTests(AppDependencies.fixed(source, store))
        }
        override fun after() { AppDependencyProvider.installForTests(previous) }
    }).around(compose)
    private fun preferences() = ViewModelProvider(compose.activity)[PreferencesViewModel::class.java]
    private fun browse() = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
    private fun ingredients() = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java]
    private fun ready() {
        compose.runOnIdle { store.readGate.complete(Unit) }
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("nav-preferences").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }
    private fun select(label: String) {
        compose.scrollToNode("preferences-screen", hasText(label)); compose.onNodeWithText(label).performClick()
    }
    private fun save() {
        compose.scrollToNode("preferences-screen", hasTestTag("preferences-save")); compose.onNodeWithTag("preferences-save").performClick()
    }
    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        android.os.SystemClock.sleep(500)
        val runId = checkNotNull(InstrumentationRegistry.getArguments().getString("runId"))
        require(runId.matches(Regex("[A-Za-z0-9_-]+")))
        val file = File(instrumentation.targetContext.filesDir, "screenshots/$runId/$name.png")
        file.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun loadingAndReadFailureNeverQueryThenRetryUsesRestoredPreferencesFirst() {
        compose.onNodeWithTag("preferences-loading").assertIsDisplayed()
        assertTrue(source.calls.isEmpty())
        compose.runOnIdle { store.failRead = true; store.readGate.complete(Unit) }
        compose.onNodeWithTag("preferences-load-error").assertIsDisplayed()
        capture("preferences-read-error")
        assertTrue(source.calls.isEmpty())
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("preferences-load-error").assertIsDisplayed()
        assertEquals(1, store.reads.get())
        compose.runOnIdle { store.failRead = false; store.readGate = CompletableDeferred() }
        compose.onNodeWithTag("preferences-load-retry").performClick()
        compose.runOnIdle { preferences().onEvent(PreferencesEvent.RetryLoad) }
        compose.onNodeWithTag("preferences-loading").assertIsDisplayed()
        assertTrue(source.calls.isEmpty()); assertEquals(2, store.reads.get())
        ready()
        compose.runOnIdle {
            assertEquals(initial, browse().state.value.savedPreferences)
            assertEquals(initial, ingredients().state.value.savedPreferences)
            assertEquals(initial, preferences().state.value.saved)
            assertEquals("areas", source.calls.first())
            assertTrue("area:Indian" in source.calls)
            assertFalse("default-browse" in source.calls)
        }
    }

    @Test fun saveSurvivesRecreationAndNavigationWithoutApplyingUncommittedChoices() {
        ready(); compose.onNodeWithTag("nav-preferences").performClick()
        select("30–60 min")
        compose.activityRule.scenario.recreate()
        compose.runOnIdle {
            assertEquals(1, store.reads.get()); assertEquals("30–60 min", preferences().state.value.draft.time)
            store.writeGate = CompletableDeferred()
        }
        save()
        compose.onNodeWithTag("preferences-save").assertIsNotEnabled()
        compose.onNodeWithTag("preferences-clear").assertIsNotEnabled()
        capture("preferences-saving")
        compose.scrollToNode("preferences-screen", hasText("Sweet")); compose.onNodeWithText("Sweet").assertIsNotEnabled()
        compose.activityRule.scenario.recreate()
        compose.runOnIdle {
            assertTrue(preferences().state.value.isSaving); assertEquals(1, store.writes.get())
            assertEquals(initial, preferences().state.value.saved)
            assertEquals(initial, browse().state.value.savedPreferences)
        }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle {
            assertEquals(initial, browse().state.value.savedPreferences)
            store.writeGate!!.complete(Unit)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(initial.copy(time = "30–60 min"), browse().state.value.savedPreferences)
            assertEquals(initial.copy(time = "30–60 min"), ingredients().state.value.savedPreferences)
            assertEquals(1, store.writes.get()); assertEquals(1, store.reads.get())
        }
        compose.onNodeWithTag("nav-preferences").performClick()
        compose.scrollToNode("preferences-screen", hasTestTag("preferences-message"))
        compose.onNodeWithText("Preferences saved.").assertIsDisplayed()
    }

    @Test fun failedSaveKeepsIngredientResultsThenRetryInvalidatesOnlyAfterSuccess() {
        ready(); compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.onNodeWithTag("suggestion-tomato").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertNotNull(ingredients().state.value.results); store.failWrite = true }
        compose.onNodeWithTag("nav-preferences").performClick(); select("Over 1 hour"); save()
        compose.scrollToNode("preferences-screen", hasTestTag("preferences-save-error"))
        compose.onNodeWithTag("preferences-save-error").assertIsDisplayed()
        capture("preferences-save-error")
        compose.runOnIdle {
            assertEquals(initial, ingredients().state.value.savedPreferences)
            assertNotNull(ingredients().state.value.results)
            assertEquals("Over 1 hour", preferences().state.value.draft.time)
        }
        compose.activityRule.scenario.recreate()
        compose.runOnIdle { store.failWrite = false }
        save(); compose.waitForIdle()
        compose.runOnIdle {
            assertNull(ingredients().state.value.results)
            assertEquals(listOf("tomato"), ingredients().state.value.ingredients)
            assertEquals(initial.copy(time = "Over 1 hour"), ingredients().state.value.savedPreferences)
            assertEquals(2, store.writes.get())
        }
    }

    @Test fun isolatedPrototypePreferencesNeverWriteTheMainRepository() {
        ready(); compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("settings-more").performClick()
        compose.onNodeWithText("Developer tools").performClick()
        compose.scrollToNode("developer-settings-screen", hasText("Prototype states")); compose.onNodeWithText("Prototype states").performClick()
        compose.scrollToNode("prototype-gallery", hasTestTag("scenario-explanation-normal"))
        compose.onNodeWithTag("scenario-explanation-normal").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("edit-ingredient-preferences"))
        compose.onNodeWithTag("edit-ingredient-preferences").performClick()
        compose.onNodeWithText("Sample only: preferences stay in memory.", substring = true).assertIsDisplayed()
        select("Sweet"); save(); compose.waitForIdle()
        assertEquals(0, store.writes.get())
        compose.runOnIdle { assertEquals(initial, preferences().state.value.saved) }
    }

    @Test fun unchangedChoicesLeaveDirectlyAndUnsavedBackOffersKeepOrDiscard() {
        ready(); compose.onNodeWithTag("nav-preferences").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("nav-preferences").performClick()
        select("Under 10 min"); select(initial.time)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("preferences-exit-dialog").assertDoesNotExist()
        compose.onNodeWithTag("nav-preferences").performClick()
        select("Under 10 min")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("preferences-exit-dialog").assertIsDisplayed()
        compose.onNodeWithTag("preferences-keep-editing").performClick()
        compose.onNodeWithTag("preferences-exit-dialog").assertDoesNotExist()
        compose.onNodeWithText("Under 10 min").assertIsSelected()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("preferences-exit-dialog").assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("preferences-exit-dialog").assertIsDisplayed()
        capture("preferences-unsaved-exit")
        compose.onNodeWithTag("preferences-discard-exit").performClick()
        compose.onNodeWithTag("nav-preferences").performClick()
        compose.scrollToNode("preferences-screen", hasText(initial.time))
        compose.onNodeWithText(initial.time).assertIsSelected()
        compose.runOnIdle {
            assertFalse(preferences().state.value.hasChanges)
            assertEquals(initial, preferences().state.value.saved)
            assertEquals(initial, browse().state.value.savedPreferences)
            assertEquals(0, store.writes.get())
        }
    }

    @Test fun saveAndLeaveKeepsFailedDraftAndOnlyLeavesAfterSuccessfulWrite() {
        ready(); compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.onNodeWithTag("nav-preferences").performClick()
        select("Over 1 hour")
        compose.runOnIdle { store.failWrite = true }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("preferences-save-exit").performClick()
        compose.onNodeWithTag("preferences-exit-error").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals("Over 1 hour", preferences().state.value.draft.time)
            assertEquals(initial, ingredients().state.value.savedPreferences)
            store.failWrite = false
            store.writeGate = CompletableDeferred()
        }
        compose.onNodeWithTag("preferences-save-exit").performClick()
        compose.onNodeWithTag("preferences-save-exit").assertIsNotEnabled()
        compose.onNodeWithTag("preferences-discard-exit").assertIsNotEnabled()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("preferences-exit-dialog").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(initial, preferences().state.value.saved)
            assertEquals(2, store.writes.get())
            store.writeGate!!.complete(Unit)
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("nav-preferences").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("ingredients-screen").assertIsDisplayed()
        compose.onNodeWithTag("preferences-exit-dialog").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(initial.copy(time = "Over 1 hour"), preferences().state.value.saved)
            assertEquals(initial.copy(time = "Over 1 hour"), ingredients().state.value.savedPreferences)
            assertFalse(preferences().state.value.hasChanges)
            assertEquals(2, store.writes.get())
        }
    }
}
