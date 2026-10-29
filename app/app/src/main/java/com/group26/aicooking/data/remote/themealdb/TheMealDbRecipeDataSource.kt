package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipePreview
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
                VerifiedRecipeData.enrich(recipe.copy(id = "themealdb-${recipe.id}"))
            } }.filter { category == "All" || it.category == category }
        }
        return recipes.distinctBy { it.id }
    }

    override suspend fun getCategories(): List<String> = api.listCategoryNames().meals.orEmpty()
        .map { it.name.trim() }.filter { it.isNotEmpty() }.distinct().sorted()

    override suspend fun getRecipe(id: String): Recipe? {
        val mealId = id.removePrefix("themealdb-")
        val meals = api.getMealDetails(mealId).meals.orEmpty()
        if (meals.isEmpty()) return null
        val meal = requireNotNull(meals.firstOrNull { it.id.trim() == mealId }) { "Detail ID does not match the requested recipe." }
        return VerifiedRecipeData.enrich(meal.toRecipe().copy(id = id))
    }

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
