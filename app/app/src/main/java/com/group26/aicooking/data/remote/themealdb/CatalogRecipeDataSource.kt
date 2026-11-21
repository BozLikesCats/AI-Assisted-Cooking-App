package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.usecase.IngredientNameMatcher
import com.group26.aicooking.domain.usecase.matchesCuisine
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A dated, complete API snapshot. Deliberately usable offline; never an implicit failure fallback. */
class CatalogRecipeDataSource internal constructor(private val usePreparedSupport: Boolean) : RecipeDataSource {
    constructor() : this(true)

    private val json = Json { ignoreUnknownKeys = true }
    override val catalogDescription = "Catalogue: 793 recipes · Retrieved 30 Oct 2026. Time, flavor and difficulty estimates are labelled."
    private val byId by lazy {
        val text = checkNotNull(javaClass.getResourceAsStream("/themealdb/catalog.json"))
            .bufferedReader().use { it.readText() }
        val snapshot = json.decodeFromString<CatalogSnapshot>(text)
        val support = if (usePreparedSupport) readPreparedSupport(text) else emptyMap()
        snapshot.entries.map { entry ->
            val original = entry.meal.toRecipe().let { it.copy(id = "themealdb-${it.id}") }
            require(entry.cuisine in PreferenceOptions.cuisines)
            val prepared = support[original.id]
            val enriched = if (prepared != null) original.copy(minutes = prepared.minutes, support = prepared.support)
                else CatalogRecipeEnrichment.enrich(original, snapshot.retrievedAt.take(10))
            enriched.copy(cuisine = entry.cuisine)
        }.associateBy { it.id }.also { require(it.size == snapshot.entries.size) }
    }

    private fun readPreparedSupport(catalog: String): Map<String, PreparedRecipeSupport> =
        javaClass.getResourceAsStream("/themealdb/catalog-support.json")
            ?.bufferedReader()?.use { json.decodeFromString<PreparedCatalogSupport>(it.readText()) }
            ?.takeIf { it.sourceSha256 == catalogFingerprint(catalog) && it.supplementVersion == VerifiedRecipeData.VERSION }
            ?.recipes.orEmpty()

    override suspend fun preloadCatalog() {
        withContext(Dispatchers.Default) { byId }
    }

    override fun cachedRecipe(id: String): Recipe? = byId[id]
    override suspend fun getRecipe(id: String): Recipe? = withContext(Dispatchers.Default) { byId[id] }
    override suspend fun getRecipes(query: String, category: String): List<Recipe> = withContext(Dispatchers.Default) {
        byId.values.filter { CatalogTranslations.matchesTitle(it.id, it.title, query.trim()) && (category == "All" || it.category == category) }
    }
    override suspend fun getCategories(): List<String> = getRecipes().map { it.category }.distinct().sorted()
    override suspend fun findByName(name: String): List<RecipePreview> = getRecipes(name).map(::preview)
    override suspend fun findByCategory(category: String): List<RecipePreview> = getRecipes(category = category).map(::preview)
    override suspend fun findByIngredient(ingredient: String): List<RecipePreview> = getRecipes().filter { recipe ->
        recipe.ingredients.any { IngredientNameMatcher.matches(it.name, ingredient) }
    }.map(::preview)
    override suspend fun findByArea(area: String): List<RecipePreview> = getRecipes().filter { recipe ->
        recipe.matchesCuisine(area)
    }.map(::preview)
    override suspend fun listAreas(): List<String> = (getRecipes().map { it.cuisine } + "Mediterranean").distinct().sorted()

    private fun preview(recipe: Recipe) = RecipePreview(recipe.id, recipe.title, recipe.imageUrl,
        recipe.category, recipe.cuisine, recipe.minutes, recipe.support)
}

internal fun catalogFingerprint(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.replace("\r\n", "\n").toByteArray())
        .joinToString("") { "%02x".format(it) }

@Serializable
internal data class PreparedCatalogSupport(
    val sourceSha256: String,
    val supplementVersion: String,
    val recipes: Map<String, PreparedRecipeSupport>,
)

@Serializable
internal data class PreparedRecipeSupport(val minutes: Int?, val support: RecipeSupport)

@Serializable
private data class CatalogSnapshot(val retrievedAt: String, val entries: List<CatalogEntry>)
@Serializable
private data class CatalogEntry(val cuisine: String, val meal: MealDetailDto)
