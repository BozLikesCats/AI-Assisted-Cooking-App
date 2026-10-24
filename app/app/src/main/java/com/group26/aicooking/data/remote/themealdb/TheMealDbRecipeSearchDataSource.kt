package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.repository.RecipeSearchDataSource

class TheMealDbRecipeSearchDataSource(
    private val api: TheMealDbApi = TheMealDbServiceFactory.create(),
) : RecipeSearchDataSource {
    override suspend fun findByIngredient(ingredient: String): List<RecipePreview> =
        api.filterByMainIngredient(ingredient.replace(' ', '_')).meals.orEmpty()
            .map { meal ->
                require(meal.id.isNotBlank() && meal.name.isNotBlank()) {
                    "TheMealDB recipe ID and name must not be blank."
                }
                RecipePreview(
                    id = "themealdb-${meal.id.trim()}",
                    title = meal.name.trim(),
                    imageUrl = meal.imageUrl,
                    category = meal.category?.trim(),
                    cuisine = meal.cuisine?.trim(),
                )
            }
            .distinctBy(RecipePreview::id)
}
