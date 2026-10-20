package com.group26.aicooking.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.recipe.RecipeUiState

@Composable
fun HomeScreen(state: RecipeUiState, onBrowse: () -> Unit, onIngredients: () -> Unit, onRecipe: (Recipe) -> Unit, onRetry: () -> Unit) {
    ScreenList("home-screen") {
        item { DemoBanner() }
        item { PageHeading("A little help in the kitchen", "Good food.\nOne step at a time.", "Find something you love, then cook with a little more confidence.") }
        item {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("What’s in your kitchen?", style = MaterialTheme.typography.titleLarge)
                    Text("Start with the ingredients you have.", color = MaterialTheme.colorScheme.onPrimaryContainer)
                    PrimaryAction("What can I cook?", onIngredients)
                }
            }
        }
        item { SecondaryAction("Browse recipes", onBrowse) }
        item { Text("A little inspiration", style = MaterialTheme.typography.titleLarge) }
        when (state.status) {
            ContentStatus.LOADING -> item { LoadingState() }
            ContentStatus.ERROR -> item { ErrorState(onRetry = onRetry) }
            ContentStatus.READY -> {
                if (state.recipes.isEmpty()) item { EmptyState("No recipes yet", "The sample collection is empty.") }
                state.recipes.take(2).forEach { recipe -> item(key = recipe.id) { RecipeCard(recipe, { onRecipe(recipe) }) } }
            }
        }
    }
}
