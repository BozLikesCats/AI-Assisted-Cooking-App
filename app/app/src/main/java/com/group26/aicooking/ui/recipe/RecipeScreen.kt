package com.group26.aicooking.ui.recipe

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.components.*

@Composable
fun RecipeScreen(state: RecipeUiState, onEvent: (RecipeEvent) -> Unit, onRecipe: (Recipe) -> Unit) {
    ScreenList("recipes-screen") {
        item { DemoBanner() }
        item { PageHeading("Find your next favorite", "The recipe table", "Simple ideas for everyday cooking.") }
        item {
            RecipeSearchField(state.query) { onEvent(RecipeEvent.Search(it)) }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.categories.forEach { category -> PreferenceOption(category, state.category == category) { onEvent(RecipeEvent.SelectCategory(category)) } }
            }
        }
        when (state.status) {
            ContentStatus.LOADING -> item { LoadingState() }
            ContentStatus.ERROR -> item { ErrorState { onEvent(RecipeEvent.Retry) } }
            ContentStatus.READY -> {
                item { Text("${state.visibleRecipes.size} sample recipes", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (state.visibleRecipes.isEmpty()) item { EmptyState("No recipes found", "Try another name or choose a different category.") }
                state.visibleRecipes.forEach { recipe -> item(key = recipe.id) { RecipeCard(recipe, { onRecipe(recipe) }) } }
                item { TextButton({ onEvent(RecipeEvent.PreviewError) }) { Text("Preview loading error") } }
            }
        }
    }
}

@Composable
fun RecipeDetailScreen(recipe: Recipe?, loading: Boolean, onStart: (Recipe) -> Unit) {
    ScreenList("recipe-detail-screen") {
        if (loading) item { LoadingState() }
        else if (recipe == null) item { EmptyState("Recipe unavailable", "Return to the recipe table and choose a sample recipe.") }
        else {
            item { DemoBanner() }
            item { RecipeArtwork(recipe, Modifier.fillMaxWidth().height(218.dp)) }
            item { PageHeading("${recipe.category} · ${recipe.minutes} min · ${recipe.cuisine}", recipe.title, recipe.description) }
            item { PrimaryAction("Start cooking", { onStart(recipe) }, Modifier.testTag("start-cooking")) }
            item { Notice("Illustrative recipe and timing for this UI prototype. Live recipes and AI review will be connected later.") }
            item { Text("On the counter", style = MaterialTheme.typography.titleLarge) }
            item {
                Surface(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        recipe.ingredients.forEach { ingredient ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text(ingredient.name.replaceFirstChar { it.uppercase() }, Modifier.weight(1f))
                                Text(ingredient.amount, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            item { Text("The cooking plan", style = MaterialTheme.typography.titleLarge) }
            recipe.steps.forEachIndexed { index, step -> item(key = step.id) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("%02d".format(index + 1), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                    Text(step.instruction, Modifier.weight(1f))
                }
            } }
        }
    }
}
