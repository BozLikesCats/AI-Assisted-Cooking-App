package com.group26.aicooking

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.*
import com.group26.aicooking.camera.FixedCameraCaptureController
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ui.theme.CookingTheme
import com.group26.aicooking.ui.whatcanicook.IngredientsEvent
import com.group26.aicooking.ui.whatcanicook.IngredientsViewModel
import com.group26.aicooking.voice.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Actual LiveCookingRoute; explicit local AI/voice/camera fixtures, never real model/audio evidence. */
class AlphaCookingUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var model: CookingViewModel? = null
    private val visible = mutableStateOf(true)
    private val voice = RecordingVoice()

    private class RecordingVoice : VoiceController {
        override val state = MutableStateFlow(VoiceState("Explicit voice UI fixture · no recording or playback"))
        var transcript: ((String) -> Unit)? = null
        var spoken: String? = null
        var stops = 0
        override fun listen(onText: (String) -> Unit) {
            transcript = onText
            state.value = VoiceState("Fixture awaiting transcript · no recording", listening = true)
        }
        override fun speak(text: String) { spoken = text; state.value = VoiceState("Fixture playback only · no audio", speaking = true) }
        override fun stop() { stops++; state.value = VoiceState("Fixture stopped") }
        override fun close() = stop()
    }
    private class Scripted(private val action: suspend (AiRequest) -> AiReply) : AiGatewayClient {
        override val label = "Explicit Alpha UI fixture"
        val requests = mutableListOf<AiRequest>()
        override suspend fun askCooking(request: AiRequest): AiReply { requests += request; return action(request) }
        override suspend fun extractIngredients(request: AiRequest) = error("Not used")
        override suspend fun prepareRecipe(request: AiRequest) = error("Not used")
    }
    private fun reply(request: AiRequest, message: String = "Offline answer for the accepted step.") = AiReply(
        1, request.requestId, request.operation, request.promptVersion, request.context,
        "explicit-offline-ui-fixture", "stop", buildJsonObject { put("message", message); put("proposedAction", JsonNull) })

    @After fun cleanup() { model?.viewModelScope?.cancel() }
    private fun show(client: AiGatewayClient): CookingViewModel {
        lateinit var vm: CookingViewModel
        compose.runOnUiThread {
            val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run {
                open(PrototypeFixtures.normal)
                reminder("soup-1", "120")
                condition("soup-1", "User-defined test condition, not a recipe fact.")
                checkNotNull(beginSubmission())
            }
            vm = CookingViewModel(client).also { model = it; it.acceptPreview(preview) }
        }
        val dependencies = AppDependencies(client, ModelApiSettings(), false, { voice },
            { FixedCameraCaptureController() }, DemoRecipeDataSource(),
            { com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository() })
        compose.setContent { CookingTheme { if (visible.value) LiveCookingRoute(vm, dependencies) else Text("Left cooking page") } }
        compose.waitForIdle()
        return vm
    }
    private fun scroll(matcher: SemanticsMatcher) {
        compose.onNodeWithTag("cooking-screen").performScrollToNode(matcher)
        compose.onNode(matcher).performScrollTo()
    }
    private fun hideKeyboard() {
        compose.runOnUiThread {
            compose.activity.getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(compose.activity.window.decorView.windowToken, 0)
            compose.activity.currentFocus?.clearFocus()
        }
        compose.waitForIdle()
    }
    private fun send(text: String) {
        scroll(hasTestTag("cooking-question")); compose.onNodeWithTag("cooking-question").performTextReplacement(text)
        hideKeyboard(); scroll(hasContentDescription("Send")); compose.onNodeWithContentDescription("Send").performClick()
    }
    private fun listen(): (String) -> Unit {
        scroll(hasTestTag("voice-listen")); compose.onNodeWithTag("voice-listen").performClick()
        compose.waitForIdle()
        return checkNotNull(voice.transcript)
    }
    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val runId = InstrumentationRegistry.getArguments().getString("runId") ?: "alpha-ai-check"
        require(runId.matches(Regex("[A-Za-z0-9_-]+")))
        val file = File(instrumentation.targetContext.filesDir, "screenshots/$runId/$name.png")
        file.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        val config = compose.activity.resources.configuration
        File(file.parentFile, "$name.json").writeText(JSONObject().put("runId", runId)
            .put("frame", "LiveCookingRoute with explicit offline fixtures")
            .put("screenWidthDp", config.screenWidthDp).put("screenHeightDp", config.screenHeightDp)
            .put("fontScale", config.fontScale).put("realModel", false).put("realAudio", false).toString(2))
    }

    @Test fun unconfiguredModelShowsFailureWithoutBlockingManualCooking() {
        val vm = show(DirectModelAiClient(ModelApiSettings()))
        send("Explain without a configured gateway")
        compose.waitUntil(5000) { vm.aiState.value.error != null }
        scroll(hasTestTag("ai-error")); compose.onNodeWithTag("ai-error").assertTextContains("not configured", substring = true)
        assertFalse(vm.aiState.value.canRetry)
        capture("alpha-not-configured")
        scroll(hasTestTag("cooking-question")); compose.onNodeWithTag("cooking-question").performTextReplacement("New unsent input")
        hideKeyboard()
        assertEquals("New unsent input", vm.state.value.question)
        assertEquals("Explain without a configured gateway", vm.aiState.value.failedInput)
        compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
        assertEquals(1, vm.state.value.stepIndex)
    }

    @Test fun explicitRetryRunsOnceAndNeverReplacesNewEditing() {
        val client = Scripted { throw httpFailure(503) }
        val vm = show(client)
        send("Original failed question")
        compose.waitUntil(5000) { vm.aiState.value.canRetry }
        scroll(hasTestTag("ai-retry")); capture("alpha-retry-available")
        compose.onNodeWithTag("ai-retry").performClick()
        compose.waitUntil(5000) { !vm.aiState.value.running && client.requests.size == 2 }
        assertFalse(vm.aiState.value.canRetry)
        assertEquals(client.requests.first().requestId, client.requests.last().retryOfRequestId)
        scroll(hasTestTag("cooking-question")); compose.onNodeWithTag("cooking-question").performTextReplacement("New question stays here")
        hideKeyboard()
        assertEquals("New question stays here", vm.state.value.question)
        assertEquals("Original failed question", vm.aiState.value.failedInput)
    }

    @Test fun voiceSubmitsIndependentlyAndManualReadingSelectsOnlyTheLatestAiAnswer() {
        val answer = "Offline answer. " + "Read the accepted instruction and inspect the food before confirming. ".repeat(24)
        val client = Scripted { reply(it, answer) }
        val vm = show(client)
        compose.runOnUiThread { vm.onEvent(CookingEvent.Repeat) }
        scroll(hasText("Read aloud")); compose.onNodeWithText("Read aloud").performClick()
        compose.onNodeWithText("Read latest answer").assertDoesNotExist()
        compose.onNodeWithText("Read current step").assertIsDisplayed().performClick()
        assertEquals(vm.state.value.step!!.instruction, voice.spoken)
        compose.onNodeWithTag("voice-stop").assertIsDisplayed().performClick()
        compose.onNodeWithTag("voice-stop").assertDoesNotExist()
        compose.runOnUiThread { vm.onEvent(CookingEvent.Question("Keep this typed draft")) }
        val finalTranscript = listen()
        compose.runOnUiThread { finalTranscript("Explain the current step") }
        compose.waitUntil(5000) { client.requests.size == 1 && !vm.aiState.value.running }
        scroll(hasTestTag("cooking-question")); compose.onNodeWithTag("cooking-question").assertTextContains("Keep this typed draft")
        compose.onNodeWithTag("complete-step").assertIsDisplayed()
        assertEquals("Explain the current step", client.requests.single().input.getValue("question").jsonPrimitive.content)
        assertEquals(answer, voice.spoken)
        send("Edited question after dictation")
        compose.waitUntil(5000) { client.requests.size == 2 && !vm.aiState.value.running }
        assertEquals("Edited question after dictation", client.requests.last().input.getValue("question").jsonPrimitive.content)
        compose.runOnUiThread { vm.onEvent(CookingEvent.Repeat) }
        scroll(hasText("Read aloud")); compose.onNodeWithText("Read aloud").performClick()
        compose.onNodeWithText("Read latest answer").assertIsDisplayed().performClick()
        assertEquals(answer, voice.spoken)
        compose.onNodeWithTag("voice-stop").assertIsDisplayed().performClick()
        assertFalse(voice.state.value.speaking)
        // The long answer remains scrollable and the editor is still reachable.
        scroll(hasTestTag("cooking-question")); compose.onNodeWithTag("cooking-question").assertIsDisplayed()
        capture("alpha-answer-and-editor")
    }

    @Test fun staleTranscriptsCannotOverwriteEditsNewContextOrDepartedPage() {
        val vm = show(Scripted { reply(it) })
        val first = listen()
        // A final result can arrive before Compose recomposes the edited input identity.
        compose.runOnUiThread { vm.onEvent(CookingEvent.Question("Typed instead")); first("Obsolete transcript") }
        assertEquals("Typed instead", vm.state.value.question)
        val second = listen()
        compose.runOnUiThread { vm.onEvent(CookingEvent.StartTimer); vm.onEvent(CookingEvent.Confirm) }
        compose.waitForIdle()
        compose.runOnUiThread { second("Wrong timer context") }
        assertEquals("Typed instead", vm.state.value.question)
        val third = listen()
        val stops = voice.stops
        compose.runOnUiThread { visible.value = false }
        compose.waitForIdle()
        compose.runOnUiThread { third("Wrong page") }
        assertEquals("Typed instead", vm.state.value.question)
        assertTrue(voice.stops > stops)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        compose.onNodeWithText("Left cooking page").assertIsDisplayed()
    }

    @Test fun stoppingThePageCancelsAiAndVoiceButKeepsTheSameTimer() {
        val client = Scripted { delay(60_000); reply(it) }
        val vm = show(client)
        compose.runOnUiThread { vm.onEvent(CookingEvent.StartTimer); vm.onEvent(CookingEvent.Confirm) }
        val lateTranscript = listen()
        compose.runOnUiThread { lateTranscript("Slow offline request") }
        compose.waitUntil(5000) { vm.aiState.value.running }
        scroll(hasTestTag("voice-listen")); compose.onNodeWithTag("voice-listen").assertIsNotEnabled()
        val before = vm.state.value.timer!!
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        SystemClock.sleep(1100)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { lateTranscript("Background result") }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertFalse(vm.aiState.value.running)
        assertFalse(voice.state.value.listening)
        assertEquals("", vm.state.value.question)
        assertEquals(before.timerId, vm.state.value.timer!!.timerId)
        assertTrue(vm.state.value.timer!!.remainingSeconds < before.remainingSeconds)
        assertEquals(1, client.requests.size)
        scroll(hasTestTag("timer-status")); capture("alpha-timer-after-page-stop")
    }

    @Test fun ingredientVoiceAlsoReadsTheBusinessIdentityBeforeRecomposition() {
        val ingredients = IngredientsViewModel(FixedAiGatewayClient(), DemoRecipeDataSource())
        val dependencies = AppDependencies(FixedAiGatewayClient(), ModelApiSettings(), false,
            { voice }, { FixedCameraCaptureController() }, DemoRecipeDataSource(),
            { com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository() })
        compose.setContent { CookingTheme {
            VoiceControls(dependencies, { "ingredients-${ingredients.state.value.inputRevision}" },
                { ingredients.onEvent(IngredientsEvent.Description(it)) }, compact = true)
        } }
        compose.onNodeWithTag("voice-listen").performClick()
        val late = checkNotNull(voice.transcript)
        compose.runOnUiThread { ingredients.onEvent(IngredientsEvent.Description("Typed ingredients")); late("Obsolete ingredients") }
        assertEquals("Typed ingredients", ingredients.state.value.description)
    }

    @Test fun productionVoiceFactoryProvidesAnHonestOversizeFallbackWithoutPlayback() {
        compose.runOnUiThread {
            val dependencies = AppDependencies.production()
            assertTrue(dependencies.realDevices)
            val actual = dependencies.createVoice(compose.activity)
            try {
                assertTrue(actual is AndroidVoiceController)
                actual.speak("x".repeat(android.speech.tts.TextToSpeech.getMaxSpeechInputLength() + 1))
                assertTrue(actual.state.value.status.contains("too long"))
                assertFalse(actual.state.value.speaking)
                actual.stop()
                assertFalse(actual.state.value.listening)
            } finally { actual.close() }
        }
    }
}
