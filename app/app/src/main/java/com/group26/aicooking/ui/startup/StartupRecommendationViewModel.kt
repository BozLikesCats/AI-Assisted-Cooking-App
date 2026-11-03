package com.group26.aicooking.ui.startup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.repository.RecipeDataSource
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal fun Recipe.isBreakfast() = category.trim().equals("Breakfast", ignoreCase = true) ||
    tags.any { it.trim().equals("Breakfast", ignoreCase = true) }

// The catalogue uses the historical tag spelling "Desert" for desserts.
internal fun Recipe.isDessert() = category.trim().equals("Dessert", ignoreCase = true) ||
    tags.any { it.trim().equals("Dessert", ignoreCase = true) || it.trim().equals("Desert", ignoreCase = true) }

enum class StartupRecommendationKind(val title: String) {
    BREAKFAST("Breakfast suggestion"), DESSERT("Dessert suggestion"), GENERAL("Recipe suggestion"),
}

internal fun startupRecommendationKind(time: LocalTime) = when (time.hour) {
    in 6..9 -> StartupRecommendationKind.BREAKFAST
    in 0..5, in 15..16, in 21..23 -> StartupRecommendationKind.DESSERT
    else -> StartupRecommendationKind.GENERAL
}

internal fun selectStartupRecipe(recipes: List<Recipe>, time: LocalTime, random: Random = Random.Default): Recipe? =
    recipes.distinctBy { it.id }.filter {
        when (startupRecommendationKind(time)) {
            StartupRecommendationKind.BREAKFAST -> it.isBreakfast()
            StartupRecommendationKind.DESSERT -> it.isDessert()
            StartupRecommendationKind.GENERAL -> !it.isBreakfast()
        }
    }.randomOrNull(random)

enum class StartupRecommendationStatus { IDLE, LOADING, READY, FINISHED }

data class StartupRecommendationState(
    val status: StartupRecommendationStatus,
    val kind: StartupRecommendationKind,
    val recipe: Recipe? = null,
)

/** One Activity-owned launch session. Rotation retains it; a new task/process gets a new instance. */
class StartupRecommendationViewModel(
    private val source: RecipeDataSource,
    enabled: Boolean = true,
    now: () -> LocalTime = { LocalTime.now() },
    private val random: Random = Random.Default,
) : ViewModel() {
    private val launchTime = now()
    private val mutableState = MutableStateFlow(StartupRecommendationState(
        if (enabled) StartupRecommendationStatus.IDLE else StartupRecommendationStatus.FINISHED,
        startupRecommendationKind(launchTime),
    ))
    val state = mutableState.asStateFlow()

    /** Called after preference loading succeeds; repeated resumes never rerun the selection. */
    fun load() {
        if (state.value.status != StartupRecommendationStatus.IDLE) return
        mutableState.value = state.value.copy(status = StartupRecommendationStatus.LOADING)
        viewModelScope.launch {
            val recipe = try {
                selectStartupRecipe(source.getRecipes(), launchTime, random).also {
                    currentCoroutineContext().ensureActive()
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
            if (state.value.status == StartupRecommendationStatus.LOADING) mutableState.value = state.value.copy(
                status = if (recipe == null) StartupRecommendationStatus.FINISHED else StartupRecommendationStatus.READY,
                recipe = recipe,
            )
        }
    }

    /** Consume before navigation so duplicate taps cannot reopen the recipe. */
    fun dismiss(): Recipe? {
        val recipe = state.value.recipe.takeIf { state.value.status == StartupRecommendationStatus.READY }
        mutableState.value = state.value.copy(status = StartupRecommendationStatus.FINISHED, recipe = null)
        return recipe
    }
}
