package com.group26.aicooking.ui.prototype

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.domain.model.RecipeSourceMetadata
import com.group26.aicooking.domain.model.PersonalRecipe

/** Proposed W6 UI contracts, not the production PreparedRecipe or persistence schema. */
enum class Evidence(val label: String) { KNOWN("Explicit source evidence"), ESTIMATED("Suggested by AI or sample"), UNKNOWN("Unknown") }
enum class ValueOrigin(val label: String) { ORIGINAL("Unchanged initial value"), USER_SET("User set"), USER_CLEARED("User cleared") }

data class CandidateExplanation(val recipeId: String, val sourceVersion: String, val reason: String,
    val reviewedRejection: String? = null)

data class OriginalStep(
    val step: Step,
    val sourceLocation: String,
    val instructionEvidence: Evidence = Evidence.KNOWN,
    val reminderEvidence: Evidence = Evidence.UNKNOWN,
    val conditionEvidence: Evidence = Evidence.UNKNOWN,
    val durationRange: String? = null,
    val originalQuote: String? = null,
    val durationHint: String? = null,
    val durationHintZh: String? = null,
)

data class PrototypeRecipe(
    val recipe: Recipe,
    val version: String,
    val source: String,
    val rawText: String,
    val originals: Map<String, OriginalStep>,
    val preparationNotice: String? = null,
    val sourceKey: String = recipe.id,
    val preparationId: String = version,
    val preparationLabel: String = "Local original / fixed sample",
    val preparationChecksZh: List<String>? = null,
    val preparationChecks: List<String>? = null,
)

data class StepTimerInput(val minutes: String = "", val seconds: String = "") {
    val configured get() = minutes.isNotBlank() || seconds.isNotBlank()
    val secondsValid get() = seconds.isBlank() || seconds.toIntOrNull()?.let { it in 0..59 } == true
    val duration: Int?
        get() {
            if (!configured || !secondsValid) return null
            val wholeMinutes = minutes.ifBlank { "0" }.toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val total = wholeMinutes * 60L + seconds.ifBlank { "0" }.toInt()
            return total.takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt()
        }

    companion object {
        fun from(seconds: Int?): StepTimerInput = if (seconds == null) StepTimerInput()
        else StepTimerInput((seconds / 60).takeIf { it > 0 }?.toString().orEmpty(), (seconds % 60).toString())
    }
}

data class StepDraft(
    val stepId: String,
    val original: OriginalStep? = null,
    val instruction: String = "",
    val timer: StepTimerInput = StepTimerInput(),
    val condition: String = "",
    val heatSetting: String = "",
    val completionCue: String = "",
) {
    val instructionOrigin get() = origin(instruction.trim(), original?.step?.instruction)
    val reminderOrigin get() = origin(timer.duration?.toString().orEmpty(), original?.step?.timerSeconds?.toString())
    val conditionOrigin get() = origin(condition.trim(), original?.step?.startCondition)
    val sourceInstruction get() = original?.originalQuote?.takeIf(String::isNotBlank) ?: original?.step?.instruction

    private fun origin(current: String, original: String?): ValueOrigin = when {
        current == original.orEmpty() -> ValueOrigin.ORIGINAL
        current.isBlank() -> ValueOrigin.USER_CLEARED
        else -> ValueOrigin.USER_SET
    }

    companion object {
        fun from(step: Step, original: OriginalStep?) = StepDraft(step.id, original, step.instruction,
            StepTimerInput.from(step.timerSeconds), step.startCondition.orEmpty(),
            step.heatSetting.orEmpty(), step.completionCue.orEmpty())
    }
}

internal fun List<StepDraft>.moveStep(stepId: String, targetId: String): List<StepDraft> {
    if (stepId == targetId) return this
    val from = indexOfFirst { it.stepId == stepId }
    val to = indexOfFirst { it.stepId == targetId }
    if (from < 0 || to < 0) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

data class ReviewedStepSource(
    val original: OriginalStep?,
    val instructionOrigin: ValueOrigin,
    val reminderOrigin: ValueOrigin,
    val conditionOrigin: ValueOrigin,
)

data class ReviewedRecipePreview(
    val previewId: String,
    val recipe: Recipe,
    val source: String,
    val sourceVersion: String,
    val rawText: String,
    val stepSources: Map<String, ReviewedStepSource>,
    val originalRecipe: Recipe? = null,
    val originalSource: RecipeSourceMetadata? = null,
    val personal: PersonalRecipe? = null,
)
