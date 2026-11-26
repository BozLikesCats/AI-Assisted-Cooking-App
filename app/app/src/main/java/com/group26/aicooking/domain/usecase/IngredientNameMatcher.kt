package com.group26.aicooking.domain.usecase

import java.util.Locale

internal object IngredientNameMatcher {
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val dairyTerms = setOf("milk", "cream", "butter", "cheese")
    private val aliases = mapOf(
        "aubergine" to "eggplant",
        "chilli" to "chili",
        "chilly" to "chili",
        "courgette" to "zucchini",
        "garbanzo" to "chickpea",
        "cilantro" to "coriander",
    )

    fun canonicalKey(name: String): String = tokens(name).joinToString(" ")

    fun matches(ingredientName: String, requestedName: String): Boolean {
        val ingredient = tokens(ingredientName)
        val requested = tokens(requestedName)
        if (ingredient.isEmpty() || requested.isEmpty() || requested.size > ingredient.size) return false
        if (requested.size == 1 && requested.single() in dairyTerms &&
            IngredientGroup.DAIRY !in IngredientClassifier.classify(ingredientName).groups) {
            return false
        }
        if (requested == listOf("oyster") &&
            IngredientGroup.SHELLFISH !in IngredientClassifier.classify(ingredientName).groups) {
            return false
        }
        if (requested == listOf("coriander") && ingredient.any { it in setOf("seed", "ground", "powder") }) return false
        return ingredient.windowed(requested.size).any { it == requested }
    }

    private fun tokens(name: String): List<String> = separators.replace(name.lowercase(Locale.ROOT), " ")
        .trim().split(' ').filter(String::isNotBlank).map { aliases[singular(it)] ?: singular(it) }

    private fun singular(word: String): String = when {
        word.endsWith("ies") && word.length > 4 -> word.dropLast(3) + "y"
        word.endsWith("oes") && word.length > 4 -> word.dropLast(2)
        word.endsWith("sses") && word.length > 5 -> word.dropLast(2)
        word.endsWith('s') && word.length > 3 && !word.endsWith("ss") && !word.endsWith("us") ->
            word.dropLast(1)
        else -> word
    }
}
