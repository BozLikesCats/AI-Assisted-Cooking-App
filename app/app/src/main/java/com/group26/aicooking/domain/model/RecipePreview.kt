package com.group26.aicooking.domain.model

data class RecipePreview(
    val id: String,
    val title: String,
    val imageUrl: String? = null,
    val category: String? = null,
    val cuisine: String? = null,
    val minutes: Int? = null,
    val support: RecipeSupport = RecipeSupport(),
)
