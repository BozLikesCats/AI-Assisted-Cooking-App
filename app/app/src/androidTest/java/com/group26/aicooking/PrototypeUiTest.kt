package com.group26.aicooking

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrototypeUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForRecipes() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("loading-state").fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
    }

    private fun scrollTo(screen: String, matcher: SemanticsMatcher) {
        compose.onNodeWithTag(screen).performScrollToNode(matcher)
        compose.waitForIdle()
    }

    private fun hideKeyboard() {
        compose.runOnUiThread {
            compose.activity.getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(compose.activity.window.decorView.windowToken, 0)
            compose.activity.currentFocus?.clearFocus()
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val suffix = InstrumentationRegistry.getArguments().getString("screenshotSuffix", "")
        val file = File(instrumentation.targetContext.filesDir, "screenshots/$name$suffix.png")
        file.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun navigationSearchCookingAndTimerConfirmation() {
        waitForRecipes()
        capture("01-home")
        compose.onNodeWithTag("nav-recipes").performClick()
        compose.onNodeWithTag("recipe-search").performTextInput("tomato")
        hideKeyboard()
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        capture("02-recipes")
        compose.onNodeWithTag("recipe-card-demo-tomato-soup").performClick()
        scrollTo("recipe-detail-screen", hasTestTag("start-cooking"))
        capture("03-recipe-detail")
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        capture("04-cooking")
        scrollTo("cooking-screen", hasText("Explain step"))
        compose.onNodeWithText("Explain step").performClick()
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        scrollTo("cooking-screen", hasTestTag("complete-step"))
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
        scrollTo("cooking-screen", hasTestTag("timer-status"))
        compose.onNodeWithTag("timer-status").assertTextEquals("Waiting for your confirmation")
        scrollTo("cooking-screen", hasText("Confirm timer condition"))
        compose.onNodeWithText("Confirm timer condition").performClick()
        capture("05-timer-confirmation")
        compose.onNodeWithText("Yes, preview timer").performClick()
        scrollTo("cooking-screen", hasText("Preview timer ending"))
        compose.onNodeWithText("Preview timer ending").performClick()
        compose.onNodeWithTag("timer-status").assertTextEquals("Demo complete · step unchanged")
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 2 of 3")
    }

    @Test fun preferencesIngredientsAndErrorRecovery() {
        waitForRecipes()
        compose.onNodeWithTag("nav-preferences").performClick()
        capture("06-preferences")
        scrollTo("preferences-screen", hasText("Spicy"))
        compose.onNodeWithText("Spicy").performClick()
        scrollTo("preferences-screen", hasText("Save preferences"))
        compose.onNodeWithText("Save preferences").performClick()
        scrollTo("preferences-screen", hasText("Saved for this app session. Permanent storage is not connected yet."))
        compose.onNodeWithText("Saved for this app session. Permanent storage is not connected yet.").assertIsDisplayed()
        compose.onNodeWithTag("nav-home").performClick()
        compose.onNodeWithText("What can I cook?").performClick()
        compose.onNodeWithTag("ingredient-input").performTextInput("tomato")
        compose.onNodeWithText("Add ingredient").performClick()
        hideKeyboard()
        scrollTo("ingredients-screen", hasTestTag("ingredient-tomato"))
        compose.onNodeWithTag("ingredient-tomato").assertExists()
        capture("07-ingredients")
        scrollTo("ingredients-screen", hasText("Find sample recipes"))
        compose.onNodeWithText("Find sample recipes").performClick()
        scrollTo("ingredients-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        capture("08-suggestions")
        compose.onNodeWithTag("recipe-card-demo-tomato-soup").performClick()
        compose.onNodeWithText("Garden tomato soup").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("ingredients-screen").fetchSemanticsNodes().isNotEmpty() }
        hideKeyboard()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("home-screen").fetchSemanticsNodes().isNotEmpty() }
        scrollTo("home-screen", hasText("What can I cook?"))
        compose.onNodeWithText("What can I cook?").assertIsDisplayed()
        compose.onNodeWithTag("nav-recipes").performClick()
        compose.onNodeWithTag("recipe-search").performTextInput("zzzz-no-recipe")
        hideKeyboard()
        scrollTo("recipes-screen", hasTestTag("empty-state"))
        compose.onNodeWithText("No recipes found").assertIsDisplayed()
        capture("09-empty-state")
        scrollTo("recipes-screen", hasText("Preview loading error"))
        compose.onNodeWithText("Preview loading error").performClick()
        scrollTo("recipes-screen", hasText("Try again"))
        capture("10-error-state")
        compose.onNodeWithText("Try again").performClick()
        waitForRecipes()
        compose.onAllNodesWithTag("error-state").assertCountEquals(0)
    }

    @Test fun rotationPreservesInputAndLayout() {
        waitForRecipes()
        compose.onNodeWithTag("nav-recipes").performClick()
        compose.onNodeWithTag("recipe-search").performTextInput("pasta")
        capture("11-keyboard")
        hideKeyboard()
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        compose.waitUntil(10_000) {
            compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        }
        scrollTo("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithTag("recipe-search").assertTextContains("pasta")
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-mushroom-pasta"))
        compose.onNodeWithTag("recipe-card-demo-mushroom-pasta").assertIsDisplayed()
        capture("12-landscape")
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    @Test fun cookingInputAndSendRemainReachableWithKeyboard() {
        waitForRecipes()
        scrollTo("home-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.onNodeWithTag("recipe-card-demo-tomato-soup").performClick()
        scrollTo("recipe-detail-screen", hasTestTag("start-cooking"))
        compose.onNodeWithTag("start-cooking").performClick()
        scrollTo("cooking-screen", hasTestTag("cooking-question"))
        compose.onNodeWithTag("cooking-question").performClick().performTextInput("What does this mean?")
        compose.onNodeWithTag("cooking-question").assertIsDisplayed()
        capture("13-cooking-keyboard")
        scrollTo("cooking-screen", hasText("Send", substring = false))
        compose.onNodeWithText("Send", substring = false).assertIsDisplayed().performClick()
        hideKeyboard()
        scrollTo("cooking-screen", hasText("What does this mean?"))
        compose.onNodeWithText("What does this mean?").assertIsDisplayed()
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
    }
}
