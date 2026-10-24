package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.repository.RecipeSearchDataSource

class TheMealDbRecipeSearchDataSource(
    private val api: TheMealDbApi = TheMealDbServiceFactory.create(),
) : RecipeSearchDataSource {
    private val details = TheMealDbRecipeDataSource(api)

    override suspend fun findByName(name: String): List<RecipePreview> {
        val query = name.trim()
        require(query.isNotEmpty()) { "Recipe name must not be blank." }
        return api.searchMealsByName(query).meals.orEmpty().map { it.toPreview() }
            .distinctBy(RecipePreview::id)
    }

    override suspend fun findByIngredient(ingredient: String): List<RecipePreview> {
        val name = ingredient.trim().replace(Regex("\\s+"), "_")
        require(name.isNotEmpty()) { "Ingredient name must not be blank." }
        return api.filterByMainIngredient(name).meals.orEmpty().map { it.toPreview() }
            .distinctBy(RecipePreview::id)
    }

    override suspend fun findByCategory(category: String): List<RecipePreview> {
        val name = category.trim()
        require(name.isNotEmpty()) { "Category must not be blank." }
        return api.filterByCategory(name).meals.orEmpty().map { it.toPreview(category = name) }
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

    private fun MealDetailDto.toPreview(): RecipePreview {
        require(id.isNotBlank() && name.isNotBlank()) {
            "TheMealDB recipe ID and name must not be blank."
        }
        return RecipePreview(
            id = "themealdb-${id.trim()}",
            title = name.trim(),
            imageUrl = imageUrl,
            category = category?.trim(),
            cuisine = cuisine?.trim(),
        )
    }

    private fun MealPreviewDto.toPreview(area: String? = null, category: String? = null): RecipePreview {
        require(id.isNotBlank() && name.isNotBlank()) {
            "TheMealDB recipe ID and name must not be blank."
        }
        return RecipePreview(
            id = "themealdb-${id.trim()}",
            title = name.trim(),
            imageUrl = imageUrl,
            category = this.category?.trim()?.takeIf(String::isNotEmpty) ?: category,
            cuisine = cuisine?.trim()?.takeIf(String::isNotEmpty) ?: area,
        )
    }
}
