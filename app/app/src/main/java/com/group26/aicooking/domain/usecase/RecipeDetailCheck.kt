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
    requireIngredients: Boolean,
    specialRequirements: Set<SpecialRequirement> = emptySet(),
): RecipeDetailStatus {
    if (recipe == null) return RecipeDetailStatus.UNVERIFIED
    if (recipe.ingredients.any { ingredient ->
            excludedIngredients.any { excluded -> IngredientNameMatcher.matches(ingredient.name, excluded) }
        }) {
        return RecipeDetailStatus.EXCLUDED
    }
    val specialStatus = SpecialRequirementEvaluator.evaluate(recipe, specialRequirements)
    if (specialStatus == RecipeDetailStatus.EXCLUDED) return RecipeDetailStatus.EXCLUDED
    if (requireIngredients && recipe.ingredients.none { it.name.isNotBlank() }) {
        return RecipeDetailStatus.UNVERIFIED
    }
    return specialStatus
}
