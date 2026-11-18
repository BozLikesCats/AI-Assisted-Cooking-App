package com.group26.aicooking.domain.model

data class MissingIngredientMatch(
    val recipe: RecipePreview,
    val missingIngredients: List<String>,
    val matchedIngredientCount: Int,
    val totalIngredientCount: Int,
    val availableIngredients: List<String>,
) {
    val missingIngredientCount: Int get() = missingIngredients.size
}

data class MissingIngredientSearchResult(
    val matches: List<MissingIngredientMatch>,
    val unverified: List<RecipePreview>,
    val unverifiedReasons: Map<String, List<PreferenceIssue>> = emptyMap(),
    val unverifiedIngredientMatches: Map<String, MissingIngredientMatch> = emptyMap(),
    val excludedCount: Int = 0,
    val details: Map<String, Recipe?> = emptyMap(),
    val matchedFlavors: Map<String, Set<String>> = emptyMap(),
)
