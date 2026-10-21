package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.repository.RecipeDataSource

/** Online results only. Category results are previews; fetch full details when opened. */
class TheMealDbRecipeDataSource(private val api: TheMealDbApi = TheMealDbServiceFactory.create()) : RecipeDataSource {
    override suspend fun getRecipes(query: String, category: String): List<Recipe> {
        val name = query.trim()
        val recipes = if (name.isEmpty() && category != "All") {
            api.filterByCategory(category).meals.orEmpty().map { meal ->
                require(meal.id.isNotBlank() && meal.name.isNotBlank())
                Recipe(id = "themealdb-${meal.id.trim()}", title = meal.name.trim(),
                    category = category, cuisine = meal.cuisine.orEmpty(), imageUrl = meal.imageUrl)
            }
        } else {
            api.searchMealsByName(name).meals.orEmpty().map { it.toRecipe().let { recipe ->
                recipe.copy(id = "themealdb-${recipe.id}")
            } }.filter { category == "All" || it.category == category }
        }
        return recipes.distinctBy { it.id }
    }

    override suspend fun getCategories(): List<String> = api.listCategoryNames().meals.orEmpty()
        .map { it.name.trim() }.filter { it.isNotEmpty() }.distinct().sorted()

    override suspend fun getRecipe(id: String): Recipe? {
        val mealId = id.removePrefix("themealdb-")
        return api.getMealDetails(mealId).meals.orEmpty().firstOrNull { it.id.trim() == mealId }
            ?.toRecipe()?.copy(id = id)
    }
}
