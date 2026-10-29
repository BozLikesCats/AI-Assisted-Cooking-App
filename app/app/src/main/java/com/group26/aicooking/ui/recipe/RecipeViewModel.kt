package com.group26.aicooking.ui.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.model.RecipeQuery
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.usecase.SearchRecipes
import java.util.Locale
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
    val savedPreferences: UserPreferences = UserPreferences(),
    val appliedCuisines: List<String> = emptyList(),
    val unsupportedCuisines: List<String> = emptyList(),
    val totalCandidateCount: Int = 0,
    val errorMessage: String? = null,
) {
    val hasCuisineSelection get() = savedPreferences.cuisines.isNotEmpty()
    val unappliedPreferences get() = buildList {
        if (savedPreferences.time != PreferenceOptions.ANY_TIME) add("Time: ${savedPreferences.time}")
        if (savedPreferences.flavors.isNotEmpty()) add("Flavors: ${savedPreferences.flavors.sorted().joinToString()}")
        if (savedPreferences.diets.isNotEmpty()) add("Dietary choices: ${savedPreferences.diets.sorted().joinToString()}")
        savedPreferences.defaultCategory?.takeIf(String::isNotBlank)?.let { add("Saved category: $it") }
        savedPreferences.defaultArea?.takeIf(String::isNotBlank)?.let { add("Saved region: $it") }
        if (savedPreferences.requiredIngredients.isNotEmpty()) add("Required ingredients: ${savedPreferences.requiredIngredients.joinToString()}")
        if (savedPreferences.excludedIngredients.isNotEmpty()) add("Excluded ingredients: ${savedPreferences.excludedIngredients.joinToString()}")
        if (savedPreferences.specialRequirements.isNotEmpty()) add("Other dietary choices: " +
            savedPreferences.specialRequirements.sortedBy { it.name }.joinToString { it.name.lowercase(Locale.ROOT).replace('_', ' ') })
    }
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
    private var supportedAreas: List<String>? = null
    private var categoriesLoaded = false
    private var browseVisible = false
    private var refreshPending = false

    private data class SearchKey(val name: String, val category: String, val cuisines: Set<String>)
    private fun searchKey() = state.value.let { SearchKey(it.query.trim(), it.category, it.savedPreferences.cuisines.toSet()) }
    private suspend fun ensureCurrent(key: SearchKey) {
        currentCoroutineContext().ensureActive()
        if (key != searchKey()) throw CancellationException("Search conditions changed")
    }

    fun onPreferencesSaved(preferences: UserPreferences) {
        val changed = preferences.cuisines != state.value.savedPreferences.cuisines
        mutableState.update { it.copy(savedPreferences = preferences) }
        if (changed) {
            loadJob?.cancel()
            refreshPending = true
            mutableState.update { it.copy(status = ContentStatus.LOADING, appliedCuisines = emptyList(),
                unsupportedCuisines = emptyList(), errorMessage = null) }
            if (browseVisible) load()
        }
    }

    fun onBrowseVisible(preferences: UserPreferences) {
        browseVisible = true
        onPreferencesSaved(preferences)
        if (refreshPending) load()
    }

    fun onBrowseHidden() { browseVisible = false }

    fun source(key: String): RecipeSourceInput? = sources[key]
    fun sourceFor(recipe: Recipe): RecipeSourceInput? = sources.values.lastOrNull { it.recipe.id == recipe.id }
    fun registerSource(input: RecipeSourceInput) {
        val frozen = rememberSource(input)
        mutableState.update { current -> current.copy(recipes = if (current.hasCuisineSelection) current.recipes
            else current.recipes.filterNot { it.id == input.recipe.id } + frozen.recipe,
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
            RecipeEvent.Retry -> if (loadJob?.isActive != true) {
                supportedAreas = null
                load()
            }
            RecipeEvent.ClearFilters -> {
                mutableState.update { it.copy(query = "", category = "All") }
                load()
            }
            RecipeEvent.PreviewError -> {
                loadJob?.cancel()
                refreshPending = false
                mutableState.update { it.copy(status = ContentStatus.ERROR) }
            }
        }
    }

    private fun load(debounce: Boolean = false) {
        loadJob?.cancel()
        refreshPending = false
        val key = searchKey()
        mutableState.update { it.copy(status = ContentStatus.LOADING, appliedCuisines = emptyList(),
            unsupportedCuisines = emptyList(), errorMessage = null) }
        loadJob = viewModelScope.launch {
            var failureMessage = "Recipes could not be loaded. Check your connection and try again."
            try {
                if (debounce) delay(300)
                ensureCurrent(key)
                if (key.cuisines.isEmpty()) {
                    val recipes = source.getRecipes(key.name, key.category)
                    ensureCurrent(key)
                    recipes.mapNotNull(::snapshot).forEach(::rememberSource)
                    mutableState.update { it.copy(recipes = recipes, totalCandidateCount = recipes.size,
                        loadedRecipes = knownRecipes(), status = ContentStatus.READY) }
                } else {
                    failureMessage = "Cuisine list could not be loaded. Try again."
                    val areas = supportedAreas ?: source.listAreas().map(String::trim).filter(String::isNotEmpty)
                        .sorted().distinctBy { it.lowercase(Locale.ROOT) }.also {
                            ensureCurrent(key)
                            check(it.isNotEmpty()) { "Empty area list" }
                            supportedAreas = it
                        }
                    val matched = key.cuisines.sorted().associateWith { selected ->
                        if (PreferenceOptions.cuisines.none { it.equals(selected.trim(), ignoreCase = true) }) null
                        else areas.firstOrNull { it.equals(selected.trim(), ignoreCase = true) }
                    }
                    val applied = matched.values.filterNotNull().distinct().sorted()
                    val unsupported = matched.filterValues { it == null }.keys.toList()
                    failureMessage = "Cuisine search failed. Try again to load all supported cuisines."
                    val candidates = if (applied.isEmpty()) emptyList() else SearchRecipes(source).search(
                        RecipeQuery(name = key.name.takeIf(String::isNotBlank), category = key.category.takeUnless { it == "All" }),
                        applied.toSet(),
                    ).matches.sortedWith(compareBy({ it.title.lowercase(Locale.ROOT) }, { it.id }))
                    ensureCurrent(key)
                    // These are previews, including demo previews. Only loadDetail may register their full source.
                    val recipes = candidates.take(60).map { Recipe(id = it.id, title = it.title,
                        category = it.category.orEmpty(), cuisine = it.cuisine.orEmpty(), imageUrl = it.imageUrl) }
                    mutableState.update { it.copy(recipes = recipes, appliedCuisines = applied,
                        unsupportedCuisines = unsupported, totalCandidateCount = candidates.size, status = ContentStatus.READY) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ensureCurrent(key)
                mutableState.update { it.copy(status = ContentStatus.ERROR, errorMessage = failureMessage) }
                return@launch
            }
            if (!categoriesLoaded) {
                try {
                    val categories = source.getCategories()
                    ensureCurrent(key)
                    categoriesLoaded = true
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
