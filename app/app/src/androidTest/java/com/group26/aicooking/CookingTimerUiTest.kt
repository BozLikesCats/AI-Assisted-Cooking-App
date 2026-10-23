package com.group26.aicooking

import android.content.Intent
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Real elapsed-time timer and actual Compose routes. AI/voice/camera remain explicit substitutes. */
class CookingTimerUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private fun vm() = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
    private fun prefix(value: String) = SemanticsMatcher("test tag starts with $value") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(value) == true
    }
    private fun scroll(screen: String, matcher: SemanticsMatcher) {
        compose.onNodeWithTag(screen).performScrollToNode(matcher)
        compose.onNode(matcher).performScrollTo()
    }
    private fun hideKeyboard() {
        compose.runOnUiThread {
            compose.activity.getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(compose.activity.window.decorView.windowToken, 0)
            compose.activity.currentFocus?.clearFocus()
        }
    }
    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val run = InstrumentationRegistry.getArguments().getString("runId") ?: "timer-check"
        require(run.matches(Regex("[A-Za-z0-9_-]+")))
        val file = File(instrumentation.targetContext.filesDir, "screenshots/$run/$name.png")
        file.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
    private fun review(seconds: Int, online: Boolean = false) {
        if (online) {
            compose.onNodeWithTag("recipe-search").performTextInput("Arrabiata")
            hideKeyboard()
        }
        compose.waitUntil(45_000) { compose.onAllNodes(prefix("recipe-card-")).fetchSemanticsNodes().isNotEmpty() }
        val card = compose.onAllNodes(prefix("recipe-card-")).fetchSemanticsNodes().first().config[SemanticsProperties.TestTag]
        scroll("recipes-screen", hasTestTag(card)); compose.onNodeWithTag(card).performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("start-cooking").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("start-cooking").assertIsDisplayed(); compose.onNodeWithTag("start-cooking").performClick()
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        val edit = "edit-${review.state.value.steps.first().stepId}"
        scroll("review-screen", hasTestTag(edit)); compose.onNodeWithTag(edit).performClick()
        val reminder = "reminder-${review.state.value.steps.first().stepId}"
        scroll("review-screen", hasTestTag(reminder))
        compose.onNodeWithTag(reminder).performTextReplacement(seconds.toString())
        val condition = reminder.replaceFirst("reminder-", "condition-")
        scroll("review-screen", hasTestTag(condition))
        compose.onNodeWithTag(condition).performTextReplacement("User-defined short timer test, not source cooking duration.")
        hideKeyboard()
        compose.onNodeWithTag("confirm-review").performClick()
        scroll("cooking-screen", hasText("Confirm timer condition")); compose.onNodeWithText("Confirm timer condition").performClick()
        assertNull(vm().state.value.timer)
        compose.onNodeWithText("Start timer", useUnmergedTree = true).performClick()
        compose.waitUntil(5000) { vm().state.value.timer?.status == TimerStatus.RUNNING }
    }

    @Test fun expiryCancellationRestartAndStepChangeUseTheRealClock() {
        review(12)
        val id = vm().state.value.timer!!.timerId
        scroll("cooking-screen", hasTestTag("timer-status")); capture("timer-running")
        compose.waitUntil(35_000) { vm().state.value.timer?.status == TimerStatus.FINISHED }
        assertEquals(id, vm().state.value.timer!!.timerId)
        assertEquals(0, vm().state.value.stepIndex)
        assertEquals(1, vm().state.value.messages.count { it.label == "TIMER" })
        scroll("cooking-screen", hasTestTag("timer-status")); capture("timer-finished")
        scroll("cooking-screen", hasText("Restart timer")); compose.onNodeWithText("Restart timer").performClick()
        compose.onNodeWithText("Start timer", useUnmergedTree = true).performClick()
        scroll("cooking-screen", hasText("Cancel timer")); compose.onNodeWithText("Cancel timer").performClick()
        assertEquals(TimerStatus.CANCELLED, vm().state.value.timer!!.status)
        scroll("cooking-screen", hasTestTag("timer-status")); capture("timer-cancelled")
        scroll("cooking-screen", hasText("Restart timer")); compose.onNodeWithText("Restart timer").performClick()
        compose.onNodeWithText("Start timer", useUnmergedTree = true).performClick()
        assertNotEquals(id, vm().state.value.timer!!.timerId)
        compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
        assertEquals(TimerStatus.RUNNING, vm().state.value.timer!!.status)
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
        assertEquals(1, vm().state.value.stepIndex)
        assertNull(vm().state.value.timer)
    }

    @Test fun rotationBackgroundAndNavigationKeepTheSameInMemoryTimer() {
        review(120)
        val id = vm().state.value.timer!!.timerId
        val session = vm().state.value.sessionId
        val before = vm().state.value.timer!!.remainingSeconds
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        assertEquals(id, vm().state.value.timer!!.timerId)
        assertEquals(session, vm().state.value.sessionId)
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
        compose.waitUntil(5000) { compose.activity.lifecycle.currentState == Lifecycle.State.CREATED }
        SystemClock.sleep(1800)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        compose.waitUntil(5000) { compose.activity.lifecycle.currentState == Lifecycle.State.RESUMED }
        compose.waitUntil(5000) { vm().state.value.timer!!.remainingSeconds < before }
        assertEquals(id, vm().state.value.timer!!.timerId)
        scroll("cooking-screen", hasTestTag("timer-status")); capture("timer-after-return")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("confirm-review").performClick()
        assertEquals(id, vm().state.value.timer!!.timerId)
        assertEquals(session, vm().state.value.sessionId)
    }

    @Test fun onlineRecipeTimerPath() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("onlineRecipes") == "true")
        review(10, online = true)
        val preview = vm().state.value.preview!!
        assertFalse(preview.recipe.id.startsWith("demo-"))
        println("ONLINE_TIMER recipeId=${preview.recipe.id} sourceVersion=${preview.sourceVersion} source=${preview.source}")
        scroll("cooking-screen", hasTestTag("timer-status")); capture("online-timer-running")
        compose.waitUntil(30_000) { vm().state.value.timer?.status == TimerStatus.FINISHED }
        assertEquals(0, vm().state.value.stepIndex)
        repeat(preview.recipe.steps.size) {
            compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
            compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
        }
        assertTrue(vm().state.value.completed)
        assertNull(vm().state.value.timer)
        capture("online-completed")
    }
}
