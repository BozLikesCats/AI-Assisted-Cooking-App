package com.group26.aicooking.ui.planner

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.group26.aicooking.R
import com.group26.aicooking.data.remote.themealdb.CatalogTranslations
import com.group26.aicooking.domain.model.Meal
import com.group26.aicooking.domain.model.MealSlot
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecommendationSignals
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.model.canPlanMeal
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.usecase.preferenceTimeRange
import com.group26.aicooking.domain.usecase.recipesMatchingPreferences
import com.group26.aicooking.ui.components.RecipeImage
import com.group26.aicooking.ui.components.IllustratedEmptyState
import com.group26.aicooking.ui.components.RecipeSearchField
import com.group26.aicooking.ui.components.ScreenList
import com.group26.aicooking.ui.components.recipeTitle
import com.group26.aicooking.ui.personal.PersonalRecipesState
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.recipe.RecipeCollectionAddFooter
import com.group26.aicooking.ui.saved.FavoritesUiState
import com.group26.aicooking.ui.startup.isBreakfast
import com.group26.aicooking.ui.startup.isDessert
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class MealRecipeSource(val label: Int, val tag: String) {
    RECOMMENDED(R.string.planner_recommended, "meal-source-recommended"),
    PERSONAL(R.string.personal_title, "meal-source-personal"),
    SAVED(R.string.nav_saved, "meal-source-saved"),
}

internal fun mealRecommendations(catalog: List<Recipe>, preferences: UserPreferences, meal: Meal,
    signals: RecommendationSignals): List<Recipe> =
    recipesMatchingPreferences(catalog.filter { it.canPlanMeal() }, preferences).sortedWith(
        compareBy<Recipe> { it.mealPriority(meal) }
            .then(compareBy<Recipe, String>(signals.feedbackOrder.then(signals.order)) { it.id }).thenBy { it.title }
    )

private fun Recipe.mealPriority(meal: Meal): Int {
    fun tagged(label: String) = tags.any { it.trim().equals(label, ignoreCase = true) }
    if (category.trim().equals(meal.name, ignoreCase = true) || tagged(meal.name)) return 0
    if (meal == Meal.BREAKFAST) return if (tagged("Brunch")) 1 else 2
    if (isBreakfast() || isDessert() || category.equals("Starter", true) || category.equals("Side", true)) return 3
    if (meal == Meal.DINNER && tagged("DinnerParty")) return 0
    val estimatedLimit = support.estimatedTime?.let(::preferenceTimeRange)?.last
    val quick = !support.stale && (minutes ?: estimatedLimit)?.let { it in 1..29 } == true
    return if (meal == Meal.LUNCH && quick) 1 else 2
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealRecipePicker(
    slot: MealSlot,
    saved: FavoritesUiState,
    personal: PersonalRecipesState,
    state: MealPlanState,
    model: MealPlanViewModel,
    catalog: RecipeDataSource,
    preferences: UserPreferences,
    signals: RecommendationSignals,
    onRetrySaved: () -> Unit,
    onRetryPersonal: () -> Unit,
    onBrowse: () -> Unit,
    onSaved: () -> Unit,
) {
    var queryText by rememberSaveable(slot.id) { mutableStateOf("") }
    var source by rememberSaveable(slot.id) { mutableStateOf(MealRecipeSource.RECOMMENDED) }
    var recommendationRetry by remember(slot.id) { mutableIntStateOf(0) }
    var edit by remember { mutableStateOf<MealPlanEdit?>(null) }
    val recommendation = if (source == MealRecipeSource.RECOMMENDED) {
        val result by produceState<Result<List<Recipe>>?>(null, catalog, preferences, slot.meal, signals, recommendationRetry) {
            value = null
            value = try {
                val recipes = catalog.getRecipes()
                Result.success(withContext(Dispatchers.Default) { mealRecommendations(recipes, preferences, slot.meal, signals) })
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { Result.failure(failure) }
        }
        result
    } else null
    val sourceStatus = when (source) {
        MealRecipeSource.RECOMMENDED -> when {
            recommendation == null -> ContentStatus.LOADING
            recommendation.isFailure -> ContentStatus.ERROR
            else -> ContentStatus.READY
        }
        MealRecipeSource.SAVED -> saved.status
        MealRecipeSource.PERSONAL -> when {
            personal.loading -> ContentStatus.LOADING
            personal.error != null && personal.recipes.isEmpty() -> ContentStatus.ERROR
            else -> ContentStatus.READY
        }
    }
    val ranked = recommendation?.getOrNull().orEmpty()
    val recipes = when (source) {
        MealRecipeSource.RECOMMENDED -> ranked.filter { CatalogTranslations.matchesTitle(it.id, it.title, queryText.trim()) }
        MealRecipeSource.PERSONAL -> personal.copy(query = queryText).visible.map { it.recipe }
        MealRecipeSource.SAVED -> saved.copy(query = queryText).visible.map { it.recipe }
    }
    val choices = recipes.filter { it.canPlanMeal() }
    val emptyCollection = state.status == ContentStatus.READY && sourceStatus == ContentStatus.READY && when (source) {
        MealRecipeSource.PERSONAL -> personal.recipes.isEmpty()
        MealRecipeSource.SAVED -> saved.recipes.isEmpty()
        MealRecipeSource.RECOMMENDED -> false
    }
    ScreenList("meal-recipe-picker", footer = {
        if (emptyCollection) RecipeCollectionAddFooter(
            stringResource(if (source == MealRecipeSource.PERSONAL) R.string.personal_add_recipe else R.string.saved_add_recipe),
            onBrowse, "meal-add-recipe")
    }) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(slotLabel(slot), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                if (!emptyCollection) RecipeSearchField(queryText) { queryText = it }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val colors = SegmentedButtonDefaults.colors(activeContainerColor = MaterialTheme.colorScheme.primaryContainer)
                    MealRecipeSource.entries.forEachIndexed { index, tab ->
                        SegmentedButton(selected = source == tab, onClick = { source = tab },
                            shape = SegmentedButtonDefaults.itemShape(index, MealRecipeSource.entries.size), colors = colors,
                            modifier = Modifier.testTag(tab.tag), icon = {}) {
                            Text(stringResource(tab.label), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        when {
            state.status != ContentStatus.READY -> item { MealPlanStatus(state.status, model::load) }
            sourceStatus == ContentStatus.LOADING -> item { MealPlanStatus(ContentStatus.LOADING) {} }
            sourceStatus == ContentStatus.ERROR -> item {
                Text(stringResource(R.string.planner_recipe_error), color = MaterialTheme.colorScheme.error)
                val retry: () -> Unit = when (source) {
                    MealRecipeSource.RECOMMENDED -> { { recommendationRetry += 1 } }
                    MealRecipeSource.PERSONAL -> onRetryPersonal
                    MealRecipeSource.SAVED -> onRetrySaved
                }
                TextButton(retry) { Text(stringResource(R.string.action_retry)) }
            }
            emptyCollection -> item {
                IllustratedEmptyState(
                    if (source == MealRecipeSource.PERSONAL) Icons.Default.Edit else Icons.Default.Favorite,
                    stringResource(if (source == MealRecipeSource.PERSONAL) R.string.personal_empty else R.string.saved_empty),
                    stringResource(if (source == MealRecipeSource.PERSONAL) R.string.personal_empty_help else R.string.saved_empty_hint))
            }
            choices.isEmpty() -> item {
                Text(stringResource(when {
                    source == MealRecipeSource.RECOMMENDED -> if (ranked.isEmpty()) R.string.startup_no_matches_message
                        else R.string.planner_no_matching_recommendations
                    source == MealRecipeSource.PERSONAL && recipes.isEmpty() -> R.string.personal_no_results
                    recipes.isEmpty() -> R.string.saved_no_results
                    else -> R.string.planner_no_eligible_recipes
                }))
            }
            else -> items(choices, key = { it.id }) { recipe ->
                Surface(onClick = { edit = MealPlanEdit(slot, state.meals[slot], recipe) },
                    modifier = Modifier.fillMaxWidth().testTag("meal-pick-${recipe.id}"),
                    shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RecipeImage(recipe, Modifier.size(52.dp))
                        Text(recipeTitle(recipe), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    edit?.let { MealPlanEditDialog(it, model, { edit = null }, onSaved) }
}
