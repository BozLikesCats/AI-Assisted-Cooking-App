package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.Recipe

interface RecipeDataSource {
    suspend fun getRecipes(query: String = "", category: String = "All"): List<Recipe>
    suspend fun getCategories(): List<String> = emptyList()
    suspend fun getRecipe(id: String): Recipe? = getRecipes().find { it.id == id }
}
