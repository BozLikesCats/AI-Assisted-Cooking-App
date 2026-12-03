package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.domain.model.Timer
import com.group26.aicooking.domain.usecase.TimerAlarmResult
import com.group26.aicooking.domain.usecase.TimerAlarmScheduler
import com.group26.aicooking.domain.usecase.NoOpTimerAlarmScheduler
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.prototype.StepTimerInput
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CookingTimerTest {
    private val dispatcher = StandardTestDispatcher()
    private val models = mutableListOf<CookingViewModel>()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun cleanup() { models.forEach { it.viewModelScope.cancel() }; Dispatchers.resetMain() }

    private fun preview(seconds: Int = 3) = RecipeReviewViewModel(FixedAiGatewayClient()).run {
        open(PrototypeFixtures.normal)
        updateStep("soup-1") { it.copy(timer = StepTimerInput.from(seconds), condition = "User-defined test condition is met.") }
        checkNotNull(beginSubmission())
    }
    private fun cooking(client: AiGatewayClient = FixedAiGatewayClient(), now: () -> Long = { dispatcher.scheduler.currentTime },
        alarms: TimerAlarmScheduler = NoOpTimerAlarmScheduler) =
        CookingViewModel(client, alarmScheduler = alarms, nowMillis = now).also { models += it; it.acceptPreview(preview()) }
    private fun start(vm: CookingViewModel) { vm.onEvent(CookingEvent.StartTimer); vm.onEvent(CookingEvent.Confirm) }
    private fun reminders(vm: CookingViewModel) = vm.state.value.messages.count { it.label == "TIMER" }

    @Test fun conditionAndDuplicateConfirmationProduceOneTimerAndOneReminder() = runTest(dispatcher) {
        val alarms = RecordingAlarms()
        val vm = cooking(alarms = alarms)
        val played = mutableListOf<String>()
        backgroundScope.launch { vm.foregroundAlerts.collect { played += it } }
        runCurrent()
        vm.onEvent(CookingEvent.StartTimer)
        assertNull(vm.state.value.timer)
        vm.onEvent(CookingEvent.Dismiss); vm.onEvent(CookingEvent.Confirm)
        assertNull(vm.state.value.timer)
        start(vm); runCurrent()
        val id = vm.state.value.timer!!.timerId
        start(vm)
        assertEquals(id, vm.state.value.timer!!.timerId)
        advanceTimeBy(3000); runCurrent()
        assertEquals(TimerStatus.FINISHED, vm.state.value.timer!!.status)
        assertEquals(0, vm.state.value.timer!!.remainingSeconds)
        assertEquals(0, vm.state.value.stepIndex)
        assertEquals(1, reminders(vm))
        assertTrue(alarms.scheduled.isEmpty())
        assertEquals(listOf(id), played)
        vm.onCookingVisible(); runCurrent(); advanceTimeBy(5000); runCurrent()
        assertEquals(1, reminders(vm))
        assertEquals(listOf(id), played)
    }

    @Test fun systemAlarmFollowsPauseResumeAndCancel() = runTest(dispatcher) {
        val alarms = RecordingAlarms()
        val vm = cooking(alarms = alarms)
        start(vm); runCurrent()
        val id = vm.state.value.timer!!.timerId
        assertTrue(alarms.scheduled.isEmpty())
        vm.onAppForegroundChanged(false)
        assertEquals(listOf(id), alarms.scheduled)
        vm.onEvent(CookingEvent.PauseTimer)
        assertEquals(1, alarms.cancellations)
        vm.onEvent(CookingEvent.ResumeTimer)
        assertEquals(listOf(id, id), alarms.scheduled)
        vm.onEvent(CookingEvent.CancelTimer); vm.onEvent(CookingEvent.Confirm)
        assertEquals(2, alarms.cancellations)
    }

    @Test fun returningToForegroundCancelsBackgroundAlarmAndPlaysOnce() = runTest(dispatcher) {
        val alarms = RecordingAlarms()
        val vm = cooking(alarms = alarms)
        val played = mutableListOf<String>()
        backgroundScope.launch { vm.foregroundAlerts.collect { played += it } }
        runCurrent()
        start(vm); runCurrent()
        val id = vm.state.value.timer!!.timerId
        vm.onAppForegroundChanged(false)
        vm.onAppForegroundChanged(true)
        assertEquals(1, alarms.cancellations)
        advanceTimeBy(3000); runCurrent()
        assertEquals(listOf(id), played)
        vm.onAppForegroundChanged(false)
        vm.onAppForegroundChanged(true)
        assertEquals(listOf(id), played)
    }

    @Test fun backgroundExpiryUsesSystemAlarmWithoutDirectPlayback() = runTest(dispatcher) {
        val alarms = RecordingAlarms()
        val vm = cooking(alarms = alarms)
        val played = mutableListOf<String>()
        backgroundScope.launch { vm.foregroundAlerts.collect { played += it } }
        runCurrent()
        start(vm); runCurrent()
        val id = vm.state.value.timer!!.timerId
        vm.onAppForegroundChanged(false)
        advanceTimeBy(3000); runCurrent()
        assertEquals(listOf(id), alarms.scheduled)
        assertTrue(played.isEmpty())
        alarms.delivered = id
        vm.onAppForegroundChanged(true)
        assertTrue(played.isEmpty())
    }

    @Test fun returningBeforeBackgroundAlarmDeliversPlaysDirectlyOnce() = runTest(dispatcher) {
        val alarms = RecordingAlarms()
        val vm = cooking(alarms = alarms)
        val played = mutableListOf<String>()
        backgroundScope.launch { vm.foregroundAlerts.collect { played += it } }
        runCurrent()
        start(vm); runCurrent()
        val id = vm.state.value.timer!!.timerId
        vm.onAppForegroundChanged(false)
        advanceTimeBy(3000); runCurrent()
        assertTrue(played.isEmpty())
        vm.onAppForegroundChanged(true)
        runCurrent()
        assertEquals(listOf(id), played)
        vm.onAppForegroundChanged(false)
        vm.onAppForegroundChanged(true)
        assertEquals(listOf(id), played)
    }

    @Test fun timerDoesNotStartWithoutAlarmPermission() = runTest(dispatcher) {
        val alarms = RecordingAlarms(TimerAlarmResult.ALARM_PERMISSION_REQUIRED)
        val vm = cooking(alarms = alarms)
        start(vm); runCurrent()
        assertNull(vm.state.value.timer)
        assertTrue(vm.state.value.notice.orEmpty().contains("alarms and reminders"))
    }

    @Test fun cancelAndRestartUseTheFullDurationAndRejectTheOldTimer() = runTest(dispatcher) {
        val vm = cooking(); start(vm); runCurrent()
        val old = vm.state.value.timer!!.timerId
        advanceTimeBy(1000); runCurrent()
        vm.onEvent(CookingEvent.CancelTimer)
        assertEquals(PendingCookingAction.CANCEL_TIMER, vm.state.value.pending)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        vm.onEvent(CookingEvent.Confirm)
        assertEquals(TimerStatus.CANCELLED, vm.state.value.timer!!.status)
        vm.onEvent(CookingEvent.CancelTimer)
        start(vm); runCurrent()
        assertNotEquals(old, vm.state.value.timer!!.timerId)
        assertEquals(3, vm.state.value.timer!!.remainingSeconds)
        advanceTimeBy(2000); runCurrent()
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        assertEquals(0, reminders(vm))
        advanceTimeBy(1000); runCurrent()
        assertEquals(1, reminders(vm))
    }

    @Test fun dismissingStepChangeKeepsTimerButConfirmingCancelsIt() = runTest(dispatcher) {
        val vm = cooking(); start(vm); runCurrent()
        val id = vm.state.value.timer!!.timerId
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Dismiss)
        assertEquals(id, vm.state.value.timer!!.timerId)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        assertEquals(1, vm.state.value.stepIndex)
        assertNull(vm.state.value.timer)
        advanceTimeBy(5000); runCurrent()
        assertEquals(0, reminders(vm))
        vm.onEvent(CookingEvent.Previous)
        assertEquals(0, vm.state.value.stepIndex)
        assertNull(vm.state.value.timer)
        assertNull(vm.state.value.pending)
        vm.onEvent(CookingEvent.Next)
        assertEquals(1, vm.state.value.stepIndex)
        assertNull(vm.state.value.pending)
    }

    @Test fun pausedTimerRequiresConfirmationAndAnExpiredTimerClosesItsCancelPrompt() = runTest(dispatcher) {
        val vm = cooking(); start(vm); runCurrent()
        vm.onEvent(CookingEvent.PauseTimer)
        vm.onEvent(CookingEvent.Next)
        assertEquals(PendingCookingAction.NEXT, vm.state.value.pending)
        assertEquals(TimerStatus.PAUSED, vm.state.value.timer!!.status)
        vm.onEvent(CookingEvent.Dismiss)
        assertEquals(0, vm.state.value.stepIndex)
        vm.onEvent(CookingEvent.ResumeTimer)
        vm.onEvent(CookingEvent.CancelTimer)
        advanceTimeBy(3000); runCurrent()
        assertEquals(TimerStatus.FINISHED, vm.state.value.timer!!.status)
        assertNull(vm.state.value.pending)
        vm.onEvent(CookingEvent.Next)
        assertEquals(1, vm.state.value.stepIndex)
        assertNull(vm.state.value.pending)
    }

    @Test fun replacementValidationAndDuplicateHandoffPreserveTheActiveTimer() = runTest(dispatcher) {
        val vm = cooking(); start(vm); runCurrent()
        val original = vm.state.value.preview!!
        val timerId = vm.state.value.timer!!.timerId
        assertEquals(PreviewAcceptance.ALREADY_ACCEPTED, vm.acceptPreview(original))
        assertEquals(timerId, vm.state.value.timer!!.timerId)
        val replacement = preview()
        assertEquals(PreviewAcceptance.REPLACE_REQUIRED, vm.acceptPreview(replacement))
        assertEquals(PreviewAcceptance.INVALID, vm.acceptPreview(replacement.copy(recipe = replacement.recipe.copy(steps = emptyList())), original.previewId))
        assertEquals(timerId, vm.state.value.timer!!.timerId)
        assertEquals(PreviewAcceptance.ACCEPTED, vm.acceptPreview(replacement, original.previewId))
        assertNull(vm.state.value.timer)
        advanceTimeBy(5000); runCurrent()
        assertEquals(0, reminders(vm))
    }

    @Test fun visibleRefreshCorrectsElapsedTimeWithoutStartingAnotherTimer() = runTest(dispatcher) {
        var elapsed = 0L
        val vm = cooking(now = { elapsed }); start(vm); runCurrent()
        val session = vm.state.value.sessionId
        val id = vm.state.value.timer!!.timerId
        elapsed = 1800
        vm.onCookingVisible(); runCurrent()
        assertEquals(2, vm.state.value.timer!!.remainingSeconds)
        assertEquals(id, vm.state.value.timer!!.timerId)
        elapsed = 6000
        vm.onCookingVisible(); runCurrent()
        assertEquals(TimerStatus.FINISHED, vm.state.value.timer!!.status)
        vm.onCookingVisible(); runCurrent()
        assertEquals(session, vm.state.value.sessionId)
        assertEquals(1, reminders(vm))
    }

    @Test fun restartFinishAndNewViewModelRespectInMemoryBoundaries() = runTest(dispatcher) {
        val vm = cooking(); start(vm); runCurrent()
        val session = vm.state.value.sessionId
        vm.onEvent(CookingEvent.Restart)
        assertEquals(session, vm.state.value.sessionId)
        vm.onEvent(CookingEvent.Confirm)
        assertNotEquals(session, vm.state.value.sessionId)
        assertNull(vm.state.value.timer)
        val last = preview().let { it.copy(recipe = it.recipe.copy(steps = listOf(it.recipe.steps.first()))) }
        vm.acceptPreview(last, vm.state.value.previewId)
        start(vm); runCurrent()
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        assertTrue(vm.state.value.completed)
        assertNull(vm.state.value.timer)
        advanceTimeBy(6000); runCurrent()
        assertEquals(0, reminders(vm))
        val fresh = CookingViewModel(FixedAiGatewayClient()) { 0 }.also { models += it }
        assertNull(fresh.state.value.preview)
        assertNull(fresh.state.value.timer)
    }

    private class Answering(private val action: suspend (AiRequest) -> AiReply) : AiGatewayClient {
        override val label = "Explicit timer test double"
        override suspend fun askCooking(request: AiRequest) = action(request)
        override suspend fun prepareRecipe(request: AiRequest) = error("Not used")
        override suspend fun extractIngredients(request: AiRequest) = error("Not used")
    }
    private class RecordingAlarms(var result: TimerAlarmResult = TimerAlarmResult.SCHEDULED) : TimerAlarmScheduler {
        val scheduled = mutableListOf<String>()
        var cancellations = 0
        var delivered: String? = null
        override fun readiness() = result
        override fun schedule(timer: Timer): TimerAlarmResult {
            if (result == TimerAlarmResult.SCHEDULED) scheduled += timer.timerId
            return result
        }
        override fun cancel() { cancellations++ }
        override fun wasDelivered(timerId: String) = delivered == timerId
    }
    private fun reply(request: AiRequest) = AiReply(1, request.requestId, request.operation, request.promptVersion,
        request.context, "timer-test-double", "stop", buildJsonObject { put("message", "Answer for the captured step.") })

    @Test fun ticksKeepQuestionAliveAndCarryARealTimerSnapshot() = runTest(dispatcher) {
        lateinit var captured: AiRequest
        val vm = cooking(Answering { captured = it; delay(1500); reply(it) })
        start(vm); runCurrent()
        val generation = vm.state.value.contextGeneration
        vm.onEvent(CookingEvent.Question("Explain this step")); vm.onEvent(CookingEvent.Send); runCurrent()
        assertEquals("alpha-ask-v1", captured.promptVersion)
        assertEquals("ACTIVE", captured.input["timerStatus"]!!.jsonPrimitive.content)
        assertEquals(false, captured.input["timerIsDemonstration"]!!.jsonPrimitive.boolean)
        assertEquals(3, captured.input["timerRemainingSeconds"]!!.jsonPrimitive.int)
        advanceTimeBy(1000); runCurrent()
        assertEquals(generation, vm.state.value.contextGeneration)
        assertTrue(vm.aiState.value.running)
        advanceTimeBy(500); runCurrent()
        assertTrue(vm.state.value.messages.any { it.text == "Answer for the captured step." })
    }

    @Test fun semanticChangesInvalidateAnInFlightAnswerAndTimerCleanupStopsWork() = runTest(dispatcher) {
        val vm = cooking(Answering { delay(5000); reply(it) })
        start(vm); runCurrent()
        vm.onEvent(CookingEvent.Question("Explain")); vm.onEvent(CookingEvent.Send); runCurrent()
        val generation = vm.state.value.contextGeneration
        vm.onEvent(CookingEvent.CancelTimer); vm.onEvent(CookingEvent.Confirm); runCurrent()
        assertTrue(vm.state.value.contextGeneration > generation)
        advanceTimeBy(6000); runCurrent()
        assertFalse(vm.state.value.messages.any { it.text == "Answer for the captured step." })
        start(vm); runCurrent(); vm.viewModelScope.cancel()
        advanceTimeBy(6000); runCurrent()
        assertEquals(0, reminders(vm))
    }
}
