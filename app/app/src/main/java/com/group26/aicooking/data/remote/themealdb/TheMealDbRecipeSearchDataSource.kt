package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.repository.RecipeSearchDataSource

class TheMealDbRecipeSearchDataSource(
    private val api: TheMealDbApi = TheMealDbServiceFactory.create(),
) : RecipeSearchDataSource {
    private val details = TheMealDbRecipeDataSource(api)

    override suspend fun findByIngredient(ingredient: String): List<RecipePreview> {
        val name = ingredient.trim().replace(Regex("\\s+"), "_")
        require(name.isNotEmpty()) { "Ingredient name must not be blank." }
        return api.filterByMainIngredient(name).meals.orEmpty().map { it.toPreview() }
            .distinctBy(RecipePreview::id)
    }

    override suspend fun findByArea(area: String): List<RecipePreview> {
        val name = area.trim()
        require(name.isNotEmpty()) { "Area must not be blank." }
        return api.filterByArea(name).meals.orEmpty().map { it.toPreview(area = name) }
            .distinctBy(RecipePreview::id)
    }

    override suspend fun listAreas(): List<String> = api.listAreas().meals.orEmpty()
        .map { it.name.trim() }.filter(String::isNotEmpty).distinct().sorted()

    override suspend fun getRecipe(id: String): Recipe? = details.getRecipe(id)

    private fun MealPreviewDto.toPreview(area: String? = null): RecipePreview {
        require(id.isNotBlank() && name.isNotBlank()) {
            "TheMealDB recipe ID and name must not be blank."
        }
        return RecipePreview(
            id = "themealdb-${id.trim()}",
            title = name.trim(),
            imageUrl = imageUrl,
            category = category?.trim(),
            cuisine = cuisine?.trim()?.takeIf(String::isNotEmpty) ?: area,
        )
    }
}
