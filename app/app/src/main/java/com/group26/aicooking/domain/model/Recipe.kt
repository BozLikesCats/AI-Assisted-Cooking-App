package com.group26.aicooking.domain.model

data class Recipe(
    val id: String,
    val title: String,
    val category: String = "",
    val cuisine: String = "",
    val minutes: Int? = null,
    val description: String = "",
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<Step> = emptyList(),
    val alternateTitle: String? = null,
    val country: String? = null,
    val imageUrl: String? = null,
    val tags: List<String> = emptyList(),
    val rawInstructions: String? = null,
    val youtubeUrl: String? = null,
    val sourceUrl: String? = null,
    val imageSourceUrl: String? = null,
    val creativeCommonsConfirmed: String? = null,
    val dateModified: String? = null,
    val support: RecipeSupport = RecipeSupport(),
)
