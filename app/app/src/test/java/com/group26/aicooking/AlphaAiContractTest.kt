package com.group26.aicooking

import com.group26.aicooking.ai.*
import java.io.File
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AlphaAiContractTest {
    private val directory = File("../../contracts/ai/alpha-v1")

    @Test fun historicalRealGatewayResponsePassesTheProductionParserOffline() {
        // Replay the single authorized live capture. This test never contacts a service.
        val capture = AiResponseParser.json.parseToJsonElement(
            File("../../gateway/evidence/first-connectivity.json").readText()).jsonObject
        val request = AiResponseParser.json.decodeFromJsonElement<AiRequest>(capture.getValue("request"))
        val reply = AiResponseParser.envelope(capture.getValue("response").toString(), request)
        val answer = AiResponseParser.answer(reply, request.context.stepId!!)
        assertEquals("qwen3.8-flash", reply.model)
        assertEquals("WAITING", request.input.getValue("timerStatus").jsonPrimitive.content)
        assertEquals(603L, reply.usage?.inputTokens)
        assertEquals(56L, reply.usage?.outputTokens)
        assertNull(answer.proposedAction)
        assertTrue(answer.message.isNotBlank())
        assertThrows(AiFailure::class.java) {
            AiResponseParser.validateEnvelope(reply, request.copy(context = request.context.copy(contextGeneration = 2)))
        }
    }

    @Test fun alphaSamplesAreExecutableAndRejectTheStaleReply() {
        val request = AiResponseParser.json.decodeFromString<AiRequest>(File(directory, "askCooking.request.json").readText())
        assertEquals("alpha-ask-v1", request.promptVersion)
        assertEquals(false, request.input["timerIsDemonstration"]!!.jsonPrimitive.boolean)
        val normal = AiResponseParser.envelope(File(directory, "askCooking.normal.json").readText(), request)
        assertEquals("ACTIVE", request.input["timerStatus"]!!.jsonPrimitive.content)
        assertEquals(37, request.input["timerRemainingSeconds"]!!.jsonPrimitive.int)
        assertNotNull(AiResponseParser.answer(normal, request.context.stepId!!))
        assertThrows(AiFailure::class.java) {
            AiResponseParser.envelope(File(directory, "askCooking.failure.json").readText(), request)
        }
    }

    @Test fun allTimerStateSamplesContainCompleteMatchingEnvelopes() {
        val fixture = AiResponseParser.json.parseToJsonElement(File(directory, "askCooking.timer-cases.json").readText()).jsonObject
        val cases = fixture.getValue("cases").jsonArray
        assertEquals(setOf("WAITING", "ACTIVE", "FINISHED", "CANCELLED"),
            cases.map { it.jsonObject.getValue("timerStatus").jsonPrimitive.content }.toSet())
        assertEquals(4, cases.size)
        val ids = mutableSetOf<String>()
        for (case in cases) {
            val sample = case.jsonObject
            val request = AiResponseParser.json.decodeFromJsonElement<AiRequest>(sample.getValue("request"))
            val response = AiResponseParser.envelope(sample.getValue("response").toString(), request)
            val state = sample.getValue("timerStatus").jsonPrimitive.content
            assertTrue(ids.add(request.requestId))
            assertEquals("askCooking", request.operation)
            assertEquals("alpha-ask-v1", request.promptVersion)
            assertEquals(state, request.input.getValue("timerStatus").jsonPrimitive.content)
            assertFalse(request.input.getValue("timerIsDemonstration").jsonPrimitive.boolean)
            assertEquals(60, request.input.getValue("timerSeconds").jsonPrimitive.int)
            assertEquals(when (state) { "WAITING" -> JsonNull; "FINISHED" -> JsonPrimitive(0); else -> JsonPrimitive(37) },
                request.input.getValue("timerRemainingSeconds"))
            assertEquals("explicit-offline-contract-fixture", response.model)
            assertNull(AiResponseParser.answer(response, request.context.stepId!!).proposedAction)
            assertThrows(AiFailure::class.java) {
                AiResponseParser.validateEnvelope(response, request.copy(context = request.context.copy(contextGeneration = request.context.contextGeneration + 1)))
            }
        }
        assertEquals("w6-text-v1", AiRequest(operation = "extractIngredients", context = AiContext(), input = buildJsonObject {}).promptVersion)
        assertEquals("w6-text-v1", AiRequest(operation = "prepareRecipe", context = AiContext(), input = buildJsonObject {}).promptVersion)
    }
}
