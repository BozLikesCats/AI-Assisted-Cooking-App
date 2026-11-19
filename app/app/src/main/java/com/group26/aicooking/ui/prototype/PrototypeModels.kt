package com.group26.aicooking.ui.prototype

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.domain.model.RecipeSourceMetadata
import com.group26.aicooking.domain.model.PersonalRecipe

/** Proposed W6 UI contracts, not the production PreparedRecipe or persistence schema. */
enum class Evidence(val label: String) { KNOWN("Explicit source evidence"), ESTIMATED("AI estimated / sample estimate"), UNKNOWN("Unknown") }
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
)

data class StepDraft(
    val stepId: String,
    val original: OriginalStep?,
    val instruction: String,
    val reminderInput: String,
    val condition: String,
) {
    val instructionOrigin get() = origin(instruction.trim(), original?.step?.instruction)
    val reminderOrigin get() = origin(reminderInput.trim(), original?.step?.timerSeconds?.toString())
    val conditionOrigin get() = origin(condition.trim(), original?.step?.startCondition)

    private fun origin(current: String, original: String?): ValueOrigin = when {
        current == original.orEmpty() -> ValueOrigin.ORIGINAL
        current.isBlank() -> ValueOrigin.USER_CLEARED
        else -> ValueOrigin.USER_SET
    }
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
