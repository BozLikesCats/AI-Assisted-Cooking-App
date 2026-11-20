package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CookingAiActionTest {
    private val dispatcher = StandardTestDispatcher()
    private val models = mutableListOf<CookingViewModel>()

    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() { models.forEach { it.viewModelScope.cancel() }; Dispatchers.resetMain() }

    private class ActionClient(private val delayMs: Long = 0) : AiGatewayClient {
        override val label = "Action test"
        override val cookingPromptVersion = COOKING_SESSION_PROMPT_VERSION
        val requests = mutableListOf<AiRequest>()
        override suspend fun askCooking(request: AiRequest): AiReply {
            requests += request
            if (delayMs > 0) delay(delayMs)
            val question = request.input.getValue("question").jsonPrimitive.content
            val type = when (question) {
                "next step" -> "NEXT_STEP"
                "previous step" -> "PREVIOUS_STEP"
                "finish cooking" -> "FINISH_COOKING"
                "start a five minute timer" -> "START_TIMER"
                "restart timer" -> "START_TIMER"
                "stop the timer" -> "CANCEL_TIMER"
                else -> null
            }
            return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context,
                "offline-action-test", "stop", buildJsonObject {
                    put("message", "I can help with that.")
                    if (type == null) put("proposedAction", JsonNull) else putJsonObject("proposedAction") {
                        put("type", type)
                        put("stepId", request.context.stepId!!)
                        put("quote", question)
                        put("durationSeconds", if (question == "start a five minute timer") JsonPrimitive(300) else JsonNull)
                    }
                    putJsonArray("memoryQuotes") { }
                })
        }
        override suspend fun prepareRecipe(request: AiRequest): AiReply = error("Not used")
        override suspend fun extractIngredients(request: AiRequest): AiReply = error("Not used")
    }

    private fun cooking(client: AiGatewayClient = ActionClient()) = CookingViewModel(client) {
        dispatcher.scheduler.currentTime
    }.also { vm ->
        models += vm
        val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run {
            open(PrototypeFixtures.normal)
            checkNotNull(beginSubmission())
        }
        assertEquals(PreviewAcceptance.ACCEPTED, vm.acceptPreview(preview))
    }

    private fun ask(vm: CookingViewModel, question: String) {
        vm.onEvent(CookingEvent.Question(question))
        vm.onEvent(CookingEvent.Send)
    }

    @Test fun explicitAiInstructionsChangeStepsWithoutAConfirmationDialog() = runTest(dispatcher) {
        val vm = cooking()
        ask(vm, "next step"); runCurrent()
        assertEquals(1, vm.state.value.stepIndex)
        assertNull(vm.state.value.pending)
        ask(vm, "previous step"); runCurrent()
        assertEquals(0, vm.state.value.stepIndex)
        assertNull(vm.state.value.pending)
        ask(vm, "finish cooking"); runCurrent()
        assertFalse(vm.state.value.completed)
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        ask(vm, "finish cooking"); runCurrent()
        assertTrue(vm.state.value.completed)
        assertNull(vm.state.value.pending)
    }

    @Test fun explicitCustomTimerStartsAndCancelsOnAnUntimedStep() = runTest(dispatcher) {
        val client = ActionClient()
        val vm = cooking(client)
        assertNull(vm.state.value.step!!.timerSeconds)
        ask(vm, "start a five minute timer"); runCurrent()
        assertEquals(300, vm.state.value.timer!!.durationSeconds)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        assertNull(vm.state.value.pending)
        ask(vm, "start a five minute timer"); runCurrent()
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        assertEquals(300, client.requests.last().input.getValue("timerSeconds").jsonPrimitive.int)
        assertEquals("ACTIVE", client.requests.last().input.getValue("timerStatus").jsonPrimitive.content)
        ask(vm, "stop the timer"); runCurrent()
        assertEquals(TimerStatus.CANCELLED, vm.state.value.timer!!.status)
        ask(vm, "restart timer"); runCurrent()
        assertEquals(300, vm.state.value.timer!!.durationSeconds)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
    }

    @Test fun lateAiInstructionCannotChangeANewerStep() = runTest(dispatcher) {
        val vm = cooking(ActionClient(delayMs = 1000))
        ask(vm, "next step"); runCurrent()
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        advanceTimeBy(1000); runCurrent()
        assertEquals(1, vm.state.value.stepIndex)
        assertNull(vm.state.value.pending)
    }

    @Test fun editingANewQuestionPreventsTheOldAiAction() = runTest(dispatcher) {
        val vm = cooking(ActionClient(delayMs = 1000))
        ask(vm, "next step"); runCurrent()
        vm.onEvent(CookingEvent.Question("Actually, stay on this step"))
        advanceTimeBy(1000); runCurrent()
        assertEquals(0, vm.state.value.stepIndex)
        assertNull(vm.state.value.pending)
    }
}
