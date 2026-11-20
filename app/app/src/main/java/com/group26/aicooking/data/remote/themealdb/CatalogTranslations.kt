package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.Step
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

/** Presentation data for the exact bundled snapshot. Business records keep their source text and IDs. */
object CatalogTranslations {
    @Serializable
    private data class Snapshot(
        val sourceSha256: String,
        val terms: Map<String, String>,
        val recipes: Map<String, Map<String, String>>,
        val quantityReview: Map<String, List<String>> = emptyMap(),
        val ingredientNames: List<String> = emptyList(),
    )

    private val snapshot by lazy {
        val raw = checkNotNull(javaClass.getResourceAsStream("/themealdb/catalog-zh-CN.json"))
            .bufferedReader().use { it.readText() }
        Json.decodeFromString<Snapshot>(raw)
    }
    private val termsByName by lazy {
        snapshot.terms.entries.associate { (name, zh) -> name.lowercase(Locale.ROOT) to zh }
    }

    fun label(text: String): String = snapshot.terms[text] ?: termsByName[text.lowercase(Locale.ROOT)] ?: text

    fun instruction(recipeId: String, source: String): String {
        if (!recipeId.startsWith("themealdb-")) return source
        return snapshot.recipes[recipeId.removePrefix("themealdb-")]?.get(source) ?: source
    }

    fun instruction(recipeId: String, step: Step): String =
        step.instructionZh?.takeIf { it.isNotBlank() } ?: instruction(recipeId, step.instruction)

    fun needsQuantityReview(recipeId: String, source: String): Boolean =
        recipeId.startsWith("themealdb-") && source in snapshot.quantityReview[recipeId.removePrefix("themealdb-")].orEmpty()

    fun matchesTitle(id: String, title: String, query: String): Boolean =
        title.contains(query, ignoreCase = true) ||
            (id.startsWith("themealdb-") && query.any { it in '\u3400'..'\u9fff' } && label(title).contains(query))

    fun canonicalName(text: String, candidates: Collection<String>): String? {
        val candidate = text.trim()
        candidates.firstOrNull { it.equals(candidate, ignoreCase = true) }?.let { return it }
        if (candidate.none { it in '\u3400'..'\u9fff' }) return null
        // An ambiguous translated name must stay a candidate for the user to resolve.
        return candidates.filter { label(it) == candidate }.distinctBy { it.lowercase(Locale.ROOT) }.singleOrNull()
    }

    fun canonicalIngredient(text: String, preferred: Collection<String>): String? =
        ingredientAliases[text.trim()] ?: canonicalName(text, preferred) ?: canonicalName(text, snapshot.ingredientNames)

    private val ingredientAliases = mapOf(
        "西红柿" to "tomato", "番茄" to "tomato", "鸡蛋" to "egg", "土豆" to "potato",
        "马铃薯" to "potato", "蒜" to "garlic", "大蒜" to "garlic", "洋葱" to "onion",
        "牛肉" to "beef", "猪肉" to "pork", "鸡肉" to "chicken", "米饭" to "rice", "大米" to "rice",
        "青椒" to "green pepper", "虾" to "prawn", "豆腐" to "tofu",
    )

    internal fun sourceFingerprint() = snapshot.sourceSha256
    internal fun recipeIds() = snapshot.recipes.keys
    internal fun coversInstruction(recipeId: String, source: String): Boolean =
        snapshot.recipes[recipeId.removePrefix("themealdb-")]?.get(source)?.isNotBlank() == true
}
