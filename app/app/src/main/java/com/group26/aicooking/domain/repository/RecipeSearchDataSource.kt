package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.RecipePreview

interface RecipeSearchDataSource {
    suspend fun findByIngredient(ingredient: String): List<RecipePreview>
}
