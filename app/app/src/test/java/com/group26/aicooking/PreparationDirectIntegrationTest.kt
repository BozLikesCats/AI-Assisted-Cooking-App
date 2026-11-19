package com.group26.aicooking

import androidx.lifecycle.ViewModelStore
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.ui.preparation.*
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview
import kotlinx.coroutines.*
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.*
import org.junit.Assert.*
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Actual VM -> AiTask -> Retrofit -> strict parser; terminal interceptor forbids all sockets. */
@OptIn(ExperimentalCoroutinesApi::class)
class PreparationDirectIntegrationTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val store = ViewModelStore()
    private var sequence = 0
    private var now = 1000L
    private val settings = ModelApiSettings { now }
    private val wires = CopyOnWriteArrayList<JsonObject>()
    private val calls = CopyOnWriteArrayList<Call>()
    private val gates = mutableListOf<CountDownLatch>()
    private var expectedDeadline = 30_000
    private var respond: (Interceptor.Chain) -> Response = { response(it) }
    private val transport = OkHttpClient.Builder().dns(object : Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> = error("Offline test forbids DNS")
    }).addInterceptor { chain ->
        calls += chain.call()
        assertTrue(checkNotNull(chain.request().body).isOneShot())
        assertEquals(expectedDeadline, chain.readTimeoutMillis())
        wires += AiResponseParser.json.parseToJsonElement(Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()).jsonObject
        respond(chain)
    }.build()
    private val client = DirectModelAiClient(settings, transport)
    private val recipe = Recipe("offline-prep", "Onion soup", ingredients = listOf(Ingredient("Onion", "2")),
        steps = listOf(Step("edited", "Finely chop the onion. Use a knife."), Step("heat", "Heat the oil.")),
        rawInstructions = "Removed source must not be sent")
    private fun snapshot(id: String = "submission") = ReviewedRecipePreview(id, recipe, "source", "v4", recipe.rawInstructions!!, emptyMap())
    private val task = PreparationSuggestion(PreparationTaskGroup.PREPARATION, PreparationAction.CUT, "Finely chop the onion",
        listOf("ingredient:0"), listOf(PreparationSourceReference("edited", "Finely chop the onion.")))
    private fun content(tasks: List<PreparationSuggestion> = listOf(task)) = AiResponseParser.json.encodeToJsonElement(PreparationChecklistDraft(tasks)).toString()
    private fun request(input: JsonObject = preparationChecklistInput(recipe), timeout: Long = 30_000) = AiRequest(
        operation = "prepareChecklist", promptVersion = PREPARATION_CHECKLIST_PROMPT_VERSION, timeoutMs = timeout,
        context = AiContext(sourceKey = "source-key", sourceVersion = "v4", previewId = "submission", draftRevision = 3), input = input)
    private fun configure() = settings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, "st-offline-preparation", now + 1200)
    private fun model() = PreparationChecklistViewModel(client, settings.state.value.revision).also { store.put("prep-${sequence++}", it) }
    private fun envelope(content: String, finish: String = "stop") = buildJsonObject {
        put("model", "offline-provider")
        putJsonArray("choices") { add(buildJsonObject {
            put("finish_reason", finish); putJsonObject("message") { put("content", content) }
        }) }
        putJsonObject("usage") { put("prompt_tokens", 80); put("completion_tokens", 30) }
    }.toString()
    private fun response(chain: Interceptor.Chain, body: String = envelope(content()), code: Int = 200) = Response.Builder()
        .request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Offline only")
        .body(body.toResponseBody("application/json".toMediaType())).build()
    private suspend fun await(check: () -> Boolean) { withTimeout(5000) { while (!check()) delay(5) } }
    private suspend fun settled(vm: PreparationChecklistViewModel) = await {
        vm.state.value.generation != ChecklistGeneration.GENERATING && vm.attempts.value.lastOrNull()?.outcome != "STARTED"
    }
    private suspend fun failure(code: String, block: suspend () -> Unit) {
        try { block(); fail("Expected $code") } catch (error: AiFailure) { assertEquals(code, error.code) }
    }
    @Before fun setup() { Dispatchers.setMain(main) }
    @After fun cleanup() {
        gates.forEach { it.countDown() }
        runBlocking(main) { store.clear() }
        transport.dispatcher.executorService.shutdown()
        assertTrue(transport.dispatcher.executorService.awaitTermination(5, TimeUnit.SECONDS))
        transport.connectionPool.evictAll(); Dispatchers.resetMain(); main.close()
    }

    @Test fun fullChainUsesFrozenEditedInputAndKeepsUserWorkAndProviderRecord() = runBlocking(main) {
        configure()
        val gate = CountDownLatch(1).also(gates::add)
        respond = { chain -> check(gate.await(5, TimeUnit.SECONDS)); response(chain) }
        val vm = model(); vm.open(snapshot(), "source-key", 3)
        assertTrue(calls.isEmpty()); vm.generate()
        await { wires.size == 1 }
        vm.toggle("ingredient:0"); vm.openEditor(); vm.editText("Find a towel"); vm.saveEditor()
        vm.open(snapshot(), "source-key", 3); vm.generate()
        gate.countDown(); settled(vm)
        assertEquals(ChecklistGeneration.READY, vm.state.value.generation)
        assertEquals(2, vm.state.value.items.size); assertTrue(vm.state.value.items.first().checked)
        assertEquals(1, vm.state.value.pendingSuggestions?.size)
        assertTrue(vm.addSuggestions("submission"))
        assertEquals(3, vm.state.value.items.size)
        assertEquals(1, calls.size)
        val wire = wires.single()
        assertEquals(4096, wire.getValue("max_tokens").jsonPrimitive.int)
        assertEquals(JsonPrimitive(false), wire["stream"])
        assertEquals(JsonPrimitive("json_object"), wire.getValue("response_format").jsonObject["type"])
        val payload = AiResponseParser.json.parseToJsonElement(wire.getValue("messages").jsonArray[1].jsonObject.getValue("content").jsonPrimitive.content).jsonObject
        assertEquals(setOf("title", "ingredients", "steps", "previewId", "sourceVersion", "draftRevision"), payload.keys)
        assertEquals("submission", payload.getValue("previewId").jsonPrimitive.content)
        assertEquals(3, payload.getValue("draftRevision").jsonPrimitive.int)
        assertEquals(preparationChecklistInput(recipe)["steps"], payload["steps"])
        assertFalse(wire.toString().contains("Removed source"))
        assertEquals("ACCEPTED", vm.attempts.value.single().outcome)
        assertEquals("offline-provider", vm.attempts.value.single().model)
        assertEquals(30L, vm.attempts.value.single().usage?.outputTokens)
    }

    @Test fun missingAndExpiredConfigurationDoNotConsumeAttemptsOrReachTransport() = runBlocking(main) {
        val vm = model(); vm.open(snapshot(), "key", 0); vm.generate()
        assertEquals(ChecklistGeneration.UNAVAILABLE, vm.state.value.generation); assertEquals(0, vm.state.value.attempts)
        configure(); now += 1201; vm.generate()
        assertEquals(0, vm.state.value.attempts); assertTrue(calls.isEmpty())
        configure(); vm.onAiConfigurationChanged(settings.state.value.revision); vm.open(snapshot(), "key", 0)
        assertTrue(calls.isEmpty())
        vm.generate(); settled(vm); assertEquals(1, calls.size)
    }

    @Test fun httpAndNetworkErrorsKeepChecklistAndPermitOnlyOneExplicitReissue() = runBlocking(main) {
        configure()
        for (code in listOf(401, 429, 500, 503, -1)) {
            val count = calls.size
            respond = { if (code == -1) throw IOException("offline") else response(it, "{}", code) }
            val vm = model(); vm.open(snapshot("submission-$code"), "key", 0); vm.generate(); settled(vm)
            assertEquals(ChecklistGeneration.FAILED, vm.state.value.generation)
            assertTrue(vm.state.value.message!!.contains("usage may have occurred"))
            vm.toggle("ingredient:0")
            assertEquals(count + 1, calls.size)
            if (code == 401 || code == 429) {
                assertFalse(vm.state.value.canGenerate)
                vm.generate(); assertEquals(count + 1, calls.size)
                continue
            }
            vm.generate(); vm.generate(); settled(vm); vm.generate()
            assertEquals(count + 2, calls.size); assertTrue(vm.state.value.items.single().checked)
            assertFalse(vm.state.value.canGenerate)
            assertEquals(wires[count], wires[count + 1])
            assertEquals(vm.attempts.value.first().requestId, vm.attempts.value.last().retryOfRequestId)
        }
    }

    @Test fun invalidStrictRepliesFailAsAWholeAndEmptyAndDuplicateRepliesSucceed() = runBlocking(main) {
        configure()
        val valid = content()
        for (bad in listOf(valid.dropLast(1), valid.replace("CUT", "HEAT"), valid.replace("ingredient:0", "foreign"),
            valid.replace("edited", "deleted"), valid.replace("Finely chop the onion.", "Invented quote."),
            valid.dropLast(1) + ",\"advanceStep\":true}", content(List(31) { task }), content(listOf(task.copy(text = "x".repeat(201)))))) {
            respond = { response(it, envelope(bad)) }
            val vm = model(); vm.open(snapshot("invalid-${sequence}"), "key", 0); vm.generate(); settled(vm)
            assertEquals(ChecklistGeneration.FAILED, vm.state.value.generation); assertEquals(1, vm.state.value.items.size)
            assertNull(vm.state.value.pendingSuggestions)
            assertTrue(vm.attempts.value.single().outcome in setOf("INVALID_RESPONSE", "INVALID_JSON", "INVALID_CONTENT"))
        }
        for (tasks in listOf(emptyList(), listOf(task, task.copy(text = "  FINELY  CHOP THE ONION  ")))) {
            respond = { response(it, envelope(content(tasks))) }
            val vm = model(); vm.open(snapshot("valid-${sequence}"), "key", 0); vm.generate(); settled(vm)
            assertEquals(ChecklistGeneration.READY, vm.state.value.generation)
            assertEquals(1, vm.state.value.items.size)
            assertEquals(if (tasks.isEmpty()) 0 else 1, vm.state.value.pendingSuggestions?.size)
        }
        respond = { response(it, envelope(valid, "length")) }
        failure("INVALID_RESPONSE") { client.prepareChecklist(request()) }
    }

    @Test fun sizeBoundsValidateCompleteRequestAndResponseWithoutTruncating() = runBlocking(main) {
        configure()
        val oversized = preparationChecklistInput(recipe.copy(ingredients = listOf(Ingredient("Onion", "x".repeat(262_144)))))
        failure("REQUEST_TOO_LARGE") { client.prepareChecklist(request(oversized)) }; assertTrue(calls.isEmpty())
        respond = { response(it, "x".repeat(262_145)) }
        failure("RESPONSE_TOO_LARGE") { client.prepareChecklist(request()) }; assertEquals(1, calls.size)
    }

    @Test fun cancellationAndConfigurationRevisionDiscardInFlightResponse() = runBlocking(main) {
        configure()
        val gate = CountDownLatch(1).also(gates::add)
        respond = { chain -> check(gate.await(5, TimeUnit.SECONDS)); response(chain) }
        val vm = model(); vm.open(snapshot(), "key", 0); vm.generate(); await { calls.size == 1 }
        settings.clear(); vm.onAiConfigurationChanged(settings.state.value.revision); gate.countDown(); settled(vm)
        assertTrue(calls.single().isCanceled()); assertEquals(1, vm.state.value.items.size)
        assertEquals(ChecklistGeneration.CANCELLED, vm.state.value.generation)
        vm.open(snapshot(), "key", 0); assertEquals(1, calls.size)
        configure(); respond = { response(it) }; vm.generate(); settled(vm)
        assertEquals(ChecklistGeneration.READY, vm.state.value.generation)
        // The client also protects a late reply when no page observer is running.
        respond = { configure(); response(it) }
        failure("CONFIGURATION_CHANGED") { client.prepareChecklist(request()) }
    }

    @Test fun deadlineAndRedirectNeverBecomeAnAutomaticRetry() = runBlocking(main) {
        configure()
        val gate = CountDownLatch(1).also(gates::add)
        expectedDeadline = 250
        respond = { chain -> check(gate.await(5, TimeUnit.SECONDS)); response(chain) }
        failure("TIMEOUT") { client.prepareChecklist(request(timeout = 250)) }
        assertEquals(1, calls.size); assertTrue(calls.single().isCanceled()); gate.countDown()
        expectedDeadline = 30_000
        respond = { response(it, "{}", 302).newBuilder().header("Location", "https://example.invalid/").build() }
        try { client.prepareChecklist(request()); fail() } catch (_: AiFailure) { }
        assertEquals(2, calls.size)
    }
}
