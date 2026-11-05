package com.group26.aicooking

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.*
import com.group26.aicooking.camera.FixedCameraCaptureController
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.CookingApp
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.preparation.ChecklistGeneration
import com.group26.aicooking.ui.preparation.PreparationChecklistViewModel
import com.group26.aicooking.ui.theme.CookingTheme
import com.group26.aicooking.voice.FixedVoiceController
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Real CookingApp + shared Settings + direct HTTP client; synthetic recipes/responses, no model or audio. */
class DirectModelUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val now = AtomicLong(System.currentTimeMillis() / 1000)
    private val settings = ModelApiSettings { now.get() }
    private data class Script(val code: Int, val body: String, val gate: CountDownLatch? = null)
    private val scripts = ConcurrentLinkedQueue<Script>()
    private val gates = mutableListOf<CountDownLatch>()
    private val calls = CopyOnWriteArrayList<Call>()
    private val inputs = CopyOnWriteArrayList<JsonObject>()
    private val unexpected = AtomicInteger()
    private val checklistCalls = AtomicInteger()
    private var checklistGate: CountDownLatch? = null
    private val transport = OkHttpClient.Builder().dns(object : Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> = throw IOException("Offline test forbids DNS")
    })
        .addInterceptor { chain ->
            val wire = Buffer().also { checkNotNull(chain.request().body).writeTo(it) }.readUtf8()
            val messages = AiResponseParser.json.parseToJsonElement(wire).jsonObject.getValue("messages").jsonArray
            val input = AiResponseParser.json.parseToJsonElement(messages[1].jsonObject.getValue("content").jsonPrimitive.content).jsonObject
            // Preparation has its own tests; exercise its real request with an empty offline result here.
            if ("draftRevision" in input && "question" !in input) {
                checklistCalls.incrementAndGet()
                checklistGate?.let { check(it.await(30, TimeUnit.SECONDS)) }
                return@addInterceptor emptyChecklistResponse(chain)
            }
            val script = scripts.poll() ?: run {
                unexpected.incrementAndGet(); throw IOException("Unscripted offline request")
            }
            inputs += input
            calls += chain.call()
            if (script.gate != null && !script.gate.await(30, TimeUnit.SECONDS)) throw IOException("Offline gate timed out")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(script.code)
                .message("Synthetic offline response").body(script.body.toResponseBody("application/json".toMediaType())).build()
            // No chain.proceed: no DNS/socket/provider can be used by this transport.
        }.build()
    private val client = DirectModelAiClient(settings, transport)
    private val dependencies = AppDependencies(client, settings, false, { FixedVoiceController() },
        { FixedCameraCaptureController() }, DemoRecipeDataSource(),
            { com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository() },
            { com.group26.aicooking.data.demo.InMemoryFavoriteRepository() })
    private val vm get() = ViewModelProvider(compose.activity)[CookingViewModel::class.java]

    @Before fun show() {
        setHardwareKeyboardIme(false)
        compose.runOnUiThread {
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        compose.setContent { CookingTheme { CookingApp(dependencies) } }
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("recipe-card-demo-tomato-soup").fetchSemanticsNodes().isNotEmpty() }
    }
    @After fun cleanup() {
        gates.forEach { it.countDown() }
        compose.runOnUiThread { settings.clear(); vm.cancelAi() }
        transport.dispatcher.executorService.shutdown()
        assertTrue(transport.dispatcher.executorService.awaitTermination(5, TimeUnit.SECONDS))
        transport.connectionPool.evictAll()
        assertEquals("Unscripted request attempted", 0, unexpected.get())
    }
    private fun enqueue(code: Int = 200, answer: String = "Synthetic offline answer", malformed: Boolean = false,
        delayed: Boolean = false): CountDownLatch? {
        val gate = if (delayed) CountDownLatch(1).also(gates::add) else null
        val body = if (malformed) "{invalid synthetic JSON" else buildJsonObject {
            put("model", "synthetic-ui-provider")
            putJsonArray("choices") { add(buildJsonObject {
                put("finish_reason", "stop")
                putJsonObject("message") { put("content", buildJsonObject {
                    put("message", answer); put("proposedAction", JsonNull)
                }.toString()) }
            }) }
            putJsonObject("usage") { put("prompt_tokens", 24); put("completion_tokens", 8) }
        }.toString()
        scripts.add(Script(code, body, gate))
        return gate
    }
    private fun configureThroughSettings(entryTag: String = "nav-settings") {
        compose.onNodeWithTag(entryTag).performClick()
        compose.scrollToNode("settings-screen", hasTestTag("ai-temporary-key"))
        compose.onNodeWithTag("ai-temporary-key").performTextReplacement("st-synthetic-ui-only")
        compose.onNodeWithTag("ai-key-expiry").performScrollTo().performTextReplacement((now.get() + 1200).toString())
        compose.hideKeyboard(); compose.scrollToNode("settings-screen", hasText("Save settings"))
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(500, 5_000)
        val fields = listOf("ai-api-base-url", "ai-model", "ai-temporary-key", "ai-key-expiry").associateWith { tag ->
            val value = compose.onNodeWithTag(tag).fetchSemanticsNode().config
                .getOrElse(androidx.compose.ui.semantics.SemanticsProperties.EditableText) { androidx.compose.ui.text.AnnotatedString("<missing>") }.text
            if (tag == "ai-temporary-key") "length=${value.length}" else value
        }
        compose.onNodeWithText("Save settings").assertIsEnabled()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { assertTrue(it()) }
        compose.runOnIdle { assertTrue("Settings setup failed: $fields; test clock=${now.get()}", settings.state.value.configured) }
        compose.scrollToNode("settings-screen", hasText("Ready to try"))
        compose.onNodeWithText("Ready to try").assertIsDisplayed()
        assertTrue(settings.state.value.configured)
        assertEquals(0, calls.size)
        compose.onNodeWithContentDescription("Back").performClick()
    }
    @Test fun checklistSettingsReturnRequiresManualGenerationAndConfigurationChangeCancelsIt() {
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("confirm-review").performClick()
        val prep = ViewModelProvider(compose.activity)[PreparationChecklistViewModel::class.java]
        compose.waitUntil { prep.state.value.generation == ChecklistGeneration.UNAVAILABLE }
        assertEquals(0, prep.state.value.attempts)
        compose.scrollToNode("preparation-screen", hasTestTag("preparation-settings"))
        configureThroughSettings("preparation-settings")
        assertEquals(0, checklistCalls.get())
        val gate = CountDownLatch(1).also(gates::add); checklistGate = gate
        compose.scrollToNode("preparation-screen", hasTestTag("preparation-generate"))
        compose.onNodeWithTag("preparation-generate").performClick()
        compose.waitUntil(5000) { checklistCalls.get() == 1 }
        compose.runOnIdle { settings.clear() }
        compose.waitUntil(5000) { prep.state.value.generation == ChecklistGeneration.CANCELLED }
        gate.countDown()
        compose.waitUntil(5000) { prep.attempts.value.lastOrNull()?.outcome != "STARTED" }
        assertEquals(1, prep.state.value.attempts)
        assertTrue(prep.state.value.items.all { it.originalSuggestion == null })
        assertEquals(1, checklistCalls.get())
    }
    private fun openCooking(timer: Boolean = false) {
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("start-cooking").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("start-cooking").performClick()
        compose.confirmReviewAndStart()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("cooking-screen").fetchSemanticsNodes().isNotEmpty() }
        if (timer) {
            nextStep()
            compose.scrollToNode("cooking-screen", hasText("Confirm timer condition"))
            compose.onNodeWithText("Confirm timer condition").performClick()
            compose.onNodeWithText("Start timer", useUnmergedTree = true).performClick()
            compose.waitUntil(5000) { vm.state.value.timer?.status == TimerStatus.RUNNING }
        }
    }
    private fun nextStep() {
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
        compose.waitForIdle()
    }
    private fun edit(text: String) {
        compose.scrollToNode("cooking-screen", hasTestTag("cooking-question"))
        compose.onNodeWithTag("cooking-question").performTextReplacement(text)
        compose.runOnIdle { assertEquals("The editor must update the current ViewModel before continuing", text, vm.state.value.question) }
        compose.hideKeyboard()
        compose.runOnIdle { assertEquals("Hiding the keyboard must keep the typed draft", text, vm.state.value.question) }
    }
    private fun send(text: String = "Explain this step") {
        val previousAttempts = vm.attempts.value.size
        edit(text)
        compose.scrollToNode("cooking-screen", hasContentDescription("Send"))
        compose.onNodeWithContentDescription("Send").assertIsDisplayed().assertIsEnabled()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.waitUntil(5000) { vm.attempts.value.size > previousAttempts }
    }
    private fun settled() { compose.waitUntil(10_000) { !vm.aiState.value.running && vm.attempts.value.lastOrNull()?.outcome != "STARTED" } }
    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val runId = checkNotNull(InstrumentationRegistry.getArguments().getString("runId"))
        require(runId.matches(Regex("[A-Za-z0-9_-]+")))
        val file = File(instrumentation.targetContext.filesDir, "screenshots/$runId/$name.png")
        file.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        File(file.parentFile, "$name.json").writeText(JSONObject().put("synthetic", true).put("realModel", false)
            .put("realAudio", false).put("frame", "CookingApp + DirectModelAiClient + terminal in-memory transport")
            .put("requests", calls.size).toString(2))
    }

    @Test fun settingsToRecipeToDirectAnswerUsesOneSharedConfiguration() {
        configureThroughSettings(); openCooking(); enqueue()
        val before = vm.state.value
        send(); settled()
        compose.scrollToNode("cooking-screen", hasText("Synthetic offline answer"))
        compose.onNodeWithText("Synthetic offline answer").assertIsDisplayed()
        assertEquals(1, calls.size)
        assertEquals(before.previewId, vm.state.value.previewId)
        assertEquals(before.step, vm.state.value.step)
        assertNull(vm.state.value.timer)
        assertEquals(before.preview!!.rawText, inputs.single().getValue("rawText").jsonPrimitive.content)
        assertEquals("synthetic-ui-provider", vm.attempts.value.single().model)
        capture("direct-answer-synthetic")
    }

    @Test fun unconfiguredAndExpiredRequestsStayLocalAndManualCookingRemainsAvailable() {
        openCooking(); send(); settled()
        compose.scrollToNode("cooking-screen", hasTestTag("ai-error"))
        compose.onNodeWithTag("ai-error").assertTextContains("not configured", substring = true)
        assertFalse(vm.aiState.value.canRetry)
        compose.runOnUiThread {
            settings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, "st-synthetic-expiry", now.get() + 1200)
        }
        compose.waitForIdle(); now.addAndGet(1200)
        send("Expired question"); settled()
        compose.scrollToNode("cooking-screen", hasTestTag("ai-error"))
        compose.onNodeWithTag("ai-error").assertTextContains("expired", substring = true)
        assertEquals(0, calls.size)
        assertFalse(vm.aiState.value.error!!.contains("usage may have occurred"))
        nextStep(); assertEquals(1, vm.state.value.stepIndex)
    }

    @Test fun httpAndMalformedErrorsShowCorrectRetryEligibility() {
        configureThroughSettings(); openCooking()
        for ((status, outcome) in listOf(401 to "ACCESS_DENIED", 429 to "LIMIT", 503 to "SERVICE", 200 to "INVALID_RESPONSE")) {
            enqueue(status, malformed = status == 200)
            send("Synthetic status $status"); settled()
            compose.scrollToNode("cooking-screen", hasTestTag("ai-error"))
            compose.onNodeWithTag("ai-error").assertTextContains("usage may have occurred", substring = true)
            assertEquals(outcome, vm.attempts.value.last().outcome)
            assertEquals(status == 503, vm.aiState.value.canRetry)
            if (status == 503) {
                compose.scrollToNode("cooking-screen", hasTestTag("ai-retry")); compose.onNodeWithTag("ai-retry").assertIsDisplayed()
            } else compose.onNodeWithTag("ai-retry").assertDoesNotExist()
        }
        assertEquals(4, calls.size)
        capture("direct-error-synthetic")
    }

    @Test fun manualRetryIsOneNewAttemptWithTheSameTimerSnapshot() {
        configureThroughSettings(); openCooking(timer = true)
        enqueue(503); enqueue(answer = "Synthetic retried answer")
        send(); settled()
        val first = vm.attempts.value.single()
        val timer = vm.state.value.timer!!
        compose.scrollToNode("cooking-screen", hasTestTag("ai-retry")); compose.onNodeWithTag("ai-retry").performClick()
        settled()
        compose.scrollToNode("cooking-screen", hasText("Synthetic retried answer"))
        compose.onNodeWithText("Synthetic retried answer").assertIsDisplayed()
        assertEquals(2, calls.size)
        assertEquals(inputs.first(), inputs.last())
        assertEquals(first.requestId, vm.attempts.value.last().retryOfRequestId)
        assertNotEquals(first.requestId, vm.attempts.value.last().requestId)
        assertEquals(timer.timerId, vm.state.value.timer!!.timerId)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        compose.onNodeWithTag("ai-retry").assertDoesNotExist()
    }

    @Test fun cancelAndDuplicateSendPreserveDraftAndRunningTimer() {
        configureThroughSettings(); openCooking(timer = true)
        val gate = checkNotNull(enqueue(answer = "Synthetic late answer", delayed = true))
        send(); compose.waitUntil(5000) { calls.size == 1 }
        edit("New unsent draft")
        compose.onNodeWithContentDescription("Send").assertIsNotEnabled()
        compose.scrollToNode("cooking-screen", hasText("Cancel AI request")); compose.onNodeWithText("Cancel AI request").performClick()
        gate.countDown(); settled()
        assertTrue(calls.single().isCanceled())
        assertEquals(1, calls.size)
        assertTrue(vm.aiState.value.error!!.contains("usage may have occurred"))
        assertEquals("New unsent draft", vm.state.value.question)
        assertFalse(vm.state.value.messages.any { it.text == "Synthetic late answer" })
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
    }

    @Test fun configurationObserverCancelsInFlightRequestAndSettingsClearBlocksNextQuestion() {
        configureThroughSettings(); openCooking()
        val gate = checkNotNull(enqueue(answer = "Synthetic stale config answer", delayed = true))
        send(); compose.waitUntil(5000) { calls.size == 1 }
        compose.runOnUiThread { settings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, "st-synthetic-replaced", now.get() + 1200) }
        compose.waitUntil(5000) { !vm.aiState.value.running }
        gate.countDown(); settled()
        assertTrue(calls.single().isCanceled())
        assertFalse(vm.state.value.messages.any { it.text == "Synthetic stale config answer" })
        // Return through the actual navigation stack to Settings; keep the accepted cooking session.
        repeat(3) { compose.onNodeWithContentDescription("Back").performClick(); compose.waitForIdle() }
        compose.onNodeWithTag("nav-settings").performClick()
        compose.scrollToNode("settings-screen", hasText("Clear settings")); compose.onNodeWithText("Clear settings").performClick()
        assertFalse(settings.state.value.configured)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.scrollToNode("recipes-screen", hasText("Continue cooking")); compose.onNodeWithText("Continue cooking").performClick()
        send("Question after clearing"); settled()
        assertEquals("NOT_CONFIGURED", vm.attempts.value.last().outcome)
        assertEquals(1, calls.size)
        assertFalse(vm.aiState.value.canRetry)
    }

    @Test fun leavingAndChangingStepDiscardLateAnswers() {
        configureThroughSettings(); openCooking(timer = true)
        var gate = checkNotNull(enqueue(answer = "Synthetic old page answer", delayed = true))
        send(); compose.waitUntil(5000) { calls.size == 1 }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(5000) { !vm.aiState.value.running }
        gate.countDown(); settled()
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        assertFalse(vm.state.value.messages.any { it.text == "Synthetic old page answer" })
        compose.confirmReviewAndStart()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("cooking-screen").fetchSemanticsNodes().isNotEmpty() }
        gate = checkNotNull(enqueue(answer = "Synthetic old step answer", delayed = true))
        send(); compose.waitUntil(5000) { calls.size == 2 }
        nextStep(); gate.countDown(); settled()
        assertEquals(2, vm.state.value.stepIndex)
        assertFalse(vm.state.value.messages.any { it.text == "Synthetic old step answer" })
        assertTrue(calls.all { it.isCanceled() })
    }

    @Test fun newDraftDuringFailureCannotBeOverwrittenOrRetried() {
        configureThroughSettings(); openCooking()
        val gate = checkNotNull(enqueue(503, delayed = true))
        send("Original failed question"); compose.waitUntil(5000) { calls.size == 1 }
        edit("New unsent question"); gate.countDown(); settled()
        assertEquals("Original failed question", vm.aiState.value.failedInput)
        assertEquals("New unsent question", vm.state.value.question)
        assertFalse(vm.aiState.value.canRetry)
        compose.onNodeWithTag("ai-retry").assertDoesNotExist()
        assertEquals(1, calls.size)
    }
}
