package com.group26.aicooking.domain.model

data class RecipeQuery(
    val name: String? = null,
    val category: String? = null,
    val area: String? = null,
    val requiredIngredients: List<String>? = null,
    val excludedIngredients: List<String>? = null,
    val minDurationMinutes: Int? = null,
    val maxDurationMinutes: Int? = null,
    val specialRequirements: Set<SpecialRequirement>? = null,
)

enum class SpecialRequirement {
    VEGETARIAN,
    VEGAN,
    PESCATARIAN,
    HALAL_FRIENDLY,
    KOSHER_FRIENDLY,
    JAIN_DIET,
    DAIRY_FREE,
    NO_ADDED_SUGAR,
    HAS_PROTEIN_SOURCE,
    NO_PROCESSED_MEAT,
    ALCOHOL_FREE,
}
