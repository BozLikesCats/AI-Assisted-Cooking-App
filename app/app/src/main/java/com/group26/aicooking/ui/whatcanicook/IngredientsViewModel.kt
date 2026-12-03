package com.group26.aicooking.ui.whatcanicook

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.R
import com.group26.aicooking.ai.*
import com.group26.aicooking.data.remote.themealdb.CatalogTranslations
import kotlinx.serialization.json.*
import java.util.UUID
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.usecase.*
import com.group26.aicooking.ui.recipe.AssessedRecipeDetail
import com.group26.aicooking.data.remote.themealdb.VerifiedRecipeData
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

const val MAX_INGREDIENTS = 12

enum class IngredientSearchOrigin { MANUAL, DISCOVERY, COOKIE }

sealed interface IngredientMessage {
    data class Text(val value: String) : IngredientMessage
    data class Resource(@StringRes val id: Int, val limit: Int? = null) : IngredientMessage
    data class CuisineConflict(val cuisine: String, val supportedByCatalogue: Boolean) : IngredientMessage
}

internal const val INGREDIENT_DESCRIPTION_LIMIT = 1000

data class IngredientsUiState(
    val input: String = "",
    val ingredients: List<String> = emptyList(),
    val results: List<MissingIngredientMatch>? = null,
    val message: IngredientMessage? = null,
    val description: String = "",
    val voiceDraftReady: Boolean = false,
    val voiceTurns: List<IngredientVoiceTurn> = emptyList(),
    val inputRevision: Long = 0,
    val candidates: IngredientCandidateDraft? = null,
    val discoveryEnabled: Boolean = false,
    val searchConditions: IngredientSearchConditions = IngredientSearchConditions(),
    val savedPreferences: UserPreferences = UserPreferences(),
    val unverified: List<RecipePreview> = emptyList(),
    val unverifiedReasons: Map<String, List<PreferenceIssue>> = emptyMap(),
    val unverifiedIngredientMatches: Map<String, MissingIngredientMatch> = emptyMap(),
    val appliedCuisines: List<String> = emptyList(),
    val unsupportedCuisines: List<String> = emptyList(),
    val emptyIngredients: List<String> = emptyList(),
    val totalCandidateCount: Int = 0,
    val evaluatedCount: Int = 0,
    val excludedCount: Int = 0,
    val loading: Boolean = false,
    val errorMessage: String? = null,
    val batchError: String? = null,
    val dataCoverage: RecipeDataCoverage = RecipeDataCoverage(),
    val catalogDescription: String? = null,
    val searchOrigin: IngredientSearchOrigin = IngredientSearchOrigin.MANUAL,
    val recommendationSignals: RecommendationSignals = RecommendationSignals(),
    val pantryFilters: PantryFilters = PantryFilters(),
    val cookieRecipeSearch: Boolean = false,
    val cookieCriteria: CookieSearchCriteria = CookieSearchCriteria(),
    val cookieSearchRequested: Boolean = false,
) {
    val voiceTurn get() = voiceTurns.lastOrNull()
    val candidateLimit get() = if (!discoveryEnabled && catalogDescription == null) 60 else Int.MAX_VALUE
    val pendingCount get() = (minOf(totalCandidateCount, candidateLimit) - evaluatedCount).coerceAtLeast(0)
    val effectiveSearchConditions get() = if (discoveryEnabled) IngredientSearchConditions() else searchConditions
    val effectiveIngredients get() = ingredients.filter { ingredient ->
        effectiveSearchConditions.excludedIngredients.none { IngredientNameMatcher.matches(ingredient, it) }
    }
    val pantryPreferences get() = pantryFilters.applyTo(savedPreferences)
    val rankingFlavors get() = effectiveSearchConditions.flavors.ifEmpty { pantryPreferences.flavors }
    val filterPreferences get() =
        if (effectiveSearchConditions.flavors.isEmpty() || pantryFilters.flavors != null) pantryPreferences
        else pantryPreferences.copy(flavors = emptySet())
    val activeCookieCriteria get() = cookieCriteria.takeIf { cookieSearchRequested && searchOrigin == IngredientSearchOrigin.COOKIE }
    val activeSearchPreferences get() = activeCookieCriteria?.let { criteria ->
        filterPreferences.copy(
            cuisines = criteria.cuisines?.map { CatalogTranslations.canonicalName(it, PreferenceOptions.cuisines) ?: it.trim() }?.toSet()
                ?: filterPreferences.cuisines,
            time = if (criteria.time == null) filterPreferences.time else PreferenceOptions.ANY_TIME,
            difficulties = criteria.difficulties ?: filterPreferences.difficulties,
            flavors = criteria.flavors ?: filterPreferences.flavors,
            diets = criteria.diets ?: filterPreferences.diets,
        )
    } ?: filterPreferences

    private val fewVerifiedResults get() = (results?.size ?: 3) in 0..2 && !loading &&
        errorMessage == null && batchError == null && evaluatedCount == totalCandidateCount

    val suggestedMinutes: Int? get() {
        if (!fewVerifiedResults) return null
        val current = searchConditions.lastAllowedMinute ?: return null
        val range = preferenceTimeRange(pantryPreferences.time) ?: 1..1440
        return listOf(10, 15, 20, 30, 45, 60, 90, 120, 180, 240, 360, 720, 1440)
            .firstOrNull { it > current && it >= range.first }
            ?.coerceAtMost(range.last)?.takeIf { it > current }
    }
    val canSuggestClearingCuisine get() = fewVerifiedResults && searchConditions.cuisine != null &&
        (pantryPreferences.cuisines.isEmpty() || (pantryPreferences.cuisines - unsupportedCuisines.toSet()).size > 1)
}

data class PantryFilters(
    val cuisines: Set<String>? = null,
    val time: String? = null,
    val difficulties: Set<String>? = null,
    val flavors: Set<String>? = null,
    val diets: Set<String>? = null,
) {
    fun applyTo(saved: UserPreferences) = saved.copy(
        cuisines = cuisines ?: saved.cuisines,
        time = time ?: saved.time,
        difficulties = difficulties ?: saved.difficulties,
        flavors = flavors ?: saved.flavors,
        diets = diets ?: saved.diets,
    )
}

data class IngredientVoiceTurn(val id: String, val text: String, val ingredients: List<String>, val language: String,
    val displayNames: List<String> = ingredients, val processing: Boolean = false,
    val approved: Boolean = false, val added: List<String> = emptyList(),
    val cookieCriteria: CookieSearchCriteria? = null)

data class IngredientSearchConditions(val minutes: Int? = null, val inclusive: Boolean = true, val cuisine: String? = null,
    val flavors: Set<String> = emptySet(), val priorityIngredients: Set<String> = emptySet(),
    val excludedIngredients: Set<String> = emptySet()) {
    val lastAllowedMinute get() = minutes?.let { if (inclusive) it else it - 1 }
    val active get() = minutes != null || cuisine != null || flavors.isNotEmpty() ||
        priorityIngredients.isNotEmpty() || excludedIngredients.isNotEmpty()
    val canSaveTemplate get() = minutes != null || cuisine != null || flavors.isNotEmpty() || excludedIngredients.isNotEmpty()
}

data class IngredientCandidateDraft(val id: String, val revision: Long, val inputRevision: Long,
    val items: List<ExtractedIngredient>, val discovery: RecipeDiscoveryDraft? = null,
    val timeInput: String = discovery?.timeLimit?.minutes?.toString().orEmpty(),
    val inclusive: Boolean = discovery?.timeLimit?.inclusive ?: true,
    val cuisineInput: String = discovery?.cuisine?.name.orEmpty(),
    val flavors: Set<String> = discovery?.flavors?.map { it.name }?.toSet().orEmpty(),
    val editingConditions: Boolean = false,
    val priorityIngredients: Set<String> = discovery?.priorityIngredients?.map { it.name }?.toSet().orEmpty(),
    val excludedIngredients: Set<String> = discovery?.excludedIngredients?.map { it.name }?.toSet().orEmpty(),
    val exclusionInput: String = "",
    val targetOrigin: IngredientSearchOrigin? = null)

sealed interface IngredientsEvent {
    data class VoiceTranscript(val text: String) : IngredientsEvent
    data class VoiceDraft(val text: String) : IngredientsEvent
    data object ApproveVoiceIngredients : IngredientsEvent
    data class Input(val value: String) : IngredientsEvent
    data object Add : IngredientsEvent
    data class AddSuggestion(val value: String) : IngredientsEvent
    data class Remove(val value: String) : IngredientsEvent
    data object Find : IngredientsEvent
    data object ContinueChecking : IngredientsEvent
    data object Retry : IngredientsEvent
    data object Refresh : IngredientsEvent
    data object Shuffle : IngredientsEvent
    data class Description(val value: String) : IngredientsEvent
    data object Extract : IngredientsEvent
    data class EditCandidate(val id: String, val index: Int, val value: String) : IngredientsEvent
    data class RemoveCandidate(val id: String, val index: Int) : IngredientsEvent
    data class EditTime(val id: String, val value: String) : IngredientsEvent
    data class IncludeTimeLimit(val id: String, val value: Boolean) : IngredientsEvent
    data class EditCuisine(val id: String, val value: String) : IngredientsEvent
    data class ToggleFlavor(val id: String, val value: String) : IngredientsEvent
    data class ClearDraftFlavors(val id: String) : IngredientsEvent
    data object ClearTemporaryFlavors : IngredientsEvent
    data class TogglePriority(val id: String, val name: String) : IngredientsEvent
    data class ExclusionInput(val id: String, val value: String) : IngredientsEvent
    data class AddExclusion(val id: String) : IngredientsEvent
    data class RemoveExclusion(val id: String, val name: String) : IngredientsEvent
    data class ApplyTimeSuggestion(val minutes: Int) : IngredientsEvent
    data object ApplyCuisineSuggestion : IngredientsEvent
    data class LoadTemplate(val template: SavedIngredientSearch, val origin: IngredientSearchOrigin? = null) : IngredientsEvent
    data class ConfirmCandidates(val id: String, val revision: Long) : IngredientsEvent
    data object EditSearchConditions : IngredientsEvent
    data class EditConditionsFor(val origin: IngredientSearchOrigin) : IngredientsEvent
    data object ClearSearchConditions : IngredientsEvent
    data class SetPantryFilters(val filters: PantryFilters) : IngredientsEvent
    data object SearchInCookie : IngredientsEvent
}

class IngredientsViewModel(private val ai: AiGatewayClient, private val source: RecipeDataSource,
    initialPreferences: UserPreferences = UserPreferences()) : ViewModel() {
    private val mutableState = MutableStateFlow(IngredientsUiState(savedPreferences = initialPreferences,
        discoveryEnabled = ai.ingredientPromptVersion.removeSuffix(BILINGUAL_PROMPT_SUFFIX) in
            setOf(RECIPE_DISCOVERY_PROMPT_VERSION, RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION, RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION),
        catalogDescription = source.catalogDescription, cookieRecipeSearch = ai.cookieRecipeSearch))
    val state = mutableState.asStateFlow()
    fun onRecommendationSignals(signals: RecommendationSignals) {
        mutableState.update { current -> current.copy(recommendationSignals = signals,
            results = current.results?.sortedWith(ingredientMatchOrderFor(current.rankingFlavors, signals, current.searchConditions.priorityIngredients)),
            unverified = current.unverified.sortedWith(unverifiedIngredientOrder(current.unverifiedIngredientMatches,
                current.rankingFlavors, signals, current.searchConditions.priorityIngredients))) }
    }
    fun onPreferencesSaved(preferences: UserPreferences) {
        val before = searchKey()
        mutableState.update { it.copy(savedPreferences = preferences) }
        if (before != searchKey()) invalidateResults(IngredientMessage.Resource(R.string.ingredients_preferences_changed))
    }
    private data class CandidateKey(val ingredients: Set<String>, val cuisines: Set<String>, val requestedCuisine: String?,
        val allowEmptyPantry: Boolean)
    private data class SearchKey(val candidates: CandidateKey, val time: String, val diets: Set<String>,
        val flavors: Set<String>, val difficulties: Set<String>, val lastAllowedMinute: Int?, val filterFlavors: Set<String>,
        val excludedIngredients: Set<String>, val savedConstraints: UserPreferences?, val firstAllowedMinute: Int?,
        val supportVersion: String = VerifiedRecipeData.VERSION)
    private data class CandidatePool(val key: CandidateKey, val candidates: List<RecipePreview>, val total: Int,
        val cuisines: CuisineSelection, val emptyIngredients: List<String>)
    private var pool: CandidatePool? = null
    private var supportedAreas: List<String>? = null
    private val details = mutableMapOf<String, Recipe?>()
    private var searchJob: Job? = null
    private var completedKey: SearchKey? = null
    private fun searchKey() = state.value.let { current ->
        val preferences = current.activeSearchPreferences
        val conditions = current.effectiveSearchConditions
        val cookie = current.activeCookieCriteria
        val ingredients = cookie?.ingredients?.map { localizedIngredientKey(it.name) } ?: current.effectiveIngredients
        SearchKey(CandidateKey(ingredients.toSet(), preferences.cuisines.toSet(), conditions.cuisine,
            allowEmptyPantry = cookie != null && ingredients.isEmpty()),
            preferences.time, preferences.diets.toSet(), if (cookie == null) current.rankingFlavors else preferences.flavors,
            preferences.difficulties.toSet(), cookie?.time?.maxMinutes ?: conditions.lastAllowedMinute, preferences.flavors,
            conditions.excludedIngredients, if (current.discoveryEnabled) preferences else null, cookie?.time?.minMinutes)
    }

    private suspend fun ensureCurrent(key: SearchKey) {
        currentCoroutineContext().ensureActive()
        if (key != searchKey()) throw CancellationException("Ingredients or preferences changed")
    }

    private fun invalidateResults(message: IngredientMessage? = null) {
        searchJob?.cancel()
        completedKey = null
        if (pool?.key != searchKey().candidates) { pool = null; details.clear() }
        mutableState.update { it.copy(results = null, unverified = emptyList(), unverifiedReasons = emptyMap(),
            unverifiedIngredientMatches = emptyMap(), evaluatedCount = 0, excludedCount = 0, totalCandidateCount = 0,
            dataCoverage = RecipeDataCoverage(),
            appliedCuisines = emptyList(), unsupportedCuisines = emptyList(), emptyIngredients = emptyList(),
            loading = false, errorMessage = null, batchError = null, message = message) }
    }

    fun assessedDetail(recipeId: String): AssessedRecipeDetail? {
        val current = state.value
        if (completedKey != searchKey() || (current.results.orEmpty().none { it.recipe.id == recipeId } &&
                current.unverified.none { it.id == recipeId })) return null
        if (!details.containsKey(recipeId)) return null
        return AssessedRecipeDetail(details[recipeId], current.unverifiedReasons[recipeId].orEmpty())
    }

    fun shoppingEntriesFor(recipeId: String): List<ShoppingEntry>? {
        val detail = assessedDetail(recipeId)?.recipe ?: return null
        val match = state.value.results.orEmpty().find { it.recipe.id == recipeId }
            ?: state.value.unverifiedIngredientMatches[recipeId] ?: return null
        return shoppingEntries(detail, match.missingIngredients)
    }

    private fun shuffleResults() {
        if (searchJob?.isActive == true) return
        mutableState.update { current ->
            if (current.loading || current.results == null || (current.results.size < 2 && current.unverified.size < 2)) current
            else {
                current.copy(results = shuffledRecipes(current.results), unverified = shuffledRecipes(current.unverified), message = null)
            }
        }
    }

    private fun <T> shuffledRecipes(recipes: List<T>): List<T> {
        if (recipes.size < 2) return recipes
        val shuffled = recipes.shuffled()
        return if (shuffled == recipes) recipes.drop(1) + recipes.first() else shuffled
    }

    private fun find(origin: IngredientSearchOrigin, refresh: Boolean = false) {
        val previousKey = searchKey()
        mutableState.update { it.copy(searchOrigin = origin) }
        val key = searchKey()
        if (previousKey != key) invalidateResults()
        if (searchJob?.isActive == true) return
        if (key.candidates.ingredients.isEmpty() && !key.candidates.allowEmptyPantry) {
            invalidateResults(IngredientMessage.Resource(R.string.ingredients_add_effective_ingredient)); return
        }
        val earliest = preferenceTimeRange(key.time)?.first ?: 1
        if (key.lastAllowedMinute != null && key.lastAllowedMinute < earliest) {
            invalidateResults(IngredientMessage.Text("This time limit does not fit your saved time preference. Adjust or clear this search's conditions."))
            return
        }
        if (!refresh && completedKey == key) return
        if (refresh) { supportedAreas = null; pool = null; details.clear() }
        invalidateResults()
        mutableState.update { it.copy(loading = true) }
        searchJob = viewModelScope.launch {
            var failure = "Ingredient search failed. Try again to load all candidates."
            try {
                if (pool == null) {
                    val selected = key.candidates.cuisines
                    val requested = key.candidates.requestedCuisine
                    val cuisines = if (selected.isEmpty() && requested == null) CuisineSelection(emptyList(), emptyList()) else {
                        failure = "Cuisine list could not be loaded. Try again."
                        val areas = supportedAreas ?: source.listAreas().also { fetched ->
                            ensureCurrent(key)
                            require(fetched.any(String::isNotBlank))
                            supportedAreas = fetched
                        }
                        val saved = resolveCuisines(selected, areas)
                        if (requested == null) saved else {
                            val canonical = resolveCuisines(setOf(requested), areas).applied.singleOrNull()
                            if (canonical == null || (selected.isNotEmpty() && canonical !in saved.applied)) {
                                invalidateResults(IngredientMessage.CuisineConflict(canonical ?: requested, supportedByCatalogue = canonical != null))
                                return@launch
                            }
                            CuisineSelection(listOf(canonical), saved.unsupported)
                        }
                    }
                    failure = "Ingredient search failed. Try again to load all candidates."
                    val pantry = if (key.candidates.allowEmptyPantry) {
                        val recipes = if (selected.isNotEmpty() && cuisines.applied.isEmpty()) emptyList() else source.getRecipes()
                            .filter { recipe -> cuisines.applied.isEmpty() || cuisines.applied.any(recipe::matchesCuisine) }
                        ensureCurrent(key)
                        details.putAll(recipes.associateBy { it.id })
                        IngredientCandidateSearchResult(recipes.map { recipe ->
                            RecipePreview(recipe.id, recipe.title, recipe.imageUrl, recipe.category, recipe.cuisine, recipe.minutes, recipe.support)
                        }, emptyList())
                    } else if (selected.isNotEmpty() && cuisines.applied.isEmpty())
                        IngredientCandidateSearchResult(emptyList(), emptyList())
                    else SearchRecipesByIngredients(source).searchByAnyIngredients(key.candidates.ingredients.toList())
                    ensureCurrent(key)
                    val candidates = if (key.candidates.allowEmptyPantry || cuisines.applied.isEmpty() || pantry.candidates.isEmpty()) pantry.candidates else {
                        failure = "Cuisine search failed. Try again to load all supported cuisines."
                        val byArea = SearchRecipes(source).search(RecipeQuery(), cuisines.applied.toSet()).matches.associateBy { it.id }
                        pantry.candidates.mapNotNull { preview -> byArea[preview.id]?.let { area -> preview.copy(
                            category = preview.category?.takeIf(String::isNotBlank) ?: area.category,
                            cuisine = area.cuisine?.takeIf(String::isNotBlank) ?: preview.cuisine,
                            imageUrl = preview.imageUrl?.takeIf(String::isNotBlank) ?: area.imageUrl,
                        ) } }
                    }.sortedWith(compareBy<RecipePreview> { it.title.lowercase(Locale.ROOT) }.thenBy { it.id })
                    ensureCurrent(key)
                    val selectedCandidates = candidates.take(state.value.candidateLimit)
                    pool = CandidatePool(key.candidates, selectedCandidates, candidates.size, cuisines, pantry.emptyIngredients)
                    details.putAll(selectedCandidates.mapNotNull { source.cachedRecipe(it.id) }.associateBy { it.id })
                }
                val current = checkNotNull(pool)
                mutableState.update { it.copy(appliedCuisines = current.cuisines.applied, unsupportedCuisines = current.cuisines.unsupported,
                    emptyIngredients = current.emptyIngredients, totalCandidateCount = current.total) }
                do {
                    evaluateBatch(key)
                    kotlinx.coroutines.yield()
                } while ((state.value.discoveryEnabled || source.catalogDescription != null) && state.value.pendingCount > 0 && state.value.batchError == null)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                ensureCurrent(key)
                mutableState.update { it.copy(loading = false, errorMessage = failure) }
            }
        }
    }

    private fun continueChecking() {
        if (searchJob?.isActive == true || state.value.pendingCount == 0) return
        val key = searchKey()
        if (pool?.key != key.candidates) return
        searchJob = viewModelScope.launch { evaluateBatch(key) }
    }

    private suspend fun evaluateBatch(key: SearchKey) {
        val offset = state.value.evaluatedCount
        val batch = checkNotNull(pool).candidates.drop(offset).take(20)
        val preferences = state.value.activeSearchPreferences
        mutableState.update { it.copy(loading = true, errorMessage = null, batchError = null) }
        try {
            val checked = FindRecipesWithMissingIngredients(source).evaluateBatch(
                batch, key.candidates.ingredients.toList(), preferences, details.toMap(), key.lastAllowedMinute, key.excludedIngredients,
                requireVerifiedPreferences = state.value.discoveryEnabled,
                firstAllowedMinute = key.firstAllowedMinute, allowEmptyPantry = key.candidates.allowEmptyPantry)
            ensureCurrent(key)
            details.putAll(checked.details)
            completedKey = key
            mutableState.update { current ->
                val uncertainMatches = current.unverifiedIngredientMatches + checked.unverifiedIngredientMatches
                val priorities = current.searchConditions.priorityIngredients
                current.copy(results = (current.results.orEmpty() + checked.matches).sortedWith(ingredientMatchOrderFor(key.flavors, current.recommendationSignals, priorities)),
                    unverified = (current.unverified + checked.unverified).sortedWith(unverifiedIngredientOrder(uncertainMatches, key.flavors, current.recommendationSignals, priorities)),
                    unverifiedIngredientMatches = uncertainMatches,
                    unverifiedReasons = current.unverifiedReasons + checked.unverifiedReasons,
                    evaluatedCount = offset + batch.size, excludedCount = current.excludedCount + checked.excludedCount,
                    dataCoverage = current.dataCoverage + RecipeDataCoverage.from(checked.details.values),
                    loading = false)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            ensureCurrent(key)
            mutableState.update { it.copy(loading = false, batchError = "This batch could not be checked. Completed results are kept. Try again.") }
        }
    }
    private val task = AiTask(viewModelScope, ai)
    val aiState = task.state
    private var voiceLanguage = "en-US"
    fun setVoiceLanguage(language: String) {
        if (voiceLanguage == language) return
        voiceLanguage = language
        task.invalidate()
        mutableState.update { it.copy(voiceTurns = emptyList(), description = "", voiceDraftReady = false,
            candidates = null, message = null, inputRevision = it.inputRevision + 1) }
    }
    fun enterPage() = task.enterPage()
    val attempts = task.attempts
    fun cancelAi() = task.invalidate("Extraction cancelled. Your description and list are kept.")
    fun retryAi() = task.retry()
    fun startIngredientSession() {
        val before = searchKey()
        task.invalidate()
        mutableState.update { it.copy(input = "", description = "", voiceDraftReady = false, voiceTurns = emptyList(), candidates = null,
            message = null, inputRevision = it.inputRevision + 1, searchConditions = IngredientSearchConditions(),
            cookieCriteria = CookieSearchCriteria(), cookieSearchRequested = false) }
        if (before != searchKey()) invalidateResults()
    }
    fun dismissDiscovery() {
        if (task.state.value.running) cancelAi()
    }
    fun onAiConfigurationChanged() = task.invalidate()

    fun leaveDiscovery() {
        if (state.value.discoveryEnabled) {
            task.invalidate()
            mutableState.update { it.copy(candidates = null) }
        }
        clearSearchConditions()
    }

    private fun clearSearchConditions() {
        if (!state.value.searchConditions.active) return
        mutableState.update { it.copy(searchConditions = IngredientSearchConditions()) }
        invalidateResults()
    }

    fun onEvent(event: IngredientsEvent) {
        when (event) {
            is IngredientsEvent.VoiceTranscript -> {
                if (state.value.cookieRecipeSearch) interpretCookieSearch(event.text) else interpretVoice(event.text)
                return
            }
            IngredientsEvent.ApproveVoiceIngredients -> { approveVoiceIngredients(); return }
            IngredientsEvent.SearchInCookie -> {
                if (state.value.cookieRecipeSearch && !task.state.value.running) searchInCookie()
                return
            }
            else -> Unit
        }
        val before = searchKey()
        when (event) {
            is IngredientsEvent.VoiceTranscript, IngredientsEvent.ApproveVoiceIngredients, IngredientsEvent.SearchInCookie -> Unit
            is IngredientsEvent.Description -> {
                task.invalidate()
                mutableState.update { it.copy(description = event.value,
                    voiceDraftReady = it.voiceDraftReady && event.value.isNotBlank(),
                    inputRevision = it.inputRevision + 1, candidates = null, message = null) }
            }
            is IngredientsEvent.VoiceDraft -> {
                if (event.text.isBlank() || task.state.value.running) return
                task.invalidate()
                mutableState.update {
                    val description = if (it.description.isBlank()) event.text.trim()
                    else it.description.trimEnd() + "\n" + event.text.trim()
                    it.copy(description = description, voiceDraftReady = true, inputRevision = it.inputRevision + 1,
                        candidates = null, message = null)
                }
            }
            IngredientsEvent.Extract -> extract()
            is IngredientsEvent.EditCandidate -> {
                if (state.value.candidates?.let { it.id == event.id && event.index in it.items.indices } == true) task.invalidate()
                mutableState.update { current ->
                val draft = current.candidates
                if (draft?.id != event.id || event.index !in draft.items.indices) current else current.copy(candidates = draft.copy(
                    revision = draft.revision + 1, items = draft.items.mapIndexed { index, item -> if (index == event.index) item.copy(name = event.value) else item }))
                }
            }
            is IngredientsEvent.RemoveCandidate -> {
                if (state.value.candidates?.let { it.id == event.id && event.index in it.items.indices } == true) task.invalidate()
                mutableState.update { current ->
                val draft = current.candidates
                if (draft?.id != event.id) current else current.copy(candidates = draft.copy(revision = draft.revision + 1,
                    items = draft.items.filterIndexed { index, _ -> index != event.index }))
                }
            }
            is IngredientsEvent.EditTime -> editConditions(event.id) { it.copy(timeInput = event.value) }
            is IngredientsEvent.IncludeTimeLimit -> editConditions(event.id) { it.copy(inclusive = event.value) }
            is IngredientsEvent.EditCuisine -> editConditions(event.id) { it.copy(cuisineInput = event.value) }
            is IngredientsEvent.ToggleFlavor -> if (event.value in PreferenceOptions.flavors) editConditions(event.id) {
                it.copy(flavors = if (event.value in it.flavors) it.flavors - event.value else it.flavors + event.value)
            }
            is IngredientsEvent.ClearDraftFlavors -> editConditions(event.id) { it.copy(flavors = emptySet()) }
            is IngredientsEvent.TogglePriority -> editConditions(event.id) { draft ->
                val key = searchIngredientKey(event.name)
                val matches = draft.priorityIngredients.filter { searchIngredientKey(it) == key }.toSet()
                draft.copy(priorityIngredients = if (matches.isEmpty()) draft.priorityIngredients + event.name
                    else draft.priorityIngredients - matches)
            }
            is IngredientsEvent.ExclusionInput -> editConditions(event.id) { it.copy(exclusionInput = event.value) }
            is IngredientsEvent.AddExclusion -> addExclusion(event.id)
            is IngredientsEvent.RemoveExclusion -> editConditions(event.id) { draft ->
                draft.copy(excludedIngredients = draft.excludedIngredients.filterNot {
                    searchIngredientKey(it) == searchIngredientKey(event.name)
                }.toSet())
            }
            is IngredientsEvent.ApplyTimeSuggestion -> {
                val current = state.value
                if (current.suggestedMinutes == event.minutes) applySuggestion(current.searchConditions.copy(minutes = event.minutes, inclusive = true))
                return
            }
            IngredientsEvent.ApplyCuisineSuggestion -> {
                val current = state.value
                if (current.canSuggestClearingCuisine) applySuggestion(current.searchConditions.copy(cuisine = null))
                return
            }
            is IngredientsEvent.LoadTemplate -> {
                val template = event.template
                openConditions(IngredientSearchConditions(template.minutes, template.inclusive, template.cuisine,
                    template.flavors, state.value.searchConditions.priorityIngredients, template.excludedIngredients), event.origin)
            }
            IngredientsEvent.ClearTemporaryFlavors -> {
                val current = state.value
                if (current.searchConditions.flavors.isNotEmpty()) {
                    mutableState.update { it.copy(searchConditions = it.searchConditions.copy(flavors = emptySet())) }
                    invalidateResults()
                    if (current.results != null || current.loading) find(current.searchOrigin)
                }
                return
            }
            is IngredientsEvent.ConfirmCandidates -> {
                confirmCandidates(event.id, event.revision)
                return
            }
            IngredientsEvent.EditSearchConditions -> openConditions(state.value.searchConditions)
            is IngredientsEvent.EditConditionsFor -> openConditions(state.value.searchConditions, event.origin)
            IngredientsEvent.ClearSearchConditions -> {
                clearSearchConditions()
                return
            }
            is IngredientsEvent.SetPantryFilters -> mutableState.update { it.copy(pantryFilters = event.filters) }
            is IngredientsEvent.Input -> mutableState.update { it.copy(input = event.value, message = null) }
            IngredientsEvent.Add -> add(mutableState.value.input)
            is IngredientsEvent.AddSuggestion -> add(event.value)
            is IngredientsEvent.Remove -> mutableState.update {
                it.copy(ingredients = it.ingredients - event.value, message = null, searchConditions = it.searchConditions.copy(
                    priorityIngredients = it.searchConditions.priorityIngredients.filterNot { name ->
                        searchIngredientKey(name) == searchIngredientKey(event.value)
                    }.toSet()))
            }
            IngredientsEvent.Find -> find(IngredientSearchOrigin.MANUAL)
            IngredientsEvent.Refresh -> find(state.value.searchOrigin, refresh = true)
            IngredientsEvent.Shuffle -> shuffleResults()
            IngredientsEvent.ContinueChecking -> continueChecking()
            IngredientsEvent.Retry -> if (searchJob?.isActive != true) {
                if (state.value.batchError != null) continueChecking() else find(state.value.searchOrigin, refresh = true)
            }
        }
        if (before != searchKey()) invalidateResults(
            if (state.value.ingredients.isEmpty() && event !is IngredientsEvent.SetPantryFilters)
                IngredientMessage.Text("Add at least one ingredient first.") else null)
    }

    private fun openConditions(conditions: IngredientSearchConditions, origin: IngredientSearchOrigin? = null) {
        task.invalidate()
        mutableState.update { it.copy(candidates = IngredientCandidateDraft(UUID.randomUUID().toString(), 0,
            it.inputRevision, emptyList(), timeInput = conditions.minutes?.toString().orEmpty(),
            inclusive = conditions.inclusive, cuisineInput = conditions.cuisine.orEmpty(),
            flavors = conditions.flavors, editingConditions = true, priorityIngredients = conditions.priorityIngredients,
            excludedIngredients = conditions.excludedIngredients, targetOrigin = origin), message = null) }
    }

    private fun applySuggestion(conditions: IngredientSearchConditions) {
        val origin = state.value.searchOrigin
        task.invalidate()
        mutableState.update { it.copy(searchConditions = conditions, candidates = null, message = null) }
        invalidateResults()
        find(origin)
    }

    private fun addExclusion(id: String) {
        val draft = state.value.candidates?.takeIf { it.id == id } ?: return
        val name = localizedIngredientKey(draft.exclusionInput)
        if (name.isBlank() || name.length > 40 || searchIngredientKey(name).isBlank()) {
            mutableState.update { it.copy(message = IngredientMessage.Resource(R.string.ingredients_short_name, 40)) }
            return
        }
        val existing = draft.excludedIngredients.any { searchIngredientKey(it) == searchIngredientKey(name) }
        if (!existing && draft.excludedIngredients.size >= MAX_INGREDIENTS) {
            mutableState.update { it.copy(message = IngredientMessage.Resource(R.string.ingredients_exclusions_limit, MAX_INGREDIENTS)) }
            return
        }
        editConditions(id) { it.copy(excludedIngredients = if (existing) it.excludedIngredients else it.excludedIngredients + name,
            exclusionInput = "") }
    }

    private fun extract() {
        if (!matchesIngredientLanguage(state.value.description, voiceLanguage)) {
            mutableState.update { it.copy(message = IngredientMessage.Resource(
                if (voiceLanguage == "zh-CN") R.string.cookie_chinese_only else R.string.cookie_english_only)) }
            return
        }
        if (state.value.voiceTurn?.approved == false) {
            interpretVoice(state.value.description)
            return
        }
        val snapshot = state.value
        if (snapshot.description.isBlank() || snapshot.description.length > INGREDIENT_DESCRIPTION_LIMIT) {
            mutableState.update { it.copy(message = IngredientMessage.Resource(R.string.ingredients_description_length)) }
            return
        }
        val request = AiRequest(operation = "extractIngredients", promptVersion = ai.ingredientPromptVersion,
            context = AiContext(inputRevision = snapshot.inputRevision), input = buildJsonObject {
                put("description", snapshot.description)
                if (!snapshot.discoveryEnabled) { put("vocabularyVersion", JsonNull); put("aliasVersion", JsonNull) }
            })
        task.start(request, { state.value.inputRevision == snapshot.inputRevision &&
            state.value.candidates?.id == snapshot.candidates?.id && state.value.candidates?.revision == snapshot.candidates?.revision }) { reply ->
            val discovery = if (snapshot.discoveryEnabled) AiResponseParser.discovery(reply, snapshot.description) else null
            val items = discovery?.ingredients ?: AiResponseParser.ingredients(reply, snapshot.description).ingredients
            mutableState.update { it.copy(
                candidates = IngredientCandidateDraft(UUID.randomUUID().toString(), 0, snapshot.inputRevision, items, discovery),
                message = if (items.isEmpty()) IngredientMessage.Text("No ingredients extracted. Edit your description or add manually.") else null)
            }
        }
    }

    private fun searchInCookie() {
        val before = searchKey()
        mutableState.update { it.copy(cookieSearchRequested = true, message = null) }
        if (before != searchKey()) invalidateResults()
        find(IngredientSearchOrigin.COOKIE)
    }

    private fun interpretCookieSearch(text: String) {
        if (text.isBlank() || text.length > INGREDIENT_DESCRIPTION_LIMIT || task.state.value.running) return
        if (!matchesIngredientLanguage(text, voiceLanguage)) {
            mutableState.update { it.copy(inputRevision = it.inputRevision + 1, message = IngredientMessage.Resource(
                if (voiceLanguage == "zh-CN") R.string.cookie_chinese_only else R.string.cookie_english_only)) }
            return
        }
        val language = voiceLanguage
        val current = state.value
        val revision = current.inputRevision + 1
        val command = isCookieSearchCommand(text)
        val request = AiRequest(operation = "interpretIngredients", promptVersion = COOKIE_SEARCH_PROMPT_VERSION,
            context = AiContext(inputRevision = revision), input = buildJsonObject {
                put("transcript", text)
                put("language", language)
                putJsonArray("previousIngredients") { current.cookieCriteria.ingredients.orEmpty().forEach { add(it.displayName) } }
                putJsonArray("specifiedAttributes") {
                    (CookieAttribute.entries - current.cookieCriteria.missingAttributes().toSet()).forEach { add(it.wireName) }
                }
            })
        val turn = IngredientVoiceTurn(request.requestId, text, emptyList(), language, processing = !command)
        mutableState.update { it.copy(description = "", voiceDraftReady = false, inputRevision = revision, message = null,
            cookieSearchRequested = it.cookieSearchRequested && command, voiceTurns = it.voiceTurns + turn) }
        if (command) {
            task.invalidate()
            searchInCookie()
            return
        }
        if (current.cookieSearchRequested) invalidateResults()
        task.start(request, { state.value.inputRevision == revision && voiceLanguage == language }) { reply ->
            val patch = AiResponseParser.cookieSearch(reply, language)
            val criteria = current.cookieCriteria.withPatch(patch)
            val previousNames = current.cookieCriteria.ingredients.orEmpty().map { searchIngredientKey(it.name) }.toSet()
            val newIngredients = patch.ingredients.orEmpty().filterNot { searchIngredientKey(it.name) in previousNames }
            val additions = if (matchesIngredientAddCommand(text, newIngredients.map { it.displayName }, language))
                newIngredients else emptyList()
            mutableState.update { state -> state.copy(cookieCriteria = criteria,
                voiceTurns = state.voiceTurns.map { previous ->
                    if (previous.id != turn.id) previous else turn.copy(
                        ingredients = additions.map { it.name }, displayNames = additions.map { it.displayName },
                        processing = false, cookieCriteria = criteria)
                }) }
            if (additions.isNotEmpty()) approveVoiceIngredients()
            if (criteria.missingAttributes().isEmpty()) searchInCookie()
        }
    }

    private fun interpretVoice(text: String) {
        if (text.isBlank() || text.length > INGREDIENT_DESCRIPTION_LIMIT || task.state.value.running) return
        if (!matchesIngredientLanguage(text, voiceLanguage)) {
            mutableState.update { it.copy(inputRevision = it.inputRevision + 1, message = IngredientMessage.Resource(
                if (voiceLanguage == "zh-CN") R.string.cookie_chinese_only else R.string.cookie_english_only)) }
            return
        }
        val language = voiceLanguage
        val previous = state.value.voiceTurn?.displayNames.orEmpty()
        val revision = state.value.inputRevision + 1
        mutableState.update { it.copy(description = "", voiceDraftReady = false, inputRevision = revision,
            candidates = null, message = null) }
        val request = AiRequest(operation = "interpretIngredients", promptVersion = INGREDIENT_VOICE_PROMPT_VERSION,
            context = AiContext(inputRevision = revision), input = buildJsonObject {
                put("transcript", text)
                put("language", language)
                putJsonArray("previousIngredients") { previous.forEach { add(it) } }
            })
        mutableState.update { it.copy(voiceTurns = it.voiceTurns +
            IngredientVoiceTurn(request.requestId, text, emptyList(), language, processing = true)) }
        task.start(request, { state.value.inputRevision == revision && voiceLanguage == language }) { reply ->
            val result = AiResponseParser.voiceIngredients(reply, language)
            mutableState.update { it.copy(voiceTurns = it.voiceTurns.map { turn ->
                if (turn.id != request.requestId) turn else IngredientVoiceTurn(request.requestId, text,
                    result.ingredients.map { item -> item.name }, language, result.ingredients.map { item -> item.displayName })
            }) }
            if (matchesIngredientAddCommand(text, result.ingredients.map { it.displayName }, language)) approveVoiceIngredients()
        }
    }

    private fun approveVoiceIngredients() {
        val turn = state.value.voiceTurn?.takeUnless { it.approved || it.processing || it.ingredients.isEmpty() } ?: return
        val current = state.value.ingredients
        val additions = turn.ingredients.filter { name -> current.none { searchIngredientKey(it) == searchIngredientKey(name) } }
            .distinctBy(::searchIngredientKey)
        if (current.size + additions.size > MAX_INGREDIENTS) {
            mutableState.update { it.copy(message = IngredientMessage.Resource(R.string.ingredients_voice_limit)) }
            return
        }
        if (additions.isNotEmpty()) {
            additions.forEach(::add)
            invalidateResults()
        }
        mutableState.update { it.copy(voiceTurns = it.voiceTurns.map { previous ->
            if (previous.id == turn.id) turn.copy(approved = true, added = additions) else previous
        }) }
    }

    private fun editConditions(id: String, change: (IngredientCandidateDraft) -> IngredientCandidateDraft) {
        val draft = state.value.candidates?.takeIf { it.id == id } ?: return
        task.invalidate()
        mutableState.update { it.copy(candidates = change(draft).copy(revision = draft.revision + 1), message = null) }
    }

    private fun confirmCandidates(id: String, revision: Long) {
        val current = state.value
        val draft = current.candidates?.takeIf { it.id == id && it.revision == revision && it.inputRevision == current.inputRevision } ?: return
        val before = searchKey()
        val names = draft.items.map { localizedIngredientKey(it.name) }
        val merged = (current.ingredients + names).distinctBy(::searchIngredientKey)
        val priority = draft.priorityIngredients.map(::localizedIngredientKey).distinctBy(::searchIngredientKey).toSet()
        val excluded = draft.excludedIngredients.map(::localizedIngredientKey).distinctBy(::searchIngredientKey).toSet()
        val effective = merged.filter { ingredient -> excluded.none { IngredientNameMatcher.matches(ingredient, it) } }
        val minutes = draft.timeInput.trim().toIntOrNull()
        val cuisine = draft.cuisineInput.trim().takeIf(String::isNotEmpty)?.let {
            CatalogTranslations.canonicalName(it, PreferenceOptions.cuisines) ?: it
        }
        val error = when {
            merged.isEmpty() || (!current.discoveryEnabled && names.isEmpty() && !draft.editingConditions) ->
                IngredientMessage.Resource(R.string.status_keep_at_least_one_ingredient_or_add_one_manually)
            ai.ingredientPromptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX) && names.any { name ->
                name.any { it in '\u3400'..'\u9fff' }
            } -> IngredientMessage.Resource(R.string.status_choose_a_matching_ingredient_for_the_highlighted_w)
            names.any { searchIngredientKey(it).isBlank() || it.length > 40 } ->
                IngredientMessage.Resource(R.string.ingredients_candidate_length, 40)
            merged.size > MAX_INGREDIENTS ->
                IngredientMessage.Resource(R.string.ingredients_combined_limit, MAX_INGREDIENTS)
            excluded.any { searchIngredientKey(it).isBlank() || it.length > 40 } || excluded.size > MAX_INGREDIENTS ->
                IngredientMessage.Resource(R.string.ingredients_exclusions_limit, MAX_INGREDIENTS)
            priority.any { name -> excluded.any { IngredientNameMatcher.matches(name, it) } } ->
                IngredientMessage.Resource(R.string.ingredients_priority_exclusion_conflict)
            priority.any { name -> effective.none { searchIngredientKey(it) == searchIngredientKey(name) } } ->
                IngredientMessage.Resource(R.string.ingredients_priority_requires_available)
            effective.isEmpty() -> IngredientMessage.Resource(R.string.ingredients_add_effective_ingredient)
            draft.timeInput.isNotBlank() && (minutes == null || minutes !in 1..1440) ->
                IngredientMessage.Resource(R.string.ingredients_minutes_range, 1440)
            cuisine != null && cuisine.length > 40 ->
                IngredientMessage.Resource(R.string.ingredients_cuisine_length, 40)
            else -> null
        }
        if (error != null) {
            mutableState.value = current.copy(message = error)
            return
        }
        task.invalidate()
        mutableState.value = current.copy(ingredients = merged, candidates = null, message = null,
            searchConditions = IngredientSearchConditions(minutes, draft.inclusive, cuisine, draft.flavors, priority, excluded))
        if (before != searchKey()) invalidateResults()
        else if (priority != current.searchConditions.priorityIngredients) onRecommendationSignals(current.recommendationSignals)
        if (current.discoveryEnabled || draft.editingConditions)
            find(draft.targetOrigin ?: if (draft.editingConditions) current.searchOrigin else IngredientSearchOrigin.DISCOVERY)
    }

    private fun add(value: String) = mutableState.update { state ->
        val ingredient = localizedIngredientKey(value)
        when {
            searchIngredientKey(ingredient).isBlank() -> state.copy(message = IngredientMessage.Text("Enter an ingredient before adding it."))
            ingredient.length > 40 -> state.copy(message = IngredientMessage.Resource(R.string.ingredients_short_name, 40))
            state.ingredients.any { searchIngredientKey(it) == searchIngredientKey(ingredient) } ->
                state.copy(input = "", message = IngredientMessage.Text("That ingredient is already in your list."))
            state.ingredients.size >= MAX_INGREDIENTS ->
                state.copy(message = IngredientMessage.Resource(R.string.ingredients_too_many, MAX_INGREDIENTS))
            else -> state.copy(input = "", ingredients = state.ingredients + ingredient, message = null)
        }
    }
}

private fun localizedIngredientKey(value: String): String {
    val input = normalizeIngredientName(value)
    if (input.none { it in '\u3400'..'\u9fff' }) return input
    return CatalogTranslations.canonicalIngredient(input, selectableIngredients)?.let(::normalizeIngredientName) ?: input
}

internal fun searchIngredientKey(value: String): String = IngredientNameMatcher.canonicalKey(localizedIngredientKey(value))
