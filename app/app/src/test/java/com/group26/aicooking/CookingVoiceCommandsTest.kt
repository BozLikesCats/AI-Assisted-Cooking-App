package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.voice.SpeechOutcome
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*

/** 合成转写与播报结果；不打开麦克风、不播放音频、不调用模型。 */
@OptIn(ExperimentalCoroutinesApi::class)
class CookingVoiceCommandsTest {
    private val dispatcher = StandardTestDispatcher()
    private val models = mutableListOf<CookingViewModel>()
    private val client = FixedAiGatewayClient()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun cleanup() { models.forEach { it.viewModelScope.cancel() }; Dispatchers.resetMain() }
    private fun model(): CookingViewModel {
        val preview = RecipeReviewViewModel(client).run {
            open(PrototypeFixtures.normal); reminder("soup-1", "60"); condition("soup-1", "Synthetic condition")
            checkNotNull(beginSubmission())
        }
        return CookingViewModel(client) { dispatcher.scheduler.currentTime }.also {
            models += it; it.acceptPreview(preview); it.enterPage(); speech(it)
        }
    }
    private fun speech(vm: CookingViewModel) = vm.voiceState.value.speech?.let { vm.takeSpeech(it.id) }
    private fun input(vm: CookingViewModel, text: String): VoiceSubmission =
        vm.submitVoiceTranscript(checkNotNull(vm.beginVoiceInput()), text)
    private fun confirmation(vm: CookingViewModel): CookingVoiceRound =
        checkNotNull(vm.onSpeechFinished(checkNotNull(speech(vm)), SpeechOutcome.COMPLETED))
    private fun startTimer(vm: CookingViewModel) { vm.onEvent(CookingEvent.StartTimer); vm.onEvent(CookingEvent.Confirm) }

    @Test fun commandCreatesBoundConfirmationAndDuplicateYesAdvancesOnlyOnce() = runTest(dispatcher) {
        val vm = model(); vm.onEvent(CookingEvent.Question("Keep draft")); startTimer(vm)
        val timer = vm.state.value.timer!!.timerId
        assertEquals(VoiceSubmission.COMMAND, input(vm, "Next step"))
        assertEquals(0, vm.state.value.stepIndex); assertEquals("Keep draft", vm.state.value.question)
        assertEquals(timer, vm.state.value.timer!!.timerId)
        val prompt = checkNotNull(speech(vm))
        assertTrue(prompt.text.contains("cancel the active timer"))
        assertNull(vm.beginVoiceInput())
        val round = checkNotNull(vm.onSpeechFinished(prompt, SpeechOutcome.COMPLETED))
        assertNull(vm.onSpeechFinished(prompt, SpeechOutcome.COMPLETED))
        assertEquals(VoiceSubmission.CONFIRMATION, vm.submitVoiceTranscript(round, "Yes"))
        assertEquals(VoiceSubmission.REJECTED, vm.submitVoiceTranscript(round, "Yes"))
        assertEquals(1, vm.state.value.stepIndex); assertNull(vm.state.value.timer)
        assertNull(vm.state.value.confirmationId)
        assertEquals(vm.state.value.step!!.instruction, checkNotNull(speech(vm)).text)
        assertTrue(vm.attempts.value.isEmpty())
    }

    @Test fun cancelInvalidReplyAndStopKeepStepAndTimerAndNeverCallAi() = runTest(dispatcher) {
        val vm = model(); startTimer(vm)
        val timerId = vm.state.value.timer!!.timerId
        input(vm, "done"); val round = confirmation(vm)
        assertEquals(VoiceSubmission.REJECTED, vm.submitVoiceTranscript(round, "yes and next step"))
        assertNotNull(vm.state.value.pending); assertEquals(0, vm.state.value.stepIndex)
        val retry = checkNotNull(vm.beginVoiceConfirmation(vm.state.value.confirmationId!!))
        vm.stopVoice(); assertEquals(VoiceSubmission.REJECTED, vm.submitVoiceTranscript(retry, "yes"))
        val cancel = checkNotNull(vm.beginVoiceConfirmation(vm.state.value.confirmationId!!))
        vm.submitVoiceTranscript(cancel, "No")
        assertNull(vm.state.value.pending); assertEquals(0, vm.state.value.stepIndex)
        assertEquals(timerId, vm.state.value.timer!!.timerId)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        assertTrue(vm.attempts.value.isEmpty())
    }

    @Test fun oldPromptAndRoundCannotConfirmReopenedActionOrChangedContext() = runTest(dispatcher) {
        val vm = model(); input(vm, "next"); val oldPrompt = checkNotNull(speech(vm))
        val oldId = vm.state.value.confirmationId
        vm.onEvent(CookingEvent.Dismiss); input(vm, "next")
        assertNotEquals(oldId, vm.state.value.confirmationId)
        assertNull(vm.onSpeechFinished(oldPrompt, SpeechOutcome.COMPLETED))
        val round = confirmation(vm)
        vm.onAiConfigurationChanged()
        assertEquals(VoiceSubmission.REJECTED, vm.submitVoiceTranscript(round, "yes"))
        assertNotNull(vm.state.value.pending); assertEquals(0, vm.state.value.stepIndex)
        val fresh = checkNotNull(vm.beginVoiceConfirmation(vm.state.value.confirmationId!!))
        vm.onEvent(CookingEvent.Dismiss)
        assertEquals(VoiceSubmission.REJECTED, vm.submitVoiceTranscript(fresh, "yes"))
    }

    @Test fun promptFailureCancellationAndBothDeadlinesLeaveManualConfirmationAvailable() = runTest(dispatcher) {
        for (outcome in listOf(SpeechOutcome.FAILED, SpeechOutcome.CANCELLED)) {
            val vm = model(); input(vm, "next")
            assertNull(vm.onSpeechFinished(checkNotNull(speech(vm)), outcome))
            assertNull(vm.voiceState.value.round); assertNotNull(vm.state.value.pending)
            vm.onEvent(CookingEvent.Confirm); assertEquals(1, vm.state.value.stepIndex)
        }
        val vm = model(); input(vm, "next"); val prompt = checkNotNull(speech(vm))
        advanceTimeBy(30_000); runCurrent()
        assertNull(vm.onSpeechFinished(prompt, SpeechOutcome.COMPLETED))
        assertNotNull(vm.state.value.pending); assertNotNull(vm.state.value.notice)
        val round = checkNotNull(vm.beginVoiceConfirmation(vm.state.value.confirmationId!!))
        vm.onVoiceListening(round); advanceTimeBy(9_999); runCurrent(); assertTrue(vm.isVoiceRoundCurrent(round))
        advanceTimeBy(1); runCurrent(); assertFalse(vm.isVoiceRoundCurrent(round))
        assertNotNull(vm.state.value.pending); assertEquals(0, vm.state.value.stepIndex)
        vm.onEvent(CookingEvent.Confirm); assertEquals(1, vm.state.value.stepIndex)
    }

    @Test fun timerTicksKeepConfirmationButExpiryAndPageLeaveRejectIt() = runTest(dispatcher) {
        val vm = model(); startTimer(vm); input(vm, "next"); val round = confirmation(vm)
        vm.onVoiceListening(round)
        advanceTimeBy(1_000); runCurrent(); assertTrue(vm.isVoiceRoundCurrent(round))
        vm.stopVoice()
        advanceTimeBy(58_000); runCurrent()
        val expiring = checkNotNull(vm.beginVoiceConfirmation(vm.state.value.confirmationId!!))
        advanceTimeBy(1_000); runCurrent()
        assertFalse(vm.isVoiceRoundCurrent(expiring)); assertEquals(TimerStatus.FINISHED, vm.state.value.timer!!.status)
        val leave = vm.enterPage(); val fresh = checkNotNull(vm.beginVoiceConfirmation(vm.state.value.confirmationId!!))
        leave(); vm.enterPage()
        assertEquals(VoiceSubmission.REJECTED, vm.submitVoiceTranscript(fresh, "yes"))
        assertNull(vm.voiceState.value.speech); assertNull(vm.voiceState.value.round)
        assertNotNull(vm.state.value.pending)
    }

    @Test fun repeatBoundaryAndCompletionWorkWithoutModelConfiguration() = runTest(dispatcher) {
        val vm = model()
        input(vm, "previous step"); assertNull(vm.state.value.pending)
        assertTrue(checkNotNull(speech(vm)).text.contains("first step"))
        input(vm, "repeat this step"); assertEquals(vm.state.value.step!!.instruction, checkNotNull(speech(vm)).text)
        repeat(3) { input(vm, "I'm done"); val round = confirmation(vm); vm.submitVoiceTranscript(round, "confirm"); if (it < 2) speech(vm) }
        assertTrue(vm.state.value.completed)
        val completed = checkNotNull(speech(vm))
        assertEquals(CookingSpeechPurpose.COMPLETION, completed.purpose)
        assertEquals("Cooking session complete.", completed.text)
        assertNull(vm.onSpeechFinished(completed, SpeechOutcome.COMPLETED)); assertNull(vm.beginVoiceInput())
        assertTrue(vm.attempts.value.isEmpty())
    }

    @Test fun ordinaryAnswersAndExplainKeepOriginalQuestionAndDoNotStartConfirmation() = runTest(dispatcher) {
        val vm = model(); vm.onEvent(CookingEvent.Question("Typed draft"))
        for (text in listOf("What should I do next?", "Is this step done?", "yes", "no", "explain this step")) {
            assertEquals(VoiceSubmission.QUESTION, input(vm, text)); runCurrent()
            assertEquals("Typed draft", vm.state.value.question)
            assertNull(vm.state.value.pending)
            assertNull(vm.onSpeechFinished(checkNotNull(speech(vm)), SpeechOutcome.COMPLETED))
        }
        assertEquals(5, vm.attempts.value.size)
        assertEquals(0, vm.state.value.stepIndex)
    }

    @Test fun manualStepAndTimerDialogsNeverQueueAutomaticPromptOrStartListening() = runTest(dispatcher) {
        val vm = model()
        vm.onEvent(CookingEvent.Next); assertNull(vm.voiceState.value.speech); assertNull(vm.voiceState.value.round)
        val manual = checkNotNull(vm.beginVoiceConfirmation(vm.state.value.confirmationId!!))
        vm.submitVoiceTranscript(manual, "no")
        vm.onEvent(CookingEvent.StartTimer)
        assertFalse(vm.state.value.hasStepConfirmation)
        assertNull(vm.beginVoiceConfirmation(vm.state.value.confirmationId!!))
        assertNull(vm.voiceState.value.round); vm.onEvent(CookingEvent.Confirm)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
    }
}
