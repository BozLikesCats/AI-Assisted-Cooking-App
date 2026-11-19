package com.group26.aicooking

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.*
import com.group26.aicooking.camera.FixedCameraCaptureController
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.CookingApp
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ui.theme.CookingTheme
import com.group26.aicooking.voice.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Synthetic speech and terminal HTTP only; actual CookingApp/ViewModel/direct client, never live model/audio. */
class CookingVoiceUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val settings = ModelApiSettings()
    private data class Script(val code: Int, val text: String, val gate: CountDownLatch?)
    private val scripts = ConcurrentLinkedQueue<Script>()
    private val gates = mutableListOf<CountDownLatch>()
    private val calls = CopyOnWriteArrayList<Call>()
    private val inputs = CopyOnWriteArrayList<JsonObject>()
    private val spoken = CopyOnWriteArrayList<String>()
    private val voices = CopyOnWriteArrayList<ControlledVoice>()
    private val listens = AtomicInteger()
    private val unexpected = AtomicInteger()
    private var standaloneModel: CookingViewModel? = null
    private val transport = OkHttpClient.Builder().dns(object : Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> = throw IOException("Offline voice test forbids DNS")
    }).addInterceptor { chain ->
        val wire = okio.Buffer().also { checkNotNull(chain.request().body).writeTo(it) }.readUtf8()
        val messages = AiResponseParser.json.parseToJsonElement(wire).jsonObject.getValue("messages").jsonArray
        val input = AiResponseParser.json.parseToJsonElement(messages[1].jsonObject.getValue("content").jsonPrimitive.content).jsonObject
        if ("draftRevision" in input && "question" !in input) return@addInterceptor emptyChecklistResponse(chain)
        val script = scripts.poll() ?: run { unexpected.incrementAndGet(); throw IOException("Unscripted synthetic HTTP request") }
        inputs += input
        calls += chain.call()
        if (script.gate != null && !script.gate.await(30, TimeUnit.SECONDS)) throw IOException("Synthetic response gate timeout")
        val body = buildJsonObject {
            put("model", "synthetic-voice-model")
            putJsonArray("choices") { add(buildJsonObject {
                put("finish_reason", "stop"); putJsonObject("message") { put("content", buildJsonObject {
                    put("message", script.text); put("proposedAction", JsonNull)
                }.toString()) }
            }) }
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(script.code)
            .message("Synthetic response").body(body.toString().toResponseBody("application/json".toMediaType())).build()
        // Terminal interceptor: never chain.proceed, never DNS or sockets.
    }.build()
    private val dependencies = AppDependencies(DirectModelAiClient(settings, transport), settings, false,
        { ControlledVoice().also(voices::add) }, { FixedCameraCaptureController() }, DemoRecipeDataSource(),
            { com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository() },
            { com.group26.aicooking.data.demo.InMemoryFavoriteRepository() })
    private val vm get() = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
    private val voice get() = voices.last()
    @Before fun useProductionWindowBehavior() {
        setHardwareKeyboardIme(false)
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }
    private inner class ControlledVoice : VoiceController {
        override val state = MutableStateFlow(VoiceState("Synthetic voice · no audio"))
        var result: ((String) -> Unit)? = null
        var stops = 0
        var closed = false
        var failNextSpeech = false
        var completion: ((SpeechOutcome) -> Unit)? = null
        override fun listen(onText: (String) -> Unit) { result = onText; listens.incrementAndGet(); state.value = VoiceState("Synthetic listening", listening = true) }
        override fun speak(text: String, onFinished: (SpeechOutcome) -> Unit) {
            spoken += text
            completion = onFinished
            state.value = if (failNextSpeech) {
                failNextSpeech = false; VoiceState("Synthetic TTS playback failed. Read the text on screen.")
            } else if (text.length > android.speech.tts.TextToSpeech.getMaxSpeechInputLength())
                VoiceState("Text is too long for one utterance. Read the text on screen.")
            else VoiceState("Synthetic speaking · no audio", speaking = true)
            if (!state.value.speaking) {
                val callback = completion; completion = null
                callback?.invoke(SpeechOutcome.FAILED)
            }
        }
        override fun stop() {
            stops++; state.value = VoiceState("Synthetic voice stopped")
            val callback = completion; completion = null; callback?.invoke(SpeechOutcome.CANCELLED)
        }
        override fun close() { closed = true; stop() }
        fun finish(outcome: SpeechOutcome = SpeechOutcome.COMPLETED) {
            state.value = VoiceState(if (outcome == SpeechOutcome.FAILED) "Synthetic TTS playback failed. Use the buttons." else "Synthetic speech finished")
            val callback = completion; completion = null; callback?.invoke(outcome)
        }
        fun final(text: String, duplicate: Boolean = false) {
            state.value = VoiceState("Synthetic final result")
            checkNotNull(result)(text); if (duplicate) checkNotNull(result)(text)
        }
    }
    @After fun cleanup() {
        setHardwareKeyboardIme(false)
        gates.forEach { it.countDown() }
        compose.runOnUiThread { settings.clear(); standaloneModel?.viewModelScope?.cancel(); voices.forEach { it.close() } }
        transport.dispatcher.executorService.shutdown()
        assertTrue(transport.dispatcher.executorService.awaitTermination(5, TimeUnit.SECONDS))
        transport.connectionPool.evictAll(); assertEquals(0, unexpected.get())
    }
    private fun enqueue(code: Int = 200, text: String = "Synthetic voice answer", delayed: Boolean = false): CountDownLatch? {
        val gate = if (delayed) CountDownLatch(1).also(gates::add) else null
        scripts.add(Script(code, text, gate)); return gate
    }
    private fun show(configure: Boolean = true) {
        if (configure) compose.runOnUiThread {
            settings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, "st-synthetic-voice-only", System.currentTimeMillis() / 1000 + 1200)
        }
        compose.setContent { CookingTheme { CookingApp(dependencies) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().isNotEmpty() }
        // Voice cases use an in-memory synthetic key.
        assertEquals(0, calls.size)
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup")); compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("start-cooking").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("start-cooking").performClick(); compose.confirmReviewAndStart()
        compose.waitUntil(5000) { spoken.size == 1 }
    }
    private fun draft(text: String) {
        compose.openCookingChat()
        compose.onNodeWithTag("cooking-question").performTextReplacement(text)
        compose.runOnIdle { assertEquals("Draft input must reach the ViewModel", text, vm.state.value.question) }
    }
    private fun ask(): (String) -> Unit {
        if (compose.onAllNodesWithTag("cooking-ai-sheet").fetchSemanticsNodes().isNotEmpty() &&
            !compose.onNodeWithTag("voice-listen").isDisplayed()) {
            compose.scrollToNode("cooking-chat-list", hasTestTag("voice-listen"))
        }
        compose.onNodeWithTag("voice-listen").performClick()
        compose.waitUntil(5000) { vm.voiceState.value.round != null && voice.state.value.listening }
        return checkNotNull(voice.result)
    }
    private fun settled() = compose.waitUntil(10_000) { !vm.aiState.value.running && vm.attempts.value.lastOrNull()?.outcome != "STARTED" }
    private fun next() { compose.onNodeWithTag("complete-step").performClick(); compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick() }
    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val run = InstrumentationRegistry.getArguments().getString("runId") ?: "stage5-offline"
        require(run.matches(Regex("[A-Za-z0-9_-]+")))
        val file = File(instrumentation.targetContext.filesDir, "screenshots/$run/$name-synthetic.png")
        file.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        File(file.parentFile, "$name-synthetic.json").writeText(buildJsonObject {
            put("synthetic", true); put("realModel", false); put("realAudio", false)
            put("requests", calls.size); put("speechAttempts", spoken.size)
            put("fontScale", compose.activity.resources.configuration.fontScale)
            put("widthDp", compose.activity.resources.configuration.screenWidthDp)
            put("heightDp", compose.activity.resources.configuration.screenHeightDp)
            put("imeVisible", androidx.core.view.ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true)
        }.toString())
    }

    @Test fun speechSubmitsOncePreservesDraftAndOnlyVoiceAnswersAutoSpeak() {
        show(); draft("Keep my typed draft"); compose.closeCookingChat()
        assertEquals(0, calls.size)
        enqueue(); ask()
        compose.runOnUiThread { voice.final("Synthetic spoken question", duplicate = true) }
        settled(); compose.waitUntil(5000) { spoken.size == 2 }
        assertEquals(1, calls.size); assertEquals("Keep my typed draft", vm.state.value.question)
        assertEquals("Synthetic voice answer", spoken.last())
        compose.onNodeWithTag("cooking-ai-sheet").assertIsDisplayed()
        compose.onNodeWithTag("cooking-question").assertTextContains("Keep my typed draft")
        compose.runOnUiThread { voice.finish() }; compose.waitForIdle(); assertEquals(1, listens.get())
        enqueue(text = "Synthetic typed answer")
        compose.onNodeWithContentDescription("Send").performClick(); settled()
        val history = inputs[1].getValue("history").jsonArray.map { it.jsonObject.getValue("text").jsonPrimitive.content }
        assertEquals(listOf("Synthetic spoken question", "Synthetic voice answer"), history)
        enqueue(text = "Synthetic explanation")
        compose.scrollToNode("cooking-chat-list", hasText("Explain step")); compose.onNodeWithText("Explain step").performClick(); settled()
        assertEquals(3, calls.size); assertEquals(2, spoken.size)
        compose.scrollToNode("cooking-chat-list", hasText("Synthetic explanation")); capture("voice-and-text")
    }

    @Test fun automaticStepsSurviveScrollingAndDoNotReplayAfterReturnOrRotation() {
        show(false); assertEquals(vm.state.value.step!!.instruction, spoken.single())
        compose.onNodeWithTag("voice-stop").assertIsDisplayed()
        val stops = voice.stops
        compose.scrollToNode("cooking-screen", hasTestTag("step-counter"))
        assertEquals(stops, voice.stops); assertTrue(voice.state.value.speaking)
        compose.onNodeWithTag("complete-step").performClick(); compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
        assertEquals(1, spoken.size); next(); compose.waitUntil(5000) { spoken.size == 2 }
        compose.onNodeWithContentDescription("Previous step").performClick()
        compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick(); compose.waitUntil(5000) { spoken.size == 3 }
        compose.onNodeWithContentDescription("Back").performClick(); compose.confirmReviewAndStart()
        compose.waitForIdle(); assertEquals(3, spoken.size)
        compose.activityRule.scenario.recreate()
        compose.runOnUiThread { compose.activity.setContent { CookingTheme { CookingApp(dependencies) } } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().isNotEmpty() }
        compose.scrollToNode("recipes-screen", hasText("Continue cooking")); compose.onNodeWithText("Continue cooking").performClick()
        compose.waitForIdle(); assertEquals(3, spoken.size); assertEquals(0, calls.size)
    }

    @Test fun editsAndStopRejectOldTranscriptsAndRecognitionFailureReturnsToIdle() {
        show(); draft("Original draft"); val old = ask(); draft("New draft")
        compose.runOnUiThread { old("Obsolete callback") }; compose.waitForIdle(); assertEquals(0, calls.size)
        val stopped = ask(); compose.onNodeWithTag("voice-stop").performClick()
        compose.runOnUiThread { stopped("Stopped callback") }; assertEquals(0, calls.size)
        ask(); compose.runOnUiThread { voice.state.value = VoiceState("Synthetic no speech match. Use text input.") }
        compose.waitUntil(5000) { vm.voiceState.value.round == null }
        compose.onNodeWithTag("voice-listen").assertIsEnabled()
        compose.onNodeWithTag("voice-status").assertTextContains("no speech match", substring = true)
        assertEquals("New draft", vm.state.value.question); assertEquals(3, listens.get())
    }

    @Test fun retryUsesOneExtraRequestAndTtsFailureNeverRetriesTheModel() {
        show(); enqueue(503); enqueue(text = "x".repeat(5000)); ask()
        compose.runOnUiThread { voice.final("Synthetic retry question") }; settled()
        assertEquals("SERVICE", vm.attempts.value.last().outcome)
        assertTrue(vm.aiState.value.toString(), vm.aiState.value.canRetry)
        val interrupted = ask()
        compose.waitForIdle(); compose.onNodeWithTag("cooking-chat-list").performScrollToIndex(0)
        compose.scrollToNode("cooking-chat-list", hasTestTag("ai-retry")); compose.onNodeWithTag("ai-retry").performClick(); settled()
        compose.waitUntil(5000) { spoken.size == 2 }
        compose.runOnUiThread { interrupted("Late transcript after manual retry") }
        assertEquals(2, calls.size); assertFalse(vm.aiState.value.canRetry)
        compose.onNodeWithTag("voice-status").assertTextContains("too long", substring = true)
        assertEquals(5000, vm.state.value.messages.last().text.length)
        compose.waitForIdle(); assertEquals(2, spoken.size); assertEquals(2, listens.get()); capture("tts-fallback")
    }

    @Test fun configurationAndStepChangesDiscardPendingAnswersAndDoNotResumeAudio() {
        show(); val gate = checkNotNull(enqueue(delayed = true)); ask()
        compose.runOnUiThread { voice.final("Old configuration question") }; compose.waitUntil(5000) { calls.size == 1 }
        compose.runOnUiThread { settings.clear() }; compose.waitUntil(5000) { !vm.aiState.value.running }
        gate.countDown(); settled(); assertTrue(calls.single().isCanceled()); assertEquals(1, spoken.size)
        ask(); compose.runOnUiThread { voice.final("Question after clearing") }; settled()
        assertEquals("NOT_CONFIGURED", vm.attempts.value.last().outcome); assertEquals(1, calls.size)
        compose.runOnUiThread { settings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, "st-synthetic-new", System.currentTimeMillis() / 1000 + 1200) }
        compose.waitForIdle(); val nextGate = checkNotNull(enqueue(delayed = true)); ask()
        compose.runOnUiThread { voice.final("Old step question") }; compose.waitUntil(5000) { calls.size == 2 }
        compose.closeCookingChat(); nextGate.countDown(); settled()
        assertTrue(calls.last().isCanceled())
        assertFalse(vm.state.value.messages.any { it.text == "Synthetic voice answer" })
        next(); compose.waitUntil(5000) { spoken.size == 2 }
        assertEquals(vm.state.value.step!!.instruction, spoken.last())
        assertFalse(vm.state.value.messages.any { it.text == "Synthetic voice answer" })
    }

    @Test fun backgroundAndTimerTransitionsStopAudioButTicksAndAiCancelKeepTimer() {
        show(); next(); compose.waitUntil(5000) { spoken.size == 2 }
        compose.scrollToNode("cooking-screen", hasText("Confirm timer condition")); compose.onNodeWithText("Confirm timer condition").performClick()
        compose.onNodeWithText("Start timer", useUnmergedTree = true).performClick(); compose.waitForIdle()
        val round = ask(); val timer = vm.state.value.timer!!
        compose.mainClock.advanceTimeBy(1200); compose.waitForIdle()
        assertNotNull(vm.voiceState.value.round); assertEquals(2, spoken.size)
        val gate = checkNotNull(enqueue(delayed = true)); compose.runOnUiThread { voice.final("Question before background") }
        compose.waitUntil(5000) { calls.size == 1 }
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { round("Late background transcript") }
        gate.countDown(); compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); settled()
        assertTrue(calls.single().isCanceled()); assertEquals(2, spoken.size)
        assertEquals(timer.timerId, vm.state.value.timer!!.timerId); assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        val listening = ask(); compose.runOnUiThread { vm.onEvent(CookingEvent.CancelTimer); listening("Old timer transcript") }
        compose.waitForIdle(); assertEquals(1, calls.size); assertEquals(2, spoken.size)
    }

    @Test fun invalidTranscriptsStayVisibleWithoutReplacingTheDraftOrSendingHttp() {
        show(false); draft("Preserved draft"); ask(); compose.runOnUiThread { voice.final(" ") }; settled()
        val text = "x".repeat(1001); ask(); compose.runOnUiThread { voice.final(text) }; settled()
        compose.scrollToNode("cooking-chat-list", hasTestTag("voice-transcript")); compose.onNodeWithTag("voice-transcript").assertTextEquals(text)
        assertEquals("Preserved draft", vm.state.value.question); assertEquals(0, calls.size)
        ask(); compose.runOnUiThread { voice.final("Unconfigured spoken question") }; settled()
        assertEquals("NOT_CONFIGURED", vm.attempts.value.last().outcome); assertEquals(0, calls.size)
    }

    @Test fun permissionResultsAreBoundToTheCurrentVoiceRoundWithoutOpeningTheMicrophone() {
        var pendingCode = -1
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { pendingCode = requestCode }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val model = CookingViewModel(dependencies.ai) { 0L }.also { standaloneModel = it }
        compose.runOnUiThread {
            val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run { open(PrototypeFixtures.normal); checkNotNull(beginSubmission()) }
            model.acceptPreview(preview)
        }
        compose.setContent { CookingTheme {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                val controls = rememberCookingVoice(model, dependencies, hasPermission = { false })
                Column {
                    CookingVoiceActions(controls)
                    CookingVoiceControls(controls, emptyList(), null)
                    TextButton(controls.stop, Modifier.testTag("permission-stop")) { Text("Stop") }
                }
            }
        } }
        compose.onNodeWithTag("voice-listen").performClick(); assertTrue(pendingCode >= 0)
        compose.onNodeWithTag("permission-stop").performClick()
        compose.onNodeWithTag("voice-listen").assertIsNotEnabled()
        compose.runOnUiThread { registry.dispatchResult(pendingCode, true) }; compose.waitForIdle(); assertEquals(0, listens.get())
        compose.onNodeWithTag("voice-listen").performClick()
        compose.runOnUiThread { registry.dispatchResult(pendingCode, false) }; compose.waitForIdle()
        compose.onNodeWithTag("voice-status").assertTextContains("Microphone denied", substring = true)
        compose.onNodeWithTag("voice-listen").performClick()
        compose.runOnUiThread { registry.dispatchResult(pendingCode, true) }; compose.waitForIdle(); assertEquals(1, listens.get())
        compose.onNodeWithTag("permission-stop").performClick(); assertEquals(0, calls.size)
    }

    @Test fun playbackFailureConfirmationAndRecreationNeverReplayOldAnswers() {
        show(); enqueue(); val duplicate = ask()
        assertFalse(voice.state.value.speaking)
        compose.onNodeWithTag("voice-listen").assertIsNotEnabled().performClick()
        assertEquals(1, listens.get())
        compose.runOnUiThread { voice.failNextSpeech = true; voice.final("Playback failure question") }
        settled(); compose.waitUntil(5000) { spoken.size == 2 }
        compose.onNodeWithTag("voice-status").assertTextContains("playback failed", substring = true)
        compose.runOnUiThread { duplicate("Repeated final callback") }
        assertEquals(1, calls.size); assertEquals("Synthetic voice answer", vm.state.value.messages.last().text)
        val gate = checkNotNull(enqueue(text = "Answer during confirmation", delayed = true)); ask()
        compose.runOnUiThread { voice.final("Confirmation question") }; compose.waitUntil(5000) { calls.size == 2 }
        compose.onNodeWithTag("voice-listen").assertIsNotEnabled()
        compose.scrollToNode("cooking-chat-list", hasText("Read aloud"))
        compose.onNodeWithText("Read aloud").assertIsNotEnabled()
        compose.runOnUiThread { vm.onEvent(CookingEvent.Next) }
        compose.onNodeWithTag("step-confirmation-dialog").assertIsDisplayed()
        assertTrue(vm.aiState.value.running)
        gate.countDown(); settled(); assertEquals("Answer during confirmation", vm.state.value.messages.last().text)
        compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
        compose.waitForIdle(); assertEquals(2, spoken.size)
        val rotationGate = checkNotNull(enqueue(delayed = true)); val stale = ask()
        compose.runOnUiThread { voice.final("Question before recreation") }; compose.waitUntil(5000) { calls.size == 3 }
        val previousVoice = voice
        compose.activityRule.scenario.recreate()
        compose.runOnUiThread {
            compose.activity.setContent { CookingTheme { CookingApp(dependencies) } }
            stale("Old Activity result")
        }
        rotationGate.countDown()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().isNotEmpty() }
        compose.scrollToNode("recipes-screen", hasText("Continue cooking")); compose.onNodeWithText("Continue cooking").performClick()
        settled(); assertTrue(previousVoice.closed); assertTrue(calls.last().isCanceled())
        assertEquals(3, calls.size); assertEquals(2, spoken.size)
    }

    @Test fun localCommandsConfirmOnceWithoutHttpAndOldSpeechCannotReopenMic() {
        show(false); draft("Keep draft")
        compose.onNodeWithTag("voice-listen").assertIsDisplayed()
        ask(); compose.runOnUiThread { voice.final("Next step", duplicate = true) }
        compose.waitUntil(5000) { spoken.size == 2 }
        assertEquals(0, vm.state.value.stepIndex); assertEquals("Keep draft", vm.state.value.question)
        assertEquals(1, listens.get()); assertEquals(0, calls.size)
        compose.onNodeWithTag("cooking-ai-sheet").assertDoesNotExist()
        compose.onNodeWithTag("step-confirmation-dialog").assertIsDisplayed()
        capture("command-confirmation")
        val oldCompletion = checkNotNull(voice.completion)
        compose.runOnUiThread { voice.finish() }
        compose.waitUntil(5000) { vm.voiceState.value.round?.purpose == CookingVoicePurpose.CONFIRMATION }
        assertEquals(2, listens.get())
        compose.runOnUiThread { voice.final("yes", duplicate = true); oldCompletion(SpeechOutcome.COMPLETED) }
        compose.waitUntil(5000) { spoken.size == 3 }
        assertEquals(1, vm.state.value.stepIndex); assertEquals(2, listens.get()); assertEquals(0, calls.size)
        assertEquals(vm.state.value.step!!.instruction, spoken.last())
        compose.onNodeWithTag("step-confirmation-dialog").assertDoesNotExist()
        capture("command-next-step")
        ask(); compose.runOnUiThread { voice.final("repeat this step") }
        compose.waitUntil(5000) { spoken.size == 4 }; assertEquals(0, calls.size)
        assertEquals(vm.state.value.step!!.instruction, spoken.last())
    }

    @Test fun failedPromptAndStoppedConfirmationKeepManualFallbackAndNeverAutoRetry() {
        show(false); ask(); compose.runOnUiThread { voice.final("done") }
        compose.waitUntil(5000) { spoken.size == 2 }
        compose.runOnUiThread { voice.finish(SpeechOutcome.FAILED) }
        compose.waitForIdle(); assertEquals(1, listens.get())
        compose.onNodeWithTag("voice-confirm-listen").assertIsEnabled().performClick()
        compose.waitUntil(5000) { listens.get() == 2 }
        val late = checkNotNull(voice.result)
        compose.onNodeWithTag("voice-stop").assertIsDisplayed().performClick()
        compose.runOnUiThread { late("yes") }
        assertEquals(0, vm.state.value.stepIndex)
        compose.onNodeWithTag("step-confirmation-dialog").assertIsDisplayed()
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        compose.waitUntil(5000) { listens.get() == 3 }
        compose.runOnUiThread { voice.final("not yes") }
        compose.onNodeWithTag("voice-confirm-status").assertTextContains("Say yes", substring = true)
        assertEquals(3, listens.get()); assertEquals(0, calls.size)
        capture("confirmation-fallback")
        compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
        assertEquals(1, vm.state.value.stepIndex)
    }

    @Test fun confirmationListeningTimesOutWithoutChangingStepAndCanBeCancelledByVoice() {
        show(false); ask(); compose.runOnUiThread { voice.final("next") }
        compose.waitUntil(5000) { spoken.size == 2 }
        compose.runOnUiThread { voice.finish() }
        compose.waitUntil(5000) { vm.voiceState.value.round != null }
        compose.waitUntil(15_000) { vm.voiceState.value.round == null }
        assertEquals(0, vm.state.value.stepIndex); assertEquals(2, listens.get())
        compose.onNodeWithTag("voice-confirm-status").assertTextContains("No confirmation heard", substring = true)
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        compose.waitUntil(5000) { listens.get() == 3 }
        compose.runOnUiThread { voice.final("no") }
        compose.onNodeWithTag("step-confirmation-dialog").assertDoesNotExist()
        assertEquals(0, vm.state.value.stepIndex); assertEquals(0, calls.size)
    }

    @Test fun pauseAndRecreationInvalidatePromptAndOldConfirmationWithoutResumingListening() {
        show(false); ask(); compose.runOnUiThread { voice.final("next") }
        compose.waitUntil(5000) { spoken.size == 2 }
        val oldCompletion = checkNotNull(voice.completion)
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.runOnUiThread { oldCompletion(SpeechOutcome.COMPLETED) }
        compose.waitForIdle(); assertEquals(1, listens.get())
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        compose.waitUntil(5000) { listens.get() == 2 }
        val late = checkNotNull(voice.result)
        compose.activityRule.scenario.recreate()
        compose.runOnUiThread { compose.activity.setContent { CookingTheme { CookingApp(dependencies) } }; late("yes") }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().isNotEmpty() }
        compose.scrollToNode("recipes-screen", hasText("Continue cooking")); compose.onNodeWithText("Continue cooking").performClick()
        compose.onNodeWithTag("step-confirmation-dialog").assertIsDisplayed()
        assertEquals(0, vm.state.value.stepIndex); assertEquals(2, listens.get()); assertEquals(2, spoken.size)
        compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
    }

    @Test fun manualDialogDoesNotAutoListenAndConfigurationChangeRejectsOldVoiceYes() {
        show(false); compose.onNodeWithTag("complete-step").performClick()
        assertEquals(0, listens.get()); assertEquals(1, spoken.size)
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        compose.waitUntil(5000) { listens.get() == 1 }
        val old = checkNotNull(voice.result)
        compose.runOnUiThread { settings.clear() }
        compose.waitUntil(5000) { vm.voiceState.value.round == null }
        compose.runOnUiThread { old("yes") }
        assertEquals(0, vm.state.value.stepIndex)
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        compose.waitUntil(5000) { listens.get() == 2 }
        compose.runOnUiThread { voice.final("no") }
        assertNull(vm.state.value.pending); assertEquals(0, calls.size)
    }

    @Test fun chatComposerAndCloseRemainReachableWithKeyboard() {
        show(false)
        setHardwareKeyboardIme(true)
        compose.openCookingChat()
        compose.onNodeWithTag("cooking-question").performClick().performTextInput("Keep typing")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val serviceInfo = automation.serviceInfo
        val initialFlags = serviceInfo.flags
        serviceInfo.flags = initialFlags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = serviceInfo
        try {
            compose.waitUntil(5000) { automation.windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD } }
        } finally {
            serviceInfo.flags = initialFlags
            automation.serviceInfo = serviceInfo
        }
        automation.waitForIdle(500, 5_000)
        compose.waitForIdle()
        capture("cooking-chat-keyboard")
        listOf("cooking-ai-send", "cooking-ai-close").forEach { tag ->
            val node = compose.onNodeWithTag(tag)
            node.assertIsDisplayed()
            val full = node.getUnclippedBoundsInRoot()
            val visible = node.fetchSemanticsNode().boundsInRoot
            assertTrue("$tag touch target: $full", (full.bottom - full.top).value + 0.01f >= 48f)
            assertEquals("$tag must remain fully visible above the IME", (full.bottom - full.top).value *
                compose.activity.resources.displayMetrics.density, visible.height, 1f)
        }
        compose.closeCookingChat()
        compose.onNodeWithTag("complete-step").assertIsDisplayed()
        assertEquals("Keep typing", vm.state.value.question)
        compose.openCookingChat()
        ask(); compose.runOnUiThread { voice.final("I am done") }
        compose.waitUntil(5000) { spoken.size == 2 }
        compose.onNodeWithTag("voice-confirm-listen").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Confirm", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel", useUnmergedTree = true).assertIsDisplayed()
        capture("fixed-entry-dialog")
        compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
    }

    @Test fun missingAutomaticPermissionDoesNotRequestPermissionOrListen() {
        var granted = true
        var permissionRequests = 0
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                permissionRequests++
            }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val model = CookingViewModel(dependencies.ai) { 0L }.also { standaloneModel = it }
        compose.runOnUiThread {
            val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run { open(PrototypeFixtures.normal); checkNotNull(beginSubmission()) }
            model.acceptPreview(preview)
        }
        compose.setContent { CookingTheme {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                val controls = rememberCookingVoice(model, dependencies, hasPermission = { granted })
                Column {
                    CookingVoiceActions(controls)
                    CookingVoiceControls(controls, emptyList(), null)
                }
            }
        } }
        compose.onNodeWithTag("voice-listen").performClick()
        compose.runOnUiThread { voice.final("next step") }
        compose.waitUntil(5000) { spoken.size == 2 }
        compose.runOnUiThread { granted = false; voice.finish() }
        compose.waitUntil(5000) { model.state.value.notice?.contains("permission is unavailable") == true }
        assertEquals(1, listens.get()); assertEquals(0, permissionRequests)
        assertNotNull(model.state.value.pending); assertNull(model.voiceState.value.round)
        compose.runOnUiThread { model.onEvent(CookingEvent.Confirm) }
        assertEquals(1, model.state.value.stepIndex); assertEquals(0, calls.size)
    }

    @Test fun finalConfirmationSpeaksOnceAndCompletionOnlyOffersStop() {
        show(false)
        repeat(vm.state.value.recipe!!.steps.lastIndex) { next() }
        ask(); compose.runOnUiThread { voice.final("done") }
        compose.waitUntil(5000) { vm.voiceState.value.speech == null && voice.completion != null }
        compose.runOnUiThread { voice.finish() }
        compose.waitUntil(5000) { vm.voiceState.value.round?.purpose == CookingVoicePurpose.CONFIRMATION }
        compose.runOnUiThread { voice.final("yes", duplicate = true) }
        compose.waitUntil(5000) { spoken.last() == "Cooking session complete." }
        assertTrue(vm.state.value.completed)
        assertEquals(1, spoken.count { it == "Cooking session complete." })
        compose.onNodeWithTag("voice-listen").assertDoesNotExist()
        compose.onNodeWithTag("voice-stop").assertIsDisplayed().performClick()
        compose.onNodeWithTag("voice-stop").assertDoesNotExist()
        assertEquals(0, calls.size)
    }
}
