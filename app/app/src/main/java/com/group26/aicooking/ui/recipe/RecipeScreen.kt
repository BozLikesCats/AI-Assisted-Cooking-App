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
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.prototype.PrototypeRecipe

@Composable
fun RecipeScreen(state: RecipeUiState, onEvent: (RecipeEvent) -> Unit,
    preferenceSummary: String? = null, currentPreviewId: String? = null, onResume: (String) -> Unit = {},
    onRecipe: (Recipe) -> Unit) {
    ScreenList("recipes-screen") {
        item { DemoBanner("Local recipe samples / registered snapshots · no live list") }
        item { PageHeading("Find your next favorite", "The recipe table", "Simple ideas for everyday cooking.") }
        preferenceSummary?.let { item { Text(it, style = MaterialTheme.typography.bodyMedium) } }
        currentPreviewId?.let { item { SecondaryAction("Return to current demo", { onResume(it) }) } }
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
                item { Text("${state.visibleRecipes.size} recipes · local samples / registered snapshots", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (state.visibleRecipes.isEmpty()) item { EmptyState("No recipes found", "Try another name or choose a different category.") }
                state.visibleRecipes.forEach { recipe -> item(key = recipe.id) { RecipeCard(recipe, { onRecipe(recipe) }) } }
                item { TextButton({ onEvent(RecipeEvent.PreviewError) }) { Text("Preview loading error") } }
            }
        }
    }
}

@Composable
fun RecipeDetailScreen(recipe: Recipe?, loading: Boolean, source: PrototypeRecipe? = null,
    imageUnavailable: Boolean = false, onRetryImage: () -> Unit = {},
    preparing: Boolean = false, onFinishPreparing: () -> Unit = {},
    preparationControls: (@Composable () -> Unit)? = null, rawSourceTags: String? = null, onStart: (Recipe) -> Unit) {
    ScreenList("recipe-detail-screen") {
        if (loading) item { LoadingState() }
        else if (recipe == null) item { EmptyState("Recipe unavailable", "Return to the recipe table and choose a sample recipe.") }
        else {
            item { DemoBanner(source?.source ?: "Local recipe sample") }
            item {
                if (imageUnavailable) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EmptyState("Image unavailable · sample", "The recipe title, original text and Review action remain available.")
                    SecondaryAction("Restore sample illustration", onRetryImage)
                } else Column {
                    RecipeArtwork(recipe, Modifier.fillMaxWidth().height(218.dp))
                    Text("Local illustration · not a source photograph", style = MaterialTheme.typography.labelSmall)
                }
            }
            item { PageHeading("${recipe.category} · ${recipe.minutes?.let { "$it min" } ?: "Total time unknown"} · ${recipe.cuisine}", recipe.title, recipe.description) }
            if (preparing) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LoadingState("Preparing steps · fixed sample display, no AI request")
                    SecondaryAction("Show prepared sample", onFinishPreparing)
                }
            }
            item { PrimaryAction("Review & start", { onStart(recipe) }, Modifier.testTag("start-cooking"), enabled = !preparing) }
            if (preparationControls != null) item { preparationControls() }
            item { Notice("Review all instructions against the source. Timers remain a static demonstration; accepting a draft does not confirm a physical condition.") }
            val metadata = source ?: PrototypeFixtures.recipe(recipe)
            item { Text("${metadata.source}\nVersion: ${metadata.version}", style = MaterialTheme.typography.bodyMedium) }
            rawSourceTags?.takeIf { it.isNotBlank() }?.let { tags -> item { Text("Source tags (not reviewed for dietary filtering): $tags") } }
            metadata.preparationNotice?.let { item { Notice(it) } }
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
            item { Text("Original instructions", style = MaterialTheme.typography.titleLarge) }
            item { Text(metadata.rawText, Modifier.testTag("detail-original")) }
        }
    }
}
