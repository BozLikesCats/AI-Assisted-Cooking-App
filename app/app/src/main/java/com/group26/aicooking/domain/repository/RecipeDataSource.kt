package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.Recipe

/** Replace the demo implementation with a repository backed by remote/local data later. */
interface RecipeDataSource {
    suspend fun getRecipes(): List<Recipe>
}
