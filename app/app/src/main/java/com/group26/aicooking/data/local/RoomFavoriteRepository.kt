package com.group26.aicooking.data.local

import com.group26.aicooking.data.local.dao.FavoriteDao
import com.group26.aicooking.data.local.entity.FavoriteEntity
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.SavedRecipe
import com.group26.aicooking.domain.repository.FavoriteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomFavoriteRepository(
    private val dao: FavoriteDao,
    private val nowEpochMillis: () -> Long = System::currentTimeMillis,
) : FavoriteRepository {
    override fun observeAll(): Flow<List<SavedRecipe>> = dao.observeAll().map { rows ->
        rows.map { it.toSavedRecipe() }
    }

    override fun observeIsFavorite(recipeId: String): Flow<Boolean> =
        dao.observeByRecipeId(recipeId.validId()).map { it != null }

    override suspend fun getById(recipeId: String): SavedRecipe? =
        dao.getByRecipeId(recipeId.validId())?.toSavedRecipe()

    override suspend fun save(recipe: Recipe): Boolean {
        val id = recipe.id.validId()
        val title = recipe.title.trim().also { require(it.isNotEmpty()) }
        require(!recipe.rawInstructions.isNullOrBlank() || recipe.steps.isNotEmpty()) {
            "Load full recipe details before saving."
        }
        val snapshot = recipe.copy(id = id, title = title)
        return dao.insert(FavoriteEntity(id, title, snapshot.imageUrl,
            snapshot.category, snapshot.cuisine, nowEpochMillis(),
            RecipeSnapshotCodec.encode(snapshot))) != -1L
    }

    override suspend fun remove(recipeId: String): Boolean =
        dao.deleteByRecipeId(recipeId.validId()) > 0

    private fun FavoriteEntity.toSavedRecipe() = SavedRecipe(
        RecipeSnapshotCodec.decode(recipeSnapshotJson).also { require(it.id == recipeId) },
        savedAtEpochMillis,
    )

    private fun String.validId(): String = trim().also { require(it.isNotEmpty()) }
}
