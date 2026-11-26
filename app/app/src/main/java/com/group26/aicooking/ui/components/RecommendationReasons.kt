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
import com.group26.aicooking.domain.repository.BrowseHistoryRepository
import com.group26.aicooking.domain.repository.FavoriteRepository
import com.group26.aicooking.ui.startup.StartupRecommendationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class PersonalizationState(
    val signals: RecommendationSignals = RecommendationSignals(),
    val ready: Boolean = false,
    val failed: Boolean = false,
)

class PersonalizationViewModel(favorites: FavoriteRepository, private val history: BrowseHistoryRepository) : ViewModel() {
    private val records = combine(favorites.observeAll(), history.observe()) { saved, viewed ->
        RecommendationSignals(saved.map { it.recipe.id }.toSet(), viewed)
    }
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
                records.collect { mutable.value = PersonalizationState(it, ready = true) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.update { it.copy(failed = true) }
            }
        }
    }
    suspend fun record(recipeId: String, visitId: String, viewedAt: Long) = history.record(recipeId, visitId, viewedAt)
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
    fallback: String? = null, temporaryFlavors: Boolean = false) {
    val reasons = buildList {
        if (ingredients.isNotEmpty()) add(stringResource(R.string.recommendation_ingredients,
            ingredients.map { catalogLabel(it) }.joinToString()))
        if (flavors.isNotEmpty()) add(stringResource(if (temporaryFlavors) R.string.recommendation_temporary_flavors else R.string.recommendation_flavors,
            flavors.sorted().map { appLabel(it) }.joinToString()))
        if (recipeId in signals.favoriteIds) add(stringResource(R.string.recommendation_saved))
        if (signals.lastViewed.containsKey(recipeId)) add(stringResource(R.string.recommendation_viewed))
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
