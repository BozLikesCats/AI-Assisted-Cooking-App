package com.group26.aicooking.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import kotlinx.serialization.json.*
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.ui.prototype.*
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class StepErrors(val instruction: String? = null, val reminder: String? = null, val condition: String? = null)
enum class PreparationRecovery { ORIGINAL, PREVIOUS }
data class RecipeReviewState(
    val source: PrototypeRecipe? = null,
    val steps: List<StepDraft> = emptyList(),
    val dirty: Boolean = false,
    val errors: Map<String, StepErrors> = emptyMap(),
    val notice: String? = null,
    val pending: ReviewedRecipePreview? = null,
    val acceptedId: String? = null,
    val replacementForId: String? = null,
    val replacementOfId: String? = null,
    val validationAttempt: Int = 0,
    val editRevision: Long = 0,
    val preparedCandidate: PrototypeRecipe? = null,
    val preparationRecovery: PreparationRecovery? = null,
)

/** Activity-owned editable draft. Accepted snapshots belong only to CookingViewModel. */
class RecipeReviewViewModel(private val ai: AiGatewayClient) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeReviewState())
    val state = mutableState.asStateFlow()
    private val task = AiTask(viewModelScope, ai)
    val aiState = task.state
    fun enterPage() = task.enterPage()
    val attempts = task.attempts
    private val accountRecipeSteps = ai.recipeStepsPromptVersion.removeSuffix(BILINGUAL_PROMPT_SUFFIX) == RECIPE_STEPS_PROMPT_VERSION
    private var preparationSourceKey: String? = null
    fun cancelAi() = task.invalidate("Preparation cancelled. Your draft is kept.")
    fun dismissPreparation(sourceKey: String) {
        if (sourceKey == preparationSourceKey && task.state.value.running) cancelAi()
    }
    fun retryAi() = task.retry()
    fun onAiConfigurationChanged() = task.invalidate()

    fun canPrepare(input: RecipeSourceInput) = input.personal == null && (!accountRecipeSteps ||
        input.kind == "TheMealDB" && input.recipe.rawInstructions == input.rawText && input.rawText.isNotBlank())

    fun activatePreparationSource(input: RecipeSourceInput?) {
        if (preparationSourceKey == input?.key) return
        preparationSourceKey = input?.key
        task.invalidate()
        if (state.value.preparedCandidate?.sourceKey != input?.key)
            mutableState.value = state.value.copy(preparedCandidate = null, preparationRecovery = null)
    }

    fun prepare(input: RecipeSourceInput) {
        if (!canPrepare(input)) return
        activatePreparationSource(input)
        if (input.rawText.isBlank() || input.rawText.length > 20_000) {
            task.invalidate("AI requires the complete source to contain 1–20,000 characters. You can review the original steps.")
            return
        }
        val revision = state.value.editRevision
        val request = AiRequest(operation = "prepareRecipe", promptVersion = ai.recipeStepsPromptVersion,
            context = AiContext(sourceKey = input.key,
            sourceVersion = input.version, draftRevision = revision), input = buildJsonObject {
            put("title", input.recipe.title); put("rawText", input.rawText)
            putJsonArray("paragraphs") { sourceParagraphs(input.rawText).forEach { paragraph -> add(buildJsonObject { put("id", paragraph.id); put("text", paragraph.text) }) } }
            putJsonArray("ingredients") { input.recipe.ingredients.forEach { ingredient -> add(buildJsonObject { put("name", ingredient.name); put("amount", ingredient.amount) }) } }
        })
        task.start(request, { state.value.editRevision == revision && preparationSourceKey == input.key }, recover = { failure ->
            if (failure.code in setOf("AI_INVALID_RESPONSE", "INVALID_RESPONSE", "INVALID_JSON", "INVALID_CONTENT", "INVALID_QUOTE", "RESPONSE_TOO_LARGE")) {
                val previous = state.value.preparedCandidate?.takeIf { it.sourceKey == input.key && it.version == input.version }
                mutableState.value = state.value.copy(
                    preparedCandidate = previous ?: originalRecipeForReview(input),
                    preparationRecovery = if (previous == null || previous.preparationLabel == "Original recipe text")
                        PreparationRecovery.ORIGINAL else PreparationRecovery.PREVIOUS)
                true
            } else false
        }) { reply ->
            val draft = AiResponseParser.prepared(reply, input.rawText, ordered = accountRecipeSteps)
            val prepared = preparedRecipeForReview(input, draft, ai.label, verifyTiming = accountRecipeSteps)
            mutableState.value = state.value.copy(preparedCandidate = prepared, preparationRecovery = null)
        }
    }

    fun isSameSource(source: PrototypeRecipe): Boolean = state.value.source?.let {
        it.sourceKey == source.sourceKey && it.version == source.version && it.preparationId == source.preparationId
    } == true

    fun open(source: PrototypeRecipe, discardConfirmed: Boolean = false): Boolean {
        if (isSameSource(source)) return true
        if (state.value.dirty && !discardConfirmed) return false
        task.invalidate()
        val candidate = state.value.preparedCandidate?.takeIf {
            it.sourceKey == source.sourceKey && it.version == source.version
        }
        mutableState.value = RecipeReviewState(source = source, editRevision = state.value.editRevision + 1, steps = source.recipe.steps.map { step ->
            StepDraft.from(step, source.originals[step.id])
        }, preparedCandidate = candidate, preparationRecovery = state.value.preparationRecovery.takeIf { candidate != null })
        return true
    }

    private fun edit(steps: List<StepDraft>) {
        val current = state.value
        if (steps == current.steps) return
        task.invalidate()
        val candidate = current.preparedCandidate?.takeIf(::isSameSource)
        mutableState.value = current.copy(steps = steps, dirty = true, errors = emptyMap(), notice = null,
            pending = null, acceptedId = null, replacementForId = null, replacementOfId = null,
            editRevision = current.editRevision + 1, preparedCandidate = candidate,
            preparationRecovery = current.preparationRecovery.takeIf { candidate != null })
    }

    fun updateStep(id: String, transform: (StepDraft) -> StepDraft) =
        edit(state.value.steps.map { if (it.stepId == id) transform(it) else it })

    fun moveStep(id: String, targetId: String) = edit(state.value.steps.moveStep(id, targetId))
    fun remove(id: String) = edit(state.value.steps.filterNot { it.stepId == id })
    fun add() = edit(state.value.steps + StepDraft("user-step-${UUID.randomUUID()}"))

    /** A second click or failed-handoff retry returns the same independent submission. */
    fun beginSubmission(sourceInput: RecipeSourceInput? = null, forPersonal: Boolean = false): ReviewedRecipePreview? {
        val current = state.value
        if (!forPersonal) {
            current.pending?.let { return it }
            if (current.acceptedId != null) return null
        }
        val source = current.source ?: return null
        val errors = current.steps.mapNotNull { draft ->
            val hasReminder = draft.timer.configured
            val seconds = draft.timer.duration
            val error = StepErrors(
                instruction = if (draft.instruction.isBlank()) "Enter an instruction." else null,
                reminder = if (hasReminder && seconds == null) "Use a positive duration, with seconds from 0 to 59." else null,
                condition = if (hasReminder && draft.condition.isBlank()) "Describe the condition you will confirm before starting." else null,
            )
            if (error == StepErrors()) null else draft.stepId to error
        }.toMap()
        if (errors.isNotEmpty() || current.steps.isEmpty()) {
            mutableState.value = current.copy(errors = errors, validationAttempt = current.validationAttempt + 1, notice =
                if (current.steps.isEmpty()) "Add at least one valid step before starting." else "Check the highlighted fields. Your draft is kept.")
            return null
        }
        val steps = current.steps.map(StepDraft::toReviewStep)
        val original = sourceInput?.takeIf { it.key == source.sourceKey }
        val pending = ReviewedRecipePreview(UUID.randomUUID().toString(),
            source.recipe.copy(ingredients = source.recipe.ingredients.map { it.copy() }, steps = steps),
            source.source, source.version, source.rawText,
            current.steps.associate { it.stepId to ReviewedStepSource(it.original, it.instructionOrigin, it.reminderOrigin, it.conditionOrigin) },
            originalRecipe = (original?.personal?.original?.recipe ?: original?.recipe)?.let { it.copy(ingredients = it.ingredients.map { row -> row.copy() }, steps = it.steps.map { row -> row.copy() }) },
            originalSource = if (original?.personal != null) original.personal.original.source else original?.metadata(), personal = original?.personal)
        mutableState.value = current.copy(pending = if (forPersonal) current.pending else pending, notice = null, errors = emptyMap())
        return pending
    }

    fun requestReplacement(pendingId: String, activeId: String) {
        if (state.value.pending?.previewId == pendingId) mutableState.value = state.value.copy(
            replacementForId = pendingId, replacementOfId = activeId)
    }

    fun cancelReplacement(keepPending: Boolean = false) {
        mutableState.value = state.value.copy(pending = state.value.pending.takeIf { keepPending }, replacementForId = null, replacementOfId = null,
            notice = "Replacement cancelled. Your draft and the current cooking demo are kept.")
    }

    fun handoffFailed(pendingId: String, message: String) {
        if (state.value.pending?.previewId == pendingId) mutableState.value = state.value.copy(
            notice = message, replacementForId = null, replacementOfId = null)
    }

    fun accepted(pendingId: String): Boolean {
        if (state.value.pending?.previewId != pendingId) return false
        mutableState.value = state.value.copy(pending = null, acceptedId = pendingId,
            replacementForId = null, replacementOfId = null, notice = null)
        return true
    }

    fun showNotice(message: String) { mutableState.value = state.value.copy(notice = message) }
}

internal fun StepDraft.toReviewStep(): Step {
    val seconds = timer.duration
    val instructionText = instruction.trim()
    val startCondition = condition.trim().takeIf { seconds != null }
    val originalStep = original?.step
    val unchanged = originalStep?.takeIf { it.instruction == instructionText }
    return Step(stepId, instructionText,
        if (instructionOrigin == ValueOrigin.ORIGINAL) originalStep?.explanation.orEmpty()
        else "No preset explanation is available for this edited instruction. Repeat reads your current instruction.",
        seconds, startCondition,
        instructionZh = unchanged?.instructionZh,
        startConditionZh = originalStep?.takeIf { seconds != null && it.startCondition == startCondition }?.startConditionZh,
        heatSetting = heatSetting.trim().takeIf(String::isNotEmpty),
        completionCue = completionCue.trim().takeIf(String::isNotEmpty),
        aiTip = unchanged?.aiTip, aiTipZh = unchanged?.aiTipZh)
}
