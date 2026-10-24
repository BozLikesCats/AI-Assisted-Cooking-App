package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipePreview

interface RecipeSearchDataSource {
    suspend fun findByName(name: String): List<RecipePreview>
    suspend fun findByIngredient(ingredient: String): List<RecipePreview>
    suspend fun findByCategory(category: String): List<RecipePreview>
    suspend fun findByArea(area: String): List<RecipePreview>
    suspend fun listAreas(): List<String>
    suspend fun getRecipe(id: String): Recipe?
}
