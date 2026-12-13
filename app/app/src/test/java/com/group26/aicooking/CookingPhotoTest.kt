package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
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

@OptIn(ExperimentalCoroutinesApi::class)
class CookingPhotoTest {
    private val dispatcher = StandardTestDispatcher()
    private val models = mutableListOf<CookingViewModel>()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() { models.forEach { it.viewModelScope.cancel() }; Dispatchers.resetMain() }

    private class VisionClient : AiGatewayClient {
        override val label = "Offline vision"
        override val cookingPromptVersion = COOKING_SESSION_PROMPT_VERSION
        override val cookingVisionEnabled = true
        val requests = mutableListOf<AiRequest>()
        var fail = false
        var delayMs = 0L
        var action = false
        override suspend fun askCooking(request: AiRequest): AiReply {
            requests += request
            if (delayMs > 0) delay(delayMs)
            if (fail) throw AiFailure("NETWORK", "Offline", true)
            return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context,
                "test-vision", "stop", buildJsonObject {
                    put("message", "The current image is lighter than the earlier image.")
                    if (!action) put("proposedAction", JsonNull) else putJsonObject("proposedAction") {
                        put("type", "NEXT_STEP"); put("stepId", request.context.stepId!!)
                        put("quote", request.input.getValue("question")); put("durationSeconds", JsonNull)
                        put("targetStepNumber", JsonNull)
                    }
                    putJsonArray("memoryQuotes") { }
                })
        }
        override suspend fun prepareRecipe(request: AiRequest): AiReply = error("Not used")
        override suspend fun extractIngredients(request: AiRequest): AiReply = error("Not used")
    }

    private fun model(client: VisionClient): CookingViewModel = CookingViewModel(client,
        nowMillis = { dispatcher.scheduler.currentTime }).also { vm ->
        models += vm
        val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run {
            open(PrototypeFixtures.normal); checkNotNull(beginSubmission())
        }
        assertEquals(PreviewAcceptance.ACCEPTED, vm.acceptPreview(preview))
    }
    private fun ask(vm: CookingViewModel, value: String = "Has the colour changed?") {
        vm.onEvent(CookingEvent.Question(value)); vm.onEvent(CookingEvent.Send)
    }
    private fun ids(request: AiRequest) = request.input.getValue("images").jsonArray.map {
        it.jsonObject.getValue("imageId").jsonPrimitive.content
    }

    @Test fun fiveRoundsKeepOnlyTwoPreviousPhotosAndIsolateStepsAndSessions() = runTest(dispatcher) {
        val client = VisionClient(); val vm = model(client)
        val captured = mutableListOf<String>()
        repeat(5) { index ->
            vm.attachPhoto(byteArrayOf(index.toByte()), 1000L + index)
            captured += vm.state.value.pendingPhoto!!.imageId
            ask(vm); runCurrent()
            assertEquals(captured.takeLast(3), ids(client.requests.last()))
            assertNull(vm.state.value.pendingPhoto)
            assertTrue(vm.state.value.historyPhotos.size <= 2)
            assertFalse(client.requests.last().input.containsKey("allowedActions"))
        }
        vm.attachPhoto(byteArrayOf(9), 2000)
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        assertNull(vm.state.value.pendingPhoto)
        assertTrue(vm.state.value.historyPhotos.isEmpty())
        vm.onEvent(CookingEvent.Previous); vm.onEvent(CookingEvent.Confirm)
        assertEquals(captured.takeLast(2), vm.state.value.historyPhotos.map { it.imageId })
        vm.onEvent(CookingEvent.Restart); vm.onEvent(CookingEvent.Confirm)
        assertTrue(vm.state.value.historyPhotos.isEmpty())
        vm.attachPhoto(byteArrayOf(10), 3000); ask(vm); runCurrent()
        assertEquals(1, ids(client.requests.last()).size)
    }

    @Test fun retryReusesPixelsQuestionAndTimerSnapshotWithoutAddingAnotherPhoto() = runTest(dispatcher) {
        val client = VisionClient(); val vm = model(client)
        vm.attachPhoto(byteArrayOf(1, 2, 3), 1000)
        client.fail = true; ask(vm); runCurrent()
        assertTrue(vm.aiState.value.canRetry)
        val original = client.requests.single()
        assertNotNull(vm.state.value.pendingPhoto)
        assertEquals("Has the colour changed?", vm.state.value.question)
        client.fail = false; vm.retryAi(); runCurrent()
        val retry = client.requests.last()
        assertEquals(original.input, retry.input)
        assertEquals(original.context, retry.context)
        assertEquals(original.requestId, retry.retryOfRequestId)
        assertNotEquals(original.requestId, retry.requestId)
        assertEquals(1, vm.state.value.historyPhotos.size)
        assertNull(vm.state.value.pendingPhoto)
        assertEquals("", vm.state.value.question)
    }

    @Test fun editingAttachmentInvalidatesRetryAndLocalCommandsNeverSubmitPhotos() = runTest(dispatcher) {
        val client = VisionClient(); val vm = model(client)
        vm.attachPhoto(byteArrayOf(1), 1000)
        ask(vm, "start a 5 minute timer"); runCurrent()
        assertTrue(client.requests.isEmpty())
        assertNotNull(vm.state.value.pendingPhoto)
        assertTrue(vm.state.value.historyPhotos.isEmpty())
        client.fail = true; ask(vm); runCurrent()
        assertTrue(vm.aiState.value.canRetry)
        vm.attachPhoto(byteArrayOf(2), 2000)
        assertFalse(vm.aiState.value.canRetry)
        vm.retryAi(); runCurrent()
        assertEquals(1, client.requests.size)
        vm.removePhoto()
        assertNull(vm.state.value.pendingPhoto)
    }

    @Test fun aSpokenPhotoQuestionWaitsForTheUserToSend() = runTest(dispatcher) {
        val client = VisionClient(); val vm = model(client)
        val leave = vm.enterPage()
        vm.attachPhoto(byteArrayOf(1), 1000)
        val round = checkNotNull(vm.beginVoiceInput())
        assertEquals(VoiceSubmission.QUESTION, vm.submitVoiceTranscript(round, "Is this more golden now?"))
        runCurrent()
        assertTrue(client.requests.isEmpty())
        assertEquals("Is this more golden now?", vm.state.value.question)
        vm.onEvent(CookingEvent.Send); runCurrent()
        assertEquals(1, client.requests.size)
        leave()
    }

    @Test fun photoAnalysisCannotExecuteActionsOrApplyAfterChangingStep() = runTest(dispatcher) {
        val client = VisionClient(); val vm = model(client)
        vm.attachPhoto(byteArrayOf(1), 1000)
        client.action = true; ask(vm); runCurrent()
        assertEquals(0, vm.state.value.stepIndex)
        assertNotNull(vm.aiState.value.error)
        client.action = false; client.delayMs = 1000
        ask(vm); runCurrent()
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        advanceTimeBy(1100); runCurrent()
        assertEquals(1, vm.state.value.stepIndex)
        assertFalse(vm.state.value.messages.any { it.label == client.label })
        assertNull(vm.state.value.pendingPhoto)
    }
}
