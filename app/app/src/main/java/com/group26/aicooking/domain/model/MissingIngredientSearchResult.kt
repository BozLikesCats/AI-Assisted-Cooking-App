package com.group26.aicooking.domain.model

data class MissingIngredientMatch(
    val recipe: RecipePreview,
    val missingIngredients: List<String>,
    val matchedIngredientCount: Int,
    val totalIngredientCount: Int,
) {
    val missingIngredientCount: Int get() = missingIngredients.size
}

data class MissingIngredientSearchResult(
    val matches: List<MissingIngredientMatch>,
    val unverified: List<RecipePreview>,
)
