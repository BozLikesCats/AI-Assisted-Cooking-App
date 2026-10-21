package com.group26.aicooking.domain.model

/** Minimal UI-facing contract. Demo times are illustrative, not verified cooking advice. */
data class Recipe(
    val id: String,
    val title: String,
    val category: String,
    val cuisine: String,
    val minutes: Int?,
    val description: String,
    val ingredients: List<Ingredient>,
    val steps: List<Step>,
)

data class Ingredient(val name: String, val amount: String)

data class Step(
    val id: String,
    val instruction: String,
    val explanation: String,
    val timerSeconds: Int? = null,
    val startCondition: String? = null,
)
