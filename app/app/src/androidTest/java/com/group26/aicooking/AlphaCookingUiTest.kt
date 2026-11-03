package com.group26.aicooking

import android.graphics.Bitmap
import android.os.SystemClock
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
        override fun speak(text: String, onFinished: (SpeechOutcome) -> Unit) { spoken = text; state.value = VoiceState("Fixture playback only · no audio", speaking = true) }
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
    private fun show(client: AiGatewayClient, instructions: List<String>? = null): CookingViewModel {
        lateinit var vm: CookingViewModel
        compose.runOnUiThread {
            val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run {
                open(PrototypeFixtures.normal)
                reminder("soup-1", "120")
                condition("soup-1", "User-defined test condition, not a recipe fact.")
                checkNotNull(beginSubmission())
            }
            val displayedPreview = if (instructions == null) preview else preview.copy(recipe = preview.recipe.copy(
                steps = preview.recipe.steps.mapIndexed { index, step -> step.copy(instruction = instructions[index]) }))
            vm = CookingViewModel(client).also { model = it; it.acceptPreview(displayedPreview) }
        }
        val dependencies = AppDependencies(client, ModelApiSettings(), false, { voice },
            { FixedCameraCaptureController() }, DemoRecipeDataSource(),
            { com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository() },
            { com.group26.aicooking.data.demo.InMemoryFavoriteRepository() })
        compose.setContent { CookingTheme { if (visible.value) LiveCookingRoute(vm, dependencies) else Text("Left cooking page") } }
        compose.waitForIdle()
        return vm
    }
    private fun scroll(matcher: SemanticsMatcher) = compose.scrollToNode("cooking-screen", matcher)
    private fun send(text: String) {
        scroll(hasTestTag("cooking-question")); compose.onNodeWithTag("cooking-question").performTextReplacement(text)
        compose.hideKeyboard(); scroll(hasContentDescription("Send")); compose.onNodeWithContentDescription("Send").performClick()
    }
    private fun listen(): (String) -> Unit {
        compose.onNodeWithTag("voice-listen").performClick()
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

    @Test fun stepCardWrapsShortTextCapsLongTextAndResetsForIdenticalNextInstruction() {
        val original = ("Using an electric mixer, I use my KitchenAid with the whisk attachment, whisk together the cream cheese, " +
            "vanilla, and icing sugar until smooth and then add the caramel and whisk again until smooth and lump free – " +
            "this could take a couple of minutes, I whisk it at half speed so not too quick or slow! " +
            "Measure 1.5 tablespoons of cream and fold it into the mixture. Leave it to cool for 15–20 minutes before serving. ").repeat(3)
        val short = "Stir gently and serve."
        val client = Scripted { reply(it) }
        val vm = show(client, listOf(original, original, short))
        fun range() = compose.onNodeWithTag("step-instruction-scroll").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
        fun bounds() = compose.onNodeWithTag("step-card").fetchSemanticsNode().boundsInRoot
        fun next() {
            compose.onNodeWithTag("complete-step").assertIsDisplayed().performClick()
            compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
            compose.waitForIdle()
        }
        scroll(hasTestTag("step-card"))
        assertTrue(range().maxValue() > 0)
        assertEquals(0f, range().value())
        compose.onNodeWithTag("step-scrollbar").assertExists()
        compose.onNodeWithText("YOUR CURRENT STEP").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Take your time. You decide when to move on.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("step-instruction-scroll").performScrollTo()
        val card = bounds()
        compose.onNodeWithTag("step-instruction").assertTextEquals(original)
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithTag("step-instruction").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(22f, layouts.single().layoutInput.style.fontSize.value)
        assertEquals(androidx.compose.ui.text.font.FontWeight.SemiBold, layouts.single().layoutInput.style.fontWeight)
        capture("long-step-top")
        compose.onNodeWithTag("step-instruction-scroll").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertTrue(range().value() > 0)
        assertEquals(card, bounds())
        compose.onNodeWithTag("step-instruction-scroll").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        compose.waitForIdle()
        assertEquals(range().maxValue(), range().value())
        assertEquals(card, bounds())
        assertEquals(original, vm.state.value.step!!.instruction)
        assertEquals(original, voice.spoken)
        capture("long-step-bottom")
        next()
        assertEquals(1, vm.state.value.stepIndex)
        assertEquals(0f, range().value())
        compose.onNodeWithTag("step-instruction").assertTextEquals(original)
        next()
        assertEquals(2, vm.state.value.stepIndex)
        assertEquals(0f, range().value())
        assertEquals(0f, range().maxValue())
        assertTrue("Short instructions should shrink the card", bounds().height < card.height)
        compose.onNodeWithTag("step-scrollbar").assertDoesNotExist()
        compose.onNodeWithTag("step-instruction").assertTextEquals(short)
        val guidance = compose.onNodeWithText("Take your time. You decide when to move on.")
            .performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val instruction = compose.onNodeWithTag("step-instruction").fetchSemanticsNode().boundsInRoot
        assertEquals(16f * compose.activity.resources.displayMetrics.density, guidance.top - instruction.bottom, 1f)
        assertEquals(short, voice.spoken)
        assertTrue(client.requests.isEmpty())
        capture("short-step")
    }

    @Test fun unconfiguredModelShowsFailureWithoutBlockingManualCooking() {
        val vm = show(DirectModelAiClient(ModelApiSettings()))
        send("Explain without a configured gateway")
        compose.waitUntil(5000) { vm.aiState.value.error != null }
        scroll(hasTestTag("ai-error")); compose.onNodeWithTag("ai-error").assertTextContains("not configured", substring = true)
        assertFalse(vm.aiState.value.canRetry)
        capture("alpha-not-configured")
        scroll(hasTestTag("cooking-question")); compose.onNodeWithTag("cooking-question").performTextReplacement("New unsent input")
        compose.hideKeyboard()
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
        compose.hideKeyboard()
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
        compose.onNodeWithTag("voice-listen").assertIsNotEnabled()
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
            { com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository() },
            { com.group26.aicooking.data.demo.InMemoryFavoriteRepository() })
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
                val outcomes = mutableListOf<SpeechOutcome>()
                actual.speak("x".repeat(android.speech.tts.TextToSpeech.getMaxSpeechInputLength() + 1)) { outcomes += it }
                assertTrue(actual.state.value.status.contains("too long"))
                assertFalse(actual.state.value.speaking)
                actual.stop()
                assertFalse(actual.state.value.listening)
                assertEquals(listOf(SpeechOutcome.FAILED), outcomes)
            } finally { actual.close() }
        }
    }
}
