package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.*
import java.security.MessageDigest

/** Small, reviewed source-fact table. It never supplies a recipe when a network lookup fails. */
object VerifiedRecipeData {
    const val VERSION = RECIPE_SUPPLEMENT_VERSION
    private const val CHECKED_ON = "2026-10-29"
    data class Entry(val id: String, val fingerprint: String, val minutes: Int? = null, val support: RecipeSupport)

    private fun fact(url: String, note: String) = RecipeFactSource(url, CHECKED_ON, note)
    private fun meal(id: String, note: String) = fact("https://www.themealdb.com/meal/$id", note)
    private val banana = fact("https://www.bbcgoodfood.com/recipes/banana-pancakes",
        "Publisher totalTime PT10M; serves 2 (4 pancakes). Amounts and method checked, including pecans and raspberries; vanilla is the same unquantified splash in the method.")
    private val salmon = fact("https://www.bbcgoodfood.com/recipes/baked-salmon-fennel-tomatoes",
        "Publisher totalTime PT45M; serves 2 with a 175g salmon fillet each. Amounts and method checked; lemon zest is in the original method. Optional olives are unquantified by the publisher.")

    val entries = listOf(
        Entry("themealdb-52855", "d172722ef01cf4e4607b4fa7de88bc0a4441c9a97489c34c3a16a7a5daed9189", 10,
            RecipeSupport(banana, RecipeNutrition(243.0, 9.0, 2.0, "2 pancakes with half the listed pecans and raspberries", banana),
                mapOf("Sweet" to meal("52855", "The source explicitly labels this recipe Sweet.")), VERSION, SupplementStatus.VERIFIED)),
        Entry("themealdb-52959", "7de909df34b40816a786b7d2450542fdf1bb0ce1509c39f75ca86140032f4bab", 45,
            RecipeSupport(salmon, RecipeNutrition(398.0, 37.0, 2.0, "Half the recipe, including one 175g salmon fillet; extra sides excluded", salmon),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52771", "e1e0cb89d93aeadbe4ebee6149e3e59d72e67ac1d97d8179d980806d4dc408e5",
            support = RecipeSupport(flavors = mapOf("Spicy" to meal("52771", "The source title explicitly describes this dish as Spicy.")),
                version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52949", "5fe389e752e082ba31e3fc18af13e1ffbcb321fd0ff7f22ed1590df65d94b894",
            support = RecipeSupport(flavors = listOf("Sweet", "Sour").associateWith {
                meal("52949", "The source title explicitly describes this dish as Sweet and Sour.")
            }, version = VERSION, status = SupplementStatus.VERIFIED)),
        Entry("themealdb-52954", "7262632a8b9f865902507f58db1863610fab82fd8671b187246d5d31788c8eb5",
            support = RecipeSupport(flavors = mapOf("Sour" to meal("52954", "The source title explicitly says Sour; Hot is not interpreted as a Spicy label.")),
                version = VERSION, status = SupplementStatus.VERIFIED)),
    ).associateBy { it.id }

    fun enrich(recipe: Recipe): Recipe {
        val entry = entries[recipe.id] ?: return recipe
        return if (fingerprint(recipe) == entry.fingerprint) recipe.copy(minutes = entry.minutes, support = entry.support)
        else recipe.copy(minutes = null, support = RecipeSupport(version = VERSION, status = SupplementStatus.STALE))
    }

    /** Length framing preserves null/empty distinctions and binds flavour evidence to title/tags too. */
    fun fingerprint(recipe: Recipe): String {
        val fields = listOf(recipe.id, recipe.title, recipe.sourceUrl, recipe.rawInstructions, recipe.tags.size.toString()) +
            recipe.tags + recipe.ingredients.size.toString() + recipe.ingredients.flatMap { listOf(it.name, it.amount) }
        val digest = MessageDigest.getInstance("SHA-256")
        for (field in fields) {
            val bytes = field?.toByteArray(Charsets.UTF_8)
            digest.update("${bytes?.size ?: -1}:".toByteArray(Charsets.UTF_8))
            if (bytes != null) digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
