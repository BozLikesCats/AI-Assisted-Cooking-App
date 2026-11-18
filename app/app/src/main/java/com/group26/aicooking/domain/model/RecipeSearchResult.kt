package com.group26.aicooking.domain.model

data class RecipeSearchResult(
    val matches: List<RecipePreview>,
    val unverified: List<RecipePreview>,
    val unverifiedReasons: Map<String, List<PreferenceIssue>> = emptyMap(),
    val excludedCount: Int = 0,
    // Only actual details, including a successful lookup that returned no recipe.
    val details: Map<String, Recipe?> = emptyMap(),
    val matchedFlavors: Map<String, Set<String>> = emptyMap(),
)

enum class PreferenceIssueKind {
    TIME_RANGE_OVERLAP,
    UNKNOWN_TIME, INVALID_TIME, MISSING_NUTRITION, MISSING_INGREDIENTS,
    UNKNOWN_INGREDIENT, AMBIGUOUS_INGREDIENT, MISSING_DETAIL, UNKNOWN_OPTION,
    INVALID_NUTRITION, MISSING_PORTION, STALE_SUPPLEMENT, UNKNOWN_FLAVOR,
}

data class PreferenceIssue(
    val condition: String,
    val kind: PreferenceIssueKind,
    val ingredients: List<String> = emptyList(),
)
