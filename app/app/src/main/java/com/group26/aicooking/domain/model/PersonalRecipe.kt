package com.group26.aicooking.domain.model

import java.util.UUID

data class PersonalRecipe(
    val recipe: Recipe,
    val original: SavedRecipe,
    val contentVersion: String = UUID.randomUUID().toString(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val syncError: String? = null,
) {
    val id get() = recipe.id
    fun validate() {
        require(id.startsWith("personal-") && !original.recipe.id.startsWith("personal-"))
        require(normalizedPersonalName(recipe.title).isNotEmpty()) { "NAME_REQUIRED" }
        require(contentVersion.isNotBlank() && createdAt >= 0 && updatedAt >= 0)
        require(recipe.ingredients.all { it.name.isNotBlank() && !it.id.isNullOrBlank() }) { "INGREDIENT_REQUIRED" }
        require(recipe.ingredients.map { it.id }.distinct().size == recipe.ingredients.size)
        require(recipe.steps.isNotEmpty() && recipe.steps.all { it.id.isNotBlank() && it.instruction.isNotBlank() &&
            (it.timerSeconds == null || it.timerSeconds > 0 && !it.startCondition.isNullOrBlank()) }) { "STEP_REQUIRED" }
        require(recipe.steps.map { it.id }.distinct().size == recipe.steps.size)
        require(hasRecipeChanges(recipe, original.recipe)) { "CHANGE_REQUIRED" }
    }
}

fun normalizedPersonalName(value: String): String = cleanRecipeText(value).map {
    if (it in 'A'..'Z') it + 32 else it
}.joinToString("")

// Match Python's Unicode whitespace normalization used by the server's unique-name index.
fun cleanRecipeText(value: String) = value.replace(Regex("[\\s\\p{Z}\\u001c-\\u001f\\u0085]+"), " ").trim()

/** Compare final recipe content, not edit history, generated IDs, names or source facts. */
fun hasRecipeChanges(current: Recipe, original: Recipe): Boolean {
    fun Recipe.ingredientsSignature() = ingredients.map { cleanRecipeText(it.name) to cleanRecipeText(it.amount) }
        .sortedWith(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })
    fun Recipe.stepsSignature() = steps.map { listOf(cleanRecipeText(it.instruction), it.timerSeconds,
        cleanRecipeText(it.startCondition.orEmpty()), cleanRecipeText(it.heatSetting.orEmpty()),
        cleanRecipeText(it.completionCue.orEmpty())) }
    return current.ingredientsSignature() != original.ingredientsSignature() || current.stepsSignature() != original.stepsSignature()
}

/** Personal guidance has one authoritative text. Source facts remain on the separate original snapshot. */
fun Recipe.asPersonalContent() = copy(title = cleanRecipeText(title),
    ingredients = ingredients.map { it.copy(name = cleanRecipeText(it.name), amount = it.amount.trim()) },
    steps = steps.map { it.copy(instruction = it.instruction.trim(), explanation = "",
        startCondition = it.startCondition?.trim()?.takeIf(String::isNotEmpty),
        heatSetting = it.heatSetting?.trim()?.takeIf(String::isNotEmpty),
        completionCue = it.completionCue?.trim()?.takeIf(String::isNotEmpty)) },
    rawInstructions = steps.joinToString("\n\n") { it.instruction.trim() },
    minutes = null, description = "", tags = emptyList(), support = RecipeSupport())

