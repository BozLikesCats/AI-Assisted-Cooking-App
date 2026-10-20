package com.group26.aicooking.ui.prototype

import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.model.Recipe

object PrototypeFixtures {
    const val VERSION = "p06-ui-v1"

    fun recipe(recipe: Recipe): PrototypeRecipe = PrototypeRecipe(
        recipe = recipe,
        version = VERSION,
        source = "Original Group 26 UI sample · no API or AI preparation",
        rawText = recipe.steps.mapIndexed { index, step -> "${index + 1}. ${step.instruction}" }.joinToString("\n"),
        originals = recipe.steps.mapIndexed { index, step -> step.id to OriginalStep(
            step = step, sourceLocation = "Sample paragraph ${index + 1}",
            reminderEvidence = if (step.timerSeconds == null) Evidence.UNKNOWN else Evidence.KNOWN,
            conditionEvidence = if (step.startCondition == null) Evidence.UNKNOWN else Evidence.KNOWN,
        ) }.toMap(),
    )

    val normal get() = recipe(DemoRecipeDataSource.recipes.first())
    val empty get() = normal.copy(recipe = normal.recipe.copy(steps = emptyList()), originals = emptyMap(),
        preparationNotice = "No structured steps. The original sample text is preserved; add a step to continue.")
    val preparationFailure get() = empty.copy(preparationNotice =
        "Sample preparation failed. Read the original text and add steps manually; no service was called.")
    val rangeOnly: PrototypeRecipe get() {
        val base = normal
        val original = base.recipe.steps[1].copy(
            instruction = "Simmer for 15–20 minutes, then check the soup.", timerSeconds = null, startCondition = null)
        val source = recipe(base.recipe.copy(steps = base.recipe.steps.map { if (it.id == original.id) original else it }))
        return source.copy(version = "$VERSION-range", originals = source.originals +
            (original.id to source.originals.getValue(original.id).copy(durationRange = "15–20 minutes")))
    }
    val estimated: PrototypeRecipe get() {
        val base = normal
        val stepId = base.recipe.steps[1].id
        return base.copy(version = "$VERSION-estimated", originals = base.originals +
            (stepId to base.originals.getValue(stepId).copy(reminderEvidence = Evidence.ESTIMATED)))
    }
}
