package com.group26.aicooking

import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode

/** Follow the card's preview and explicit confirmation before opening the full recipe.
 * Physical image/text taps are covered by RecipePreviewUiTest. */
internal fun ComposeTestRule.openRecipeDetails(cardTag: String) {
    onNodeWithTag(cardTag).performSemanticsAction(SemanticsActions.OnClick) { it() }
    waitUntil(10_000) {
        onAllNodes(hasTestTag("recipe-preview-open") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }
    onNodeWithTag("recipe-preview-open").performClick()
}

internal fun ComposeTestRule.scrollToNode(screen: String, matcher: SemanticsMatcher) {
    onNodeWithTag(screen).performScrollToNode(matcher)
    // A lazy item can exceed the viewport; bring the actual child into view too.
    onNode(matcher).performScrollTo()
}

internal fun ComposeTestRule.openRecipeSource() {
    onNodeWithTag("recipe-more-options").assertIsDisplayed().performClick()
    onNodeWithTag("recipe-source-menu-item").assertIsDisplayed().performClick()
    onNodeWithTag("recipe-source-dialog").assertIsDisplayed()
}

internal fun ComposeTestRule.toggleIngredientSuggestion(ingredient: String) {
    scrollToNode("ingredients-screen", hasTestTag("ingredient-picker-button"))
    onNodeWithTag("ingredient-picker-button").performClick()
    scrollToNode("ingredient-picker-list", hasTestTag("suggestion-$ingredient"))
    onNodeWithTag("suggestion-$ingredient").performClick()
    onNodeWithTag("ingredient-picker-done").performClick()
}

internal fun AndroidComposeTestRule<*, *>.hideKeyboard() {
    runOnUiThread {
        activity.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
    }
    waitUntil(5_000) {
        androidx.core.view.ViewCompat.getRootWindowInsets(activity.window.decorView)
            ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) != true
    }
    androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(500, 5_000)
    waitForIdle()
}

/** Keep real IME input isolated to the test that explicitly verifies keyboard layout. */
internal fun setHardwareKeyboardIme(enabled: Boolean) {
    val command = "settings put secure show_ime_with_hard_keyboard ${if (enabled) 1 else 0}"
    android.os.ParcelFileDescriptor.AutoCloseInputStream(
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    ).use { it.readBytes() }
}
