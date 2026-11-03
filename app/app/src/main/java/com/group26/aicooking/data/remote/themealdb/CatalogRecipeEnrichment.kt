package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.usecase.checkRecipePreferences
import com.group26.aicooking.domain.usecase.RecipeDetailStatus
import java.util.Locale
import kotlin.math.ceil

/** Reproducible estimates, never substituted for verified time or measured nutrition. */
internal object CatalogRecipeEnrichment {
    private fun words(pattern: String) = Regex("\\b(?:$pattern)\\b", RegexOption.IGNORE_CASE)
    private val duration = Regex("(?<![\\d.])(\\d+(?:\\.\\d+)?)(?:\\s*(?:-|–|to|or)\\s*(\\d+(?:\\.\\d+)?))?\\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?|days?)\\b", RegexOption.IGNORE_CASE)
    private val storage = words("will keep|keeps for|store for|stored for|can be stored|can be kept|in advance|leftovers|shelf life")
    private val hot = words("chill?i(?:es)?|chill?i powder|cayenne|jalapeño|jalapeno|scotch bonnet|habanero|harissa|sriracha|gochujang|hot sauce|hotsauce|pul biber|madras paste|thai red curry paste|thai green curry paste|horseradish")
    private val acidic = words("lemon|lime|vinegar|tamarind|sauerkraut|pickle(?:s| juice)?|sour cream|soured cream")
    private val sweet = words("sugar|syrup|honey|treacle|jaggery|chocolate|sweetened condensed milk|raisins?|dates?|figs?|banana|plantain|mango|pineapple|apricots?|cherr(?:y|ies)")
    private val salty = words("salt|salty|soy sauce|fish sauce|worcestershire sauce|miso|cheese|parmesan|gruy[eè]re|manchego|jam[oó]n|feta|bacon|ham|sausage(?:s)?|chorizo|corned beef|stock|broth|capers|anchov(?:y|ies)|olives|smoked haddock")

    fun enrich(original: Recipe, date: String): Recipe {
        val verified = VerifiedRecipeData.enrich(original)
        // Old facts are discarded when their fingerprint changes; estimates use the current text.
        val support = if (verified.support.stale) RecipeSupport() else verified.support
        val url = "https://www.themealdb.com/meal/${original.id.removePrefix("themealdb-")}"
        val estimate = if ((verified.minutes ?: 0) > 0 && !verified.support.stale) null else estimateTime(original)
        val flavors = estimateFlavors(original).mapValues { (_, reason) ->
            RecipeFactSource(url, date, "Estimated flavor: $reason. Ingredient quantities and personal taste may change the result.", estimated = true)
        } + support.flavors
        val result = verified.copy(
            minutes = verified.minutes.takeUnless { verified.support.stale },
            support = support.copy(
                estimatedTime = estimate?.first,
                timeSource = support.timeSource ?: estimate?.let {
                    RecipeFactSource(url, date, it.second, estimated = true)
                },
                flavors = flavors,
                flavorAssessmentComplete = true,
                estimatedDifficulty = original.estimateDifficulty(),
            ),
        )
        // Uses the exact same dietary rules as Browse and Ingredients. Unknown is not a positive tag.
        val diets = PreferenceOptions.diets.filter { diet ->
            checkRecipePreferences(result, UserPreferences(diets = setOf(diet))).first == RecipeDetailStatus.MATCH
        }.toSet()
        return result.copy(support = result.support.copy(dietaryTags = diets))
    }

    internal fun estimateTime(recipe: Recipe): Pair<String, String> {
        var text = recipe.rawInstructions.orEmpty().lowercase(Locale.ROOT)
            .replace("½", " 0.5").replace("¼", " 0.25").replace("¾", " 0.75")
            .replace("1/2", "0.5").replace("1/4", "0.25").replace("3/4", "0.75")
        // Space between mixed fractions and the whole number is removed before parsing.
        text = text.replace(Regex("(\\d)\\s+0([.]\\d+)"), "$1$2")
        for ((word, value) in mapOf("half an" to "0.5", "half a" to "0.5", "an" to "1", "a" to "1",
            "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "ten" to "10")) {
            text = text.replace(Regex("\\b$word(?=\\s+(?:hours?|minutes?|days?)\\b)"), value)
        }
        val sentences = text.split(Regex("[.!?](?:\\s|$)|[\\r\\n]+"))
            .filterNot { storage.containsMatchIn(it) }
        val active = sentences.joinToString(" ")
        val durations = duration.findAll(active).map { match ->
            val value = (match.groupValues[2].ifEmpty { match.groupValues[1] }).toDouble()
            value * when (match.groupValues[3].lowercase(Locale.ROOT).first()) {
                'd' -> 1440.0
                'h' -> 60.0
                's' -> 1.0 / 60
                else -> 1.0
            }
        }.toList()
        val prep = (5 + recipe.ingredients.size).coerceAtMost(25)
        val explicit = durations.sum()
        val minutes = when {
            words("overnight|over night").containsMatchIn(active) -> maxOf(480.0, explicit + prep)
            explicit > 0 -> explicit + prep
            words("slow cook|slow cooker|braise|stew|roast|proof|prove|rise|ferment").containsMatchIn(active) -> 90.0
            words("bake|oven").containsMatchIn(active) -> 45.0
            words("simmer|boil|fry|grill|steam").containsMatchIn(active) -> 25.0 + prep
            else -> prep.toDouble()
        }
        val range = when {
            minutes < 10 -> "Under 10 min"
            minutes < 30 -> "10–30 min"
            minutes <= 60 -> "30–60 min"
            else -> "Over 1 hour"
        }
        val basis = if (durations.isNotEmpty()) "${ceil(explicit).toInt()} minutes of mentioned durations plus preparation"
            else "preparation and cooking-method heuristic"
        return range to "Estimated time range from $basis; includes stated resting/soaking. Parallel steps, optional steps and equipment can change the total. Not a doneness or timer instruction."
    }

    internal fun estimateFlavors(recipe: Recipe): Map<String, String> {
        val names = recipe.ingredients.joinToString(" ") { it.name }
        val title = recipe.title + " " + recipe.tags.joinToString(" ")
        val method = recipe.rawInstructions.orEmpty()
        val dessert = recipe.category == "Dessert"
        val result = linkedMapOf<String, String>()
        if (dessert || words("sweet").containsMatchIn(title) ||
            (sweet.containsMatchIn(names) && !words("sugar snap|sweet potato").containsMatchIn(names)) ||
            words("add (?:the )?sugar|mix.*sugar").containsMatchIn(method))
            result["Sweet"] = if (dessert) "source dessert category" else "sweet ingredients or recipe description"
        if (hot.containsMatchIn(names) || words("spicy|chill?i").containsMatchIn(title))
            result["Spicy"] = "chilli, hot seasoning or recipe description"
        if (acidic.containsMatchIn(names) || words("sour|pickled").containsMatchIn(title))
            result["Sour"] = "acidic ingredients or recipe description"
        if (!dessert && (salty.containsMatchIn(names + " " + title) ||
            words("salt|salty|season(?:ing)?(?: well| to taste)?").containsMatchIn(method)))
            result["Salty"] = "salty ingredients or explicit seasoning in the method"
        // Neutral foods (e.g. plain cornmeal or infused oil) need not have any of the four tastes.
        return result
    }
}
