package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.prototype.StepTimerInput
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Real ViewModel -> AiTask -> direct client -> parser, with a terminal in-memory HTTP interceptor. */
@OptIn(ExperimentalCoroutinesApi::class)
class DirectCookingIntegrationTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val models = mutableListOf<CookingViewModel>()
    private val gates = mutableListOf<CountDownLatch>()
    private val calls = CopyOnWriteArrayList<Call>()
    private val inputs = CopyOnWriteArrayList<JsonObject>()
    private var now = 1000L
    private var timerNow = 0L
    private val settings = ModelApiSettings { now }
    private var respond: (Interceptor.Chain) -> Response = { error("Unscripted offline request") }
    private val transport = OkHttpClient.Builder().dns(object : Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> = error("DNS forbidden in offline test")
    })
        .addInterceptor { chain ->
            val handler = respond
            calls += chain.call()
            val wire = Buffer().also { checkNotNull(chain.request().body).writeTo(it) }.readUtf8()
            val messages = AiResponseParser.json.parseToJsonElement(wire).jsonObject.getValue("messages").jsonArray
            inputs += AiResponseParser.json.parseToJsonElement(messages[1].jsonObject.getValue("content").jsonPrimitive.content).jsonObject
            handler(chain) // Never chain.proceed: this is the end of the HTTP path.
        }.build()
    private val client = DirectModelAiClient(settings, transport)

    @Before fun setup() { Dispatchers.setMain(main) }
    @After fun cleanup() {
        gates.forEach { it.countDown() }
        runBlocking(main) { models.forEach { it.viewModelScope.cancel() } }
        transport.dispatcher.executorService.shutdown()
        assertTrue(transport.dispatcher.executorService.awaitTermination(5, TimeUnit.SECONDS))
        transport.connectionPool.evictAll()
        Dispatchers.resetMain()
        main.close()
    }
    private fun configure(key: String = "st-offline-integration") =
        settings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, key, now + 1200)
    private fun model(): CookingViewModel {
        val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run {
            open(PrototypeFixtures.normal)
            updateStep("soup-1") { it.copy(timer = StepTimerInput.from(60), condition = "Synthetic test start condition") }
            checkNotNull(beginSubmission())
        }
        return CookingViewModel(client) { timerNow }.also { models += it; it.acceptPreview(preview) }
    }
    private fun ask(vm: CookingViewModel, question: String = "Explain this step") {
        vm.onEvent(CookingEvent.Question(question)); vm.onEvent(CookingEvent.Send)
    }
    private suspend fun await(check: () -> Boolean) { withTimeout(5000) { while (!check()) delay(5) } }
    private suspend fun settled(vm: CookingViewModel) = await {
        !vm.aiState.value.running && vm.attempts.value.lastOrNull()?.outcome != "STARTED"
    }
    private fun reply(chain: Interceptor.Chain, code: Int = 200, text: String = "Synthetic direct answer"): Response {
        val body = buildJsonObject {
            put("model", "synthetic-provider-model")
            putJsonArray("choices") { add(buildJsonObject {
                put("finish_reason", "stop")
                putJsonObject("message") { put("content", buildJsonObject {
                    put("message", text); put("proposedAction", JsonNull)
                }.toString()) }
            }) }
            putJsonObject("usage") { put("prompt_tokens", 20); put("completion_tokens", 5) }
        }
        return Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code)
            .message("Offline response").body(body.toString().toResponseBody("application/json".toMediaType())).build()
    }
    private fun delayed(): CountDownLatch = CountDownLatch(1).also { gate ->
        gates += gate
        respond = { chain ->
            check(gate.await(5, TimeUnit.SECONDS)) { "Offline gate not released" }
            reply(chain, text = "Late answer must not be accepted")
        }
    }

    @Test fun acceptedAnswerKeepsContextTimerHistoryAndProviderMetadata() = runBlocking(main) {
        configure(); respond = { reply(it) }
        val vm = model()
        val before = vm.state.value
        ask(vm); settled(vm)
        assertEquals("Synthetic direct answer", vm.state.value.messages.last().text)
        assertEquals(before.previewId, vm.state.value.previewId)
        assertEquals(before.step, vm.state.value.step)
        assertNull(vm.state.value.timer)
        val sent = inputs.single()
        assertEquals(before.preview!!.rawText, sent.getValue("rawText").jsonPrimitive.content)
        assertEquals(before.step!!.instruction, sent.getValue("currentInstruction").jsonPrimitive.content)
        assertEquals("WAITING", sent.getValue("timerStatus").jsonPrimitive.content)
        assertEquals(0, sent.getValue("history").jsonArray.size)
        assertEquals("ACCEPTED", vm.attempts.value.single().outcome)
        assertEquals("synthetic-provider-model", vm.attempts.value.single().model)
        assertEquals(AiUsage(20, 5), vm.attempts.value.single().usage)
        repeat(4) { ask(vm, "Follow up $it"); settled(vm) }
        assertEquals(6, inputs.last().getValue("history").jsonArray.size)
        assertEquals(5, calls.size)
    }

    @Test fun voiceRoundUsesTheRealDirectChainAndRetrySpeaksOnceWithoutChangingTheDraft() = runBlocking(main) {
        configure(); respond = { reply(it, 503) }
        val vm = model(); vm.enterPage()
        vm.voiceState.value.speech?.let { vm.takeSpeech(it.id) }
        vm.onEvent(CookingEvent.Question("Existing typed draft"))
        val round = checkNotNull(vm.beginVoiceInput())
        vm.submitVoiceTranscript(round, "Synthetic spoken question")
        vm.submitVoiceTranscript(round, "Duplicate final callback")
        settled(vm); assertEquals(1, calls.size); assertTrue(vm.aiState.value.canRetry)
        assertNull(vm.voiceState.value.speech)
        respond = { reply(it) }; vm.retryAi(); settled(vm)
        assertEquals(2, calls.size); assertEquals(inputs.first(), inputs.last())
        assertEquals("Existing typed draft", vm.state.value.question)
        val speech = checkNotNull(vm.voiceState.value.speech)
        assertEquals(vm.attempts.value.last().requestId, speech.id)
        assertEquals("Synthetic direct answer", vm.takeSpeech(speech.id)?.text)
        assertNull(vm.takeSpeech(speech.id)); vm.retryAi(); assertEquals(2, calls.size)
    }

    @Test fun invalidVoiceQuestionsAndUnavailableConfigurationNeverReachTheTransport() = runBlocking(main) {
        val vm = model(); vm.enterPage()
        vm.voiceState.value.speech?.let { vm.takeSpeech(it.id) }
        for (question in listOf(" ", "x".repeat(1001), "Unconfigured question")) {
            vm.submitVoiceTranscript(checkNotNull(vm.beginVoiceInput()), question); settled(vm)
        }
        assertEquals("NOT_CONFIGURED", vm.attempts.value.last().outcome)
        configure(); now += 1200
        vm.submitVoiceTranscript(checkNotNull(vm.beginVoiceInput()), "Expired question"); settled(vm)
        assertEquals("KEY_EXPIRED", vm.attempts.value.last().outcome)
        assertEquals(0, calls.size); assertNull(vm.voiceState.value.speech)
    }

    @Test fun localErrorsNeverReachTransportAndManualStepsStillWork() = runBlocking(main) {
        val vm = model()
        ask(vm); settled(vm)
        assertEquals("NOT_CONFIGURED", vm.attempts.value.last().outcome)
        assertFalse(vm.aiState.value.error!!.contains("usage may have occurred"))
        configure(); now += 1200
        ask(vm); settled(vm)
        assertEquals("KEY_EXPIRED", vm.attempts.value.last().outcome)
        configure(); ask(vm, "x".repeat(1001))
        assertNotNull(vm.state.value.notice)
        assertEquals(0, calls.size)
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        assertEquals(1, vm.state.value.stepIndex)
    }

    @Test fun manualRetryUsesTheOriginalSnapshotAndNewIdentityWhileTimerTicks() = runBlocking(main) {
        configure(); respond = { reply(it, 503) }
        val vm = model()
        vm.onEvent(CookingEvent.StartTimer); vm.onEvent(CookingEvent.Confirm)
        ask(vm); settled(vm)
        val first = vm.attempts.value.single()
        val snapshot = inputs.single()
        assertTrue(vm.aiState.value.canRetry)
        assertTrue(vm.aiState.value.error!!.contains("usage may have occurred"))
        timerNow = 2000; vm.onCookingVisible()
        vm.retryAi(); settled(vm); vm.retryAi()
        assertEquals(2, calls.size)
        assertEquals(snapshot, inputs.last())
        assertNotEquals(first.requestId, vm.attempts.value.last().requestId)
        assertEquals(first.requestId, vm.attempts.value.last().retryOfRequestId)
        assertFalse(vm.aiState.value.canRetry)
        assertEquals(58, vm.state.value.timer!!.remainingSeconds)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
    }

    @Test fun editingANewDraftKeepsItAndRemovesTheFailedRetry() = runBlocking(main) {
        configure(); val gate = delayed()
        respond = { chain -> check(gate.await(5, TimeUnit.SECONDS)); reply(chain, 503) }
        val vm = model()
        ask(vm, "Original question"); await { calls.size == 1 }
        vm.onEvent(CookingEvent.Question("New unsent draft"))
        gate.countDown(); settled(vm)
        vm.retryAi()
        assertEquals("Original question", vm.aiState.value.failedInput)
        assertEquals("New unsent draft", vm.state.value.question)
        assertFalse(vm.aiState.value.canRetry)
        assertEquals(1, calls.size)
    }

    @Test fun configurationChangesClearOldRequestsAndRetriesAndFreshRequestsUseNewKey() = runBlocking(main) {
        for (clear in listOf(false, true)) {
            configure(); val gate = delayed(); val vm = model()
            val previousCalls = calls.size
            ask(vm); await { calls.size == previousCalls + 1 }
            if (clear) settings.clear() else configure("st-offline-replaced")
            vm.onAiConfigurationChanged() // The real Compose revision observer is covered on device.
            gate.countDown(); settled(vm)
            assertTrue(calls.last().isCanceled())
            assertFalse(vm.state.value.messages.any { !it.fromUser })
            vm.retryAi(); assertEquals(previousCalls + 1, calls.size)
            configure("st-offline-fresh")
            respond = { chain ->
                assertEquals("Bearer st-offline-fresh", chain.request().header("Authorization"))
                reply(chain, 503)
            }
            ask(vm); settled(vm); assertTrue(vm.aiState.value.canRetry)
            settings.clear(); vm.onAiConfigurationChanged(); vm.retryAi()
            assertFalse(vm.aiState.value.canRetry)
            assertEquals(previousCalls + 2, calls.size)
        }
    }

    @Test fun cancellingLeavingAndChangingStepDiscardLateRepliesAndKeepTimerRules() = runBlocking(main) {
        for (change in listOf("cancel", "leave", "step")) {
            configure(); val gate = delayed(); val vm = model(); val leave = vm.enterPage()
            vm.onEvent(CookingEvent.StartTimer); vm.onEvent(CookingEvent.Confirm)
            val count = calls.size
            ask(vm); await { calls.size == count + 1 }
            when (change) {
                "cancel" -> vm.cancelAi()
                "leave" -> leave()
                else -> { vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm) }
            }
            if (change != "step") {
                assertTrue(vm.aiState.value.error!!.contains("usage may have occurred"))
                assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
            } else assertNull(vm.state.value.timer)
            gate.countDown(); settled(vm)
            assertTrue(calls.last().isCanceled())
            assertFalse(vm.state.value.messages.any { it.text == "Late answer must not be accepted" })
            assertEquals("CANCELLED_USAGE_UNCONFIRMED", vm.attempts.value.last().outcome)
        }
    }
    @Test fun localCommandsNeverReachDirectTransportWithMissingOrExpiredConfiguration() = runBlocking(main) {
        for (expired in listOf(false, true)) {
            if (expired) { configure(); now += 1201 }
            val vm = model(); vm.enterPage()
            vm.voiceState.value.speech?.let { vm.takeSpeech(it.id) }
            vm.submitVoiceTranscript(checkNotNull(vm.beginVoiceInput()), "repeat this step")
            assertEquals(vm.state.value.step!!.instruction, vm.voiceState.value.speech!!.text)
            vm.submitVoiceTranscript(checkNotNull(vm.beginVoiceInput()), "next step")
            assertEquals(1, vm.state.value.stepIndex)
            assertEquals(listOf("repeat this step", "next step"), vm.state.value.messages.filter { it.fromUser }.map { it.text })
            assertEquals(vm.state.value.step!!.instruction, vm.voiceState.value.speech!!.text)
            vm.voiceFailed("No speech match. Try again or type.")
            vm.beginVoiceInput(); vm.stopVoice()
            assertEquals("No speech match. Try again or type.", vm.state.value.messages.last().text)
            assertNull(vm.state.value.pending)
            assertTrue(vm.attempts.value.isEmpty()); assertTrue(calls.isEmpty())
        }
    }

}
