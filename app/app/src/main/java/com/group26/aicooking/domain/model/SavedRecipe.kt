package com.group26.aicooking.domain.model

data class SavedRecipe(
    val recipe: Recipe,
    val savedAtEpochMillis: Long,
)
