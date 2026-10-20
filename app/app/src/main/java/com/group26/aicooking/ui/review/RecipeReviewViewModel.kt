package com.group26.aicooking.ui.review

import androidx.lifecycle.ViewModel
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.ui.prototype.*
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class StepErrors(val instruction: String? = null, val reminder: String? = null, val condition: String? = null)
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
)

/** Activity-owned editable draft. Accepted snapshots belong only to CookingViewModel. */
class RecipeReviewViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeReviewState())
    val state = mutableState.asStateFlow()

    fun isSameSource(source: PrototypeRecipe): Boolean = state.value.source?.let {
        it.recipe.id == source.recipe.id && it.version == source.version
    } == true

    fun open(source: PrototypeRecipe, discardConfirmed: Boolean = false): Boolean {
        if (isSameSource(source)) return true
        if (state.value.dirty && !discardConfirmed) return false
        mutableState.value = RecipeReviewState(source = source, steps = source.recipe.steps.map { step ->
            StepDraft(step.id, source.originals[step.id], step.instruction,
                step.timerSeconds?.toString().orEmpty(), step.startCondition.orEmpty())
        })
        return true
    }

    private fun edit(steps: List<StepDraft>) {
        mutableState.value = state.value.copy(steps = steps, dirty = true, errors = emptyMap(), notice = null,
            pending = null, acceptedId = null, replacementForId = null, replacementOfId = null)
    }

    fun instruction(id: String, value: String) = edit(state.value.steps.map { if (it.stepId == id) it.copy(instruction = value) else it })
    fun reminder(id: String, value: String) = edit(state.value.steps.map { if (it.stepId == id) it.copy(reminderInput = value) else it })
    fun condition(id: String, value: String) = edit(state.value.steps.map { if (it.stepId == id) it.copy(condition = value) else it })
    fun remove(id: String) = edit(state.value.steps.filterNot { it.stepId == id })
    fun add() = edit(state.value.steps + StepDraft("user-step-${UUID.randomUUID()}", null, "", "", ""))

    /** A second click or failed-handoff retry returns the same independent submission. */
    fun beginSubmission(): ReviewedRecipePreview? {
        val current = state.value
        current.pending?.let { return it }
        if (current.acceptedId != null) return null
        val source = current.source ?: return null
        val errors = current.steps.mapNotNull { draft ->
            val hasReminder = draft.reminderInput.isNotBlank()
            val seconds = draft.reminderInput.trim().toIntOrNull()
            val error = StepErrors(
                instruction = if (draft.instruction.isBlank()) "Enter an instruction." else null,
                reminder = if (hasReminder && (seconds == null || seconds <= 0)) "Use positive whole seconds (up to 2147483647)." else null,
                condition = if (hasReminder && draft.condition.isBlank()) "Describe the condition you will confirm before starting." else null,
            )
            if (error == StepErrors()) null else draft.stepId to error
        }.toMap()
        if (errors.isNotEmpty() || current.steps.isEmpty()) {
            mutableState.value = current.copy(errors = errors, validationAttempt = current.validationAttempt + 1, notice =
                if (current.steps.isEmpty()) "Add at least one valid step before starting." else "Check the highlighted fields. Your draft is kept.")
            return null
        }
        val steps = current.steps.map { draft ->
            val seconds = draft.reminderInput.trim().toIntOrNull()
            Step(draft.stepId, draft.instruction.trim(),
                if (draft.instructionOrigin == ValueOrigin.ORIGINAL) draft.original?.step?.explanation.orEmpty()
                else "No preset explanation is available for this edited instruction. Repeat reads your current instruction.",
                seconds, if (seconds == null) null else draft.condition.trim())
        }
        val pending = ReviewedRecipePreview(UUID.randomUUID().toString(),
            source.recipe.copy(ingredients = source.recipe.ingredients.map { it.copy() }, steps = steps),
            source.source, source.version, source.rawText,
            current.steps.associate { it.stepId to ReviewedStepSource(it.original, it.instructionOrigin, it.reminderOrigin, it.conditionOrigin) })
        mutableState.value = current.copy(pending = pending, notice = null, errors = emptyMap())
        return pending
    }

    fun requestReplacement(pendingId: String, activeId: String) {
        if (state.value.pending?.previewId == pendingId) mutableState.value = state.value.copy(
            replacementForId = pendingId, replacementOfId = activeId)
    }

    fun cancelReplacement() {
        mutableState.value = state.value.copy(pending = null, replacementForId = null, replacementOfId = null,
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
