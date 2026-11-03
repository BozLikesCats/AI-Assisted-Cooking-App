package com.group26.aicooking.data.demo

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipeSourceMetadata
import com.group26.aicooking.domain.model.SavedRecipe
import com.group26.aicooking.domain.repository.FavoriteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Isolated previews/tests never open the user's database. */
class InMemoryFavoriteRepository(private val nowEpochMillis: () -> Long = System::currentTimeMillis) : FavoriteRepository {
    private val rows = MutableStateFlow<List<SavedRecipe>>(emptyList())
    private val mutex = Mutex()
    override fun observeAll() = rows.map { it.toList() }
    override fun observeIsFavorite(recipeId: String) = rows.map { saved -> saved.any { it.recipe.id == recipeId } }
    override suspend fun getById(recipeId: String) = rows.value.find { it.recipe.id == recipeId }
    override suspend fun save(recipe: Recipe, source: RecipeSourceMetadata?) = restore(SavedRecipe(recipe, nowEpochMillis(), source))
    override suspend fun restore(savedRecipe: SavedRecipe): Boolean = mutex.withLock {
        val recipe = savedRecipe.recipe
        require(recipe.id.isNotBlank() && recipe.title.isNotBlank())
        require(!recipe.rawInstructions.isNullOrBlank() || recipe.steps.isNotEmpty())
        if (rows.value.any { it.recipe.id == recipe.id }) false else {
            rows.value = (rows.value + savedRecipe).sortedWith(compareByDescending<SavedRecipe> { it.savedAtEpochMillis }.thenBy { it.recipe.id })
            true
        }
    }
    override suspend fun remove(recipeId: String): Boolean = mutex.withLock {
        val remaining = rows.value.filterNot { it.recipe.id == recipeId }
        val changed = remaining.size != rows.value.size
        rows.value = remaining
        changed
    }
}
