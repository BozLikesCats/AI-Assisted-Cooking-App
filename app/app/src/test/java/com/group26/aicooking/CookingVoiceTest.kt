package com.group26.aicooking

import androidx.lifecycle.viewModelScope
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

/** Synthetic voice events; real ViewModel/AiTask, no microphone, speaker or model service. */
@OptIn(ExperimentalCoroutinesApi::class)
class CookingVoiceTest {
    private val dispatcher = StandardTestDispatcher()
    private val models = mutableListOf<CookingViewModel>()
    private val requests = mutableListOf<AiRequest>()
    private var respond: suspend (AiRequest) -> AiReply = { reply(it) }
    private val client = object : AiGatewayClient {
        override val label = "Synthetic voice test"
        override suspend fun askCooking(request: AiRequest): AiReply { requests += request; return respond(request) }
        override suspend fun prepareRecipe(request: AiRequest): AiReply = error("Not used")
        override suspend fun extractIngredients(request: AiRequest): AiReply = error("Not used")
    }
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() { models.forEach { it.viewModelScope.cancel() }; Dispatchers.resetMain() }
    private fun reply(request: AiRequest) = AiReply(1, request.requestId, request.operation, request.promptVersion,
        request.context, "synthetic", "stop", buildJsonObject { put("message", "Synthetic spoken answer"); put("proposedAction", JsonNull) })
    private fun model(): CookingViewModel {
        val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run {
            open(PrototypeFixtures.normal); reminder("soup-1", "60"); condition("soup-1", "Synthetic start condition")
            checkNotNull(beginSubmission())
        }
        return CookingViewModel(client) { dispatcher.scheduler.currentTime }.also {
            models += it; it.acceptPreview(preview); it.enterPage(); consume(it)
        }
    }
    private fun consume(vm: CookingViewModel): CookingSpeech? = vm.voiceState.value.speech?.let { vm.takeSpeech(it.id) }
    private fun voice(vm: CookingViewModel, text: String = "Explain this step"): CookingVoiceRound {
        val round = checkNotNull(vm.beginVoiceQuestion()); vm.submitVoiceTranscript(round, text); return round
    }
    private fun startTimer(vm: CookingViewModel) { vm.onEvent(CookingEvent.StartTimer); vm.onEvent(CookingEvent.Confirm) }

    @Test fun finalResultSendsOncePreservesDraftAndSpeechIsConsumedOnce() = runTest(dispatcher) {
        val vm = model(); vm.onEvent(CookingEvent.Question("Unsent typed draft"))
        val round = voice(vm); vm.submitVoiceTranscript(round, "Duplicate"); runCurrent()
        assertEquals(1, requests.size); assertEquals("Unsent typed draft", vm.state.value.question)
        val speech = checkNotNull(consume(vm)); assertEquals(requests.single().requestId, speech.id)
        assertEquals("Synthetic spoken answer", speech.text); assertNull(vm.takeSpeech(speech.id))
        assertNull(vm.voiceState.value.round)
    }

    @Test fun typingAndExplainNeverAutomaticallySpeakAndNewDraftSurvivesVoiceAnswer() = runTest(dispatcher) {
        val vm = model()
        vm.onEvent(CookingEvent.Question("Typed")); vm.onEvent(CookingEvent.Send); runCurrent(); assertNull(consume(vm))
        vm.onEvent(CookingEvent.Explain); runCurrent(); assertNull(consume(vm))
        respond = { delay(1000); reply(it) }
        voice(vm); runCurrent(); vm.onEvent(CookingEvent.Question("New draft"))
        advanceTimeBy(1000); runCurrent()
        assertEquals("New draft", vm.state.value.question); assertNotNull(consume(vm))
    }

    @Test fun editsStopAndNewRoundsRejectOldCallbacksBeforeRecomposition() = runTest(dispatcher) {
        val vm = model(); val first = checkNotNull(vm.beginVoiceQuestion())
        assertNull(vm.beginVoiceQuestion())
        vm.onEvent(CookingEvent.Question("Keep my edit")); vm.submitVoiceTranscript(first, "Stale edit")
        val second = checkNotNull(vm.beginVoiceQuestion()); vm.stopVoice()
        val third = checkNotNull(vm.beginVoiceQuestion()); vm.submitVoiceTranscript(second, "Stale round")
        vm.submitVoiceTranscript(third, "Current question"); runCurrent()
        assertEquals("Current question", requests.single().input.getValue("question").jsonPrimitive.content)
        assertEquals("Keep my edit", vm.state.value.question)
    }

    @Test fun blankAndOversizedTranscriptsNeverSendOrOverwriteTheEditor() = runTest(dispatcher) {
        val vm = model(); vm.onEvent(CookingEvent.Question("Existing draft"))
        voice(vm, "  "); runCurrent(); assertTrue(requests.isEmpty())
        val long = "x".repeat(1001); voice(vm, long); runCurrent()
        assertTrue(requests.isEmpty()); assertEquals(long, vm.voiceState.value.transcript)
        assertEquals("Existing draft", vm.state.value.question); assertNotNull(vm.state.value.notice)
    }

    @Test fun retryKeepsVoiceOriginSnapshotAndGetsANewSpeechIdentity() = runTest(dispatcher) {
        val vm = model(); startTimer(vm); runCurrent()
        respond = { throw AiFailure("SERVICE", "Synthetic service failure", true) }
        voice(vm); runCurrent(); assertNull(consume(vm)); val first = requests.single()
        advanceTimeBy(2000); runCurrent(); respond = { reply(it) }
        vm.retryAi(); runCurrent(); vm.retryAi(); runCurrent()
        assertEquals(2, requests.size); assertEquals(first.input, requests.last().input)
        assertEquals(first.requestId, requests.last().retryOfRequestId)
        assertEquals(requests.last().requestId, checkNotNull(consume(vm)).id)
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
    }

    @Test fun manualRetryStopsNewRecognitionWithoutChangingTheRetrySnapshot() = runTest(dispatcher) {
        val vm = model()
        respond = { throw AiFailure("SERVICE", "Synthetic service failure", true) }
        voice(vm, "Original voice question"); runCurrent()
        val newRound = checkNotNull(vm.beginVoiceQuestion())
        respond = { reply(it) }; vm.retryAi(); runCurrent()
        assertFalse(vm.isVoiceRoundCurrent(newRound))
        vm.submitVoiceTranscript(newRound, "Late transcript after retry"); runCurrent()
        assertEquals(2, requests.size); assertEquals(requests.first().input, requests.last().input)
        assertEquals(requests.last().requestId, checkNotNull(consume(vm)).id)
    }

    @Test fun stepsSpeakOnlyForFirstEntryConfirmedTransitionsAndRestart() = runTest(dispatcher) {
        val vm = model(); val release = vm.enterPage(); assertNull(consume(vm))
        vm.onEvent(CookingEvent.Next); assertNull(consume(vm)); vm.onEvent(CookingEvent.Dismiss); assertNull(consume(vm))
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        val second = checkNotNull(consume(vm)); assertEquals(vm.state.value.step!!.instruction, second.text)
        vm.onEvent(CookingEvent.Previous); vm.onEvent(CookingEvent.Confirm)
        val previous = checkNotNull(consume(vm)); assertNotEquals(second.id, previous.id)
        release(); vm.enterPage(); assertNull(consume(vm))
        vm.onEvent(CookingEvent.Restart); assertNotNull(consume(vm))
        repeat(vm.state.value.recipe!!.steps.size) { vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm); consume(vm) }
        assertTrue(vm.state.value.completed); assertNull(vm.beginVoiceQuestion()); assertNull(consume(vm))
    }

    @Test fun timerTicksKeepRecordingButSemanticChangesAndConfigurationInvalidateIt() = runTest(dispatcher) {
        val vm = model(); startTimer(vm); runCurrent(); assertNull(consume(vm))
        val round = checkNotNull(vm.beginVoiceQuestion()); advanceTimeBy(1000); runCurrent()
        assertTrue(vm.isVoiceRoundCurrent(round)); vm.onEvent(CookingEvent.CancelTimer)
        assertFalse(vm.isVoiceRoundCurrent(round)); vm.submitVoiceTranscript(round, "Old timer"); assertNull(consume(vm))
        val next = checkNotNull(vm.beginVoiceQuestion()); vm.onAiConfigurationChanged()
        vm.submitVoiceTranscript(next, "Old config"); runCurrent(); assertTrue(requests.isEmpty())
        assertNull(consume(vm))
        startTimer(vm); runCurrent(); val finishing = checkNotNull(vm.beginVoiceQuestion())
        advanceTimeBy(60_000); runCurrent()
        assertEquals(TimerStatus.FINISHED, vm.state.value.timer!!.status)
        assertFalse(vm.isVoiceRoundCurrent(finishing)); assertNull(consume(vm))
    }

    @Test fun pageLeaveAndConfirmationDiscardSpeechWithoutReplayingOnReturn() = runTest(dispatcher) {
        val vm = model(); val leave = vm.enterPage(); startTimer(vm); runCurrent()
        val round = checkNotNull(vm.beginVoiceQuestion()); leave(); vm.submitVoiceTranscript(round, "Left page")
        vm.enterPage(); assertNull(consume(vm)); assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        respond = { delay(1000); reply(it) }; voice(vm); runCurrent()
        assertNull(vm.beginVoiceQuestion()); vm.onEvent(CookingEvent.Next)
        advanceTimeBy(1000); runCurrent(); assertTrue(vm.state.value.messages.any { it.text == "Synthetic spoken answer" })
        assertNull(consume(vm)); vm.onEvent(CookingEvent.Dismiss); assertNull(consume(vm))
    }
}
