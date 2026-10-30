package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import androidx.room.util.copy
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** Offline integration: exercises the production ViewModel, never a paid gateway. */
@OptIn(ExperimentalCoroutinesApi::class)
class AlphaCookingAiTest {
    private val dispatcher = StandardTestDispatcher()
    private val models = mutableListOf<CookingViewModel>()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun cleanup() { models.forEach { it.viewModelScope.cancel() }; Dispatchers.resetMain() }

    private class Scripted(private val action: suspend (AiRequest) -> AiReply) : AiGatewayClient {
        override val label = "Explicit Alpha test double"
        val requests = mutableListOf<AiRequest>()
        override suspend fun askCooking(request: AiRequest): AiReply { requests += request; return action(request) }
        override suspend fun prepareRecipe(request: AiRequest) = error("Not used")
        override suspend fun extractIngredients(request: AiRequest) = error("Not used")
    }
    private fun reply(request: AiRequest, message: String = "Answer for this captured step.") = AiReply(
        1, request.requestId, request.operation, request.promptVersion, request.context,
        "explicit-offline-test", "stop", buildJsonObject { put("message", message); put("proposedAction", JsonNull) })
    private fun preview(seconds: Int? = 60) = RecipeReviewViewModel(FixedAiGatewayClient()).run {
        open(PrototypeFixtures.normal)
        reminder("soup-1", seconds?.toString().orEmpty())
        condition("soup-1", if (seconds == null) "" else "User-defined test condition; not a source cooking fact.")
        checkNotNull(beginSubmission())
    }
    private fun cooking(client: AiGatewayClient, seconds: Int? = 60, now: () -> Long = { dispatcher.scheduler.currentTime }) =
        CookingViewModel(client, now).also { models += it; it.acceptPreview(preview(seconds)) }
    private fun start(vm: CookingViewModel) { vm.onEvent(CookingEvent.StartTimer); vm.onEvent(CookingEvent.Confirm) }
    private fun ask(vm: CookingViewModel, text: String = "Explain the current step.") {
        vm.onEvent(CookingEvent.Question(text)); vm.onEvent(CookingEvent.Send)
    }

    @Test fun requestsCaptureAllFourRealTimerStatesAndTheAcceptedSource() = runTest(dispatcher) {
        val client = Scripted { reply(it) }
        val vm = cooking(client, 3)
        val accepted = vm.state.value.preview!!
        ask(vm); runCurrent()
        start(vm); runCurrent(); ask(vm); runCurrent()
        advanceTimeBy(1000); runCurrent()
        vm.onEvent(CookingEvent.CancelTimer); runCurrent(); ask(vm); runCurrent()
        start(vm); runCurrent(); advanceTimeBy(3000); runCurrent(); ask(vm); runCurrent()
        assertEquals(listOf("WAITING", "ACTIVE", "CANCELLED", "FINISHED"),
            client.requests.map { it.input.getValue("timerStatus").jsonPrimitive.content })
        assertEquals(listOf(null, 3, 2, 0), client.requests.map {
            it.input.getValue("timerRemainingSeconds").let { value -> if (value == JsonNull) null else value.jsonPrimitive.int }
        })
        client.requests.forEach {
            assertEquals("alpha-ask-v1", it.promptVersion)
            assertEquals(1, it.schemaVersion)
            assertEquals(30_000L, it.timeoutMs)
            assertEquals(false, it.input.getValue("timerIsDemonstration").jsonPrimitive.boolean)
            assertEquals(3, it.input.getValue("timerSeconds").jsonPrimitive.int)
            assertEquals(accepted.rawText, it.input.getValue("rawText").jsonPrimitive.content)
            assertEquals(accepted.previewId, it.context.previewId)
            assertEquals(accepted.sourceVersion, it.context.sourceVersion)
            assertEquals(accepted.recipe.steps.first().id, it.context.stepId)
            assertEquals(accepted.recipe.steps.first().instruction, it.input.getValue("currentInstruction").jsonPrimitive.content)
        }
        assertEquals(TimerStatus.FINISHED, vm.state.value.timer!!.status)
        assertEquals(0, vm.state.value.stepIndex)
    }

    @Test fun unknownReminderStaysNullAndDoesNotBlockManualSteps() = runTest(dispatcher) {
        val client = Scripted { reply(it) }
        val vm = cooking(client, null)
        ask(vm); runCurrent(); start(vm); runCurrent()
        assertNull(vm.state.value.timer)
        val input = client.requests.single().input
        assertEquals("WAITING", input.getValue("timerStatus").jsonPrimitive.content)
        listOf("timerSeconds", "timerRemainingSeconds", "startCondition").forEach { assertEquals(JsonNull, input[it]) }
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        assertEquals(1, vm.state.value.stepIndex)
    }

    @Test fun ticksKeepTheRequestAndRetrySnapshotWhileFreshQuestionsCaptureNewTime() = runTest(dispatcher) {
        val client = Scripted { throw AiFailure("NETWORK", "Injected offline failure", true) }
        val vm = cooking(client)
        start(vm); runCurrent(); ask(vm, "How much time was left?"); runCurrent()
        val generation = vm.state.value.contextGeneration
        val first = client.requests.single()
        advanceTimeBy(2000); runCurrent()
        assertEquals(58, vm.state.value.timer!!.remainingSeconds)
        assertEquals(generation, vm.state.value.contextGeneration)
        assertTrue(vm.aiState.value.canRetry)
        vm.retryAi(); runCurrent(); vm.retryAi(); runCurrent()
        assertEquals(2, client.requests.size)
        val retried = client.requests.last()
        assertEquals(first.input, retried.input)
        assertEquals(first.context, retried.context)
        assertEquals(60, retried.input.getValue("timerRemainingSeconds").jsonPrimitive.int)
        assertNotEquals(first.requestId, retried.requestId)
        assertEquals(first.requestId, retried.retryOfRequestId)
        assertFalse(vm.aiState.value.canRetry)
        ask(vm, "Use the latest timer snapshot."); runCurrent()
        assertEquals(58, client.requests.last().input.getValue("timerRemainingSeconds").jsonPrimitive.int)
    }

    @Test fun everySemanticChangeRejectsEvenANonCooperativeOldAnswerAndItsRetry() = runTest(dispatcher) {
        for (change in listOf("start", "cancel", "expiry", "next", "previous", "restart", "replace", "finish")) {
            for (failed in listOf(false, true)) {
                var now = 0L
                lateinit var pending: Continuation<AiReply>
                val client = Scripted {
                    if (failed) throw AiFailure("NETWORK", "Injected offline failure", true)
                    else suspendCoroutine { continuation -> pending = continuation }
                }
                val vm = cooking(client, now = { now })
                if (change == "finish") {
                    val old = vm.state.value.preview!!
                    vm.acceptPreview(preview().let { it.copy(recipe = it.recipe.copy(steps = listOf(it.recipe.steps.first()))) }, old.previewId)
                }
                if (change == "previous") { vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm) }
                if (change in listOf("cancel", "expiry", "next", "restart", "replace", "finish")) start(vm)
                runCurrent(); ask(vm); runCurrent()
                assertEquals(1, client.requests.size)
                assertEquals(failed, vm.aiState.value.canRetry)
                val generation = vm.state.value.contextGeneration
                when (change) {
                    "start" -> start(vm)
                    "cancel" -> vm.onEvent(CookingEvent.CancelTimer)
                    "expiry" -> { now = 60_000; vm.onCookingVisible() }
                    "next", "finish" -> { vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm) }
                    "previous" -> { vm.onEvent(CookingEvent.Previous); vm.onEvent(CookingEvent.Confirm) }
                    "restart" -> vm.onEvent(CookingEvent.Restart)
                    "replace" -> vm.acceptPreview(preview(), vm.state.value.previewId)
                }
                runCurrent()
                assertTrue("$change must change context", vm.state.value.contextGeneration > generation)
                assertFalse(vm.aiState.value.running)
                assertFalse(vm.aiState.value.canRetry)
                if (!failed) { pending.resume(reply(client.requests.single(), "Late response must be discarded")); runCurrent() }
                vm.retryAi(); runCurrent()
                assertEquals(1, client.requests.size)
                assertFalse(vm.state.value.messages.any { it.text == "Late response must be discarded" })
                // A fixed clock deliberately never expires; stop its loop before runTest drains the scheduler.
                vm.viewModelScope.cancel()
            }
        }
    }

    @Test fun cancelledConfirmationsAndUnacceptedReplacementsPreserveTheRequestAndTimer() = runTest(dispatcher) {
        lateinit var pending: Continuation<AiReply>
        val client = Scripted { suspendCoroutine { continuation -> pending = continuation } }
        val vm = cooking(client)
        start(vm); runCurrent(); ask(vm); runCurrent()
        val before = vm.state.value
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Dismiss)
        val replacement = preview()
        assertEquals(PreviewAcceptance.REPLACE_REQUIRED, vm.acceptPreview(replacement))
        assertEquals(PreviewAcceptance.INVALID, vm.acceptPreview(
            replacement.copy(recipe = replacement.recipe.copy(steps = emptyList())), before.previewId))
        assertEquals(PreviewAcceptance.ALREADY_ACCEPTED, vm.acceptPreview(before.preview!!))
        advanceTimeBy(1000); runCurrent()
        assertEquals(before.contextGeneration, vm.state.value.contextGeneration)
        assertEquals(before.timer!!.timerId, vm.state.value.timer!!.timerId)
        assertTrue(vm.aiState.value.running)
        pending.resume(reply(client.requests.single())); runCurrent()
        assertTrue(vm.state.value.messages.any { it.text == "Answer for this captured step." })
    }

    @Test fun duplicateSendAndExplainDoNotMultiplyRequestsOrEraseNewInput() = runTest(dispatcher) {
        val client = Scripted { delay(2000); throw AiFailure("NETWORK", "Injected offline failure", true) }
        val vm = cooking(client)
        ask(vm, "Original question"); runCurrent()
        vm.onEvent(CookingEvent.Question("New unsent question"))
        vm.onEvent(CookingEvent.Send); vm.onEvent(CookingEvent.Explain); runCurrent()
        assertEquals(1, client.requests.size)
        advanceTimeBy(2000); runCurrent()
        assertEquals("New unsent question", vm.state.value.question)
        assertEquals("Original question", vm.aiState.value.failedInput)
        assertFalse(vm.aiState.value.canRetry)
    }

    @Test fun leavingOrCancellingAiDoesNotCancelTheTimerOrAutomaticallyResend() = runTest(dispatcher) {
        for (leavePage in listOf(false, true)) {
            lateinit var pending: Continuation<AiReply>
            val client = Scripted { suspendCoroutine { continuation -> pending = continuation } }
            val vm = cooking(client)
            val release = vm.enterPage()
            start(vm); runCurrent(); ask(vm); runCurrent()
            val timer = vm.state.value.timer!!
            if (leavePage) { release(); vm.enterPage() } else vm.cancelAi()
            advanceTimeBy(1000); runCurrent()
            assertEquals(timer.timerId, vm.state.value.timer!!.timerId)
            assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
            assertEquals(59, vm.state.value.timer!!.remainingSeconds)
            pending.resume(reply(client.requests.single(), "Old page response")); runCurrent()
            assertFalse(vm.state.value.messages.any { it.text == "Old page response" })
            assertEquals(1, client.requests.size)
            assertFalse(vm.aiState.value.running)
        }
    }

    @Test fun unconfiguredAndServiceErrorsHaveSafeVisibleFailureAndBoundedRetry() = runTest(dispatcher) {
        val unconfigured = cooking(DirectModelAiClient(ModelApiSettings()))
        ask(unconfigured, "Question without gateway"); runCurrent()
        assertTrue(unconfigured.aiState.value.error!!.contains("not configured"))
        assertEquals("Question without gateway", unconfigured.aiState.value.failedInput)
        assertFalse(unconfigured.aiState.value.canRetry)
        for (failure in listOf(httpFailure(401), httpFailure(403), httpFailure(429), httpFailure(503),
            AiFailure("TIMEOUT", "Injected timeout; usage unconfirmed", true))) {
            val client = Scripted { throw failure }
            val vm = cooking(client)
            ask(vm); runCurrent()
            assertEquals(failure.message, vm.aiState.value.error)
            assertEquals(failure.retryable, vm.aiState.value.canRetry)
            assertEquals(failure.code, vm.attempts.value.single().outcome)
            assertEquals(1, client.requests.size)
        }
    }

    @Test fun invalidContentIsRejectedAndValidActionSuggestionsNeverExecute() = runTest(dispatcher) {
        for (action in listOf("START_TIMER", "NEXT_STEP")) {
            val client = Scripted { request -> reply(request).copy(content = buildJsonObject {
                put("message", "Use the app buttons to confirm.")
                put("proposedAction", AiResponseParser.json.encodeToJsonElement(ProposedAction(action, request.context.stepId!!, true)))
            }) }
            val vm = cooking(client)
            ask(vm); runCurrent()
            assertNull(vm.state.value.timer)
            assertEquals(0, vm.state.value.stepIndex)
            assertNull(vm.state.value.pending)
            assertTrue(vm.state.value.messages.last().text.contains("existing step or timer buttons"))
        }
        for (wrongContent in listOf(buildJsonObject { put("message", 123) }, buildJsonObject {
            put("message", "Invalid unconfirmed action")
            put("proposedAction", AiResponseParser.json.encodeToJsonElement(ProposedAction("NEXT_STEP", "wrong-step", false)))
        })) {
            val vm = cooking(Scripted { reply(it).copy(content = wrongContent) })
            ask(vm); runCurrent()
            assertNotNull(vm.aiState.value.error)
            assertFalse(vm.aiState.value.canRetry)
            assertEquals(0, vm.state.value.stepIndex)
            assertFalse(vm.state.value.messages.any { !it.fromUser })
        }
    }
}
