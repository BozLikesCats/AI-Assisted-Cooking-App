package com.group26.aicooking.ui.recipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.model.RecipeQuery
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.PreferenceIssue
import com.group26.aicooking.domain.model.toDisplayRecipe
import com.group26.aicooking.domain.model.RecipeDataCoverage
import com.group26.aicooking.data.remote.themealdb.VerifiedRecipeData
import com.group26.aicooking.domain.usecase.EvaluateRecipePreferences
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.usecase.SearchRecipes
import com.group26.aicooking.domain.usecase.resolveCuisines
import com.group26.aicooking.ui.preferences.unappliedDescriptions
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
    val savedPreferences: UserPreferences = UserPreferences(),
    val appliedCuisines: List<String> = emptyList(),
    val unsupportedCuisines: List<String> = emptyList(),
    val totalCandidateCount: Int = 0,
    val errorMessage: String? = null,
    val unverified: List<Recipe> = emptyList(),
    val unverifiedReasons: Map<String, List<PreferenceIssue>> = emptyMap(),
    val evaluatedCount: Int = 0,
    val excludedCount: Int = 0,
    val batchLoading: Boolean = false,
    val batchError: String? = null,
    val dataCoverage: RecipeDataCoverage = RecipeDataCoverage(),
    val catalogDescription: String? = null,
) {
    val candidateLimit get() = if (catalogDescription == null) 60 else Int.MAX_VALUE
    val hasCuisineSelection get() = savedPreferences.cuisines.isNotEmpty()
    val evaluationActive get() = savedPreferences.time != PreferenceOptions.ANY_TIME || savedPreferences.diets.isNotEmpty() ||
        savedPreferences.flavors.any { it in PreferenceOptions.flavors } || savedPreferences.difficulties.isNotEmpty()
    val hasPreferenceFilters get() = hasCuisineSelection || evaluationActive
    val pendingCount get() = if (evaluationActive) (minOf(totalCandidateCount, candidateLimit) - evaluatedCount).coerceAtLeast(0) else 0
    val checkedPreferences get() = buildList {
        if (savedPreferences.time != PreferenceOptions.ANY_TIME) add("Time: ${savedPreferences.time}")
        if (savedPreferences.diets.isNotEmpty()) add("Dietary choices: ${savedPreferences.diets.sorted().joinToString()}")
        val flavors = savedPreferences.flavors.intersect(PreferenceOptions.flavors.toSet())
        if (flavors.isNotEmpty()) add("Flavor: ${flavors.sorted().joinToString()}")
        if (savedPreferences.difficulties.isNotEmpty()) add("Difficulty: ${savedPreferences.difficulties.sorted().joinToString()}")
    }
    val unappliedPreferences get() = savedPreferences.unappliedDescriptions()
    val categories get() = (listOf("All") + availableCategories + (recipes + unverified).map { it.category })
        .filter { it.isNotBlank() }.distinct()
    val visibleRecipes get() = recipes.filter {
        (category == "All" || it.category == category) &&
            it.title.contains(query.trim(), ignoreCase = true)
    }
}

data class RecipeDetailUiState(val recipeId: String? = null, val source: RecipeSourceInput? = null,
    val status: ContentStatus = ContentStatus.LOADING, val preferenceIssues: List<PreferenceIssue> = emptyList(),
    val errorMessage: String? = null)

/** A present wrapper with a null recipe is a completed lookup with no detail, not a cache miss. */
data class AssessedRecipeDetail(val recipe: Recipe?, val issues: List<PreferenceIssue>)

sealed interface RecipeEvent {
    data class Search(val value: String) : RecipeEvent
    data class SelectCategory(val value: String) : RecipeEvent
    data object Retry : RecipeEvent
    data object Refresh : RecipeEvent
    data object Shuffle : RecipeEvent
    data object ContinueChecking : RecipeEvent
    data object ClearFilters : RecipeEvent
    data object PreviewError : RecipeEvent
}

class RecipeViewModel(private val source: RecipeDataSource, initialPreferences: UserPreferences = UserPreferences()) : ViewModel() {
    private val mutableState = MutableStateFlow(RecipeUiState(savedPreferences = initialPreferences, catalogDescription = source.catalogDescription))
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

    private data class CandidateKey(val name: String, val category: String, val cuisines: Set<String>)
    private data class SearchKey(val candidates: CandidateKey, val time: String, val diets: Set<String>,
        val flavors: Set<String>, val difficulties: Set<String>, val supportVersion: String = VerifiedRecipeData.VERSION)
    private data class CandidatePool(val key: CandidateKey, val recipes: List<Recipe>,
        val candidates: List<RecipePreview>, val total: Int, val applied: List<String>, val unsupported: List<String>)
    private var pool: CandidatePool? = null
    // Batch details must not register cooking sources or alter other result lists.
    private val evaluationDetails = mutableMapOf<String, Recipe?>()
    private val recipeOrder get() = compareBy<Recipe>({ it.title.lowercase(Locale.ROOT) }, { it.id })
    private fun resultOrder(flavors: Set<String>) = compareByDescending<Recipe> { it.support.matchedFlavors(flavors).isNotEmpty() }
        .then(recipeOrder)
    private fun searchKey() = state.value.let {
        SearchKey(CandidateKey(it.query.trim(), it.category, it.savedPreferences.cuisines.toSet()),
            it.savedPreferences.time, it.savedPreferences.diets.toSet(), it.savedPreferences.flavors.toSet(), it.savedPreferences.difficulties.toSet())
    }
    private suspend fun ensureCurrent(key: SearchKey) {
        currentCoroutineContext().ensureActive()
        if (key != searchKey()) throw CancellationException("Search conditions changed")
    }

    fun onPreferencesSaved(preferences: UserPreferences) {
        val before = searchKey()
        mutableState.update { it.copy(savedPreferences = preferences) }
        if (before != searchKey()) {
            loadJob?.cancel()
            refreshPending = true
            mutableState.update { it.copy(status = ContentStatus.LOADING, batchLoading = false,
                batchError = null, errorMessage = null) }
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
        mutableState.update { current -> current.copy(recipes = if (current.hasPreferenceFilters) current.recipes
            else current.recipes.filterNot { it.id == input.recipe.id } + frozen.recipe) }
    }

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
                if (state.value.batchError != null && pool?.key == searchKey().candidates) continueChecking()
                else load(refresh = true)
            }
            RecipeEvent.Refresh -> if (loadJob?.isActive != true) load(refresh = true)
            RecipeEvent.Shuffle -> shuffleResults()
            RecipeEvent.ContinueChecking -> if (state.value.status == ContentStatus.READY) continueChecking()
            RecipeEvent.ClearFilters -> {
                mutableState.update { it.copy(query = "", category = "All") }
                load()
            }
            RecipeEvent.PreviewError -> {
                loadJob?.cancel()
                refreshPending = false
                mutableState.update { it.copy(status = ContentStatus.ERROR, batchLoading = false, batchError = null) }
            }
        }
    }

    private fun shuffleResults() {
        mutableState.update { current ->
            if (current.status != ContentStatus.READY || current.batchLoading) current
            else {
                val visible = current.visibleRecipes
                val visibleIds = visible.mapTo(mutableSetOf()) { it.id }
                val reordered = shuffledRecipes(visible).iterator()
                current.copy(
                    recipes = current.recipes.map { if (it.id in visibleIds) reordered.next() else it },
                    unverified = shuffledRecipes(current.unverified),
                )
            }
        }
    }

    private fun shuffledRecipes(recipes: List<Recipe>): List<Recipe> {
        if (recipes.size < 2) return recipes
        val shuffled = recipes.shuffled()
        return if (shuffled == recipes) recipes.drop(1) + recipes.first() else shuffled
    }

    private fun load(debounce: Boolean = false, refresh: Boolean = false) {
        loadJob?.cancel()
        refreshPending = false
        val key = searchKey()
        if (refresh || pool?.key != key.candidates) {
            pool = null
            evaluationDetails.clear()
        }
        if (refresh) supportedAreas = null
        mutableState.update { it.copy(status = ContentStatus.LOADING,
            recipes = if (it.hasPreferenceFilters) emptyList() else it.recipes, unverified = emptyList(),
            unverifiedReasons = emptyMap(), evaluatedCount = 0, excludedCount = 0, totalCandidateCount = 0,
            dataCoverage = RecipeDataCoverage(),
            batchLoading = false, batchError = null, appliedCuisines = emptyList(), unsupportedCuisines = emptyList(), errorMessage = null) }
        loadJob = viewModelScope.launch {
            var failureMessage = "Recipes could not be loaded. Check your connection and try again."
            try {
                if (debounce) delay(300)
                ensureCurrent(key)
                if (pool == null) {
                    val candidateKey = key.candidates
                    var applied = emptyList<String>()
                    var unsupported = emptyList<String>()
                    val recipes: List<Recipe>
                    if (candidateKey.cuisines.isEmpty()) {
                        recipes = source.getRecipes(candidateKey.name, candidateKey.category)
                    } else {
                        failureMessage = "Cuisine list could not be loaded. Try again."
                        val areas = supportedAreas ?: source.listAreas().map(String::trim).filter(String::isNotEmpty)
                            .sorted().distinctBy { it.lowercase(Locale.ROOT) }.also {
                                ensureCurrent(key)
                                check(it.isNotEmpty()) { "Empty area list" }
                                supportedAreas = it
                            }
                        val selection = resolveCuisines(candidateKey.cuisines, areas)
                        applied = selection.applied
                        unsupported = selection.unsupported
                        failureMessage = "Cuisine search failed. Try again to load all supported cuisines."
                        recipes = if (applied.isEmpty()) emptyList() else SearchRecipes(source).search(
                            RecipeQuery(name = candidateKey.name.takeIf(String::isNotBlank),
                                category = candidateKey.category.takeUnless { it == "All" }), applied.toSet(),
                        ).matches.map(RecipePreview::toDisplayRecipe)
                    }
                    ensureCurrent(key)
                    val candidates = recipes.filter {
                        (candidateKey.category == "All" || it.category == candidateKey.category) &&
                            it.title.contains(candidateKey.name, true)
                    }.distinctBy { it.id }.sortedWith(recipeOrder)
                        .map { RecipePreview(it.id, it.title, it.imageUrl, it.category, it.cuisine, it.minutes, it.support) }
                    val selected = candidates.take(state.value.candidateLimit)
                    pool = CandidatePool(candidateKey, recipes, selected, candidates.size, applied, unsupported)
                    val candidateIds = selected.map { it.id }.toSet()
                    // Previews have neither original text nor demo steps; do not seed them as details.
                    evaluationDetails.putAll(recipes.filter { it.id in candidateIds &&
                        (!it.rawInstructions.isNullOrBlank() || (it.id.startsWith("demo-") && it.steps.isNotEmpty()))
                    }.associateBy { it.id })
                    evaluationDetails.putAll(candidateIds.mapNotNull { source.cachedRecipe(it) }.associateBy { it.id })
                }
                val currentPool = checkNotNull(pool)
                mutableState.update { it.copy(appliedCuisines = currentPool.applied,
                    unsupportedCuisines = currentPool.unsupported, totalCandidateCount = currentPool.total) }
                if (state.value.evaluationActive) {
                    do {
                        evaluateBatch(key)
                        kotlinx.coroutines.yield()
                    } while (source.catalogDescription != null && state.value.pendingCount > 0 && state.value.batchError == null)
                }
                else {
                    val recipes = if (key.candidates.cuisines.isEmpty()) currentPool.recipes
                        else currentPool.candidates.map(RecipePreview::toDisplayRecipe)
                    if (key.candidates.cuisines.isEmpty() && source.catalogDescription == null)
                        recipes.mapNotNull(::snapshot).forEach(::rememberSource)
                    mutableState.update { it.copy(recipes = recipes, status = ContentStatus.READY) }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                ensureCurrent(key)
                mutableState.update { it.copy(status = ContentStatus.ERROR, errorMessage = failureMessage) }
                return@launch
            }
            if (!categoriesLoaded && state.value.status == ContentStatus.READY) {
                try {
                    val categories = source.getCategories()
                    ensureCurrent(key)
                    categoriesLoaded = true
                    mutableState.update { it.copy(availableCategories = categories) }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { /* Results provide usable categories; try again on the next load. */ }
            }
        }
    }

    private fun continueChecking() {
        if (loadJob?.isActive == true || !state.value.evaluationActive || state.value.pendingCount == 0) return
        val key = searchKey()
        if (pool?.key != key.candidates) return
        loadJob = viewModelScope.launch { evaluateBatch(key) }
    }

    private suspend fun evaluateBatch(key: SearchKey) {
        val offset = state.value.evaluatedCount
        val candidates = checkNotNull(pool).candidates.drop(offset).take(20)
        val preferences = state.value.savedPreferences
        mutableState.update { it.copy(batchLoading = true, batchError = null, errorMessage = null,
            status = if (offset == 0) ContentStatus.LOADING else ContentStatus.READY) }
        try {
            val result = EvaluateRecipePreferences(source).evaluate(candidates, preferences, evaluationDetails.toMap())
            ensureCurrent(key)
            evaluationDetails.putAll(result.details)
            mutableState.update { it.copy(
                recipes = (it.recipes + result.matches.map(RecipePreview::toDisplayRecipe)).sortedWith(resultOrder(key.flavors)),
                unverified = (it.unverified + result.unverified.map(RecipePreview::toDisplayRecipe)).sortedWith(resultOrder(key.flavors)),
                unverifiedReasons = it.unverifiedReasons + result.unverifiedReasons,
                evaluatedCount = offset + candidates.size, excludedCount = it.excludedCount + result.excludedCount,
                dataCoverage = it.dataCoverage + RecipeDataCoverage.from(result.details.values),
                batchLoading = false, batchError = null, status = ContentStatus.READY,
            ) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            ensureCurrent(key)
            val message = "This batch could not be checked. Try again; completed results are kept."
            mutableState.update { it.copy(batchLoading = false, batchError = message, errorMessage = message,
                status = if (offset == 0) ContentStatus.ERROR else ContentStatus.READY) }
        }
    }

    /** Preview uses the assessed snapshot without changing detail, review or cooking state. */
    suspend fun previewRecipe(recipe: Recipe): Recipe? {
        if (pool?.key == searchKey().candidates && evaluationDetails.containsKey(recipe.id))
            return evaluationDetails[recipe.id]
        if (recipe.ingredients.isNotEmpty() && !recipe.rawInstructions.isNullOrBlank()) return recipe
        return source.cachedRecipe(recipe.id) ?: source.getRecipe(recipe.id)
    }

    suspend fun favoriteSource(recipe: Recipe): RecipeSourceInput {
        // Keep the displayed/assessed snapshot; a failed assessment can retry loading for a manual save.
        val complete = requireNotNull(recipe.takeIf { it.ingredients.isNotEmpty() && !it.rawInstructions.isNullOrBlank() }
            ?: (if (pool?.key == searchKey().candidates) evaluationDetails[recipe.id] else null)
            ?: source.cachedRecipe(recipe.id) ?: source.getRecipe(recipe.id))
        require(complete.id == recipe.id)
        return requireNotNull(snapshot(complete))
    }

    fun loadDetail(recipeId: String, retry: Boolean = false, assessedDetail: AssessedRecipeDetail? = null) {
        detailJob?.cancel()
        val issues = assessedDetail?.issues ?: state.value.unverifiedReasons[recipeId].orEmpty()
        val assessed = assessedDetail != null ||
            (pool?.key == searchKey().candidates && evaluationDetails.containsKey(recipeId))
        // Prefer the exact assessed version to an older cooking snapshot.
        val cached = if (assessed) null else sources.values.lastOrNull { it.recipe.id == recipeId }
        if (cached != null && !retry) {
            mutableDetail.value = RecipeDetailUiState(recipeId, cached, ContentStatus.READY, issues)
            return
        }
        mutableDetail.value = RecipeDetailUiState(recipeId, preferenceIssues = issues)
        detailJob = viewModelScope.launch {
            try {
                val recipe = requireNotNull(if (assessed && !retry) {
                    if (assessedDetail != null) assessedDetail.recipe else evaluationDetails[recipeId]
                } else source.getRecipe(recipeId))
                require(recipe.id == recipeId)
                currentCoroutineContext().ensureActive()
                val input = rememberSource(requireNotNull(snapshot(recipe)))
                mutableDetail.value = RecipeDetailUiState(recipeId, input, ContentStatus.READY, issues)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableDetail.value = RecipeDetailUiState(recipeId, status = ContentStatus.ERROR, preferenceIssues = issues)
            }
        }
    }
}
