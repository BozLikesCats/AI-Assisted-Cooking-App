package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipeSourceMetadata
import com.group26.aicooking.domain.model.SavedRecipe
import kotlinx.coroutines.flow.Flow

interface FavoriteRepository {
    fun observeAll(): Flow<List<SavedRecipe>>
    fun observeIsFavorite(recipeId: String): Flow<Boolean>
    suspend fun getById(recipeId: String): SavedRecipe?
    suspend fun save(recipe: Recipe, source: RecipeSourceMetadata? = null): Boolean
    /** Reinsert without changing the original timestamp or replacing a newer favorite. */
    suspend fun restore(savedRecipe: SavedRecipe): Boolean
    suspend fun remove(recipeId: String): Boolean
}
