package com.group26.aicooking

import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode

internal fun ComposeTestRule.scrollToNode(screen: String, matcher: SemanticsMatcher) {
    onNodeWithTag(screen).performScrollToNode(matcher)
    // A lazy item can exceed the viewport; bring the actual child into view too.
    onNode(matcher).performScrollTo()
}

internal fun AndroidComposeTestRule<*, *>.hideKeyboard() {
    runOnUiThread {
        activity.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
        activity.currentFocus?.clearFocus()
    }
    waitForIdle()
}
