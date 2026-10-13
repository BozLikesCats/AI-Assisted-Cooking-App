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
                mutableState.update { it.copy(recipes = recipes, status = ContentStatus.READY) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(status = ContentStatus.ERROR) }
            }
        }
    }
}
