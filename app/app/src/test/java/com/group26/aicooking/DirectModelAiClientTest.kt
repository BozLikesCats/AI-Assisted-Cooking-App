package com.group26.aicooking

import com.group26.aicooking.ai.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.internal.connection.RealCall
import okhttp3.internal.http.RealInterceptorChain
import okhttp3.internal.http.RetryAndFollowUpInterceptor
import okio.Buffer
import okio.BufferedSource
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** 所有网络响应来自本地拦截器；不打开 socket，也不读取或签发真实密钥。 */
class DirectModelAiClientTest {
    private val transports = mutableListOf<OkHttpClient>()
    @After fun cleanup() { transports.forEach { it.dispatcher.executorService.shutdown(); it.connectionPool.evictAll() } }

    private fun settings(now: () -> Long = { 1000L }) = ModelApiSettings(now).also {
        it.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, "st-offline-test-key", 2000)
    }
    private fun request(status: String = "WAITING", remaining: Long? = null): AiRequest {
        val fixture = AiResponseParser.json.decodeFromString<AiRequest>(File("../../contracts/ai/alpha-v1/askCooking.request.json").readText())
        return fixture.copy(promptVersion = DIRECT_COOKING_PROMPT_VERSION, input = buildJsonObject {
            fixture.input.forEach { (key, value) -> put(key, value) }
            put("timerStatus", status); put("timerRemainingSeconds", remaining?.let(::JsonPrimitive) ?: JsonNull)
            put("currentStepId", fixture.context.stepId!!)
            putJsonArray("allowedActions") {
                when (status) {
                    "ACTIVE" -> { add("PAUSE_TIMER"); add("CANCEL_TIMER") }
                    "PAUSED" -> { add("RESUME_TIMER"); add("CANCEL_TIMER") }
                    else -> add("START_TIMER")
                }
                add("FINISH_COOKING")
                add("GO_TO_STEP"); add("RESTART_RECIPE"); add("END_COOKING")
            }
        })
    }
    private fun response(
        content: JsonObject = buildJsonObject { put("message", "Keep a gentle simmer and check the current instruction."); put("proposedAction", JsonNull) },
        finish: String = "stop",
    ) = buildJsonObject {
        put("id", "synthetic-provider-response"); put("model", DEFAULT_MODEL_NAME)
        putJsonArray("choices") { add(buildJsonObject {
            put("finish_reason", finish)
            putJsonObject("message") { put("role", "assistant"); put("content", content.toString()) }
        }) }
        putJsonObject("usage") { put("prompt_tokens", 50); put("completion_tokens", 12) }
    }.toString()
    private fun client(settings: ModelApiSettings, handler: (Interceptor.Chain) -> Response): DirectModelAiClient {
        val http = OkHttpClient.Builder().addInterceptor(handler).build().also(transports::add)
        return DirectModelAiClient(settings, http)
    }
    private fun reply(chain: Interceptor.Chain, text: String = response(), code: Int = 200, unknownLength: Boolean = false): Response {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val body = if (unknownLength) object : ResponseBody() {
            override fun contentType() = "application/json".toMediaType()
            override fun contentLength() = -1L
            override fun source(): BufferedSource = Buffer().write(bytes)
        } else text.toResponseBody("application/json".toMediaType())
        return Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Offline fixture").body(body).build()
    }
    private fun failure(code: String, action: () -> Unit): AiFailure {
        try { action(); fail("Expected $code") } catch (error: AiFailure) { assertEquals(code, error.code); return error }
        error("Expected failure")
    }

    @Test fun onlyOfficialBeijingBaseUrlsAreAccepted() {
        val settings = settings()
        settings.configure("https://workspace-test.cn-beijing.maas.aliyuncs.com/compatible-mode/v1", DEFAULT_MODEL_NAME, "st-offline-test-key", 2000)
        assertTrue(settings.state.value.baseUrl.endsWith("/compatible-mode/v1/"))
        for (url in listOf("http://dashscope.aliyuncs.com/compatible-mode/v1/", "https://example.invalid/compatible-mode/v1/",
            "https://dashscope.aliyuncs.com.evil.invalid/compatible-mode/v1/", "https://dashscope.aliyuncs.com/v1/ai/",
            "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions", "https://dashscope.aliyuncs.com:444/compatible-mode/v1/",
            "https://user:password@dashscope.aliyuncs.com/compatible-mode/v1/", "$DEFAULT_MODEL_BASE_URL?key=forbidden",
            "$DEFAULT_MODEL_BASE_URL#fragment")) {
            try { settings.configure(url, DEFAULT_MODEL_NAME, "st-offline-test-key", 2000); fail("URL should be rejected") }
            catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun permanentKeysInvalidExpiryAndHeaderInjectionAreRejectedWithoutChangingConfig() {
        val settings = settings()
        val saved = settings.state.value
        for ((key, expiry) in listOf("sk-permanent" to 2000L, "st-" to 2000L, "st-line\nbreak" to 2000L,
            "st-\u4e2d\u6587" to 2000L, "st-hidden\u200Bcharacter" to 2000L,
            "st-key" to 1000L, "st-key" to 2801L, "st-key" to Long.MAX_VALUE)) {
            try { settings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, key, expiry); fail("Invalid credential") }
            catch (_: IllegalArgumentException) { assertSame(saved, settings.state.value) }
        }
        assertFalse(saved.toString().contains("st-offline-test-key"))
        assertFalse(ModelApiSettings().state.value.configured)
    }

    @Test fun invalidModelsPreserveSettingsAndSaveAndClearAdvanceRevision() {
        val settings = settings()
        val saved = settings.state.value
        for (model in listOf("", "bad model", "model\nname", "x".repeat(129))) {
            try { settings.configure(DEFAULT_MODEL_BASE_URL, model, "st-offline-test-key", 2000); fail("Invalid model") }
            catch (_: IllegalArgumentException) { assertSame(saved, settings.state.value) }
        }
        settings.configure(DEFAULT_MODEL_BASE_URL, "  $DEFAULT_MODEL_NAME  ", "st-offline-test-key", 2800)
        assertEquals(saved.revision + 1, settings.state.value.revision)
        assertEquals(DEFAULT_MODEL_NAME, settings.state.value.model)
        settings.clear()
        assertEquals(saved.revision + 2, settings.state.value.revision)
        assertEquals("", settings.state.value.apiKey)
        assertFalse(settings.state.value.configured)
    }

    @Test fun expiredAndUnconfiguredKeysStopBeforeTransport() {
        var now = 1000L
        val settings = settings { now }
        var calls = 0
        val api = client(settings) { calls++; reply(it) }
        now = 2000
        failure("KEY_EXPIRED") { runBlocking { api.askCooking(request()) } }
        settings.clear()
        failure("NOT_CONFIGURED") { runBlocking { api.askCooking(request()) } }
        assertEquals(0, calls)
    }

    @Test fun productionDependenciesSelectDirectApiWithoutAnOldGatewayFallback() {
        val dependencies = AppDependencies.production()
        assertTrue(dependencies.ai is DirectModelAiClient)
        assertEquals(DIRECT_COOKING_PROMPT_VERSION, dependencies.ai.cookingPromptVersion)
        assertFalse(dependencies.modelSettings.state.value.configured)
    }

    @Test fun sendsChatCompletionsAndBuildsIdentityFromTheOriginalRequest() = runBlocking {
        val settings = settings()
        val request = request()
        var calls = 0
        val api = client(settings) { chain ->
            calls++
            val http = chain.request()
            assertEquals("/compatible-mode/v1/chat/completions", http.url.encodedPath)
            assertEquals("Bearer st-offline-test-key", http.header("Authorization"))
            assertNull(http.header("X-Timeout-Ms"))
            val body = Buffer().also { checkNotNull(http.body).writeTo(it) }.readUtf8()
            assertFalse(body.contains("st-offline-test-key"))
            val json = AiResponseParser.json.parseToJsonElement(body).jsonObject
            assertFalse("operation" in json); assertFalse("context" in json); assertFalse("requestId" in json)
            assertEquals(JsonPrimitive(false), json["stream"])
            assertEquals(JsonPrimitive(false), json["enable_thinking"])
            assertEquals(1024, json.getValue("max_tokens").jsonPrimitive.int)
            assertEquals(request.input.toString(), json.getValue("messages").jsonArray[1].jsonObject.getValue("content").jsonPrimitive.content)
            reply(chain)
        }
        val answer = api.askCooking(request)
        assertEquals(1, calls)
        assertEquals(request.requestId, answer.requestId); assertEquals(request.context, answer.context)
        assertEquals(request.promptVersion, answer.promptVersion)
        assertEquals(DEFAULT_MODEL_NAME, answer.model)
        assertEquals(50L, answer.usage?.inputTokens); assertEquals(12L, answer.usage?.outputTokens)
        assertNull(AiResponseParser.answer(answer, request.context.stepId!!).proposedAction)
    }

    @Test fun allTimerStatesRemainImmutableRequestSnapshots() {
        for ((status, remaining) in listOf("WAITING" to null, "ACTIVE" to 37L, "CANCELLED" to 20L, "FINISHED" to 0L)) {
            val request = request(status, remaining)
            val body = directCookingBody(request, DEFAULT_MODEL_NAME)
            val sent = AiResponseParser.json.parseToJsonElement(body.getValue("messages").jsonArray[1].jsonObject.getValue("content").jsonPrimitive.content)
            assertEquals(request.input, sent)
            assertEquals(request.context, directCookingReply(response(), request).context)
        }
    }

    @Test fun invalidStepAndTimerSnapshotsNeverReachTransport() {
        var calls = 0
        val api = client(settings()) { calls++; reply(it) }
        val original = request()
        val cases = listOf(original.copy(context = original.context.copy(stepId = "wrong-step")),
            request("ACTIVE", 61), request("FINISHED", 1), request("UNKNOWN"),
            original.copy(input = buildJsonObject { original.input.forEach { (key, value) -> put(key, value) }; put("question", "x".repeat(1001)) }),
            original.copy(promptVersion = "wrong-prompt"))
        cases.forEach { failure("INVALID_INPUT") { runBlocking { api.askCooking(it) } } }
        assertEquals(0, calls)
    }

    @Test fun oversizedRequestsAreRejectedWithoutTruncationOrNetwork() {
        val original = request()
        val oversized = original.copy(input = buildJsonObject {
            original.input.forEach { (key, value) -> put(key, value) }
            putJsonArray("history") { add(buildJsonObject { put("role", "user"); put("text", "x".repeat(262144)) }) }
        })
        var calls = 0
        val api = client(settings()) { calls++; reply(it) }
        failure("REQUEST_TOO_LARGE") { runBlocking { api.askCooking(oversized) } }
        assertEquals(0, calls)
    }

    @Test fun HTTPFailuresDoNotRetryRedirectOrExposeResponseBodies() {
        for (status in listOf(302, 400, 401, 403, 429, 503)) {
            var calls = 0
            val api = client(settings()) { calls++; reply(it, "private upstream details st-do-not-echo", status) }
            val expected = when (status) { 401, 403 -> "ACCESS_DENIED"; 429 -> "LIMIT"; 503 -> "SERVICE"; else -> "HTTP_$status" }
            val error = failure(expected) { runBlocking { api.askCooking(request()) } }
            assertFalse(error.message.contains("st-do-not-echo")); assertEquals(1, calls)
            assertEquals(status == 503, error.retryable)
            assertTrue(error.message.contains("usage may have occurred"))
        }
    }

    @Test fun retryAfterZeroCannotReplayTheModelPost() {
        var calls = 0
        val api = client(settings()) { chain ->
            // Exercise the bundled OkHttp 4.12 follow-up policy, with no Connect/CallServer
            // interceptor: the terminal response is entirely in memory, so no socket can open.
            val call = chain.call() as RealCall
            val terminal = Interceptor {
                calls++
                reply(it, code = 503).newBuilder().header("Retry-After", "0").build()
            }
            RealInterceptorChain(call, listOf(RetryAndFollowUpInterceptor(call.client), terminal),
                0, null, chain.request(), 1000, 1000, 1000).proceed(chain.request())
        }
        val error = failure("SERVICE") { runBlocking { api.askCooking(request()) } }
        assertTrue(error.retryable) // Only AiTask's explicit manual retry remains available.
        assertEquals(1, calls)
    }

    @Test fun deadlineAndCancellationCancelTransportWithoutAutomaticRetry() = runBlocking {
        for (cancel in listOf(false, true)) {
            val entered = CompletableDeferred<okhttp3.Call>()
            val release = CountDownLatch(1)
            val finished = CountDownLatch(1)
            val calls = AtomicInteger()
            val api = client(settings()) { chain ->
                calls.incrementAndGet()
                entered.complete(chain.call())
                try {
                    check(release.await(5, TimeUnit.SECONDS)) { "Offline response was not released" }
                    reply(chain)
                } finally { finished.countDown() }
            }
            val pending = async { runCatching { api.askCooking(request().copy(timeoutMs = if (cancel) 30_000 else 1000)) } }
            try {
                val call = withTimeout(5000) { entered.await() }
                if (cancel) {
                    pending.cancelAndJoin()
                    assertTrue(pending.isCancelled)
                } else {
                    val error = withTimeout(5000) { pending.await() }.exceptionOrNull() as AiFailure
                    assertEquals("TIMEOUT", error.code)
                    assertTrue(error.retryable)
                }
                assertTrue(call.isCanceled())
                assertEquals(1, calls.get())
            } finally {
                release.countDown()
                pending.cancelAndJoin()
                assertTrue(finished.await(5, TimeUnit.SECONDS))
            }
        }
    }

    @Test fun knownAndUnknownLengthErrorsAreCappedBeforeRetrofitBuffersThem() {
        for (unknown in listOf(false, true)) {
            val api = client(settings()) { reply(it, "x".repeat(262145), 503, unknown) }
            failure("RESPONSE_TOO_LARGE") { runBlocking { api.askCooking(request()) } }
        }
    }

    @Test fun incompleteMalformedAndActionBearingRepliesAreRejected() {
        val request = request()
        val cases = listOf("{}", response().dropLast(2), response(finish = "length"),
            response(buildJsonObject { put("message", "Do it"); putJsonObject("proposedAction") { put("type", "NEXT_STEP") } }),
            response(buildJsonObject { put("message", ""); put("proposedAction", JsonNull) }),
            response(buildJsonObject { put("message", 123); put("proposedAction", JsonNull) }),
            response(buildJsonObject { put("message", "Text"); put("proposedAction", JsonNull); put("extra", "not allowed") }))
        cases.forEach { text -> try { directCookingReply(text, request); fail("Invalid model response") } catch (_: AiFailure) { } }
    }

    @Test fun directActionRequiresAnExactCurrentQuestionQuoteAndBoundedDuration() {
        val original = request()
        val request = original.copy(input = buildJsonObject {
            original.input.forEach { (key, value) -> put(key, value) }
            put("question", "Start a five minute timer")
            putJsonArray("allowedActions") { add("START_TIMER"); add("FINISH_COOKING"); add("GO_TO_STEP"); add("RESTART_RECIPE"); add("END_COOKING") }
        })
        fun action(quote: String = "Start a five minute timer", seconds: Int = 300, step: String = "alpha-fixture-step") =
            buildJsonObject {
                put("message", "The timer can start.")
                putJsonObject("proposedAction") {
                    put("type", "START_TIMER"); put("stepId", step); put("quote", quote); put("durationSeconds", seconds)
                    put("targetStepNumber", JsonNull)
                }
            }
        val reply = directCookingReply(response(action()), request)
        assertEquals(300, AiResponseParser.answer(reply, request.context.stepId!!,
            "Start a five minute timer").proposedAction!!.durationSeconds)
        for (invalid in listOf(action(quote = "from earlier history"), action(seconds = 0),
            action(seconds = 14_401), action(step = "another-step"))) {
            try { directCookingReply(response(invalid), request); fail("Invalid action should be rejected") }
            catch (_: AiFailure) { }
        }
    }

    @Test fun settingsChangeWhileWaitingRejectsTheOldReply() {
        for (clear in listOf(false, true)) {
            val settings = settings()
            val api = client(settings) {
                if (clear) settings.clear()
                else settings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, "st-offline-replacement", 2000)
                reply(it)
            }
            failure("CONFIGURATION_CHANGED") { runBlocking { api.askCooking(request()) } }
        }
    }

    @Test fun invalidUtf8IsAResponseFailureRatherThanARetryableNetworkFailure() {
        val api = client(settings()) { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Offline fixture")
                .body(byteArrayOf(0xC3.toByte(), 0x28).toResponseBody("application/json".toMediaType())).build()
        }
        val error = failure("INVALID_RESPONSE") { runBlocking { api.askCooking(request()) } }
        assertFalse(error.retryable)
    }

    @Test fun otherOperationsAreExplicitlyUnavailableAndNeverUseAServerOrFixedAnswer() {
        var calls = 0
        val api = client(settings()) { calls++; reply(it) }
        failure("OPERATION_NOT_AVAILABLE") { runBlocking { api.extractIngredients(request().copy(operation = "extractIngredients")) } }
        failure("OPERATION_NOT_AVAILABLE") { runBlocking { api.prepareRecipe(request().copy(operation = "prepareRecipe")) } }
        assertEquals(0, calls)
    }

    @Test fun refusedToolBearingAndInvalidUsageRepliesAreRejectedWhileMissingUsageStaysUnknown() {
        val valid = AiResponseParser.json.parseToJsonElement(response()).jsonObject
        fun changedMessage(field: String, value: JsonElement) = buildJsonObject {
            valid.forEach { (key, item) -> put(key, item) }
            putJsonArray("choices") { add(buildJsonObject {
                put("finish_reason", "stop")
                putJsonObject("message") {
                    put("content", """{"message":"Synthetic answer","proposedAction":null}""")
                    put(field, value)
                }
            }) }
        }.toString()
        val invalid = listOf(changedMessage("refusal", JsonPrimitive("Refused")),
            changedMessage("function_call", buildJsonObject { put("name", "nextStep") }),
            changedMessage("tool_calls", buildJsonArray { add(buildJsonObject { put("type", "function") }) })) +
            listOf(JsonPrimitive(-1), JsonPrimitive("12"), JsonPrimitive(1.5), JsonPrimitive(true)).map { count ->
                JsonObject(valid + ("usage" to buildJsonObject { put("prompt_tokens", count) })).toString()
            } + response(buildJsonObject { put("message", "x".repeat(8001)); put("proposedAction", JsonNull) })
        invalid.forEach { raw ->
            try { directCookingReply(raw, request()); fail("Invalid response accepted") }
            catch (error: AiFailure) { assertFalse(error.retryable) }
        }
        assertNull(directCookingReply(JsonObject(valid - "usage").toString(), request()).usage)
        assertEquals(AiUsage(), directCookingReply(JsonObject(valid + ("usage" to buildJsonObject {})).toString(), request()).usage)
    }

    @Test fun localFailuresHaveNoUsageWarningButTransportFailuresHaveOneSanitizedWarning() {
        var calls = 0
        val config = ModelApiSettings { 1000L }
        val api = client(config) { calls++; throw java.io.IOException("private upstream st-do-not-echo") }
        val local = failure("NOT_CONFIGURED") { runBlocking { api.askCooking(request()) } }
        assertFalse(local.message.contains("usage may have occurred"))
        config.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, "st-offline-test-key", 2000)
        val invalid = failure("INVALID_INPUT") { runBlocking { api.askCooking(request().copy(timeoutMs = 0)) } }
        assertFalse(invalid.message.contains("usage may have occurred"))
        assertEquals(0, calls)
        val network = failure("NETWORK") { runBlocking { api.askCooking(request()) } }
        assertTrue(network.retryable)
        assertEquals(1, Regex("usage may have occurred").findAll(network.message).count())
        assertFalse(network.message.contains("st-do-not-echo"))
        assertEquals(1, calls)
    }
}
