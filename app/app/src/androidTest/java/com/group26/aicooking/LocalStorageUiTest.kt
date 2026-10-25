package com.group26.aicooking

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.FixedAiGatewayClient
import com.group26.aicooking.ai.GatewaySettings
import com.group26.aicooking.camera.FixedCameraCaptureController
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.data.local.CookingDatabase
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.voice.FixedVoiceController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

/** Uses a real disk-backed Room database and fixed recipe/device inputs, never a live service. */
class LocalStorageUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun scroll(screen: String, matcher: SemanticsMatcher) {
        compose.onNodeWithTag(screen).performScrollToNode(matcher)
    }
    private fun screenshot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val folder = File(instrumentation.targetContext.getExternalFilesDir(null), "room-verification").apply { mkdirs() }
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    @Test fun preferencesAndEditedFavoriteSurviveAppReopenAndWorkOffline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "storage-ui-${UUID.randomUUID()}.db"
        fun openDb() = Room.databaseBuilder(context, CookingDatabase::class.java, name).build()
        var db = openDb()
        var offline = false
        var detailRequests = 0
        val recipeSource = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String) =
                if (offline) error("Offline fixture") else DemoRecipeDataSource.recipes
            override suspend fun getRecipe(id: String) = DemoRecipeDataSource.recipes.firstOrNull { it.id == id }.also {
                detailRequests++
                check(!offline) { "No online detail may be requested while opening Saved" }
            }
        }
        val dependencies = AppDependencies(FixedAiGatewayClient(), GatewaySettings(), false,
            { FixedVoiceController() }, { FixedCameraCaptureController() }, recipeSource, { db })
        AppDependencyProvider.installForTests(dependencies)
        var activity: ActivityScenario<MainActivity>? = null
        try {
            activity = ActivityScenario.launch(MainActivity::class.java)
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("recipe-card-demo-tomato-soup").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("nav-preferences").performClick()
            scroll("preferences-screen", hasText("10–30 min"))
            compose.onNodeWithText("10–30 min").performClick()
            scroll("preferences-screen", hasText("Spicy"))
            compose.onNodeWithText("Spicy").performClick()
            scroll("preferences-screen", hasText("Save preferences"))
            compose.onNodeWithText("Save preferences").performClick()
            compose.waitUntil(10_000) { runBlocking { db.localData().preferences()?.flavors == setOf("Spicy") } }
            compose.waitForIdle()
            scroll("preferences-screen", hasText("Preferences saved on this device."))
            compose.onNodeWithText("Preferences saved on this device.").assertIsDisplayed()
            screenshot("01-preferences-saved")
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithTag("recipe-card-demo-tomato-soup").performScrollTo().performClick()
            scroll("recipe-detail-screen", hasTestTag("save-recipe"))
            compose.onNodeWithTag("save-recipe").performClick()
            compose.waitUntil(10_000) { runBlocking { db.localData().savedRecipes().first().size == 1 } }
            compose.onNodeWithTag("start-cooking").performClick()
            // Use the same review controls a user edits, then explicitly save the accepted copy.
            scroll("review-screen", hasTestTag("edit-soup-1"))
            compose.onNodeWithTag("edit-soup-1").performClick()
            compose.onNodeWithTag("instruction-soup-1").performTextReplacement("My saved soup instruction")
            compose.onNodeWithTag("confirm-review").performClick()
            scroll("cooking-screen", hasTestTag("save-recipe"))
            compose.onNodeWithTag("save-recipe").performClick()
            compose.waitUntil(10_000) { runBlocking { db.localData().savedRecipes().first().single().snapshot.contains("My saved soup instruction") } }
            val requestsBefore = detailRequests
            activity.close(); activity = null
            db.close(); db = openDb(); offline = true
            activity = ActivityScenario.launch(MainActivity::class.java)
            compose.onNodeWithTag("nav-preferences").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("10–30 min").fetchSemanticsNodes().isNotEmpty() }
            scroll("preferences-screen", hasText("10–30 min"))
            compose.onNodeWithText("10–30 min").assertIsSelected()
            scroll("preferences-screen", hasText("Spicy"))
            compose.onNodeWithText("Spicy").assertIsOn()
            // Reset is a draft until the user saves it.
            scroll("preferences-screen", hasText("Clear selections"))
            compose.onNodeWithText("Clear selections").performClick()
            compose.onNodeWithText("Save preferences").performClick()
            compose.waitUntil(10_000) { runBlocking { db.localData().preferences()?.flavors?.isEmpty() == true } }
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithTag("nav-saved").performClick()
            compose.onNodeWithTag("recipe-card-demo-tomato-soup").assertExists()
            screenshot("02-saved-offline")
            compose.onNodeWithTag("recipe-card-demo-tomato-soup").performClick()
            compose.onNodeWithTag("start-cooking").performClick()
            compose.onNodeWithText("My saved soup instruction").assertExists()
            compose.onNodeWithTag("confirm-review").performClick()
            compose.onNodeWithTag("step-instruction").assertTextEquals("My saved soup instruction")
            screenshot("03-saved-edits-restored")
            scroll("cooking-screen", hasTestTag("unsave-recipe"))
            compose.onNodeWithTag("unsave-recipe").performClick()
            compose.onNodeWithText("Remove", useUnmergedTree = true).performClick()
            compose.waitUntil(10_000) { runBlocking { db.localData().savedRecipes().first().isEmpty() } }
            scroll("cooking-screen", hasTestTag("step-instruction"))
            compose.onNodeWithTag("step-instruction").assertTextEquals("My saved soup instruction")
            assertEquals(requestsBefore, detailRequests)
        } finally {
            activity?.close(); db.close(); context.deleteDatabase(name)
            AppDependencyProvider.installForTests(AppDependencies.fixed())
        }
    }
}
