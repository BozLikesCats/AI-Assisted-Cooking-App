package com.group26.aicooking.domain.model

data class IngredientExclusionResult(
    val matches: List<RecipePreview>,
    val unverified: List<RecipePreview>,
)
