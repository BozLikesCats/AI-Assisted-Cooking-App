package com.group26.aicooking.ui.planner

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.MealSlot
import com.group26.aicooking.domain.model.canPlanMeal
import com.group26.aicooking.ui.components.RecipeImage
import com.group26.aicooking.ui.components.RecipeSearchField
import com.group26.aicooking.ui.components.ScreenList
import com.group26.aicooking.ui.components.recipeTitle
import com.group26.aicooking.ui.personal.PersonalRecipesState
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.saved.FavoritesUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealRecipePicker(
    slot: MealSlot,
    saved: FavoritesUiState,
    personal: PersonalRecipesState,
    state: MealPlanState,
    model: MealPlanViewModel,
    onRetrySaved: () -> Unit,
    onRetryPersonal: () -> Unit,
    onSaved: () -> Unit,
) {
    var queryText by rememberSaveable(slot.id) { mutableStateOf("") }
    var showSaved by rememberSaveable(slot.id) { mutableStateOf(false) }
    var edit by remember { mutableStateOf<MealPlanEdit?>(null) }
    val sourceStatus = if (showSaved) saved.status else when {
        personal.loading -> ContentStatus.LOADING
        personal.error != null && personal.recipes.isEmpty() -> ContentStatus.ERROR
        else -> ContentStatus.READY
    }
    val recipes = if (showSaved) saved.copy(query = queryText).visible.map { it.recipe }
        else personal.copy(query = queryText).visible.map { it.recipe }
    val choices = recipes.filter { it.canPlanMeal() }
    val emptyCollection = if (showSaved) saved.recipes.isEmpty() else personal.recipes.isEmpty()
    ScreenList("meal-recipe-picker") {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(slotLabel(slot), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                RecipeSearchField(queryText) { queryText = it }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val colors = SegmentedButtonDefaults.colors(activeContainerColor = MaterialTheme.colorScheme.primaryContainer)
                    SegmentedButton(selected = !showSaved, onClick = { showSaved = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2), colors = colors,
                        modifier = Modifier.testTag("meal-source-personal"),
                        icon = { Icon(Icons.Default.Person, null, Modifier.size(18.dp)) }) {
                        Text(stringResource(R.string.personal_title))
                    }
                    SegmentedButton(selected = showSaved, onClick = { showSaved = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2), colors = colors,
                        modifier = Modifier.testTag("meal-source-saved"),
                        icon = { Icon(Icons.Default.FavoriteBorder, null, Modifier.size(18.dp)) }) {
                        Text(stringResource(R.string.saved_title))
                    }
                }
            }
        }
        when {
            state.status != ContentStatus.READY -> item { MealPlanStatus(state.status, model::load) }
            sourceStatus == ContentStatus.LOADING -> item { MealPlanStatus(ContentStatus.LOADING) {} }
            sourceStatus == ContentStatus.ERROR -> item {
                Text(stringResource(R.string.planner_recipe_error), color = MaterialTheme.colorScheme.error)
                TextButton(if (showSaved) onRetrySaved else onRetryPersonal) { Text(stringResource(R.string.action_retry)) }
            }
            choices.isEmpty() -> item {
                Text(stringResource(when {
                    emptyCollection -> if (showSaved) R.string.saved_empty else R.string.personal_empty
                    recipes.isEmpty() -> if (showSaved) R.string.saved_no_results else R.string.personal_no_results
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
