package com.group26.aicooking

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.view.inputmethod.InputMethodManager
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.HttpsAiGatewayClient
import com.group26.aicooking.data.remote.themealdb.TheMealDbRecipeDataSource
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.Ignore
import java.io.File

/** Normal MainActivity + production dependencies. Never runs against a real-model gateway. */
@Ignore("Historical gateway acceptance only. Production now uses the direct model API; this runner must not submit model requests.")
class ProductionGatewayUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val args get() = InstrumentationRegistry.getArguments()
    private val output get() = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
        "screenshots/production-gateway").apply { mkdirs() }
    private fun vm() = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
    private fun scroll(screen: String, matcher: SemanticsMatcher) {
        compose.onNodeWithTag(screen).performScrollToNode(matcher)
        compose.onNode(matcher).performScrollTo()
    }
    private fun click(text: String) {
        scroll("cooking-screen", hasText(text)); compose.onNodeWithText(text).performClick()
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
        compose.runOnUiThread { compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        compose.waitForIdle()
        val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        var visiblePixels = 0
        var sampledPixels = 0
        for (y in 0 until bitmap.height step 80) for (x in 0 until bitmap.width step 80) {
            sampledPixels++
            val pixel = bitmap.getPixel(x, y)
            if (android.graphics.Color.red(pixel) > 50 || android.graphics.Color.green(pixel) > 50) visiblePixels++
        }
        check(visiblePixels > sampledPixels / 4) { "Screen is asleep or capture is black: $name" }
        File(output, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
    private fun send(question: String) {
        val before = vm().attempts.value.size
        scroll("cooking-screen", hasTestTag("cooking-question"))
        compose.onNodeWithTag("cooking-question").performTextReplacement(question)
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            var previousHeight = -1
            var stableSince = android.os.SystemClock.elapsedRealtime()
            compose.waitUntil(10_000) {
                val height = compose.activity.window.decorView.rootWindowInsets
                    ?.getInsets(android.view.WindowInsets.Type.ime())?.bottom ?: 0
                if (height != previousHeight) { previousHeight = height; stableSince = android.os.SystemClock.elapsedRealtime() }
                height > 0 && android.os.SystemClock.elapsedRealtime() - stableSince >= 300
            }
        }
        // Exercise scrolling to the send control while the actual software keyboard is present.
        scroll("cooking-screen", hasContentDescription("Send"))
        compose.onNodeWithContentDescription("Send").assertIsDisplayed().assertIsEnabled()
        capture("keyboard-send")
        compose.onNodeWithContentDescription("Send").performClick()
        compose.waitUntil(5000) { vm().attempts.value.size == before + 1 }
        hideKeyboard()
    }
    private fun answer(state: String) {
        val before = vm().attempts.value.size
        send("Explain the current step and the submitted timer state.")
        compose.waitUntil(35_000) { vm().attempts.value.size > before && !vm().aiState.value.running }
        assertEquals("ACCEPTED", vm().attempts.value.last().outcome)
        assertEquals("offline-mock-no-model", vm().attempts.value.last().model)
        val text = vm().state.value.messages.last().text
        assertTrue(text.contains("no real model was called"))
        scroll("cooking-screen", hasText(text)); capture("offline-$state")
        assertEquals(0, vm().state.value.stepIndex)
    }
    private fun startTimer(button: String) {
        click(button)
        compose.onNodeWithText("Start timer", useUnmergedTree = true).performClick()
        compose.waitUntil(5000) { vm().state.value.timer?.status == TimerStatus.RUNNING }
    }
    private fun configure(code: String) {
        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("ai-server-url").performTextReplacement(checkNotNull(args.getString("gatewayUrl")))
        compose.onNodeWithTag("ai-access-code").performTextReplacement(code)
        hideKeyboard()
        scroll("settings-screen", hasText("Save settings"))
        compose.onNodeWithText("Save settings").performClick()
        compose.onNodeWithText("Settings saved.").assertExists()
        capture("settings-masked")
        compose.onNodeWithContentDescription("Back").performClick()
    }

    @Test fun realRecipeAndProductionClientWithExplicitOfflineGateway() {
        val mode = args.getString("productionCheck")
        assumeTrue(mode == "manual" || mode == "offline")
        compose.runOnUiThread { compose.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        val dependencies = AppDependencyProvider.current()
        assertTrue(dependencies.realDevices)
        assertTrue(dependencies.ai is HttpsAiGatewayClient)
        assertTrue(dependencies.recipes is TheMealDbRecipeDataSource)
        if (mode == "offline") {
            val url = checkNotNull(args.getString("gatewayUrl"))
            require(url.startsWith("https://"))
            val client = OkHttpClient.Builder().retryOnConnectionFailure(false).followRedirects(false).build()
            client.newCall(Request.Builder().url(url.trimEnd('/') + "/health").build()).execute().use {
                assertEquals(200, it.code)
                assertEquals("offline-no-model", JSONObject(it.body!!.string()).getString("mode"))
            }
            configure("deliberately-invalid-offline-code")
        }
        scroll("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithTag("recipe-search").performTextReplacement("Arrabiata")
        hideKeyboard()
        // Wait for the named search result, not a stale card from the initial collection.
        compose.waitUntil(60_000) { compose.onAllNodesWithText("Spicy Arrabiata Penne").fetchSemanticsNodes().isNotEmpty() }
        scroll("recipes-screen", hasText("Spicy Arrabiata Penne"))
        compose.onNodeWithText("Spicy Arrabiata Penne").performClick()
        compose.waitUntil(45_000) { compose.onAllNodesWithTag("start-cooking").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        capture("real-recipe-detail")
        compose.onNodeWithTag("start-cooking").performClick()
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        val step = review.state.value.steps.first().stepId
        scroll("review-screen", hasTestTag("edit-$step")); compose.onNodeWithTag("edit-$step").performClick()
        scroll("review-screen", hasTestTag("reminder-$step"))
        compose.onNodeWithTag("reminder-$step").performTextReplacement("120")
        scroll("review-screen", hasTestTag("condition-$step"))
        compose.onNodeWithTag("condition-$step").performTextReplacement(
            "Software timer test only: confirm readiness for a 120-second test. This is an edited test duration, not recipe cooking advice.")
        hideKeyboard(); capture("review-test-condition")
        compose.onNodeWithTag("confirm-review").performClick()
        val preview = checkNotNull(vm().state.value.preview)
        assertEquals("themealdb-52771", preview.recipe.id)
        assertTrue(preview.rawText.isNotBlank())
        assertTrue(vm().attempts.value.isEmpty())
        File(output, "source.json").writeText(JSONObject().put("recipeId", preview.recipe.id)
            .put("sourceVersion", preview.sourceVersion).put("rawText", preview.rawText)
            .put("previewId", preview.previewId).put("stepId", vm().state.value.step!!.id)
            .put("timerSeconds", vm().state.value.step!!.timerSeconds)
            .put("startCondition", vm().state.value.step!!.startCondition)
            .put("mode", mode).put("realModelCalls", 0).toString(2))
        capture("cooking-waiting")
        if (mode == "offline") {
            send("Explain the current step and the submitted timer state.")
            compose.waitUntil(35_000) { !vm().aiState.value.running }
            assertNotEquals("ACCEPTED", vm().attempts.value.last().outcome)
            File(output, "wrong-code-result.json").writeText(JSONObject()
                .put("outcome", vm().attempts.value.last().outcome).put("error", vm().aiState.value.error).toString(2))
            assertFalse("Wrong-code outcome=${vm().attempts.value.last().outcome}; ${vm().aiState.value.error}", vm().aiState.value.canRetry)
            assertNull(vm().state.value.timer)
            assertEquals(0, vm().state.value.stepIndex)
            capture("wrong-access-code")
            repeat(3) { compose.onNodeWithContentDescription("Back").performClick() }
            configure(checkNotNull(args.getString("gatewayCode")))
            scroll("recipes-screen", hasText("Continue cooking"))
            compose.onNodeWithText("Continue cooking").performClick()
            assertEquals(preview.previewId, vm().state.value.previewId)
            answer("WAITING")
        }
        startTimer("Confirm timer condition")
        if (mode == "offline") answer("ACTIVE")
        val timerId = vm().state.value.timer!!.timerId
        val attempts = vm().attempts.value.size
        compose.runOnUiThread { compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        compose.waitUntil(10_000) { compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE }
        assertEquals(timerId, vm().state.value.timer!!.timerId)
        compose.runOnUiThread { compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        compose.waitUntil(10_000) { compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT }
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertEquals(timerId, vm().state.value.timer!!.timerId)
        assertEquals(TimerStatus.RUNNING, vm().state.value.timer!!.status)
        assertEquals(attempts, vm().attempts.value.size)
        click("Cancel timer")
        assertEquals(TimerStatus.CANCELLED, vm().state.value.timer!!.status)
        if (mode == "offline") {
            answer("CANCELLED")
            startTimer("Restart timer")
            compose.waitUntil(135_000) { vm().state.value.timer?.status == TimerStatus.FINISHED }
            answer("FINISHED")
            send("[offline:long] Verify a long answer and scrolling.")
            compose.waitUntil(35_000) { !vm().aiState.value.running }
            assertEquals("ACCEPTED", vm().attempts.value.last().outcome)
            scroll("cooking-screen", hasTestTag("cooking-question")); capture("long-answer-bottom")
            send("[offline:503] Explicit network failure test.")
            compose.waitUntil(35_000) { !vm().aiState.value.running }
            assertTrue(vm().aiState.value.canRetry)
            click("Retry this request once")
            compose.waitUntil(35_000) { !vm().aiState.value.running }
            assertFalse(vm().aiState.value.canRetry)
            scroll("cooking-screen", hasText("The AI service is unavailable. Your input is kept.", substring = true))
            capture("offline-failure")
            val old = vm().attempts.value.last()
            assertNotNull(old.retryOfRequestId)
            startTimer("Restart timer")
            val activeTimer = vm().state.value.timer!!.timerId
            send("[offline:slow] Cancel this offline request.")
            compose.waitUntil(5000) { vm().aiState.value.running }
            click("Cancel AI request")
            compose.waitUntil(5000) { !vm().aiState.value.running }
            assertEquals(TimerStatus.RUNNING, vm().state.value.timer!!.status)
            assertEquals(activeTimer, vm().state.value.timer!!.timerId)
            File(output, "attempts.json").writeText(JSONArray(vm().attempts.value.map {
                JSONObject().put("requestId", it.requestId).put("retryOfRequestId", it.retryOfRequestId)
                    .put("outcome", it.outcome).put("model", it.model)
            }).toString(2))
        }
        // Complete only through the existing manual confirmation flow.
        repeat(preview.recipe.steps.size) {
            compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
            compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
        }
        assertTrue(vm().state.value.completed)
        assertNull(vm().state.value.timer)
        capture("manual-finish")
        File(output, "result.json").writeText(JSONObject().put("result", "passed").put("mode", mode)
            .put("productionDependencies", true).put("realRecipe", true).put("realModelCalls", 0)
            .put("attemptCount", vm().attempts.value.size).toString(2))
    }
}
