package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.SpecialRequirement
import java.util.Locale

internal enum class RecipeDetailStatus { MATCH, EXCLUDED, UNVERIFIED }

internal fun normalizeIngredientName(name: String): String =
    name.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

internal fun checkRecipeDetails(
    recipe: Recipe?,
    excludedIngredients: Set<String>,
    minMinutes: Int?,
    maxMinutes: Int?,
    requireIngredients: Boolean,
    specialRequirements: Set<SpecialRequirement> = emptySet(),
): RecipeDetailStatus {
    if (recipe == null) return RecipeDetailStatus.UNVERIFIED
    if (recipe.ingredients.any { normalizeIngredientName(it.name) in excludedIngredients }) {
        return RecipeDetailStatus.EXCLUDED
    }
    if (minMinutes != null && recipe.minutes != null && recipe.minutes < minMinutes) {
        return RecipeDetailStatus.EXCLUDED
    }
    if (maxMinutes != null && recipe.minutes != null && recipe.minutes > maxMinutes) {
        return RecipeDetailStatus.EXCLUDED
    }
    val specialStatus = SpecialRequirementEvaluator.evaluate(recipe, specialRequirements)
    if (specialStatus == RecipeDetailStatus.EXCLUDED) return RecipeDetailStatus.EXCLUDED
    if (requireIngredients && recipe.ingredients.none { it.name.isNotBlank() }) {
        return RecipeDetailStatus.UNVERIFIED
    }
    if ((minMinutes != null || maxMinutes != null) && recipe.minutes == null) {
        return RecipeDetailStatus.UNVERIFIED
    }
    return specialStatus
}
