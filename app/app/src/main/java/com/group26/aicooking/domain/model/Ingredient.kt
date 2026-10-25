package com.group26.aicooking.domain.model

@kotlinx.serialization.Serializable
data class Ingredient(
    val name: String,
    val amount: String = "",
    val id: String? = null,
    val imageUrl: String? = null,
    val description: String? = null,
    val type: String? = null,
)
