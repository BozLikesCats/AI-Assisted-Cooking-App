package com.group26.aicooking.domain.model

data class UserPreferences(
    val time: String = "Any time",
    val flavors: Set<String> = emptySet(),
    val diets: Set<String> = emptySet(),
    val cuisines: Set<String> = emptySet(),
    val defaultCategory: String? = null,
    val defaultArea: String? = null,
    val requiredIngredients: List<String> = emptyList(),
    val excludedIngredients: List<String> = emptyList(),
    val specialRequirements: Set<SpecialRequirement> = emptySet(),
)
