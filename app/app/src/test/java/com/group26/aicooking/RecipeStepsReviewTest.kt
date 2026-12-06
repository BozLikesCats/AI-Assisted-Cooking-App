package com.group26.aicooking

import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ui.review.preparedRecipeForReview
import com.group26.aicooking.ui.review.PreparationRecovery
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecipeStepsReviewTest {
    private fun source(raw: String = "Wash the onion.\nSlice the onion.") =
        RecipeSourceInput.fromRecipe(Recipe("themealdb-step-test", "Onion recipe", rawInstructions = raw))

    private fun quoted(instruction: String, line: String, quote: String) =
        PreparedStepDraft(instruction, SourceQuote(line, quote), ContentEvidence.EXPLICIT)

    private fun client(respond: suspend (AiRequest) -> PreparedRecipeDraft) = object : AiGatewayClient by FixedAiGatewayClient() {
        override val recipeStepsPromptVersion = RECIPE_STEPS_PROMPT_VERSION
        override suspend fun prepareRecipe(request: AiRequest): AiReply {
            val content = AiResponseParser.json.encodeToJsonElement(respond(request)).jsonObject
            return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context, "mock", "stop", content)
        }
    }

    @Test fun onlySourceVerifiedFixedTimeWithAStartTriggerBecomesAReminder() {
        val timed = "Once the pan is hot, cook for 2 minutes."
        val exact = quoted("Cook for two minutes.", "p0001", timed).copy(
            minSeconds = 120, maxSeconds = 120, durationEvidence = ContentEvidence.EXPLICIT,
            startCondition = "Once the pan is hot", conditionEvidence = ContentEvidence.EXPLICIT)
        val verified = preparedRecipeForReview(source(timed), PreparedRecipeDraft(listOf(exact), emptyList()), "Account AI", true)
        val step = verified.recipe.steps.single()
        assertEquals(120, step.timerSeconds)
        assertEquals("Once the pan is hot", step.startCondition)
        assertNull(verified.originals.getValue(step.id).durationHint)

        val uncertain = listOf(
            exact.copy(maxSeconds = 180),
            exact.copy(durationEvidence = ContentEvidence.ESTIMATED),
            exact.copy(minSeconds = 60, maxSeconds = 60),
            exact.copy(startCondition = "Once the oven is hot"),
            exact.copy(startCondition = null, conditionEvidence = ContentEvidence.UNKNOWN),
            exact.copy(quote = SourceQuote("p0001", "Once the pan is hot, cook for about 2 minutes.")),
            exact.copy(quote = SourceQuote("p0001", "Once the pan is hot, cook for no more than 2 minutes.")),
            exact.copy(quote = SourceQuote("p0001", "Once the pan is hot, cook for -2 minutes.")),
            exact.copy(quote = SourceQuote("p0001", "Once the pan is hot, cook for 1–2 minutes.")),
            exact.copy(quote = SourceQuote("p0001", "After 2 minutes, remove the pan."), startCondition = "After 2 minutes"),
            exact.copy(quote = SourceQuote("p0001", "Cook for 2 minutes until golden."), startCondition = "until golden"),
            exact.copy(quote = SourceQuote("p0001", "Cook for 2 minutes. Once the pan is hot, remove it.")),
        )
        uncertain.forEach { proposed ->
            val preview = preparedRecipeForReview(source(proposed.quote.text),
                PreparedRecipeDraft(listOf(proposed), emptyList()), "Account AI", true)
            val candidate = preview.recipe.steps.single()
            assertNull(proposed.toString(), candidate.timerSeconds)
            assertNull(candidate.startCondition)
            assertNotNull(preview.originals.getValue(candidate.id).durationHint)
        }
    }

    @Test fun accountDraftIsOptInAndKeepsTheOriginalThroughHandoff() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val original = source()
            val model = RecipeReviewViewModel(client { request ->
                assertEquals(RECIPE_STEPS_PROMPT_VERSION, request.promptVersion)
                assertEquals(60_000L, request.timeoutMs)
                assertEquals(original.key, request.context.sourceKey)
                assertEquals(original.version, request.context.sourceVersion)
                assertNull(request.context.previewId)
                PreparedRecipeDraft(listOf(quoted("Wash the onion thoroughly.", "p0001", "Wash the onion."),
                    quoted("Slice the onion.", "p0002", "Slice the onion.")), emptyList())
            })
            assertFalse(model.canPrepare(original.copy(kind = "Personal")))
            assertTrue(model.open(original.reviewSource()))
            val initial = model.state.value.steps.first()
            model.updateStep(initial.stepId) { it.copy(instruction = "Keep my draft.") }
            model.prepare(original)
            advanceUntilIdle()
            val candidate = checkNotNull(model.state.value.preparedCandidate)
            assertEquals("Keep my draft.", model.state.value.steps.first().instruction)
            assertFalse(model.open(candidate))
            assertTrue(model.open(candidate, discardConfirmed = true))
            model.updateStep(model.state.value.steps.first().stepId) { it.copy(instruction = "Wash the onion before slicing.") }
            val snapshot = checkNotNull(model.beginSubmission(original))
            assertEquals(original.rawText, snapshot.originalSource?.rawText)
            assertEquals("Wash the onion before slicing.", snapshot.recipe.steps.first().instruction)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun retryUsesTheCapturedSourceAndLateResponseIsDiscardedOnVersionChange() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val original = source()
            val attempts = mutableListOf<AiRequest>()
            val model = RecipeReviewViewModel(client { request ->
                attempts += request
                if (attempts.size == 1) throw AiFailure("AI_TIMEOUT", "timed out", retryable = true)
                withContext(NonCancellable) { delay(500) }
                PreparedRecipeDraft(listOf(quoted("Wash the onion.", "p0001", "Wash the onion.")), emptyList())
            })
            model.prepare(original)
            runCurrent()
            assertTrue(model.aiState.value.canRetry)
            model.retryAi()
            runCurrent()
            assertEquals(2, attempts.size)
            assertNotEquals(attempts[0].requestId, attempts[1].requestId)
            assertEquals(attempts[0].requestId, attempts[1].retryOfRequestId)
            assertEquals(attempts[0].input, attempts[1].input)
            model.activatePreparationSource(original.copy(version = "new-version"))
            advanceUntilIdle()
            assertNull(model.state.value.preparedCandidate)
            assertFalse(model.aiState.value.canRetry)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun invalidModelRepliesProduceAnEditableOriginalDraftWithoutAnotherCall() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val original = source("Whisk for 3 minutes, then add the juice and whisk for 3 minutes.\nDo not overmix.")
            for (code in listOf("AI_INVALID_RESPONSE", "INVALID_RESPONSE", "INVALID_JSON", "INVALID_CONTENT", "INVALID_QUOTE", "RESPONSE_TOO_LARGE")) {
                var calls = 0
                val model = RecipeReviewViewModel(client { calls++; throw AiFailure(code, "Invalid model reply") })
                model.open(original.reviewSource())
                val editedId = model.state.value.steps.first().stepId
                model.updateStep(editedId) { it.copy(instruction = "Keep my edited draft.") }
                model.prepare(original)
                advanceUntilIdle()
                val fallback = checkNotNull(model.state.value.preparedCandidate)
                assertNull(model.aiState.value.error)
                assertFalse(model.aiState.value.running)
                assertFalse(model.aiState.value.canRetry)
                assertEquals(PreparationRecovery.ORIGINAL, model.state.value.preparationRecovery)
                assertEquals("Original recipe text", fallback.preparationLabel)
                assertEquals(original.rawText, fallback.rawText)
                assertEquals(original.recipe.steps.map { it.instruction }, fallback.recipe.steps.map { it.instruction })
                assertTrue(fallback.recipe.steps.all { it.timerSeconds == null && it.startCondition == null })
                assertEquals("Keep my edited draft.", model.state.value.steps.first().instruction)
                assertEquals(code, model.attempts.value.single().outcome)
                model.retryAi()
                advanceUntilIdle()
                assertEquals(1, calls)
                assertTrue(model.open(fallback, discardConfirmed = true))
                assertEquals(original.rawText, model.beginSubmission(original)!!.originalSource!!.rawText)
            }
        } finally { Dispatchers.resetMain() }
    }

    @Test fun invalidContentIsDiscardedAndAValidPreviousDraftSurvivesFailedRegeneration() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val original = source()
            var invalid = true
            val model = RecipeReviewViewModel(client {
                PreparedRecipeDraft(listOf(quoted("Wash the onion.", "p0001", if (invalid) "Made-up quote" else "Wash the onion.")), emptyList())
            })
            model.prepare(original)
            advanceUntilIdle()
            assertEquals(PreparationRecovery.ORIGINAL, model.state.value.preparationRecovery)
            invalid = false
            model.prepare(original)
            advanceUntilIdle()
            val verified = checkNotNull(model.state.value.preparedCandidate)
            assertNull(model.state.value.preparationRecovery)
            invalid = true
            model.prepare(original)
            advanceUntilIdle()
            assertSame(verified, model.state.value.preparedCandidate)
            assertEquals(PreparationRecovery.PREVIOUS, model.state.value.preparationRecovery)
            assertNull(model.aiState.value.error)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun lateInvalidRepliesCannotInstallAFallbackAfterChangingSourceOrClosingTheSheet() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val original = source()
            val model = RecipeReviewViewModel(client {
                withContext(NonCancellable) { delay(500) }
                throw AiFailure("AI_INVALID_RESPONSE", "Invalid model reply")
            })
            model.prepare(original)
            runCurrent()
            model.activatePreparationSource(original.copy(version = "new-version"))
            advanceUntilIdle()
            assertNull(model.state.value.preparedCandidate)
            assertNull(model.state.value.preparationRecovery)
            model.prepare(original)
            runCurrent()
            model.dismissPreparation(original.key)
            advanceUntilIdle()
            assertNull(model.state.value.preparedCandidate)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun dismissingTheOrganizerKeepsTheCompletedDraftAndRejectsLateRegeneration() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val original = source()
            var nextText = "Wash the onion."
            val model = RecipeReviewViewModel(client {
                val text = nextText
                withContext(NonCancellable) { delay(500) }
                PreparedRecipeDraft(listOf(quoted(text, "p0001", "Wash the onion.")), emptyList())
            })
            model.prepare(original)
            advanceUntilIdle()
            val completed = checkNotNull(model.state.value.preparedCandidate)
            model.dismissPreparation(original.key)
            assertSame(completed, model.state.value.preparedCandidate)
            nextText = "Wash the onion again."
            model.prepare(original)
            runCurrent()
            model.dismissPreparation(source("A different recipe version.").key)
            assertTrue(model.aiState.value.running)
            model.dismissPreparation(original.key)
            assertFalse(model.aiState.value.running)
            advanceUntilIdle()
            assertSame(completed, model.state.value.preparedCandidate)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
