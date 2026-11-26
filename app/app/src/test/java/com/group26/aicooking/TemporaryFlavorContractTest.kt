package com.group26.aicooking

import com.group26.aicooking.account.AccountApi
import com.group26.aicooking.ai.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class TemporaryFlavorContractTest {
    private val legacy = buildJsonObject {
        putJsonArray("ingredients") { }
        put("timeLimit", JsonNull)
        put("cuisine", JsonNull)
        putJsonArray("unapplied") { }
    }

    private fun content(name: String, quote: String) = buildJsonObject {
        legacy.forEach { (key, value) -> put(key, value) }
        putJsonArray("flavors") { add(buildJsonObject { put("name", name); put("quote", quote) }) }
    }

    private fun reply(content: JsonObject, version: String = RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION) =
        AiReply(1, "flavor-test", "extractIngredients", version, AiContext(), "fixed-model", "stop", content)

    @Test fun bilingualFlavorEvidenceAndLegacyRepliesParse() {
        val english = AiResponseParser.discovery(reply(content("Spicy", "I want spicy food")), "I want spicy food.")
        assertEquals(listOf(DiscoveryFlavor("Spicy", "I want spicy food")), english.flavors)
        val chinese = AiResponseParser.discovery(reply(content("Spicy", "想吃辣一点"),
            RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION + BILINGUAL_PROMPT_SUFFIX), "有番茄，想吃辣一点。")
        assertEquals("想吃辣一点", chinese.flavors.single().quote)
        for (version in listOf(RECIPE_DISCOVERY_PROMPT_VERSION, RECIPE_DISCOVERY_PROMPT_VERSION + BILINGUAL_PROMPT_SUFFIX,
            RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION)) {
            assertTrue(AiResponseParser.discovery(reply(legacy, version), "I have tomato.").flavors.isEmpty())
        }
    }

    @Test fun inventedMismatchedAndNegatedFlavorEvidenceIsRejected() {
        for (invalid in listOf(content("Unknown", "spicy"), content("Sweet", "spicy"),
            content("Spicy", "invented spicy words"), content("Spicy", "I do not want spicy food"))) {
            assertTrue(runCatching {
                AiResponseParser.discovery(reply(invalid), "I want spicy food. I do not want spicy food.")
            }.exceptionOrNull() is AiFailure)
        }
        assertTrue(runCatching {
            AiResponseParser.discovery(reply(content("Spicy", "spicy"), RECIPE_DISCOVERY_PROMPT_VERSION), "spicy")
        }.exceptionOrNull() is AiFailure)
    }

    @Test fun unsupportedServerFallsBackToTheOriginalBilingualContract() = runBlocking {
        val versions = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val body = Buffer().also { checkNotNull(chain.request().body).writeTo(it) }.readUtf8()
            val request = AiResponseParser.json.decodeFromString<AiRequest>(body)
            versions += request.promptVersion
            val unsupported = request.promptVersion.startsWith(RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION)
            val responseBody = if (unsupported) "{\"detail\":\"UNSUPPORTED_VERSION\"}" else
                AiResponseParser.json.encodeToString(AiReply(1, request.requestId, request.operation,
                    request.promptVersion, request.context, "fixed-model", "stop", legacy))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (unsupported) 422 else 200).message("fixture")
                .body(responseBody.toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val api = AccountApi("https://fixture.invalid/", client)
            val request = AiRequest(operation = "extractIngredients",
                promptVersion = RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION + BILINGUAL_PROMPT_SUFFIX,
                context = AiContext(), input = buildJsonObject { put("description", "想吃辣一点") })
            repeat(2) {
                val response = api.completeAi("fixture-token", request.copy(requestId = "request-$it"))
                assertEquals(request.promptVersion, response.promptVersion)
                assertTrue(AiResponseParser.discovery(response, "想吃辣一点").flavors.isEmpty())
            }
            assertEquals(listOf("recipe-discovery-v2-bilingual", "recipe-discovery-v1-bilingual", "recipe-discovery-v1-bilingual"), versions)
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }
}
