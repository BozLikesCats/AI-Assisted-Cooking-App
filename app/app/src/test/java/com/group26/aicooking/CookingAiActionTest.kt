package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.RecipeHistoryStage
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
                "advance to next step" -> "NEXT_STEP"
                "previous step" -> "PREVIOUS_STEP"
                "finish cooking" -> "FINISH_COOKING"
                "start a five minute timer" -> "START_TIMER"
                "restart timer" -> "START_TIMER"
                "stop the timer" -> "CANCEL_TIMER"
                "pause the timer" -> "PAUSE_TIMER"
                "resume the timer" -> "RESUME_TIMER"
                "go to step two" -> "GO_TO_STEP"
                "restart the recipe" -> "RESTART_RECIPE"
                "end cooking" -> "END_COOKING"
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
                        put("targetStepNumber", if (type == "GO_TO_STEP") JsonPrimitive(2) else JsonNull)
                    }
                    putJsonArray("memoryQuotes") { }
                })
        }
        override suspend fun prepareRecipe(request: AiRequest): AiReply = error("Not used")
        override suspend fun extractIngredients(request: AiRequest): AiReply = error("Not used")
    }

    private fun cooking(client: AiGatewayClient = ActionClient(),
        onHistory: (String, String, RecipeHistoryStage) -> Unit = { _, _, _ -> }) = CookingViewModel(client, onHistory) {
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

    @Test fun ordinaryAiStepChangesAreDirectButFinishingRequiresConfirmation() = runTest(dispatcher) {
        val history = mutableListOf<Triple<String, String, RecipeHistoryStage>>()
        val vm = cooking(onHistory = { recipe, session, stage -> history += Triple(recipe, session, stage) })
        val recipeId = vm.state.value.recipe!!.id
        val sessionId = vm.state.value.sessionId!!
        assertEquals(listOf(Triple(recipeId, sessionId, RecipeHistoryStage.STARTED)), history)
        ask(vm, "next step"); runCurrent()
        assertEquals(1, vm.state.value.stepIndex)
        assertNull(vm.state.value.pending)
        ask(vm, "previous step"); runCurrent()
        assertEquals(0, vm.state.value.stepIndex)
        assertNull(vm.state.value.pending)
        ask(vm, "finish cooking"); runCurrent()
        assertFalse(vm.state.value.completed)
        assertEquals(1, history.size)
        repeat(2) { vm.onEvent(CookingEvent.Next) }
        ask(vm, "finish cooking"); runCurrent()
        assertEquals(PendingCookingAction.FINISH, vm.state.value.pending)
        assertFalse(vm.state.value.completed)
        vm.onEvent(CookingEvent.Confirm)
        assertTrue(vm.state.value.completed)
        assertNull(vm.state.value.pending)
        ask(vm, "finish cooking"); runCurrent()
        assertEquals(listOf(Triple(recipeId, sessionId, RecipeHistoryStage.STARTED),
            Triple(recipeId, sessionId, RecipeHistoryStage.COMPLETED)), history)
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
        assertTrue(client.requests.isEmpty())
        ask(vm, "stop the timer"); runCurrent()
        assertEquals(PendingCookingAction.CANCEL_TIMER, vm.state.value.pending)
        vm.onEvent(CookingEvent.Confirm)
        assertEquals(TimerStatus.CANCELLED, vm.state.value.timer!!.status)
        ask(vm, "restart timer"); runCurrent()
        assertEquals(300, vm.state.value.timer!!.durationSeconds)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
    }

    @Test fun pauseResumeAndCancelHaveDifferentTimerEffects() = runTest(dispatcher) {
        val vm = cooking()
        ask(vm, "start a five minute timer"); runCurrent()
        advanceTimeBy(1000); runCurrent()
        ask(vm, "pause the timer"); runCurrent()
        assertEquals(TimerStatus.PAUSED, vm.state.value.timer!!.status)
        val remaining = vm.state.value.timer!!.remainingSeconds
        advanceTimeBy(5000); runCurrent()
        assertEquals(remaining, vm.state.value.timer!!.remainingSeconds)
        ask(vm, "resume the timer"); runCurrent()
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        assertEquals(remaining, vm.state.value.timer!!.remainingSeconds)
        ask(vm, "stop the timer"); runCurrent()
        vm.onEvent(CookingEvent.Confirm)
        assertEquals(TimerStatus.CANCELLED, vm.state.value.timer!!.status)
        assertEquals(0, vm.state.value.timer!!.remainingSeconds)
        ask(vm, "resume the timer"); runCurrent()
        assertEquals(TimerStatus.CANCELLED, vm.state.value.timer!!.status)
    }

    @Test fun explicitCancelAndNextStepUseAppControlsWithoutAiReply() = runTest(dispatcher) {
        val client = ActionClient()
        val vm = cooking(client)
        ask(vm, "start a 5 minute timer"); runCurrent()
        ask(vm, "can you cancel the timer?"); runCurrent()
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        vm.onEvent(CookingEvent.Confirm)
        assertEquals(TimerStatus.CANCELLED, vm.state.value.timer!!.status)
        ask(vm, "go to the next step"); runCurrent()
        assertEquals(1, vm.state.value.stepIndex)
        assertTrue(client.requests.isEmpty())
    }

    @Test fun goToStepRestartAndEndChangeTheActiveSession() = runTest(dispatcher) {
        val history = mutableListOf<Pair<String, RecipeHistoryStage>>()
        val vm = cooking(onHistory = { _, session, stage -> history += session to stage })
        val firstSession = vm.state.value.sessionId
        ask(vm, "go to step two"); runCurrent()
        assertEquals(1, vm.state.value.stepIndex)
        assertEquals(firstSession, vm.state.value.sessionId)
        ask(vm, "restart the recipe"); runCurrent()
        assertEquals(0, vm.state.value.stepIndex)
        assertNotEquals(firstSession, vm.state.value.sessionId)
        assertTrue(vm.state.value.messages.isEmpty())
        ask(vm, "start a 5 minute timer"); runCurrent()
        ask(vm, "go to step two"); runCurrent()
        assertEquals(PendingCookingAction.GO_TO_STEP, vm.state.value.pending)
        assertEquals(1, vm.state.value.confirmationStepIndex)
        assertEquals(0, vm.state.value.stepIndex)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer?.status)
        vm.onEvent(CookingEvent.Confirm)
        assertEquals(1, vm.state.value.stepIndex)
        assertNull(vm.state.value.timer)
        ask(vm, "end cooking"); runCurrent()
        assertEquals(PendingCookingAction.END, vm.state.value.pending)
        assertFalse(vm.state.value.completed)
        vm.onEvent(CookingEvent.Confirm)
        assertTrue(vm.state.value.completed)
        assertNull(vm.state.value.timer)
        assertEquals(listOf(firstSession to RecipeHistoryStage.STARTED,
            vm.state.value.sessionId to RecipeHistoryStage.STARTED), history)
    }

    @Test fun lateAiInstructionCannotChangeANewerStep() = runTest(dispatcher) {
        val vm = cooking(ActionClient(delayMs = 1000))
        ask(vm, "advance to next step"); runCurrent()
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        advanceTimeBy(1000); runCurrent()
        assertEquals(1, vm.state.value.stepIndex)
        assertNull(vm.state.value.pending)
    }

    @Test fun editingANewQuestionPreventsTheOldAiAction() = runTest(dispatcher) {
        val vm = cooking(ActionClient(delayMs = 1000))
        ask(vm, "advance to next step"); runCurrent()
        vm.onEvent(CookingEvent.Question("Actually, stay on this step"))
        advanceTimeBy(1000); runCurrent()
        assertEquals(0, vm.state.value.stepIndex)
        assertNull(vm.state.value.pending)
    }
}
