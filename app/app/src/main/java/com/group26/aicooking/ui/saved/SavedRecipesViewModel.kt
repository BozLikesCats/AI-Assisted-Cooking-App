package com.group26.aicooking.ui.saved

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.data.local.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class SavedRecipeItem(val record: SavedRecipeRecord, val snapshot: SavedRecipeSnapshot?)
data class SavedRecipesState(
    val recipes: List<SavedRecipeItem> = emptyList(),
    val loading: Boolean = false,
    val loadFailed: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
)

class SavedRecipesViewModel(private val storage: LocalDataDao?) : ViewModel() {
    private val mutable = MutableStateFlow(SavedRecipesState(loading = storage != null))
    val state = mutable.asStateFlow()
    private var observation: Job? = null
    val persistent = storage != null

    init { reload() }

    fun reload() {
        if (storage == null) return
        observation?.cancel()
        mutable.update { it.copy(loading = true, loadFailed = false) }
        observation = viewModelScope.launch {
            storage.savedRecipes().map { records ->
                records.map { record -> SavedRecipeItem(record, runCatching {
                    LocalSnapshots.decode(record.snapshot).also { require(it.source.recipe.id == record.recipeId) }
                }.getOrNull()) }
            }.flowOn(Dispatchers.IO).catch { error ->
                if (error is CancellationException) throw error
                mutable.update { it.copy(loading = false, loadFailed = true, message = "Could not load saved recipes. Try again.") }
            }.collect { recipes -> mutable.update { it.copy(recipes = recipes, loading = false, loadFailed = false) } }
        }
    }

    fun save(snapshot: SavedRecipeSnapshot) = write("Recipe saved on this device.") {
        val record = withContext(Dispatchers.IO) { SavedRecipeRecord(snapshot.source.recipe.id,
            snapshot.source.recipe.title, LocalSnapshots.encode(snapshot), System.currentTimeMillis()) }
        checkNotNull(storage).saveRecipe(record)
    }

    fun remove(id: String) = write("Saved copy removed. Your current cooking session is unchanged.") {
        checkNotNull(storage).removeRecipe(id)
    }

    private fun write(message: String, action: suspend () -> Unit) {
        if (storage == null || state.value.loading || state.value.loadFailed || state.value.busy) return
        mutable.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try { action(); mutable.update { it.copy(busy = false, message = message) } }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) { mutable.update { it.copy(busy = false, message = "Changes could not be saved. Your previous saved copy is kept; try again.") } }
        }
    }
}
