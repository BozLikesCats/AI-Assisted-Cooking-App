package com.group26.aicooking

import com.group26.aicooking.ai.*
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.whatcanicook.*
import com.group26.aicooking.ui.review.*
import com.group26.aicooking.ui.recipe.*
import com.group26.aicooking.ui.prototype.*
import com.group26.aicooking.data.remote.themealdb.MealDetailDto
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

@OptIn(ExperimentalCoroutinesApi::class)
class AiW6Test {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun cleanup() { Dispatchers.resetMain() }

    private class Scripted(private val block: suspend (AiRequest) -> AiReply) : AiGatewayClient {
        override val label = "Explicit test double"
        override suspend fun extractIngredients(request: AiRequest) = block(request)
        override suspend fun prepareRecipe(request: AiRequest) = block(request)
        override suspend fun askCooking(request: AiRequest) = block(request)
    }
    private fun reply(request: AiRequest, text: String = "Answer for the original question.") = AiReply(1, request.requestId,
        request.operation, request.promptVersion, request.context, "test-double", "stop", buildJsonObject { put("message", text) })
    private fun request() = AiRequest(operation = "askCooking", context = AiContext(previewId = "preview", stepId = "step"),
        input = buildJsonObject { put("question", "What does simmer mean?") })
    private fun fail(block: () -> Unit) {
        try { block(); fail("Expected validation failure") } catch (_: AiFailure) { }
    }
    private fun cooking(client: AiGatewayClient): CookingViewModel {
        val review = RecipeReviewViewModel(FixedAiGatewayClient()).also { it.open(PrototypeFixtures.normal) }
        return CookingViewModel(client).also { it.acceptPreview(review.beginSubmission()!!) }
    }

    @Test fun frozenContractNormalAndFailureExamplesAreExecutable() {
        val directory = File("../../contracts/ai/w6-v0")
        assertTrue(directory.isDirectory)
        for (operation in listOf("extractIngredients", "prepareRecipe", "askCooking")) {
            val normal = AiResponseParser.json.decodeFromString<AiReply>(File(directory, "$operation.normal.json").readText())
            val failure = AiResponseParser.json.decodeFromString<AiReply>(File(directory, "$operation.failure.json").readText())
            val request = AiRequest(operation = operation, requestId = normal.requestId, context = normal.context, input = buildJsonObject {})
            AiResponseParser.validateEnvelope(normal, request)
            when (operation) {
                "extractIngredients" -> { AiResponseParser.ingredients(normal, "tomato"); fail { AiResponseParser.ingredients(failure, "tomato") } }
                "prepareRecipe" -> {
                    val source = "Simmer for five minutes after a gentle simmer begins."
                    AiResponseParser.prepared(normal, source); fail { AiResponseParser.prepared(failure, source) }
                }
                else -> { AiResponseParser.answer(normal, "step-1"); fail { AiResponseParser.answer(failure, "step-1") } }
            }
        }
    }

    @Test fun parserRejectsTruncationFencesMissingFieldsWrongTypesAndWrongIdentity() {
        val req = request()
        val wire = AiResponseParser.json.encodeToJsonElement(req).jsonObject
        assertEquals(1, wire.getValue("schemaVersion").jsonPrimitive.int)
        assertEquals(AI_PROMPT_VERSION, wire.getValue("promptVersion").jsonPrimitive.content)
        assertEquals(30_000, wire.getValue("timeoutMs").jsonPrimitive.long)
        val valid = AiResponseParser.json.encodeToJsonElement(reply(req)).toString()
        AiResponseParser.envelope(valid, req)
        for (invalid in listOf(valid.dropLast(2), "```json\n$valid\n```", "{}", valid.replace("\"schemaVersion\":1", "\"schemaVersion\":\"1\"")))
            fail { AiResponseParser.envelope(invalid, req) }
        fail { AiResponseParser.envelope(valid, req.copy(requestId = "other")) }
        fail { AiResponseParser.envelope(valid, req.copy(context = req.context.copy(contextGeneration = 4))) }
        fail { AiResponseParser.validateEnvelope(reply(req).copy(finishReason = "length"), req) }
        fail { AiResponseParser.answer(reply(req).copy(content = buildJsonObject { put("message", 123) }), "step") }
    }

    @Test fun quoteOffsetsPreserveBlankLinesAndUtf16AndRejectAmbiguity() {
        val raw = "🍲\r\n\rChop onion."
        val range = locateQuote(raw, SourceQuote("p0003", "onion"))
        assertEquals("onion", referenceText(raw).substring(range.first, range.last + 1))
        assertEquals(9, range.first)
        fail { locateQuote("stir stir", SourceQuote("p0001", "stir")) }
        fail { locateQuote("Stir.", SourceQuote("p0001", "stir")) }
    }

    @Test fun capAppliesToKnownUnknownAndDecompressedBodiesBeforeParsing() {
        val bytes = ByteArray(33) { 65 }
        fail { readAiBody(ByteArrayInputStream(bytes), 33, 32) }
        fail { readAiBody(ByteArrayInputStream(bytes), -1, 32) }
        assertEquals(32, readAiBody(ByteArrayInputStream(bytes.take(32).toByteArray()), -1, 32).size)
        val zipped = ByteArrayOutputStream().also { output -> GZIPOutputStream(output).use { it.write(ByteArray(3000)) } }.toByteArray()
        fail { GZIPInputStream(ByteArrayInputStream(zipped)).use { readAiBody(it, -1, 100) } }
        assertFalse(httpFailure(401).retryable); assertFalse(httpFailure(403).retryable); assertFalse(httpFailure(429).retryable)
        assertTrue(httpFailure(503).retryable)
    }

    @Test fun retryUsesFailedSnapshotFreshIdAndOnlyOneAdditionalAttempt() = runTest(dispatcher) {
        val requests = mutableListOf<AiRequest>()
        val client = Scripted { requests += it; throw AiFailure("NETWORK", "Injected failure", true) }
        val task = AiTask(backgroundScope, client)
        val req = request()
        task.start(req, { true }) {}
        runCurrent(); assertTrue(task.state.value.canRetry)
        task.retry(); runCurrent(); task.retry(); runCurrent()
        assertEquals(2, requests.size)
        assertEquals(requests[0].input, requests[1].input)
        assertNotEquals(requests[0].requestId, requests[1].requestId)
        assertEquals(requests[0].requestId, requests[1].retryOfRequestId)
        assertFalse(task.state.value.canRetry)
        assertEquals(2, task.attempts.value.size)
    }

    @Test fun cancellationDoesNotReplaceTheFinalIdentityCheck() = runTest(dispatcher) {
        lateinit var continuation: Continuation<AiReply>
        val req = request()
        val task = AiTask(backgroundScope, Scripted { suspendCoroutine { continuation = it } })
        var writes = 0
        task.start(req, { true }) { writes++ }
        runCurrent(); task.invalidate(); continuation.resume(reply(req)); runCurrent()
        assertEquals(0, writes)
        assertFalse(task.state.value.running)
    }

    @Test fun oldRouteCleanupCannotCancelTheNewRouteRequest() = runTest(dispatcher) {
        val task = AiTask(backgroundScope, Scripted { delay(20); reply(it) })
        val oldRelease = task.enterPage()
        val newRelease = task.enterPage()
        var writes = 0
        task.start(request(), { true }) { writes++ }
        runCurrent(); oldRelease(); advanceTimeBy(21); runCurrent()
        assertEquals(1, writes)
        newRelease()
    }

    @Test fun failedQuestionADoesNotOverwriteNewInputB() = runTest(dispatcher) {
        val vm = cooking(Scripted { delay(20); throw AiFailure("NETWORK", "Injected failure", true) })
        vm.onEvent(CookingEvent.Question("Question A")); vm.onEvent(CookingEvent.Send); runCurrent()
        vm.onEvent(CookingEvent.Question("Question B")); advanceUntilIdle()
        assertEquals("Question B", vm.state.value.question)
        assertEquals("Question A", vm.aiState.value.failedInput)
        assertFalse(vm.aiState.value.canRetry)
        assertEquals(0, vm.state.value.stepIndex); assertNull(vm.state.value.timer)
    }

    @Test fun replayOfSamePreviewAndStepCannotAcceptAnOldAnswer() = runTest(dispatcher) {
        lateinit var continuation: Continuation<AiReply>
        lateinit var req: AiRequest
        val vm = cooking(Scripted { request -> req = request; suspendCoroutine { continuation = it } })
        val preview = vm.state.value.previewId
        vm.onEvent(CookingEvent.Question("Question A")); vm.onEvent(CookingEvent.Send); runCurrent()
        vm.onEvent(CookingEvent.Restart)
        assertEquals(preview, vm.state.value.previewId)
        continuation.resume(reply(req)); runCurrent()
        assertTrue(vm.state.value.messages.isEmpty())
        assertTrue(vm.state.value.contextGeneration > req.context.contextGeneration)
    }

    @Test fun candidateImportIsAtomicDeduplicatedAndConsumedOnce() = runTest(dispatcher) {
        val vm = IngredientsViewModel(FixedAiGatewayClient(), DemoRecipeDataSource())
        repeat(11) { vm.onEvent(IngredientsEvent.AddSuggestion("item$it")) }
        vm.onEvent(IngredientsEvent.Description("tomato garlic egg")); vm.onEvent(IngredientsEvent.Extract); advanceUntilIdle()
        val draft = vm.state.value.candidates!!
        vm.onEvent(IngredientsEvent.ConfirmCandidates(draft.id, draft.revision))
        assertEquals(11, vm.state.value.ingredients.size); assertNotNull(vm.state.value.candidates)
        vm.onEvent(IngredientsEvent.Remove("item0")); vm.onEvent(IngredientsEvent.Remove("item1"))
        vm.onEvent(IngredientsEvent.ConfirmCandidates(draft.id, draft.revision))
        assertEquals(12, vm.state.value.ingredients.size); assertNull(vm.state.value.candidates)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        val results = vm.state.value.results
        vm.onEvent(IngredientsEvent.ConfirmCandidates(draft.id, draft.revision))
        assertSame(results, vm.state.value.results)
    }

    @Test fun editedCandidateRejectsOldConfirmationAndInvalidBatchKeepsResults() = runTest(dispatcher) {
        val vm = IngredientsViewModel(FixedAiGatewayClient(), DemoRecipeDataSource())
        vm.onEvent(IngredientsEvent.AddSuggestion("tomato")); vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        vm.onEvent(IngredientsEvent.Description("tomato garlic")); vm.onEvent(IngredientsEvent.Extract); advanceUntilIdle()
        val old = vm.state.value.candidates!!
        vm.onEvent(IngredientsEvent.EditCandidate(old.id, 1, "x".repeat(41)))
        vm.onEvent(IngredientsEvent.ConfirmCandidates(old.id, old.revision))
        assertEquals(listOf("tomato"), vm.state.value.ingredients)
        val updated = vm.state.value.candidates!!
        val results = vm.state.value.results
        vm.onEvent(IngredientsEvent.ConfirmCandidates(updated.id, updated.revision))
        assertSame(results, vm.state.value.results); assertEquals(updated, vm.state.value.candidates)
        vm.onEvent(IngredientsEvent.EditCandidate(old.id, 1, " TOMATO "))
        val corrected = vm.state.value.candidates!!
        vm.onEvent(IngredientsEvent.ConfirmCandidates(corrected.id, corrected.revision))
        assertEquals(listOf("tomato"), vm.state.value.ingredients)
    }

    @Test fun preparedRangesUnknownsEvidenceAndPreparationIdentityStaySeparate() {
        val source = RecipeSourceInput.sample(PrototypeFixtures.normal)
        val quote = SourceQuote("p0001", sourceParagraphs(source.rawText).first().text)
        val draft = PreparedRecipeDraft(listOf(PreparedStepDraft("Check source", quote, ContentEvidence.ESTIMATED,
            10, 20, ContentEvidence.EXPLICIT)), listOf("Manual review required"))
        val first = preparedRecipeForReview(source, draft, "Fixed sample")
        val second = preparedRecipeForReview(source, draft, "Fixed sample")
        assertNull(first.recipe.steps.single().timerSeconds)
        assertNotEquals(first.preparationId, second.preparationId)
        val review = RecipeReviewViewModel(FixedAiGatewayClient())
        review.open(first)
        assertEquals(Evidence.ESTIMATED, review.state.value.steps.single().original!!.instructionEvidence)
        assertEquals(ValueOrigin.ORIGINAL, review.state.value.steps.single().instructionOrigin)
        assertFalse(review.isSameSource(second))
    }

    @Test fun editingCandidatesInvalidatesAWaitingReplacementExtraction() = runTest(dispatcher) {
        val fixed = FixedAiGatewayClient()
        lateinit var continuation: Continuation<AiReply>
        lateinit var request: AiRequest
        var calls = 0
        val vm = IngredientsViewModel(Scripted {
            calls++
            if (calls == 1) fixed.extractIngredients(it)
            else { request = it; suspendCoroutine { pending -> continuation = pending } }
        }, DemoRecipeDataSource())
        vm.onEvent(IngredientsEvent.Description("tomato garlic")); vm.onEvent(IngredientsEvent.Extract); runCurrent()
        val draft = vm.state.value.candidates!!
        vm.onEvent(IngredientsEvent.Extract); runCurrent()
        vm.onEvent(IngredientsEvent.EditCandidate(draft.id, 0, "My edited tomato"))
        continuation.resume(fixed.extractIngredients(request)); runCurrent()
        assertEquals("My edited tomato", vm.state.value.candidates!!.items.first().name)
        assertFalse(vm.aiState.value.canRetry)
    }

    @Test fun editDuringPreparationRejectsEvenANonCooperativeResult() = runTest(dispatcher) {
        lateinit var continuation: Continuation<AiReply>
        lateinit var request: AiRequest
        val review = RecipeReviewViewModel(Scripted { request = it; suspendCoroutine { continuation = it } })
        review.open(PrototypeFixtures.normal)
        review.prepare(RecipeSourceInput.sample(PrototypeFixtures.normal)); runCurrent()
        review.instruction("soup-1", "My newer edit")
        val result = FixedAiGatewayClient().prepareRecipe(request)
        continuation.resume(result); runCurrent()
        assertEquals("My newer edit", review.state.value.steps.first().instruction)
        assertNull(review.state.value.preparedCandidate)
    }

    @Test fun realDetailAdapterKeepsUnknownTimeAndVersionedSourceIndependent() = runTest(dispatcher) {
        val detail = MealDetailDto("id", "Snapshot dish", instructions = "Read the real source.", ingredient1 = "tomato", measure1 = "2", tags = "Original,Tags")
        val source = RecipeSourceInput.fromMeal(detail, "snapshot-sha-v1", "https://example.org/detail")
        assertNull(source.recipe.minutes); assertTrue(source.recipe.steps.isEmpty())
        assertEquals("Original,Tags", source.rawTags)
        val recipes = RecipeViewModel(DemoRecipeDataSource()); advanceUntilIdle(); recipes.registerSource(source)
        assertEquals(source, recipes.source(source.key))
        assertEquals(source.key, recipes.sourceFor(source.recipe)!!.key)
        try { recipes.registerSource(source.copy(rawText = "Changed source.")); fail("Version must change") } catch (_: IllegalArgumentException) { }
        val review = RecipeReviewViewModel(FixedAiGatewayClient()).also { it.open(PrototypeFixtures.normal) }
        review.instruction("soup-1", "Keep this edit")
        assertFalse(review.open(source.reviewSource()))
        assertEquals("Keep this edit", review.state.value.steps.first().instruction)
        assertTrue(review.open(source.reviewSource(), discardConfirmed = true))
        assertEquals(source.rawText, review.state.value.source!!.rawText)
    }
}
