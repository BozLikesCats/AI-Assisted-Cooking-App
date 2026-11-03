package com.group26.aicooking.domain.model

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class RecipeDifficulty(val label: String) {
    BEGINNER("Beginner"), EASY("Easy"), MEDIUM("Medium"), HARD("Hard"),
}

/** Old saved recipes are assessed from their own text, never from a newer catalogue version. */
fun Recipe.difficulty(): RecipeDifficulty = support.estimatedDifficulty?.takeUnless { support.stale } ?: estimateDifficulty()

// ponytail: reproducible English-text estimates; replace with reviewed ratings when available.
// Waiting time alone is not a measure of skill. All four levels are labelled as estimates in the UI.
internal fun Recipe.estimateDifficulty(): RecipeDifficulty {
    val text = rawInstructions?.takeIf { it.isNotBlank() } ?: steps.joinToString("\n") { it.instruction }
    if (text.isBlank()) return RecipeDifficulty.MEDIUM
    val actions = difficultyActions.findAll(text).count()
    val techniques = intermediateTechniques.findAll(text).map { it.value.lowercase(Locale.ROOT) }.distinct().count()
    val ingredientsCount = ingredients.count { it.name.isNotBlank() }
    return when {
        advancedTechniques.containsMatchIn(text) || (techniques >= 3 && actions >= 16) -> RecipeDifficulty.HARD
        techniques > 0 || actions > 12 || ingredientsCount > 12 -> RecipeDifficulty.MEDIUM
        ingredientsCount <= 5 && actions <= 5 -> RecipeDifficulty.BEGINNER
        else -> RecipeDifficulty.EASY
    }
}

private fun difficultyWords(pattern: String) = Regex("\\b(?:$pattern)\\b", RegexOption.IGNORE_CASE)
private val difficultyActions = difficultyWords(
    "add|wash|peel|chop|dice|slice|cut|mix|combine|whisk|beat|fold|heat|cook|fry|sauté|saute|boil|bake|roast|grill|" +
        "simmer|drain|strain|blend|knead|roll|shape|fill|seal|wrap|coat|marinate|season|serve|spread|assemble|toast|" +
        "microwave|steam|reduce|place|put|pour|stir|remove|transfer|melt|toss|turn|flip|brush|sprinkle|sear",
)
private val intermediateTechniques = difficultyWords(
    "knead(?:ing)?|proof(?:ing)?|prove|deep[ -]fry(?:ing)?|poach(?:ing)?|carameli[sz]e|deglaze|" +
        "(?:soft|stiff) peaks|roll(?:ing)? out|fillet(?:ing)?|debon(?:e|ing)|pipe|piping",
)
private val advancedTechniques = difficultyWords(
    "laminat(?:e|ing|ion)|temper(?:ing)? (?:the )?chocolate|(?:soft|hard)[ -]ball stage|" +
        "(?:make|making|prepare|preparing) (?:a |the )?(?:puff pastry|choux pastry)|souffl[eé]",
)
