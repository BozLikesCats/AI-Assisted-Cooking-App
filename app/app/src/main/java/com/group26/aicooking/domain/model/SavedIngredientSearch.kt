package com.group26.aicooking.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class SavedIngredientSearch(
    val id: String,
    val name: String,
    val minutes: Int? = null,
    val inclusive: Boolean = true,
    val cuisine: String? = null,
    val flavors: Set<String> = emptySet(),
    val excludedIngredients: Set<String> = emptySet(),
) {
    init {
        require(id.isNotBlank() && id.length <= 1024)
        require(name.isNotBlank() && name == name.trim() && name.length <= 60)
        require(minutes == null || minutes in 1..1440)
        require(cuisine == null || cuisine.isNotBlank() && cuisine.length <= 40)
        require(flavors.all { it in PreferenceOptions.flavors })
        require(excludedIngredients.size <= 12 && excludedIngredients.all { it.isNotBlank() && it.length <= 40 })
        require(minutes != null || cuisine != null || flavors.isNotEmpty() || excludedIngredients.isNotEmpty())
    }
}
