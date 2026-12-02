package com.group26.aicooking.ui.whatcanicook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.group26.aicooking.R
import com.group26.aicooking.ai.CookieSearchCriteria
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.toDisplayRecipe
import com.group26.aicooking.ui.components.LoadingState
import com.group26.aicooking.ui.components.Notice
import com.group26.aicooking.ui.components.SecondaryAction
import com.group26.aicooking.ui.components.appLabel
import com.group26.aicooking.ui.components.catalogLabel
import com.group26.aicooking.ui.components.chineseUi
import com.group26.aicooking.ui.recipe.CollectionRecipeCard

@Composable
internal fun cookieSearchReply(criteria: CookieSearchCriteria): String {
    val separator = if (chineseUi()) "、" else ", "
    val any = stringResource(R.string.pantry_filter_any)
    val values = buildList {
        criteria.ingredients?.let { add(it.joinToString(separator) { item -> item.displayName }.ifBlank { any }) }
        criteria.cuisines?.let { add(it.map { value -> catalogLabel(value) }.joinToString(separator).ifBlank { any }) }
        criteria.time?.let { time ->
            val min = time.minMinutes
            val max = time.maxMinutes
            add(when {
                min != null && max != null -> stringResource(R.string.cookie_search_time_range, min, max)
                min != null -> stringResource(R.string.cookie_search_time_min, min)
                max != null -> stringResource(R.string.cookie_search_time_max, max)
                else -> any
            })
        }
        listOf(criteria.difficulties, criteria.flavors, criteria.diets).forEach { options ->
            options?.let { add(it.map { option -> appLabel(option) }.joinToString(separator).ifBlank { any }) }
        }
    }
    val remaining = criteria.missingAttributes()
    val summary = if (values.isEmpty()) null else stringResource(R.string.cookie_search_understood, values.joinToString(" · "))
    val question = if (remaining.isEmpty()) stringResource(R.string.cookie_search_automatic)
        else stringResource(R.string.cookie_search_followup, remaining.map { stringResource(it.label) }.joinToString(separator))
    return listOfNotNull(summary, question).joinToString("\n")
}

internal fun LazyListScope.cookieSearchResults(
    state: IngredientsUiState,
    onRetry: () -> Unit,
    recipeDetail: (String) -> Recipe?,
    onRecipe: (Recipe) -> Unit,
) {
    val results = state.results.orEmpty()
    val waiting = state.loading || (state.pendingCount > 0 && state.batchError == null)
    val failed = state.errorMessage != null || state.batchError != null
    item(key = "cookie-search-heading") {
        Column(Modifier.testTag("cookie-search-results").semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.cookie_search_results), Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium)
            if (state.unsupportedCuisines.isNotEmpty()) Notice(stringResource(R.string.browse_unsupported_cuisines,
                state.unsupportedCuisines.map { catalogLabel(it) }.joinToString()))
            when {
                failed -> {
                    Text(stringResource(R.string.cookie_search_failed))
                    SecondaryAction(stringResource(R.string.preferences_try_again), onRetry)
                }
                waiting -> LoadingState(stringResource(R.string.ingredients_checking_recipes))
                results.isEmpty() -> Text(stringResource(R.string.cookie_search_no_results))
                else -> Text(stringResource(R.string.ingredients_confirmed_results, results.size),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    items(results, key = { "cookie-recipe-${it.recipe.id}" }) { match ->
        val recipe = recipeDetail(match.recipe.id) ?: match.recipe.toDisplayRecipe()
        Column(Modifier.animateItem()) {
            CollectionRecipeCard(recipe, selectedFlavors = state.activeSearchPreferences.flavors) { onRecipe(recipe) }
        }
    }
}
