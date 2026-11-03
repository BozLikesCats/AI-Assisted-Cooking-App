package com.group26.aicooking.data.local

import com.group26.aicooking.data.local.dao.FavoriteDao
import com.group26.aicooking.data.local.entity.FavoriteEntity
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipeSourceMetadata
import com.group26.aicooking.domain.model.SavedRecipe
import com.group26.aicooking.domain.repository.FavoriteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class RoomFavoriteRepository(
    private val dao: FavoriteDao,
    private val nowEpochMillis: () -> Long = System::currentTimeMillis,
) : FavoriteRepository {
    override fun observeAll(): Flow<List<SavedRecipe>> = dao.observeAll().map { rows ->
        rows.map { it.toSavedRecipe() }
    }.flowOn(Dispatchers.IO)

    override fun observeIsFavorite(recipeId: String): Flow<Boolean> =
        dao.observeByRecipeId(recipeId.validId()).map { it != null }

    override suspend fun getById(recipeId: String): SavedRecipe? = withContext(Dispatchers.IO) {
        dao.getByRecipeId(recipeId.validId())?.toSavedRecipe()
    }

    override suspend fun save(recipe: Recipe, source: RecipeSourceMetadata?): Boolean =
        restore(SavedRecipe(recipe, nowEpochMillis(), source))

    override suspend fun restore(savedRecipe: SavedRecipe): Boolean = withContext(Dispatchers.IO) {
        val recipe = savedRecipe.recipe
        val id = recipe.id.validId()
        val title = recipe.title.trim().also { require(it.isNotEmpty()) }
        require(!recipe.rawInstructions.isNullOrBlank() || recipe.steps.isNotEmpty()) {
            "Load full recipe details before saving."
        }
        savedRecipe.source?.let { require(it.kind.isNotBlank() && it.version.isNotBlank() && it.rawText.isNotBlank()) }
        val snapshot = recipe.copy(id = id, title = title)
        dao.insert(FavoriteEntity(id, title, snapshot.imageUrl,
            snapshot.category, snapshot.cuisine, savedRecipe.savedAtEpochMillis,
            RecipeSnapshotCodec.encode(snapshot, savedRecipe.source))) != -1L
    }

    override suspend fun remove(recipeId: String): Boolean =
        dao.deleteByRecipeId(recipeId.validId()) > 0

    private fun FavoriteEntity.toSavedRecipe() =
        RecipeSnapshotCodec.decodeSaved(recipeSnapshotJson, savedAtEpochMillis).also { require(it.recipe.id == recipeId) }

    private fun String.validId(): String = trim().also { require(it.isNotEmpty()) }
}
