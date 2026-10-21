package com.group26.aicooking.ui.recipe

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.prototype.PrototypeRecipe

@Composable
fun RecipeScreen(state: RecipeUiState, onEvent: (RecipeEvent) -> Unit,
    currentPreviewId: String? = null, onResume: (String) -> Unit = {}, onIngredients: () -> Unit,
    onRecipe: (Recipe) -> Unit) {
    val filtered = state.query.isNotBlank() || state.category != "All"
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxWidth().testTag("recipes-screen").semantics {
            stateDescription = when (state.status) {
                ContentStatus.LOADING -> "Loading recipes"
                ContentStatus.READY -> "Recipes loaded"
                ContentStatus.ERROR -> "Recipes unavailable"
            }
        },
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!filtered) item(key = "ingredients") { IngredientsShortcut(onIngredients) }
            currentPreviewId?.let { id -> item(key = "resume") {
                SecondaryAction("Continue cooking", { onResume(id) })
            } }
            item(key = "search") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecipeSearchField(state.query) { onEvent(RecipeEvent.Search(it)) }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.categories.forEach { category ->
                            val selected = state.category == category
                            FilterChip(selected, { onEvent(RecipeEvent.SelectCategory(category)) },
                                label = { Text(category, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium) },
                                leadingIcon = if (selected) { { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) } } else null,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("recipe-category-$category"),
                                shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = colors.surface, labelColor = colors.onSurfaceVariant,
                                    selectedContainerColor = colors.primary, selectedLabelColor = colors.onPrimary,
                                    selectedLeadingIconColor = colors.onPrimary),
                                border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant))
                        }
                    }
                }
            }
            item(key = "collection-heading") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (filtered) "Search results" else "Recipe collection",
                        Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    if (filtered) TextButton({
                        onEvent(RecipeEvent.ClearFilters)
                    }, Modifier.testTag("clear-recipe-filters")) { Text("Clear filters") }
                    else IconButton({ onEvent(RecipeEvent.Retry) }, Modifier.testTag("refresh-recipes"),
                        enabled = state.status != ContentStatus.LOADING) { Icon(Icons.Default.Refresh, "Refresh recipes") }
                }
            }
            when (state.status) {
                ContentStatus.LOADING -> item { LoadingState("Loading recipes…") }
                ContentStatus.ERROR -> item { ErrorState(message = "Check your connection and try again.") { onEvent(RecipeEvent.Retry) } }
                ContentStatus.READY -> {
                    if (state.visibleRecipes.isEmpty()) item { EmptyState("No recipes found", "Try another name or clear the filters.") }
                    items(state.visibleRecipes, key = { it.id }) { recipe ->
                        CollectionRecipeCard(recipe) { onRecipe(recipe) }
                    }
                }
            }
        }
    }
}

@Composable
private fun IngredientsShortcut(onClick: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    Card(onClick, Modifier.fillMaxWidth().testTag("home-ingredients"), shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary)) {
        BoxWithConstraints(Modifier.padding(20.dp)) {
            val showArtwork = maxWidth >= 310.dp && fontScale <= 1.2f
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Cook with what\nyou have.", style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
                        fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.5).sp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Choose ingredients", Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.labelLarge)
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                    }
                }
                if (showArtwork) {
                    Image(painterResource(R.drawable.ic_cooking), null, Modifier.size(76.dp).clip(RoundedCornerShape(24.dp)))
                }
            }
        }
    }
}

@Composable
private fun CollectionRecipeCard(recipe: Recipe, onClick: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    Card(onClick, Modifier.fillMaxWidth().testTag("recipe-card-${recipe.id}"),
        shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        BoxWithConstraints(Modifier.padding(12.dp)) {
            if (maxWidth < 300.dp || fontScale > 1.2f) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RecipeImage(recipe, Modifier.fillMaxWidth().height(120.dp))
                    CollectionRecipeInfo(recipe)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    RecipeImage(recipe, Modifier.size(100.dp))
                    Column(Modifier.weight(1f)) { CollectionRecipeInfo(recipe) }
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun CollectionRecipeInfo(recipe: Recipe) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (recipe.category.isNotBlank()) Text(recipe.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(recipe.title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp))
        val metadata = listOfNotNull(recipe.cuisine.takeIf { it.isNotBlank() }, recipe.minutes?.let { "$it min" }).joinToString(" · ")
        if (metadata.isNotBlank()) Text(metadata, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun RecipeDetailScreen(recipe: Recipe?, loading: Boolean, source: PrototypeRecipe? = null,
    loadFailed: Boolean = false, onRetry: () -> Unit = {},
    imageUnavailable: Boolean = false, onRetryImage: () -> Unit = {},
    preparing: Boolean = false, onFinishPreparing: () -> Unit = {},
    preparationControls: (@Composable () -> Unit)? = null, rawSourceTags: String? = null, onStart: (Recipe) -> Unit) {
    ScreenList("recipe-detail-screen") {
        if (loading) item { LoadingState("Loading recipe…") }
        else if (loadFailed) item { ErrorState("Recipe could not be loaded", "Check your connection and try again.", onRetry = onRetry) }
        else if (recipe == null) item { EmptyState("Recipe unavailable", "Return to Browse and choose another recipe.") }
        else {
            item { DemoBanner(if (recipe.id.startsWith("themealdb-")) "TheMealDB" else source?.source ?: "Local recipe sample") }
            item {
                if (imageUnavailable) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EmptyState("Image unavailable · sample", "The recipe title, original text and Review action remain available.")
                    SecondaryAction("Restore sample illustration", onRetryImage)
                } else Column {
                    RecipeImage(recipe, Modifier.fillMaxWidth().height(218.dp))
                    if (recipe.id.startsWith("demo-")) Text("Local illustration · not a source photograph", style = MaterialTheme.typography.labelSmall)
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
