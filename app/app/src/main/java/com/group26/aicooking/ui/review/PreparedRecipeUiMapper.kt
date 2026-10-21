package com.group26.aicooking.ui.review

import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.ui.prototype.*
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import java.util.UUID

fun preparedRecipeForReview(source: RecipeSourceInput, draft: PreparedRecipeDraft, aiLabel: String): PrototypeRecipe {
    val preparationId = UUID.randomUUID().toString()
    val originals = draft.steps.mapIndexed { index, prepared ->
        val quoteRange = locateQuote(source.rawText, prepared.quote)
        val seconds = prepared.minSeconds?.takeIf { it == prepared.maxSeconds && prepared.durationEvidence == ContentEvidence.EXPLICIT &&
            prepared.conditionEvidence == ContentEvidence.EXPLICIT && !prepared.startCondition.isNullOrBlank() }
        val step = Step("$preparationId-step-${index + 1}", prepared.instruction, "", seconds,
            prepared.startCondition)
        val original = OriginalStep(step, "${prepared.quote.paragraphId} · UTF-16 [${quoteRange.first},${quoteRange.last + 1})",
            prepared.instructionEvidence.toUiEvidence(), prepared.durationEvidence.toUiEvidence(), prepared.conditionEvidence.toUiEvidence(),
            if (prepared.minSeconds != null && prepared.minSeconds != prepared.maxSeconds) "${prepared.minSeconds}–${prepared.maxSeconds} seconds" else null,
            originalQuote = prepared.quote.text)
        step.id to original
    }.toMap()
    return PrototypeRecipe(source.recipe.copy(steps = originals.values.map { it.step }), source.version,
        "${source.label}\n$aiLabel\n${source.sourceUrl.orEmpty()}", source.rawText, originals,
        (listOf("$aiLabel · review all steps against the full source. No timer has started.") + draft.checks).joinToString("\n"),
        source.key, preparationId, aiLabel)
}

private fun ContentEvidence.toUiEvidence() = when (this) {
    ContentEvidence.EXPLICIT -> Evidence.KNOWN
    ContentEvidence.ESTIMATED -> Evidence.ESTIMATED
    ContentEvidence.UNKNOWN -> Evidence.UNKNOWN
}
