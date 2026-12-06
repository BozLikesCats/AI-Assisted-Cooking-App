package com.group26.aicooking

import androidx.lifecycle.ViewModelStore
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.preparation.*
import com.group26.aicooking.ui.prototype.*
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.review.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*

class PreparationChecklistTest {
    @get:Rule val main = MainDispatcherRule()
    private val store = ViewModelStore()
    private var sequence = 0
    private val recipe = Recipe("prep-test", "Onion soup", ingredients = listOf(
        Ingredient("Onion", "2"), Ingredient("Onion", "1 for garnish"), Ingredient(" ", "skip"), Ingredient("Carrot", "")),
        steps = listOf(Step("s1", "Chop the onion. Peel the carrot. Use a knife."), Step("s2", "Heat the oil.", timerSeconds = 30, startCondition = "Oil is ready")),
        rawInstructions = "Original unedited source")
    private fun snapshot(id: String = "submission") = ReviewedRecipePreview(id, recipe, "source", "v1", "Original unedited source", emptyMap())
    private fun model(client: AiGatewayClient = FixedAiGatewayClient()) = PreparationChecklistViewModel(client).also { store.put("prep-${sequence++}", it) }
    private fun suggestion() = PreparationSuggestion(PreparationTaskGroup.PREPARATION, PreparationAction.CUT,
        "Chop the onion", listOf("ingredient:0"), listOf(PreparationSourceReference("s1", "Chop the onion.")))
    private fun reply(request: AiRequest, draft: PreparationChecklistDraft) = AiReply(1, request.requestId, request.operation,
        request.promptVersion, request.context, "offline", "stop", AiResponseParser.json.encodeToJsonElement(draft).jsonObject)
    @After fun close() { store.clear() }

    @Test fun ingredientsKeepOriginalRowsAmountsAndChecksWithoutChangingRecipe() {
        val vm = model(); val source = snapshot()
        vm.open(source, "source-key", 1)
        assertEquals(listOf("ingredient:0", "ingredient:1", "ingredient:3"), vm.state.value.items.map { it.id })
        assertEquals(listOf("2", "1 for garnish", ""), vm.state.value.items.map { it.amount })
        assertEquals(0, vm.state.value.ready)
        vm.toggle("ingredient:0"); vm.open(source, "source-key", 1)
        assertEquals(1, vm.state.value.ready); assertEquals(0, vm.state.value.attempts)
        vm.openEditor("ingredient:0"); assertNull(vm.state.value.editor)
        vm.delete("ingredient:0"); assertEquals(3, vm.state.value.items.size)
        assertEquals(recipe, source.recipe)
    }

    @Test fun loadingKeepsUserChangesAndRepeatedOpenDoesNotRepeatRequest() = runTest {
        val gate = CompletableDeferred<PreparationChecklistDraft>()
        var calls = 0
        val vm = model(FixedAiGatewayClient { calls++; gate.await() })
        val source = snapshot(); vm.open(source, "key", 2); vm.open(source, "key", 2)
        assertEquals(0, calls)
        vm.generate(); vm.generate()
        assertEquals(1, calls)
        vm.toggle("ingredient:0")
        vm.openEditor(); vm.editText("Set out a towel"); vm.editGroup(ChecklistGroup.EQUIPMENT); vm.saveEditor()
        val tool = PreparationSuggestion(PreparationTaskGroup.EQUIPMENT, PreparationAction.READY_TOOL,
            "Set out a knife", emptyList(), listOf(PreparationSourceReference("s1", "Use a knife.")))
        gate.complete(PreparationChecklistDraft(listOf(suggestion(), tool)))
        assertEquals(ChecklistGeneration.READY, vm.state.value.generation)
        assertTrue(vm.state.value.items.first().checked)
        assertTrue(vm.state.value.items.any { it.text == "Set out a towel" })
        assertEquals(4, vm.state.value.items.size)
        val pending = checkNotNull(vm.state.value.pendingSuggestions)
        assertEquals(2, pending.size)
        vm.openEditor(pending.first().id); vm.editText("Finely chop the onion"); vm.saveEditor()
        vm.delete(pending.last().id)
        vm.dismissSuggestions(source.previewId)
        assertEquals("Finely chop the onion", vm.state.value.pendingSuggestions?.single()?.text)
        assertFalse(vm.addSuggestions("different-preview"))
        assertTrue(vm.addSuggestions(source.previewId))
        assertFalse(vm.addSuggestions(source.previewId))
        assertNull(vm.state.value.pendingSuggestions)
        val edited = vm.state.value.items.last()
        assertFalse(edited.checked); assertTrue(edited.edited)
        assertEquals("Chop the onion", edited.originalSuggestion); assertEquals(suggestion().sources, edited.sources)
        vm.generate(); assertEquals(1, calls)
        vm.delete(edited.id); assertEquals(4, vm.state.value.items.size)
    }

    @Test fun editorValidatesAndActualEditsReopenOnlyThatTask() {
        val vm = model(); vm.open(snapshot(), "key", 0)
        vm.openEditor(); vm.saveEditor(); assertNotNull(vm.state.value.editor?.error)
        vm.editText("x".repeat(201)); vm.saveEditor(); assertNotNull(vm.state.value.editor?.error)
        vm.editText("Bring a bowl"); vm.saveEditor()
        val id = vm.state.value.items.last().id
        vm.toggle(id); vm.openEditor(id); vm.saveEditor(); assertTrue(vm.state.value.items.last().checked)
        vm.openEditor(id); vm.editText("Bring two bowls"); vm.saveEditor(); assertFalse(vm.state.value.items.last().checked)
        assertEquals(2, recipe.steps.size)
    }

    @Test fun configurationDoesNotSpendAttemptsAndNoAutomaticRetryOccurs() {
        var configured = false; var calls = 0
        val inputs = mutableListOf<AiRequest>()
        val fixed = FixedAiGatewayClient()
        val client = object : AiGatewayClient by fixed {
            override fun checkChecklistConfiguration() { if (!configured) throw AiFailure("NOT_CONFIGURED", "Configure AI") }
            override suspend fun prepareChecklist(request: AiRequest): AiReply {
                calls++; inputs += request; throw AiFailure("NETWORK", "Offline", true)
            }
        }
        val vm = model(client); val source = snapshot(); vm.open(source, "key", 0); vm.generate()
        assertEquals(0, calls); assertEquals(0, vm.state.value.attempts)
        configured = true; vm.onAiConfigurationChanged(1); vm.open(source, "key", 0)
        assertEquals(0, calls)
        vm.generate(); assertEquals(ChecklistGeneration.FAILED, vm.state.value.generation); assertEquals(1, calls)
        vm.toggle("ingredient:0"); vm.generate(); vm.generate()
        assertEquals(2, calls); assertFalse(vm.state.value.canGenerate); assertTrue(vm.state.value.items.first().checked)
        assertEquals(inputs[0].input, inputs[1].input)
        assertEquals(inputs[0].requestId, inputs[1].retryOfRequestId); assertNotEquals(inputs[0].requestId, inputs[1].requestId)
    }

    @Test fun newSnapshotAndConfigurationChangesRejectLateReplies() = runTest {
        val gates = mutableListOf<CompletableDeferred<PreparationChecklistDraft>>()
        val vm = model(FixedAiGatewayClient { withContext(NonCancellable) {
            CompletableDeferred<PreparationChecklistDraft>().also(gates::add).await()
        } })
        vm.open(snapshot("old"), "key", 0); vm.generate(); vm.toggle("ingredient:0")
        vm.open(snapshot("new"), "key", 1); vm.generate()
        gates[0].complete(PreparationChecklistDraft(listOf(suggestion())))
        assertEquals(0, vm.state.value.ready); assertEquals(3, vm.state.value.items.size)
        assertNull(vm.state.value.pendingSuggestions)
        vm.onAiConfigurationChanged(1); gates[1].complete(PreparationChecklistDraft(listOf(suggestion())))
        assertEquals(ChecklistGeneration.CANCELLED, vm.state.value.generation); assertEquals(3, vm.state.value.items.size)
        vm.generate(); assertEquals(3, gates.size)
        gates[2].complete(PreparationChecklistDraft(emptyList()))
        assertEquals(ChecklistGeneration.READY, vm.state.value.generation); assertEquals(2, vm.state.value.attempts)
        assertEquals(emptyList<PreparationChecklistItem>(), vm.state.value.pendingSuggestions)
        assertFalse(vm.addSuggestions("new"))
        vm.clearIfDifferent(null); assertNull(vm.state.value.snapshot)
    }

    @Test fun closingDuringGenerationDiscardsLateResultAndRetryCanBeReviewed() = runTest {
        val gates = mutableListOf<CompletableDeferred<PreparationChecklistDraft>>()
        val vm = model(FixedAiGatewayClient { withContext(NonCancellable) {
            CompletableDeferred<PreparationChecklistDraft>().also(gates::add).await()
        } })
        val source = snapshot()
        vm.open(source, "key", 0); vm.generate()
        vm.dismissSuggestions(source.previewId)
        assertEquals(ChecklistGeneration.CANCELLED, vm.state.value.generation)
        assertEquals(1, vm.state.value.attempts)
        assertTrue(vm.state.value.canGenerate)
        gates.first().complete(PreparationChecklistDraft(listOf(suggestion())))
        assertNull(vm.state.value.pendingSuggestions)
        vm.generate()
        gates.last().complete(PreparationChecklistDraft(listOf(suggestion())))
        vm.delete(checkNotNull(vm.state.value.pendingSuggestions).single().id)
        assertEquals(1, vm.state.value.suggestedCount)
        assertEquals(emptyList<PreparationChecklistItem>(), vm.state.value.pendingSuggestions)
        assertFalse(vm.addSuggestions(source.previewId))
        assertFalse(vm.state.value.canGenerate)
        assertEquals(3, vm.state.value.items.size)
    }

    @Test fun startWarnsAndStopsLateResultsButAllReadyCanStartDirectly() = runTest {
        val gate = CompletableDeferred<PreparationChecklistDraft>()
        val vm = model(FixedAiGatewayClient { withContext(NonCancellable) { gate.await() } })
        vm.open(snapshot(), "key", 0); vm.generate()
        assertFalse(vm.beginStart()); assertTrue(vm.state.value.confirmStart)
        vm.dismissStart(); assertFalse(vm.state.value.starting)
        assertTrue(vm.beginStart(confirmed = true)); assertFalse(vm.beginStart(true))
        gate.complete(PreparationChecklistDraft(listOf(suggestion())))
        assertEquals(3, vm.state.value.items.size)
        vm.handoffCancelled(); vm.generate()
        assertEquals(1, vm.state.value.pendingSuggestions?.size)
        vm.state.value.items.forEach { vm.toggle(it.id) }
        assertTrue(vm.beginStart()); vm.handoffAccepted(); assertFalse(vm.state.value.canChange)
        assertNull(vm.state.value.pendingSuggestions)
    }

    @Test fun terminalAccountErrorsStillAllowManualPreparationAndStarting() {
        val fixed = FixedAiGatewayClient()
        for (code in listOf("AI_USER_LIMIT", "AI_PROJECT_LIMIT", "AI_DISABLED", "AI_INVALID_RESPONSE")) {
            var calls = 0
            val vm = model(object : AiGatewayClient by fixed {
                override suspend fun prepareChecklist(request: AiRequest): AiReply {
                    calls++
                    throw AiFailure(code, "Test error")
                }
            })
            vm.open(snapshot(), "key", 0)
            assertEquals(ChecklistGeneration.NOT_STARTED, vm.state.value.generation)
            vm.generate()
            assertEquals(ChecklistGeneration.FAILED, vm.state.value.generation)
            assertFalse(vm.state.value.canGenerate)
            vm.generate()
            assertEquals(1, calls)
            vm.state.value.items.forEach { vm.toggle(it.id) }
            assertTrue(vm.beginStart())
        }
    }

    @Test fun parserRejectsWrongReferencesCategoriesLimitsAndTypesAndDeduplicates() {
        val input = preparationChecklistInput(recipe)
        val request = AiRequest(operation = "prepareChecklist", context = AiContext(), input = input)
        fun parse(draft: PreparationChecklistDraft) = AiResponseParser.checklist(reply(request, draft), input)
        val task = suggestion()
        assertEquals(1, parse(PreparationChecklistDraft(listOf(task, task.copy(text = "  CHOP   THE ONION ")))).tasks.size)
        assertTrue(parse(PreparationChecklistDraft(emptyList())).tasks.isEmpty())
        val invalid = listOf(task.copy(text = " "), task.copy(text = "x".repeat(201)), task.copy(ingredientIds = listOf("missing")),
            task.copy(ingredientIds = emptyList()), task.copy(sources = emptyList()),
            task.copy(sources = listOf(PreparationSourceReference("removed-step", "Chop the onion."))),
            task.copy(sources = listOf(PreparationSourceReference("s1", "Invented instruction"))),
            task.copy(group = PreparationTaskGroup.EQUIPMENT))
        invalid.forEach { bad -> try { parse(PreparationChecklistDraft(listOf(bad))); fail("Invalid task accepted") } catch (_: AiFailure) { } }
        try { parse(PreparationChecklistDraft(List(31) { task })); fail() } catch (_: AiFailure) { }
        val json = reply(request, PreparationChecklistDraft(listOf(task))).content.toString()
        for (bad in listOf(json.replace("CUT", "HEAT"), json.replace("\"Chop the onion\"", "true"), json.dropLast(1))) {
            try { AiResponseParser.checklist(reply(request, PreparationChecklistDraft(emptyList())).copy(
                content = AiResponseParser.json.parseToJsonElement(bad).jsonObject), input); fail() } catch (_: Exception) { }
        }
    }

    @Test fun parserDropsRoutineMeasuringButKeepsSourceBackedPortioningAndSetupInOrder() {
        val reserve = "Reserve half the flour for dusting."
        val tin = "Line a 20 cm tin before mixing."
        val eggs = "Separate the eggs."
        val input = preparationChecklistInput(recipe.copy(
            ingredients = listOf(Ingredient("Flour", "1 cup"), Ingredient("Eggs", "2"), Ingredient("Milk", "1 cup")),
            steps = listOf(Step("setup", "$tin $reserve $eggs Add 1 cup of milk."))))
        fun task(action: PreparationAction, text: String, quote: String, vararg ingredientIds: String) = PreparationSuggestion(
            if (action == PreparationAction.READY_TOOL) PreparationTaskGroup.EQUIPMENT else PreparationTaskGroup.PREPARATION,
            action, text, ingredientIds.toList(), listOf(PreparationSourceReference("setup", quote)))
        val tool = task(PreparationAction.READY_TOOL, tin, tin)
        val split = task(PreparationAction.PORTION, "Set aside half the flour for dusting.", reserve, "ingredient:0")
        val separate = task(PreparationAction.PREPARE_INGREDIENT, eggs, eggs, "ingredient:1")
        val routine = task(PreparationAction.MEASURE, "Measure 1 cup of flour.", reserve, "ingredient:0")
        val relabeled = task(PreparationAction.PREPARE_INGREDIENT, "Weigh out 1 cup of milk.", "Add 1 cup of milk.", "ingredient:2")
        val unsupportedSplit = task(PreparationAction.PORTION, "Set aside half the milk.", "Add 1 cup of milk.", "ingredient:2")
        val request = AiRequest(operation = "prepareChecklist", context = AiContext(), input = input)
        val result = AiResponseParser.checklist(reply(request, PreparationChecklistDraft(
            listOf(routine, tool, relabeled, split, unsupportedSplit, separate))), input)
        assertEquals(listOf(tool, split, separate), result.tasks)
    }

    @Test fun reviewedSnapshotFreezesCurrentInstructionsAndOriginalSavedContent() {
        val source = RecipeSourceInput.fromRecipe(recipe.copy(rawInstructions = "Chop the onion.\n\nHeat the oil."))
        val review = RecipeReviewViewModel(FixedAiGatewayClient()).also { store.put("review", it); it.open(source.reviewSource()) }
        val first = review.state.value.steps.first().stepId
        review.updateStep(first) { it.copy(instruction = "Slice the onion with a knife.") }
        review.remove(review.state.value.steps.last().stepId)
        val snapshot = checkNotNull(review.beginSubmission(source))
        assertSame(snapshot, review.beginSubmission(source))
        assertEquals(source.recipe, snapshot.originalRecipe)
        assertEquals(source.metadata(), snapshot.originalSource)
        val input = preparationChecklistInput(snapshot.recipe).toString()
        assertTrue(input.contains("Slice the onion")); assertFalse(input.contains("Chop the onion")); assertFalse(input.contains("Heat the oil"))
        review.updateStep(first) { it.copy(instruction = "My later edit") }
        assertNull(review.state.value.pending); assertEquals("Slice the onion with a knife.", snapshot.recipe.steps.single().instruction)
    }

    @Test fun enteringPreparationAndCancellingReplacementKeepOldTimerAndNewChecks() {
        val client = FixedAiGatewayClient()
        val cooking = CookingViewModel(client) { 0L }.also { store.put("cooking", it) }
        val review = RecipeReviewViewModel(client).also { store.put("review", it); it.open(PrototypeFixtures.normal) }
        val old = checkNotNull(review.beginSubmission())
        assertTrue(handoffReviewedRecipe(review, cooking, old.previewId))
        cooking.onEvent(CookingEvent.Next); cooking.onEvent(CookingEvent.Confirm)
        cooking.onEvent(CookingEvent.StartTimer); cooking.onEvent(CookingEvent.Confirm)
        val timer = checkNotNull(cooking.state.value.timer)
        review.updateStep(review.state.value.steps.first().stepId) { it.copy(instruction = "Chop the onion.") }
        val pending = checkNotNull(review.beginSubmission())
        val prep = model(client); prep.open(pending, "source", review.state.value.editRevision)
        prep.state.value.items.firstOrNull()?.let { prep.toggle(it.id) }
        val checks = prep.state.value.items
        assertEquals(old.previewId, cooking.state.value.previewId); assertEquals(timer.timerId, cooking.state.value.timer?.timerId)
        assertTrue(prep.beginStart(true)); assertFalse(handoffReviewedRecipe(review, cooking, pending.previewId))
        review.cancelReplacement(keepPending = true); prep.handoffCancelled()
        assertSame(pending, review.state.value.pending); assertEquals(checks, prep.state.value.items)
        assertEquals(timer.timerId, cooking.state.value.timer?.timerId)
        assertTrue(prep.beginStart(true)); assertTrue(handoffReviewedRecipe(review, cooking, pending.previewId, old.previewId))
        prep.handoffAccepted(); assertNull(cooking.state.value.timer)
        assertFalse(handoffReviewedRecipe(review, cooking, pending.previewId)); assertEquals(0, cooking.state.value.stepIndex)
    }
}
