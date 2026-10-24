package com.group26.aicooking.domain.model

data class RecipeSearchResult(
    val matches: List<RecipePreview>,
    val unverified: List<RecipePreview>,
)
