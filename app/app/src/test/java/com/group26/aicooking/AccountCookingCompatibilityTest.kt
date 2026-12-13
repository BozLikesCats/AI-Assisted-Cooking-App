package com.group26.aicooking

import com.group26.aicooking.account.AccountApi
import com.group26.aicooking.account.legacyCookingInput
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.CookingSessionMemory
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.Step
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class AccountCookingCompatibilityTest {
    @Test fun vision422NeverDropsPhotosOrPoisonsLaterTextCompatibility() = runBlocking {
        val sent = mutableListOf<AiRequest>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = AiResponseParser.json.decodeFromString<AiRequest>(Buffer().also {
                checkNotNull(chain.request().body).writeTo(it)
            }.readUtf8())
            sent += request
            val payload = if (request.promptVersion.startsWith(COOKING_VISION_PROMPT_VERSION))
                "{\"detail\":\"INVALID_INPUT\"}" else AiResponseParser.json.encodeToString(AiReply(1,
                request.requestId, request.operation, request.promptVersion, request.context, "test-text", "stop",
                buildJsonObject { put("message", "Keep stirring."); put("proposedAction", JsonNull); putJsonArray("memoryQuotes") { } }))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (request.promptVersion.startsWith(COOKING_VISION_PROMPT_VERSION)) 422 else 200)
                .message("Offline test").body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val recipe = Recipe("recipe", "Soup", steps = listOf(Step("step", "Stir the soup.")))
            val input = CookingPromptBuilder.build("Is it changing?", recipe, "Stir the soup.", 0,
                null, CookingSessionMemory("session"), withMemory = true)
            val photo = buildJsonObject { input.forEach { (key, value) -> put(key, value) }
                putJsonArray("images") { add(buildJsonObject { put("imageId", "test-photo") }) } }
            val request = AiRequest(operation = "askCooking", promptVersion = COOKING_VISION_PROMPT_VERSION,
                context = AiContext(previewId = "preview", stepId = "step"), input = photo)
            val api = AccountApi("https://offline.example/", client)
            try { api.completeAi("test-token", request); fail("Vision must fail explicitly") }
            catch (error: AiFailure) { assertEquals("VISION_NOT_SUPPORTED", error.code) }
            assertEquals(1, sent.size)
            assertEquals(photo, sent.single().input)
            api.completeAi("test-token", request.copy(promptVersion = COOKING_SESSION_PROMPT_VERSION, input = input))
            assertEquals(COOKING_SESSION_PROMPT_VERSION, sent.last().promptVersion)
            assertEquals(2, sent.size)
        } finally { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }

    @Test fun currentAccountReplyCanCarryAValidatedAction() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val sent = AiResponseParser.json.decodeFromString<AiRequest>(Buffer().also {
                checkNotNull(chain.request().body).writeTo(it)
            }.readUtf8())
            val payload = AiResponseParser.json.encodeToString(AiReply(1, sent.requestId, sent.operation,
                sent.promptVersion, sent.context, "offline-model", "stop", buildJsonObject {
                    put("message", "We can continue."); put("messageZh", "可以继续下一步。")
                    putJsonObject("proposedAction") {
                        put("type", "NEXT_STEP"); put("stepId", "first")
                        put("quote", "next step"); put("durationSeconds", JsonNull); put("targetStepNumber", JsonNull)
                    }
                    putJsonArray("memoryQuotes") { }
                }))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("Offline test")
                .body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val recipe = Recipe("recipe", "Soup", steps = listOf(
                Step("first", "Stir the soup."), Step("second", "Serve the soup.")))
            val request = AiRequest(operation = "askCooking",
                promptVersion = COOKING_SESSION_PROMPT_VERSION + BILINGUAL_PROMPT_SUFFIX,
                context = AiContext(previewId = "preview", stepId = "first"),
                input = CookingPromptBuilder.build("next step", recipe, "Stir the soup. Serve the soup.",
                    0, null, CookingSessionMemory("session"), withMemory = true, withActions = true))
            val reply = AccountApi("https://offline.example/", client).completeAi("test-token", request)
            assertEquals("NEXT_STEP", AiResponseParser.answer(reply, "first", "next step").proposedAction!!.type)
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    @Test fun olderServerFallsBackOnceAndKeepsImportantUserContext() = runBlocking {
        val sent = mutableListOf<AiRequest>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val json = Buffer().also { checkNotNull(chain.request().body).writeTo(it) }.readUtf8()
            val request = AiResponseParser.json.decodeFromString<AiRequest>(json)
            sent += request
            val oldServer = request.promptVersion.startsWith(COOKING_SESSION_PROMPT_VERSION)
            val payload = if (oldServer) "{\"detail\":\"INVALID_INPUT\"}" else
                AiResponseParser.json.encodeToString(AiReply(1, request.requestId, request.operation,
                    request.promptVersion, request.context, "offline-model", "stop", buildJsonObject {
                        put("message", "Use smaller batches."); put("proposedAction", JsonNull)
                        if (request.promptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX)) put("messageZh", "分批烹煮。")
                    }))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (oldServer) 422 else 200).message("Offline test")
                .body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val memory = CookingSessionMemory("session")
            val id = memory.question("I only have a small pot", "step")
            memory.remember(id, "I only have a small pot", "step", listOf("I only have a small pot"), pinned = true)
            val recipe = Recipe("recipe", "Soup", steps = listOf(Step("step", "Simmer the soup.")))
            fun request() = AiRequest(operation = "askCooking", promptVersion = COOKING_SESSION_PROMPT_VERSION + BILINGUAL_PROMPT_SUFFIX,
                context = AiContext(previewId = "preview", stepId = "step"),
                input = CookingPromptBuilder.build("Can I cook it all at once?", recipe, "Simmer the soup.", 0,
                    null, memory, withMemory = true, withActions = true))
            val api = AccountApi("https://offline.example/", client)
            val first = api.completeAi("test-token", request())
            assertEquals(COOKING_SESSION_PROMPT_VERSION + BILINGUAL_PROMPT_SUFFIX, first.promptVersion)
            assertEquals(JsonArray(emptyList()), first.content["memoryQuotes"])
            assertEquals("分批烹煮。", first.content.getValue("messageZh").jsonPrimitive.content)
            assertEquals(listOf(COOKING_SESSION_PROMPT_VERSION + BILINGUAL_PROMPT_SUFFIX,
                LEGACY_COOKING_PROMPT_VERSION + BILINGUAL_PROMPT_SUFFIX),
                sent.map { it.promptVersion })
            val legacy = sent.last().input
            assertNull(legacy["userNotes"])
            assertNull(legacy["currentStepNumber"])
            assertNull(legacy["currentStepId"])
            assertNull(legacy["allowedActions"])
            assertTrue(legacy.getValue("history").jsonArray.any {
                it.jsonObject.getValue("text").jsonPrimitive.content == "I only have a small pot"
            })
            assertTrue(legacy.getValue("question").jsonPrimitive.content.contains("I only have a small pot"))
            api.completeAi("test-token", request())
            assertEquals(3, sent.size)
            assertEquals(LEGACY_COOKING_PROMPT_VERSION + BILINGUAL_PROMPT_SUFFIX, sent.last().promptVersion)
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    @Test fun followUpKeepsPreviousUserConstraintEvenWithoutAnExtractedNote() {
        val memory = CookingSessionMemory("session")
        memory.question("I don't have milk but I have coconut milk", "step")
        memory.answer("Coconut milk is a possible substitute.", "step")
        val recipe = Recipe("recipe", "Soup", steps = listOf(Step("step", "Whisk the eggs into milk.")))
        val followUp = "Do I use milk or coconut milk?"
        val input = CookingPromptBuilder.build(followUp, recipe, "Whisk the eggs into milk.", 0,
            null, memory, withMemory = true)
        assertTrue(input.getValue("userNotes").jsonArray.isEmpty())
        val legacyQuestion = legacyCookingInput(input).getValue("question").jsonPrimitive.content
        assertTrue(legacyQuestion.contains("I don't have milk but I have coconut milk"))
        assertTrue(legacyQuestion.endsWith(followUp))
        assertTrue(legacyQuestion.length <= 1000)
    }
}
