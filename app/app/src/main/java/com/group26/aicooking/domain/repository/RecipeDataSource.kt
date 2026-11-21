package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipePreview

interface RecipeDataSource {
    /** An explicit dated catalogue, not a network-error fallback. */
    val catalogDescription: String? get() = null
    /** Prepare the shared on-device catalogue for subsequent queries. */
    suspend fun preloadCatalog() {}
    fun cachedRecipe(id: String): Recipe? = null
    suspend fun getRecipes(query: String = "", category: String = "All"): List<Recipe>
    suspend fun getCategories(): List<String> = emptyList()
    suspend fun getRecipe(id: String): Recipe? = getRecipes().find { it.id == id }

    suspend fun findByName(name: String): List<RecipePreview> =
        throw UnsupportedOperationException("Advanced recipe search is not available for this source.")

    suspend fun findByIngredient(ingredient: String): List<RecipePreview> =
        throw UnsupportedOperationException("Advanced recipe search is not available for this source.")

    suspend fun findByCategory(category: String): List<RecipePreview> =
        throw UnsupportedOperationException("Advanced recipe search is not available for this source.")

    suspend fun findByArea(area: String): List<RecipePreview> =
        throw UnsupportedOperationException("Advanced recipe search is not available for this source.")

    suspend fun listAreas(): List<String> =
        throw UnsupportedOperationException("Area listing is not available for this source.")
}
