package com.group26.aicooking.ui.startup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecommendationSignals
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.usecase.checkRecipePreferences
import com.group26.aicooking.domain.usecase.RecipeDetailStatus
import com.group26.aicooking.domain.usecase.matchesCuisine
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun Recipe.isBreakfast() = category.trim().equals("Breakfast", ignoreCase = true) ||
    tags.any { it.trim().equals("Breakfast", ignoreCase = true) }

// The catalogue uses the historical tag spelling "Desert" for desserts.
internal fun Recipe.isDessert() = category.trim().equals("Dessert", ignoreCase = true) ||
    tags.any { it.trim().equals("Dessert", ignoreCase = true) || it.trim().equals("Desert", ignoreCase = true) }

enum class StartupRecommendationKind(val title: String) {
    BREAKFAST("Breakfast suggestion"), DESSERT("Dessert suggestion"), GENERAL("Recipe suggestion"),
    PREFERENCES("A recipe for you"),
}

internal fun startupRecommendationKind(time: LocalTime) = when (time.hour) {
    in 6..9 -> StartupRecommendationKind.BREAKFAST
    in 0..5, in 15..16, in 21..23 -> StartupRecommendationKind.DESSERT
    else -> StartupRecommendationKind.GENERAL
}

internal fun Recipe.matchesStartupTime(time: LocalTime) = when (startupRecommendationKind(time)) {
    StartupRecommendationKind.BREAKFAST -> isBreakfast()
    StartupRecommendationKind.DESSERT -> isDessert()
    else -> !isBreakfast()
}

/** Use the same saved fields and evidence checks as the preference page and Browse. */
internal fun preferredStartupRecipes(recipes: List<Recipe>, preferences: UserPreferences) = recipes.distinctBy { it.id }.filter { recipe ->
    (preferences.cuisines.isEmpty() || preferences.cuisines.any { area ->
        PreferenceOptions.cuisines.any { it.equals(area.trim(), true) } && recipe.matchesCuisine(area)
    }) && checkRecipePreferences(recipe, preferences).first == RecipeDetailStatus.MATCH
}

/** Time is a preference within an already filtered pool, never a reason to bypass account preferences. */
internal fun selectStartupRecipe(recipes: List<Recipe>, time: LocalTime, random: Random = Random.Default,
    signals: RecommendationSignals = RecommendationSignals()): Recipe? =
    startupRecommendationCandidates(recipes, time, signals).randomOrNull(random)

private fun startupRecommendationCandidates(recipes: List<Recipe>, time: LocalTime,
    signals: RecommendationSignals): List<Recipe> {
    val distinct = recipes.distinctBy { it.id }
    val pool = distinct.filter { it.matchesStartupTime(time) }.ifEmpty { distinct }
    val order = Comparator<Recipe> { left, right -> signals.order.compare(left.id, right.id) }
    val best = pool.minWithOrNull(order) ?: return emptyList()
    return pool.filter { order.compare(it, best) == 0 }
}

enum class StartupRecommendationStatus { IDLE, LOADING, READY, NO_MATCH, NO_ALTERNATIVE, FAILED, FINISHED }

data class StartupRecommendationState(
    val status: StartupRecommendationStatus,
    val kind: StartupRecommendationKind,
    val recipe: Recipe? = null,
    val signals: RecommendationSignals = RecommendationSignals(),
    val matchedFlavors: Set<String> = emptySet(),
    val equivalentCount: Int = 0,
)

/** One Activity-owned launch session. Rotation retains it; a new task/process gets a new instance. */
class StartupRecommendationViewModel(
    private val source: RecipeDataSource,
    enabled: Boolean = true,
    private val now: () -> LocalTime = { LocalTime.now() },
    private val random: Random = Random.Default,
) : ViewModel() {
    private val launchTime = now()
    private val mutableState = MutableStateFlow(StartupRecommendationState(
        if (enabled) StartupRecommendationStatus.IDLE else StartupRecommendationStatus.FINISHED,
        startupRecommendationKind(launchTime),
    ))
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null
    private var loadedPreferences: UserPreferences? = null
    private var loadedSignals = RecommendationSignals()

    /** Repeated resumes reuse the result; saved preference changes refresh an unconsumed suggestion. */
    fun load(preferences: UserPreferences, signals: RecommendationSignals = RecommendationSignals()) {
        if (state.value.status == StartupRecommendationStatus.FINISHED ||
            loadedPreferences == preferences && loadedSignals == signals && state.value.status != StartupRecommendationStatus.IDLE) return
        request(preferences, launchTime, signals = signals)
    }

    fun recommendAnother(preferences: UserPreferences, signals: RecommendationSignals = loadedSignals) {
        if (state.value.status == StartupRecommendationStatus.LOADING) return
        request(preferences, now(), manual = true, signals = signals)
    }

    private fun request(preferences: UserPreferences, time: LocalTime, manual: Boolean = false,
        signals: RecommendationSignals = RecommendationSignals()) {
        val previous = state.value.recipe.takeIf { manual && loadedPreferences == preferences }
        loadJob?.cancel()
        loadedPreferences = preferences
        loadedSignals = signals
        mutableState.value = state.value.copy(status = StartupRecommendationStatus.LOADING, recipe = previous)
        loadJob = viewModelScope.launch {
            val result = try {
                val recipes = source.getRecipes()
                withContext(Dispatchers.Default) {
                    val eligible = preferredStartupRecipes(recipes, preferences)
                    val candidates = startupRecommendationCandidates(eligible.filterNot { it.id == previous?.id }, time, signals)
                    val next = candidates.randomOrNull(random)
                    val recipe = next ?: eligible.firstOrNull { it.id == previous?.id }
                    val status = when {
                        next != null -> StartupRecommendationStatus.READY
                        recipe != null -> StartupRecommendationStatus.NO_ALTERNATIVE
                        else -> StartupRecommendationStatus.NO_MATCH
                    }
                    StartupRecommendationState(status,
                        if (recipe != null && !recipe.matchesStartupTime(time)) StartupRecommendationKind.PREFERENCES
                        else startupRecommendationKind(time), recipe, signals,
                        recipe?.support?.matchedFlavors(preferences.flavors).orEmpty(), candidates.size)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { state.value.copy(status = if (manual) StartupRecommendationStatus.FAILED else StartupRecommendationStatus.FINISHED) }
            currentCoroutineContext().ensureActive()
            if (state.value.status == StartupRecommendationStatus.LOADING) mutableState.value = result
        }
    }

    /** Consume before navigation so duplicate taps cannot reopen the recipe. */
    fun dismiss(): Recipe? {
        loadJob?.cancel()
        val recipe = state.value.recipe
        mutableState.value = state.value.copy(status = StartupRecommendationStatus.FINISHED, recipe = null)
        return recipe
    }
}
