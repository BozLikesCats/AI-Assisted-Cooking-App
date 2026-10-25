package com.group26.aicooking.ui.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.repository.RecipeDataSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.group26.aicooking.ui.prototype.PrototypeFixtures

enum class ContentStatus { LOADING, READY, ERROR }

data class RecipeUiState(
    val recipes: List<Recipe> = emptyList(),
    val query: String = "",
    val category: String = "All",
    val status: ContentStatus = ContentStatus.LOADING,
    val availableCategories: List<String> = emptyList(),
    val loadedRecipes: List<Recipe> = emptyList(),
) {
    val categories get() = (listOf("All") + availableCategories + recipes.map { it.category })
        .filter { it.isNotBlank() }.distinct()
    val visibleRecipes get() = recipes.filter {
        (category == "All" || it.category == category) &&
            it.title.contains(query.trim(), ignoreCase = true)
    }
}

data class RecipeDetailUiState(val recipeId: String? = null, val source: RecipeSourceInput? = null,
    val status: ContentStatus = ContentStatus.LOADING)

sealed interface RecipeEvent {
    data class Search(val value: String) : RecipeEvent
    data class SelectCategory(val value: String) : RecipeEvent
    data object Retry : RecipeEvent
    data object ClearFilters : RecipeEvent
    data object PreviewError : RecipeEvent
}

class RecipeViewModel(private val source: RecipeDataSource) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeUiState())
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null
    private var detailJob: Job? = null
    private val mutableDetail = MutableStateFlow(RecipeDetailUiState())
    val detail = mutableDetail.asStateFlow()
    private val sources = mutableMapOf<String, RecipeSourceInput>()

    fun source(key: String): RecipeSourceInput? = sources[key]
    fun sourceFor(recipe: Recipe): RecipeSourceInput? = sources.values.lastOrNull { it.recipe.id == recipe.id }
    fun sourceForVersion(recipeId: String, version: String): RecipeSourceInput? =
        sources.values.lastOrNull { it.recipe.id == recipeId && it.version == version }
    fun registerSource(input: RecipeSourceInput) {
        val frozen = rememberSource(input)
        mutableState.update { current -> current.copy(recipes = current.recipes.filterNot { it.id == input.recipe.id } + frozen.recipe,
            loadedRecipes = knownRecipes()) }
    }

    private fun knownRecipes() = sources.values.toList().asReversed().distinctBy { it.recipe.id }
        .map { it.recipe }.asReversed()

    private fun rememberSource(input: RecipeSourceInput): RecipeSourceInput {
        require(input.version.isNotBlank() && input.rawText.isNotBlank())
        val existing = sources[input.key]
        require(existing == null || existing == input) { "Changed source content requires a new source version." }
        val frozen = input.copy(recipe = input.recipe.copy(ingredients = input.recipe.ingredients.map { it.copy() }, steps = input.recipe.steps.map { it.copy() }))
        sources.remove(input.key)
        sources[input.key] = frozen
        return frozen
    }

    private fun snapshot(recipe: Recipe): RecipeSourceInput? = when {
        !recipe.rawInstructions.isNullOrBlank() -> RecipeSourceInput.fromRecipe(recipe)
        recipe.id.startsWith("demo-") -> RecipeSourceInput.sample(PrototypeFixtures.recipe(recipe))
        else -> null // A category preview has no original instructions yet.
    }

    init { load() }

    fun onEvent(event: RecipeEvent) {
        when (event) {
            is RecipeEvent.Search -> {
                mutableState.update { it.copy(query = event.value) }
                load(debounce = true)
            }
            is RecipeEvent.SelectCategory -> {
                mutableState.update { it.copy(category = event.value) }
                load()
            }
            RecipeEvent.Retry -> load()
            RecipeEvent.ClearFilters -> {
                mutableState.update { it.copy(query = "", category = "All") }
                load()
            }
            RecipeEvent.PreviewError -> {
                loadJob?.cancel()
                mutableState.update { it.copy(status = ContentStatus.ERROR) }
            }
        }
    }

    private fun load(debounce: Boolean = false) {
        loadJob?.cancel()
        val query = state.value.query.trim()
        val category = state.value.category
        mutableState.update { it.copy(status = ContentStatus.LOADING) }
        loadJob = viewModelScope.launch {
            try {
                if (debounce) delay(300)
                val recipes = source.getRecipes(query, category)
                currentCoroutineContext().ensureActive()
                recipes.mapNotNull(::snapshot).forEach(::rememberSource)
                mutableState.update { it.copy(recipes = recipes, loadedRecipes = knownRecipes(), status = ContentStatus.READY) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(status = ContentStatus.ERROR) }
            }
            if (state.value.availableCategories.isEmpty()) {
                try {
                    val categories = source.getCategories()
                    currentCoroutineContext().ensureActive()
                    mutableState.update { it.copy(availableCategories = categories) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // The current results still provide usable categories; retry on the next load.
                }
            }
        }
    }

    fun loadDetail(recipeId: String, retry: Boolean = false) {
        if (!retry && detail.value.recipeId == recipeId && detail.value.status == ContentStatus.READY) return
        detailJob?.cancel()
        val cached = sources.values.lastOrNull { it.recipe.id == recipeId }
        if (cached != null && !retry) {
            mutableDetail.value = RecipeDetailUiState(recipeId, cached, ContentStatus.READY)
            return
        }
        mutableDetail.value = RecipeDetailUiState(recipeId)
        detailJob = viewModelScope.launch {
            try {
                val recipe = requireNotNull(source.getRecipe(recipeId))
                require(recipe.id == recipeId)
                currentCoroutineContext().ensureActive()
                val input = rememberSource(requireNotNull(snapshot(recipe)))
                mutableState.update { it.copy(loadedRecipes = knownRecipes()) }
                mutableDetail.value = RecipeDetailUiState(recipeId, input, ContentStatus.READY)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableDetail.value = RecipeDetailUiState(recipeId, status = ContentStatus.ERROR)
            }
        }
    }
}
