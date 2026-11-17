package com.group26.aicooking.domain.model

@kotlinx.serialization.Serializable
data class UserPreferences(
    val time: String = PreferenceOptions.ANY_TIME,
    val flavors: Set<String> = emptySet(),
    val diets: Set<String> = emptySet(),
    val cuisines: Set<String> = emptySet(),
    val defaultCategory: String? = null,
    val defaultArea: String? = null,
    val requiredIngredients: List<String> = emptyList(),
    val excludedIngredients: List<String> = emptyList(),
    val specialRequirements: Set<SpecialRequirement> = emptySet(),
    val difficulties: Set<String> = emptySet(),
)
