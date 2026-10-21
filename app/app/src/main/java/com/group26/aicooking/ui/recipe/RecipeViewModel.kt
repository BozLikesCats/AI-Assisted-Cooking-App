package com.group26.aicooking.ui.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.repository.RecipeDataSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.group26.aicooking.ui.prototype.PrototypeFixtures

enum class ContentStatus { LOADING, READY, ERROR }

data class RecipeUiState(
    val recipes: List<Recipe> = emptyList(),
    val query: String = "",
    val category: String = "All",
    val status: ContentStatus = ContentStatus.LOADING,
) {
    val categories get() = listOf("All") + recipes.map { it.category }.distinct()
    val visibleRecipes get() = recipes.filter {
        (category == "All" || it.category == category) &&
            it.title.contains(query.trim(), ignoreCase = true)
    }
}

sealed interface RecipeEvent {
    data class Search(val value: String) : RecipeEvent
    data class SelectCategory(val value: String) : RecipeEvent
    data object Retry : RecipeEvent
    data object PreviewError : RecipeEvent
}

class RecipeViewModel(private val source: RecipeDataSource = DemoRecipeDataSource()) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeUiState())
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null
    private val sources = mutableMapOf<String, RecipeSourceInput>()

    fun source(key: String): RecipeSourceInput? = sources[key]
    fun sourceFor(recipe: Recipe): RecipeSourceInput? = sources.values.lastOrNull { it.recipe.id == recipe.id }
    fun registerSource(input: RecipeSourceInput) {
        require(input.version.isNotBlank() && input.rawText.isNotBlank())
        val existing = sources[input.key]
        require(existing == null || existing == input) { "Changed source content requires a new source version." }
        val frozen = input.copy(recipe = input.recipe.copy(ingredients = input.recipe.ingredients.map { it.copy() }, steps = input.recipe.steps.map { it.copy() }))
        sources[input.key] = frozen
        mutableState.update { current -> current.copy(recipes = current.recipes.filterNot { it.id == input.recipe.id } + frozen.recipe) }
    }

    init { load() }

    fun onEvent(event: RecipeEvent) {
        when (event) {
            is RecipeEvent.Search -> mutableState.update { it.copy(query = event.value) }
            is RecipeEvent.SelectCategory -> mutableState.update { it.copy(category = event.value) }
            RecipeEvent.Retry -> load()
            RecipeEvent.PreviewError -> {
                loadJob?.cancel()
                mutableState.update { it.copy(status = ContentStatus.ERROR) }
            }
        }
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            mutableState.update { it.copy(status = ContentStatus.LOADING) }
            try {
                delay(250) // Makes the prototype loading state reviewable; not network latency.
                val recipes = source.getRecipes()
                recipes.forEach { recipe ->
                    if (sourceFor(recipe) == null) registerSource(RecipeSourceInput.sample(PrototypeFixtures.recipe(recipe)))
                }
                mutableState.update { it.copy(status = ContentStatus.READY) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(status = ContentStatus.ERROR) }
            }
        }
    }
}
