package com.group26.aicooking.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.RecommendationSignals
import com.group26.aicooking.domain.model.RecipeHistoryStage
import com.group26.aicooking.domain.model.SavedIngredientSearch
import com.group26.aicooking.domain.repository.BrowseHistoryRepository
import com.group26.aicooking.domain.repository.FavoriteRepository
import com.group26.aicooking.domain.repository.SearchPersonalizationRepository
import com.group26.aicooking.ui.startup.StartupRecommendationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class PersonalizationState(
    val signals: RecommendationSignals = RecommendationSignals(),
    val ready: Boolean = false,
    val failed: Boolean = false,
    val templates: List<SavedIngredientSearch> = emptyList(),
)

class PersonalizationViewModel(favorites: FavoriteRepository, private val history: BrowseHistoryRepository,
    private val search: SearchPersonalizationRepository) : ViewModel() {
    private val records = combine(favorites.observeAll(), history.observe(), history.observeCooking(),
        search.observeFeedback(), search.observeTemplates()) { saved, viewed, cooked, feedback, templates ->
        PersonalizationState(RecommendationSignals(saved.map { it.recipe.id }.toSet(), viewed, cooked, feedback),
            ready = true, templates = templates)
    }
    private data class CookingWrite(val recipeId: String, val sessionId: String, val stage: RecipeHistoryStage, val occurredAt: Long)
    private val failedCookingWrites = MutableStateFlow(emptySet<CookingWrite>())
    val cookingWriteFailures = failedCookingWrites.map { it.size }.distinctUntilChanged()
    private val mutable = MutableStateFlow(PersonalizationState())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    init {
        retry()
    }
    fun retry() {
        job?.cancel()
        mutable.update { it.copy(failed = false) }
        job = viewModelScope.launch {
            try {
                records.collect { mutable.value = it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(failed = true) }
            }
        }
    }
    suspend fun record(recipeId: String, visitId: String, viewedAt: Long) = history.record(recipeId, visitId, viewedAt)
    suspend fun saveTemplate(template: SavedIngredientSearch, create: Boolean) = search.saveTemplate(template, create)
    suspend fun deleteTemplate(id: String) = search.deleteTemplate(id)
    suspend fun setLessRecommended(recipeId: String, value: Boolean) = search.setLessRecommended(recipeId, value)

    fun recordCooking(recipeId: String, sessionId: String, stage: RecipeHistoryStage) {
        saveCooking(CookingWrite(recipeId, sessionId, stage, System.currentTimeMillis()))
    }

    fun retryCookingWrites() {
        val pending = failedCookingWrites.getAndUpdate { emptySet() }
        pending.forEach(::saveCooking)
    }

    private fun saveCooking(write: CookingWrite) {
        viewModelScope.launch {
            try {
                history.recordCooking(write.recipeId, write.sessionId, write.stage, write.occurredAt)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failedCookingWrites.update { it + write }
            }
        }
    }
}

@Composable
internal fun RecordRecipeBrowse(model: PersonalizationViewModel, visitId: String, recipeId: String?, active: Boolean) {
    val viewedAt = rememberSaveable(visitId) { System.currentTimeMillis() }
    var recorded by rememberSaveable(visitId) { mutableStateOf(false) }
    var failed by rememberSaveable(visitId) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(visitId, recipeId, active, retry) {
        if (active && recipeId != null && !recorded) {
            try {
                model.record(recipeId, visitId, viewedAt)
                recorded = true
                failed = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            }
        }
    }
    if (failed) Column {
        Text(stringResource(R.string.recommendation_history_save_failed))
        TextButton({ retry++ }) { Text(stringResource(R.string.preferences_try_again)) }
    }
}

@Composable
internal fun RecommendationReasons(recipeId: String, signals: RecommendationSignals,
    flavors: Set<String> = emptySet(), ingredients: List<String> = emptyList(), modifier: Modifier = Modifier,
    fallback: String? = null, temporaryFlavors: Boolean = false, priorityIngredients: List<String> = emptyList()) {
    val reasons = buildList {
        if (priorityIngredients.isNotEmpty()) add(stringResource(R.string.recommendation_priority_ingredients,
            priorityIngredients.map { catalogLabel(it) }.joinToString()))
        if (ingredients.isNotEmpty()) add(stringResource(R.string.recommendation_ingredients,
            ingredients.map { catalogLabel(it) }.joinToString()))
        if (flavors.isNotEmpty()) add(stringResource(if (temporaryFlavors) R.string.recommendation_temporary_flavors else R.string.recommendation_flavors,
            flavors.sorted().map { appLabel(it) }.joinToString()))
        if (recipeId in signals.favoriteIds) add(stringResource(R.string.recommendation_saved))
        when (signals.historyStage(recipeId)) {
            RecipeHistoryStage.COMPLETED -> add(stringResource(R.string.recommendation_cooking_completed))
            RecipeHistoryStage.STARTED -> add(stringResource(R.string.recommendation_cooking_started))
            RecipeHistoryStage.VIEWED -> add(stringResource(R.string.recommendation_viewed))
            null -> Unit
        }
        if (recipeId in signals.lessRecommendedIds) add(stringResource(R.string.recommendation_feedback_applied))
    }
    val text = reasons.takeIf { it.isNotEmpty() }?.joinToString(" · ") ?: fallback
    if (text != null) Text(text, modifier.testTag("recommendation-reasons-$recipeId"),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun StartupRecommendationReasons(state: StartupRecommendationState) {
    val recipe = state.recipe ?: return
    RecommendationReasons(recipe.id, state.signals, state.matchedFlavors,
        fallback = stringResource(if (state.equivalentCount > 1) R.string.recommendation_random_equal
            else R.string.recommendation_eligible))
}
