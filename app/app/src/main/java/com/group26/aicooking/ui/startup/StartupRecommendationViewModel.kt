package com.group26.aicooking.ui.startup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecommendationSignals
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.usecase.RecipeDetailStatus
import com.group26.aicooking.domain.usecase.SpecialRequirementEvaluator
import com.group26.aicooking.domain.usecase.recipesMatchingPreferences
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

private fun RecommendationSignals.excludedRecipeIds(): Set<String> = favoriteIds + lessRecommendedIds

internal fun selectStartupRecipe(recipes: List<Recipe>, time: LocalTime, random: Random = Random.Default,
    signals: RecommendationSignals = RecommendationSignals()): Recipe? {
    val excluded = signals.excludedRecipeIds()
    return startupRecommendationCandidates(recipes.filterNot { it.id in excluded }, time).randomOrNull(random)
}

private fun startupRecommendationCandidates(recipes: List<Recipe>, time: LocalTime): List<Recipe> {
    val distinct = recipes.distinctBy { it.id }
    return distinct.filter { it.matchesStartupTime(time) }.ifEmpty { distinct }
}

enum class StartupRecommendationStatus { IDLE, LOADING, READY, NO_MATCH, NO_ALTERNATIVE, FAILED, FINISHED }

data class StartupRecommendationState(
    val status: StartupRecommendationStatus,
    val kind: StartupRecommendationKind,
    val recipe: Recipe? = null,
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
    private val mutableState = MutableStateFlow(StartupRecommendationState(
        if (enabled) StartupRecommendationStatus.IDLE else StartupRecommendationStatus.FINISHED,
        startupRecommendationKind(now()),
    ))
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null
    private var loadedPreferences: UserPreferences? = null
    private var excludedRecipeIds = emptySet<String>()
    private var pickingAnother = false
    private val shownRecipeIds = mutableSetOf<String>()

    /** Refresh an unconsumed suggestion when the inputs to selection change. */
    fun load(preferences: UserPreferences, signals: RecommendationSignals = RecommendationSignals()) {
        val excluded = signals.excludedRecipeIds()
        if (state.value.status == StartupRecommendationStatus.FINISHED ||
            loadedPreferences == preferences && excludedRecipeIds == excluded && state.value.status != StartupRecommendationStatus.IDLE) return
        request(preferences, excluded = excluded)
    }

    fun recommendAnother(preferences: UserPreferences, signals: RecommendationSignals? = null) {
        if (state.value.status == StartupRecommendationStatus.LOADING) return
        request(preferences, manual = true, excluded = signals?.excludedRecipeIds() ?: excludedRecipeIds)
    }

    private fun request(preferences: UserPreferences, manual: Boolean = false, excluded: Set<String>) {
        val samePreferences = loadedPreferences == preferences
        val previous = state.value
        val current = previous.recipe?.takeIf { samePreferences && it.id !in excluded }
        val pickAnother = manual || (samePreferences && pickingAnother)
        val time = now()
        loadJob?.cancel()
        if (!samePreferences) shownRecipeIds.clear()
        val shown = shownRecipeIds.toSet()
        pickingAnother = pickAnother
        loadedPreferences = preferences
        excludedRecipeIds = excluded
        mutableState.value = previous.copy(status = StartupRecommendationStatus.LOADING, recipe = current)
        loadJob = viewModelScope.launch {
            val result = try {
                val recipes = source.getRecipes()
                withContext(Dispatchers.Default) {
                    val eligible = recipesMatchingPreferences(recipes.filterNot { it.id in excluded }, preferences).filter {
                        SpecialRequirementEvaluator.evaluate(it, preferences.specialRequirements) == RecipeDetailStatus.MATCH
                    }
                    val validCurrent = eligible.firstOrNull { it.id == current?.id }
                    val candidates = startupRecommendationCandidates(eligible.filterNot { it.id in shown }, time)
                    val retained = validCurrent.takeUnless { pickAnother }
                    val recipe = retained ?: candidates.randomOrNull(random) ?: validCurrent
                    val status = when {
                        retained != null && previous.status == StartupRecommendationStatus.NO_ALTERNATIVE && candidates.isEmpty() ->
                            StartupRecommendationStatus.NO_ALTERNATIVE
                        retained != null || candidates.isNotEmpty() -> StartupRecommendationStatus.READY
                        validCurrent != null || eligible.any { it.id in shown } -> StartupRecommendationStatus.NO_ALTERNATIVE
                        else -> StartupRecommendationStatus.NO_MATCH
                    }
                    val kind = when {
                        recipe == null -> startupRecommendationKind(time)
                        recipe.id == current?.id -> previous.kind
                        !recipe.matchesStartupTime(time) -> StartupRecommendationKind.PREFERENCES
                        else -> startupRecommendationKind(time)
                    }
                    StartupRecommendationState(status,
                        kind, recipe, recipe?.support?.matchedFlavors(preferences.flavors).orEmpty(),
                        if (retained == null) candidates.size else previous.equivalentCount)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { state.value.copy(status = if (pickAnother) StartupRecommendationStatus.FAILED else StartupRecommendationStatus.FINISHED) }
            currentCoroutineContext().ensureActive()
            if (state.value.status == StartupRecommendationStatus.LOADING) {
                pickingAnother = false
                if (result.status == StartupRecommendationStatus.READY) result.recipe?.let { shownRecipeIds.add(it.id) }
                mutableState.value = result
            }
        }
    }

    /** Consume before navigation so duplicate taps cannot reopen the recipe. */
    fun dismiss(): Recipe? {
        loadJob?.cancel()
        pickingAnother = false
        val recipe = state.value.recipe
        mutableState.value = state.value.copy(status = StartupRecommendationStatus.FINISHED, recipe = null)
        return recipe
    }
}
