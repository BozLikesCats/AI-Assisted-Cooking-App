package com.group26.aicooking.ui.saved

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipeSourceMetadata
import com.group26.aicooking.domain.model.SavedRecipe
import com.group26.aicooking.domain.repository.FavoriteRepository
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.recipe.RecipeDetailUiState
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FavoriteMessage(val id: Long, val text: String, val actionLabel: String? = null)
data class FavoritesUiState(
    val recipes: List<SavedRecipe> = emptyList(),
    val status: ContentStatus = ContentStatus.LOADING,
    val busyIds: Set<String> = emptySet(),
    val message: FavoriteMessage? = null,
    val query: String = "",
) {
    val visible get() = recipes.filter {
        com.group26.aicooking.data.remote.themealdb.CatalogTranslations.matchesTitle(it.recipe.id, it.recipe.title, query.trim())
    }
    fun isFavorite(id: String) = recipes.any { it.recipe.id == id }
    fun canChange(id: String) = status == ContentStatus.READY && id !in busyIds
}

class FavoritesViewModel(private val repository: FavoriteRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(FavoritesUiState())
    val state = mutableState.asStateFlow()
    private val mutableDetail = MutableStateFlow(RecipeDetailUiState())
    val detail = mutableDetail.asStateFlow()
    private var listJob: Job? = null
    private var detailJob: Job? = null
    private var detailEntry: String? = null
    private val sources = mutableMapOf<String, RecipeSourceInput>()
    private var messageId = 0L
    private var messageAction: Action? = null

    private sealed interface Action {
        val id: String
        data class Save(override val id: String, val load: suspend () -> Pair<Recipe, RecipeSourceMetadata?>) : Action
        data class Remove(override val id: String) : Action
        data class Restore(val saved: SavedRecipe) : Action { override val id = saved.recipe.id }
    }

    init { retryLoad() }

    fun search(text: String) { mutableState.update { it.copy(query = text) } }

    fun retryLoad() {
        listJob?.cancel()
        mutableState.update { it.copy(status = ContentStatus.LOADING) }
        listJob = viewModelScope.launch {
            try {
                repository.observeAll().collect { recipes ->
                    mutableState.update { it.copy(recipes = recipes, status = ContentStatus.READY) }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutableState.update { it.copy(status = ContentStatus.ERROR) } }
        }
    }

    fun toggle(recipe: Recipe, source: RecipeSourceMetadata?) {
        perform(if (state.value.isFavorite(recipe.id)) Action.Remove(recipe.id) else Action.Save(recipe.id) { recipe to source })
    }

    /** Loading a complete snapshot shares the same busy state and retry path as the write. */
    fun toggle(id: String, loadSource: suspend () -> RecipeSourceInput) {
        perform(if (state.value.isFavorite(id)) Action.Remove(id) else Action.Save(id) {
            val input = loadSource()
            input.recipe to input.metadata()
        })
    }

    fun remove(id: String) = perform(Action.Remove(id))

    private fun perform(action: Action) {
        if (!state.value.canChange(action.id)) return
        mutableState.update { it.copy(busyIds = it.busyIds + action.id) }
        viewModelScope.launch {
            try {
                when (action) {
                    is Action.Save -> {
                        val (recipe, source) = action.load()
                        require(recipe.id == action.id)
                        currentCoroutineContext().ensureActive()
                        repository.save(recipe, source)
                        message("Saved recipe")
                    }
                    is Action.Remove -> {
                        val saved = repository.getById(action.id)
                        if (saved != null && repository.remove(action.id))
                            message("Removed from saved recipes", "Undo", Action.Restore(saved))
                    }
                    is Action.Restore -> {
                        repository.restore(action.saved)
                        message("Recipe is saved")
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                message(when (action) {
                    is Action.Remove -> "Could not remove recipe"
                    else -> "Could not save recipe"
                }, "Retry", action)
            } finally {
                mutableState.update { it.copy(busyIds = it.busyIds - action.id) }
            }
        }
    }

    private fun message(text: String, label: String? = null, action: Action? = null) {
        messageAction = action
        mutableState.update { it.copy(message = FavoriteMessage(++messageId, text, label)) }
    }

    fun dismissMessage(id: Long) {
        if (state.value.message?.id == id) {
            messageAction = null
            mutableState.update { it.copy(message = null) }
        }
    }

    fun actOnMessage(id: Long) {
        if (state.value.message?.id != id) return
        val action = messageAction ?: return
        if (!state.value.canChange(action.id)) return
        dismissMessage(id)
        perform(action)
    }

    fun source(key: String) = sources[key]

    fun loadDetail(recipeId: String, entry: String, retry: Boolean = false) {
        // Rotation/return from Review keeps the opened snapshot even if it was removed.
        if (!retry && detailEntry == entry && detail.value.recipeId == recipeId && detail.value.status == ContentStatus.READY) return
        detailJob?.cancel()
        detailEntry = entry
        mutableDetail.value = RecipeDetailUiState(recipeId, visitId = entry)
        detailJob = viewModelScope.launch {
            try {
                val saved = repository.getById(recipeId)
                currentCoroutineContext().ensureActive()
                if (saved == null) {
                    mutableDetail.value = RecipeDetailUiState(recipeId, status = ContentStatus.ERROR,
                        errorMessage = "This recipe is no longer saved")
                } else {
                    val input = RecipeSourceInput.fromSaved(saved)
                    sources[input.key] = input
                    mutableDetail.value = RecipeDetailUiState(recipeId, input, ContentStatus.READY, visitId = entry)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableDetail.value = RecipeDetailUiState(recipeId, status = ContentStatus.ERROR,
                    errorMessage = "Saved recipe could not be opened")
            }
        }
    }
}
