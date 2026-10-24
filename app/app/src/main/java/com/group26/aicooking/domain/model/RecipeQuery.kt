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
    HALAL_FRIENDLY,
    VEGAN,
    HIGH_PROTEIN,
}
