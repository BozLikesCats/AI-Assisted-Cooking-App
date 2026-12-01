package com.group26.aicooking

import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.CookingSessionMemory
import com.group26.aicooking.ui.cooking.CookingEvent
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CookingSessionMemoryTest {
    private val dispatcher = StandardTestDispatcher()
    private val models = mutableListOf<CookingViewModel>()

    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() { models.forEach { it.viewModelScope.cancel() }; Dispatchers.resetMain() }

    private class Answering : AiGatewayClient {
        val requests = mutableListOf<AiRequest>()
        override val label = "Session memory test"
        override val cookingPromptVersion = COOKING_SESSION_PROMPT_VERSION
        override suspend fun askCooking(request: AiRequest): AiReply {
            requests += request
            val quotes = if (request.input.getValue("question").jsonPrimitive.content == "I only have a small pot")
                listOf("I only have a small pot", "invented equipment") else emptyList()
            return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context,
                "fixed-test-model", "stop", buildJsonObject {
                    put("message", "Check the current step."); put("proposedAction", JsonNull)
                    putJsonArray("memoryQuotes") { quotes.forEach { add(it) } }
                })
        }
        override suspend fun prepareRecipe(request: AiRequest): AiReply = error("Not used")
        override suspend fun extractIngredients(request: AiRequest): AiReply = error("Not used")
    }

    private fun cooking(client: Answering) = CookingViewModel(client).also { vm ->
        models += vm
        val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run {
            open(PrototypeFixtures.normal)
            checkNotNull(beginSubmission())
        }
        assertEquals(com.group26.aicooking.ui.cooking.PreviewAcceptance.ACCEPTED, vm.acceptPreview(preview))
    }

    private fun ask(vm: CookingViewModel, text: String) {
        vm.onEvent(CookingEvent.Question(text)); vm.onEvent(CookingEvent.Send)
    }

    @Test fun remembersVerifiedUserQuoteAcrossStepsAndClearsItOnRestart() = runTest(dispatcher) {
        val client = Answering()
        val vm = cooking(client)
        ask(vm, "I only have a small pot"); runCurrent()
        vm.onEvent(CookingEvent.Next); vm.onEvent(CookingEvent.Confirm)
        assertEquals(listOf("I only have a small pot", "Check the current step."), vm.state.value.messages.map { it.text })
        ask(vm, "Can I cook it all at once?"); runCurrent()
        val second = client.requests[1].input
        assertEquals(2, second.getValue("currentStepNumber").jsonPrimitive.int)
        assertEquals("I only have a small pot", second.getValue("userNotes").jsonArray.single()
            .jsonObject.getValue("quote").jsonPrimitive.content)
        assertEquals(listOf("user", "assistant"), second.getValue("history").jsonArray.map {
            it.jsonObject.getValue("role").jsonPrimitive.content
        })
        assertEquals("STEP_CONFIRMED", second.getValue("recentActions").jsonArray.single()
            .jsonObject.getValue("type").jsonPrimitive.content)
        vm.onEvent(CookingEvent.Restart)
        ask(vm, "What now?"); runCurrent()
        assertTrue(client.requests[2].input.getValue("userNotes").jsonArray.isEmpty())
        assertTrue(client.requests[2].input.getValue("history").jsonArray.isEmpty())
    }

    @Test fun explicitNotesTakePriorityAndOlderUserWordsRemainAvailable() {
        val memory = CookingSessionMemory("one-session")
        val first = memory.question("I only have a small pot", "step-1")
        memory.answer("Use smaller batches.", "step-1")
        memory.remember(first, "I only have a small pot", "step-1", listOf("invented", "I only have a small pot"))
        assertEquals(1, memory.importantNotes().size)
        repeat(8) { index ->
            memory.question("Question $index", "step-2")
            memory.answer("Answer $index", "step-2")
        }
        assertTrue(memory.earlierUserTurns().any { it.text == "I only have a small pot" })
        val sample = PrototypeFixtures.normal
        val payload = CookingPromptBuilder.build("Can I use it now?", sample.recipe, sample.rawText, 1,
            null, memory, withMemory = true)
        assertTrue(payload.getValue("earlierUserTurns").jsonArray.any {
            it.jsonObject.getValue("text").jsonPrimitive.content == "I only have a small pot"
        })
        val explicit = memory.question("Remember that I have no oven", "step-2")
        memory.remember(explicit, "Remember that I have no oven", "step-2",
            listOf("Remember that I have no oven"), pinned = true)
        repeat(15) { index ->
            val question = "Other fact $index"
            val id = memory.question(question, "step-2")
            memory.remember(id, question, "step-2", listOf(question))
        }
        assertTrue(memory.importantNotes().any { it.quote == "Remember that I have no oven" })
        assertEquals(12, memory.importantNotes().size)
    }
}
