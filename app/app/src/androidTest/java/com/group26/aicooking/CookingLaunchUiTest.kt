package com.group26.aicooking

import android.os.ParcelFileDescriptor
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.account.AccountApp
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.startup.CookingLaunch
import com.group26.aicooking.ui.theme.CookingTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class CookingLaunchUiTest {
    @get:Rule val compose = createComposeRule(effectContext = object : MotionDurationScale {
        override val scaleFactor = 1f
    })

    @Test fun readyRecipesAreRevealedOnlyAfterTheAnimationFinishes() {
        launchRecipes(CompletableDeferred(Unit))

        compose.onNodeWithTag("recipes-screen", useUnmergedTree = true).assert(recipeStatus("Recipes loaded"))
        val tagline = compose.onNodeWithText("A Different Way to Cook").assertIsDisplayed()
        val resting = tagline.captureToImage().toPixelMap()
        val leftHalf = 0 until resting.width / 2
        val rightHalf = resting.width / 2 until resting.width
        val hat = compose.onNodeWithTag("launch-hat")

        compose.mainClock.advanceTimeBy(1_952)
        assertTrue(peakRedIncrease(resting, tagline.captureToImage().toPixelMap(), 0 until resting.width) < 0.02f)
        val settledHat = hat.captureToImage().toPixelMap()
        val hatColumns = 0 until settledHat.width

        compose.mainClock.advanceTimeBy(288)
        val leftHighlight = tagline.captureToImage().toPixelMap()
        assertTrue(peakRedIncrease(resting, leftHighlight, leftHalf) in 0.08f..0.21f)
        assertTrue(peakRedIncrease(resting, leftHighlight, rightHalf) < 0.02f)
        assertTrue(peakRedIncrease(settledHat, hat.captureToImage().toPixelMap(), hatColumns) > 0.10f)

        compose.mainClock.advanceTimeBy(752)
        val rightHighlight = tagline.captureToImage().toPixelMap()
        assertTrue(peakRedIncrease(resting, rightHighlight, leftHalf) < 0.02f)
        assertTrue(peakRedIncrease(resting, rightHighlight, rightHalf) in 0.08f..0.21f)

        compose.mainClock.advanceTimeBy(464)
        compose.onNodeWithTag("launch-animation").assertIsDisplayed()
        assertTrue(peakRedIncrease(resting, tagline.captureToImage().toPixelMap(), 0 until resting.width) < 0.02f)
        assertTrue(peakRedIncrease(settledHat, hat.captureToImage().toPixelMap(), hatColumns) < 0.02f)
        compose.onNodeWithTag("recipes-screen").assertDoesNotExist()
        compose.onNodeWithTag("nav-saved", useUnmergedTree = true).performTouchInput { click() }
        compose.onNodeWithTag("launch-animation").performKeyInput {
            pressKey(Key.Tab)
            pressKey(Key.Enter)
        }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input keyevent KEYCODE_BACK"))
            .use { it.readBytes() }
        compose.onNodeWithTag("launch-animation").assertIsDisplayed()

        compose.mainClock.advanceTimeBy(256)
        compose.onNodeWithTag("launch-animation").assertDoesNotExist()
        compose.onNodeWithTag("recipes-screen").assertIsDisplayed()
        compose.onNodeWithTag("recipes-screen").assert(recipeStatus("Recipes loaded"))
    }

    @Test fun pendingRecipesContinueLoadingAfterTheAnimationFinishes() {
        val ready = CompletableDeferred<Unit>()
        launchRecipes(ready)

        compose.mainClock.advanceTimeBy(2_448)
        compose.onNodeWithTag("launch-animation").assertIsDisplayed()
        compose.onNodeWithTag("recipes-screen", useUnmergedTree = true).assert(recipeStatus("Loading recipes"))

        compose.mainClock.advanceTimeBy(1_264)
        compose.onNodeWithTag("launch-animation").assertDoesNotExist()
        compose.onNodeWithTag("recipes-screen").assert(recipeStatus("Loading recipes"))

        ready.complete(Unit)
        compose.mainClock.autoAdvance = true
        compose.waitUntilAtLeastOneExists(hasTestTag("recipes-screen") and recipeStatus("Recipes loaded"), 5_000)
    }

    private fun launchRecipes(ready: CompletableDeferred<Unit>) {
        val started = CompletableDeferred<Unit>()
        val demo = DemoRecipeDataSource()
        val source = object : RecipeDataSource by demo {
            override suspend fun getRecipes(query: String, category: String) = demo.getRecipes(query, category).also {
                started.complete(Unit)
                ready.await()
            }
        }
        val dependencies = AppDependencies.fixed(recipes = source)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CookingTheme {
                CookingLaunch(playAnimation = true) { launching -> AccountApp(dependencies, launching) }
            }
        }
        compose.mainClock.advanceTimeBy(160)
        compose.waitUntil(5_000) { started.isCompleted }
    }

    private fun peakRedIncrease(resting: PixelMap, highlighted: PixelMap, columns: IntRange): Float {
        var peak = 0f
        for (x in columns) {
            for (y in 0 until resting.height) {
                peak = maxOf(peak, highlighted[x, y].red - resting[x, y].red)
            }
        }
        return peak
    }

    private fun recipeStatus(status: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, status)
}
