package com.group26.aicooking.ui.recipe

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.timeLabel
import com.group26.aicooking.domain.model.PreferenceIssue
import com.group26.aicooking.domain.model.PreferenceIssueKind
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.prototype.PrototypeRecipe

internal fun PreferenceIssue.description(): String = "$condition — " + when (kind) {
    PreferenceIssueKind.UNKNOWN_TIME -> "total time is unknown"
    PreferenceIssueKind.INVALID_TIME -> "total time is invalid"
    PreferenceIssueKind.MISSING_NUTRITION -> "nutrition data is unavailable"
    PreferenceIssueKind.MISSING_INGREDIENTS -> "ingredients are missing"
    PreferenceIssueKind.UNKNOWN_INGREDIENT -> "unrecognized ingredients: ${ingredients.joinToString()}"
    PreferenceIssueKind.AMBIGUOUS_INGREDIENT -> "unclear ingredients: ${ingredients.joinToString()}"
    PreferenceIssueKind.MISSING_DETAIL -> "recipe details are unavailable"
    PreferenceIssueKind.UNKNOWN_OPTION -> "this option is not recognized"
    PreferenceIssueKind.INVALID_NUTRITION -> "nutrition values are invalid"
    PreferenceIssueKind.MISSING_PORTION -> "the serving basis is missing or invalid"
    PreferenceIssueKind.STALE_SUPPLEMENT -> "supplementary data does not match this recipe version"
    PreferenceIssueKind.UNKNOWN_FLAVOR -> "flavor information is unavailable"
}

@Composable
fun RecipeScreen(state: RecipeUiState, onEvent: (RecipeEvent) -> Unit,
    currentPreviewId: String? = null, onResume: (String) -> Unit = {}, onIngredients: () -> Unit,
    onPreferences: () -> Unit = {},
    onRecipe: (Recipe) -> Unit) {
    val searchFiltered = state.query.isNotBlank() || state.category != "All"
    val filtered = searchFiltered || state.hasPreferenceFilters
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
                    RecipeCategoryFilter(state.categories, state.category) { onEvent(RecipeEvent.SelectCategory(it)) }
                }
            }
            if (state.hasPreferenceFilters || state.unappliedPreferences.isNotEmpty()) item(key = "preferences") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.hasCuisineSelection) Text("Selected cuisines: ${state.savedPreferences.cuisines.sorted().joinToString()}",
                        Modifier.testTag("selected-cuisines"), style = MaterialTheme.typography.bodyMedium)
                    if (state.status == ContentStatus.READY && state.appliedCuisines.isNotEmpty())
                        Text("Applied cuisines: ${state.appliedCuisines.joinToString()}", Modifier.testTag("applied-cuisines"))
                    if (state.status == ContentStatus.READY && state.appliedCuisines.isNotEmpty() && state.unsupportedCuisines.isNotEmpty())
                        Notice("Not supported: ${state.unsupportedCuisines.joinToString()}. Cuisine coverage is incomplete.")
                    if (state.unappliedPreferences.isNotEmpty()) Notice("Not applied to these results: ${state.unappliedPreferences.joinToString("; ")}. These conditions have not been checked.")
                    if (state.checkedPreferences.isNotEmpty()) Text("Checking: ${state.checkedPreferences.joinToString("; ")}",
                        Modifier.testTag("checked-preferences"))
                    if (state.savedPreferences.diets.any { it == "Vegetarian" || it == "Halal-friendly" })
                        Notice("Dietary checks use listed ingredients and limited rules. They are not dietary or religious certification.")
                    TextButton(onPreferences, Modifier.testTag("edit-recipe-preferences")) { Text("Edit preferences") }
                }
            }
            item(key = "collection-heading") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (state.evaluationActive) "Recipes for you" else if (state.hasCuisineSelection) "Cuisine results" else if (filtered) "Search results" else "Recipe collection",
                        Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    if (searchFiltered) TextButton({
                        onEvent(RecipeEvent.ClearFilters)
                    }, Modifier.testTag("clear-recipe-filters")) { Text("Clear search") }
                    IconButton({ onEvent(RecipeEvent.Refresh) }, Modifier.testTag("refresh-recipes"),
                        enabled = state.status != ContentStatus.LOADING && !state.batchLoading) {
                        Icon(Icons.Default.Refresh, if (state.catalogDescription == null) "Refresh recipes" else "Recheck catalogue")
                    }
                }
            }
            when (state.status) {
                ContentStatus.LOADING -> item { LoadingState("Loading recipes…") }
                ContentStatus.ERROR -> item { ErrorState(message = state.errorMessage ?: "Check your connection and try again.") { onEvent(RecipeEvent.Retry) } }
                ContentStatus.READY -> {
                    if (!state.evaluationActive) item {
                        Text("Recipes: ${state.visibleRecipes.size}", Modifier.testTag("recipe-count"),
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp))
                    }
                    if (state.hasCuisineSelection && state.appliedCuisines.isEmpty() && state.unsupportedCuisines.isNotEmpty())
                        item { EmptyState("No supported cuisines", "Not supported: ${state.unsupportedCuisines.joinToString()}. Edit preferences to choose another cuisine.") }
                    else if (state.evaluationActive && state.totalCandidateCount == 0)
                        item { EmptyState("No recipes found", "Try another name, clear the search or edit your cuisine preferences.") }
                    else if (state.evaluationActive) {
                        if (state.totalCandidateCount > state.candidateLimit) item {
                            Notice("Only the first 60 of ${state.totalCandidateCount} candidates can be checked, ordered by title. Narrow your search to check others.")
                        }
                        item { Text("Matches your preferences (${state.visibleRecipes.size})", Modifier.testTag("passed-results").semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
                        if (state.recipes.isEmpty()) item {
                            Text(if (state.unverified.isNotEmpty()) "No matches yet. Some recipes below are missing information."
                                else if (state.pendingCount > 0) "No matches yet. There are more recipes to check."
                                else "No recipes match your preferences. Try changing your choices.")
                        }
                    } else if (state.visibleRecipes.isEmpty()) item { EmptyState("No recipes found", "Try another name, clear the search or edit your cuisine preferences.") }
                    if (!state.evaluationActive && state.hasCuisineSelection && state.totalCandidateCount > state.recipes.size)
                        item { Notice("Showing the first 60 of ${state.totalCandidateCount} cuisine candidates, ordered by title. Narrow your search to see other recipes.") }
                    items(state.visibleRecipes, key = { it.id }) { recipe ->
                        CollectionRecipeCard(recipe, selectedFlavors = state.savedPreferences.flavors) { onRecipe(recipe) }
                    }
                    if (state.evaluationActive && !(state.hasCuisineSelection && state.appliedCuisines.isEmpty() && state.unsupportedCuisines.isNotEmpty())) {
                        if (state.unverified.isNotEmpty()) item {
                            Text("Missing information (${state.unverified.size})", Modifier.testTag("unverified-results").semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        }
                        items(state.unverified, key = { it.id }) { recipe ->
                            CollectionRecipeCard(recipe, state.unverifiedReasons[recipe.id].orEmpty(), state.savedPreferences.flavors) { onRecipe(recipe) }
                        }
                        if (state.batchLoading) item { LoadingState("Checking the next batch…") }
                        else if (state.batchError != null) item {
                            ErrorState("Batch not checked", state.batchError) { onEvent(RecipeEvent.Retry) }
                        }
                        else if (state.pendingCount > 0) item {
                            SecondaryAction("Continue checking (up to 20)", { onEvent(RecipeEvent.ContinueChecking) }, Modifier.testTag("continue-checking"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeCategoryFilter(categories: List<String>, selectedCategory: String, onSelect: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
    val filtered = selectedCategory != "All"
    OutlinedButton({ focus.clearFocus(); expanded = true },
        Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("recipe-category-filter")
            .semantics { stateDescription = "Selected category: $selectedCategory" },
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        border = BorderStroke(1.dp, if (filtered) colors.primary else colors.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (filtered) colors.primaryContainer else colors.surface,
            contentColor = colors.primary)) {
        Icon(painterResource(R.drawable.ic_filter), null, Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(if (filtered) selectedCategory else "All categories", Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(12.dp))
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(22.dp))
    }
    if (expanded) AlertDialog(
        onDismissRequest = { expanded = false },
        modifier = Modifier.testTag("recipe-category-dialog"),
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.background,
        title = { Text("Choose a category", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { category ->
                            val selected = category == selectedCategory
                            FilterChip(selected, {
                                expanded = false
                                if (!selected) onSelect(category)
                            }, label = {
                                Text(if (category == "All") "All categories" else category,
                                    Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("recipe-category-$category"),
                                shape = RoundedCornerShape(14.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = colors.surface, labelColor = colors.onSurface,
                                    selectedContainerColor = colors.primary, selectedLabelColor = colors.onPrimary),
                                border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant))
                        }
                        if (row.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton({ expanded = false }, Modifier.testTag("close-category-dialog")) { Text("Close") }
        })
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
private fun CollectionRecipeCard(recipe: Recipe, issues: List<PreferenceIssue> = emptyList(), selectedFlavors: Set<String> = emptySet(), onClick: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    Card(onClick, Modifier.fillMaxWidth().testTag("recipe-card-${recipe.id}"),
        shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        BoxWithConstraints(Modifier.padding(12.dp)) {
            if (maxWidth < 300.dp || fontScale > 1.2f) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RecipeImage(recipe, Modifier.fillMaxWidth().height(120.dp))
                    CollectionRecipeInfo(recipe, issues, selectedFlavors)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    RecipeImage(recipe, Modifier.size(100.dp))
                    Column(Modifier.weight(1f)) { CollectionRecipeInfo(recipe, issues, selectedFlavors) }
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun CollectionRecipeInfo(recipe: Recipe, issues: List<PreferenceIssue>, selectedFlavors: Set<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (recipe.category.isNotBlank()) Text(recipe.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(recipe.title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp))
        val metadata = listOfNotNull(recipe.cuisine.takeIf { it.isNotBlank() }, recipe.timeLabel()).joinToString(" · ")
        if (metadata.isNotBlank()) Text(metadata, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        RecipeFacts(recipe, selectedFlavors)
        if (issues.isNotEmpty()) Text("Missing information: ${issues.joinToString("; ") { it.description() }}",
            Modifier.testTag("recipe-issues-${recipe.id}"), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun RecipeDetailScreen(recipe: Recipe?, loading: Boolean, source: PrototypeRecipe? = null,
    loadFailed: Boolean = false, onRetry: () -> Unit = {},
    imageUnavailable: Boolean = false, onRetryImage: () -> Unit = {},
    preparing: Boolean = false, onFinishPreparing: () -> Unit = {},
    preparationControls: (@Composable () -> Unit)? = null, rawSourceTags: String? = null,
    preferenceIssues: List<PreferenceIssue> = emptyList(), selectedFlavors: Set<String> = emptySet(), onStart: (Recipe) -> Unit) {
    var showSource by rememberSaveable(recipe?.id, source?.version) { mutableStateOf(false) }
    var showOriginal by rememberSaveable(recipe?.id, source?.version) { mutableStateOf(false) }
    val largeText = LocalDensity.current.fontScale > 1.3f
    val ready = !loading && !loadFailed && recipe != null
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            ScreenList("recipe-detail-screen") {
                if (loading) item { LoadingState("Loading recipe…") }
                else if (loadFailed) item { ErrorState("Recipe could not be loaded", "Check your connection and try again.", onRetry = onRetry) }
                else if (recipe == null) item { EmptyState("Recipe unavailable", "Return to Browse and choose another recipe.") }
                else {
                    val metadata = source ?: PrototypeFixtures.recipe(recipe)
                    val instructions = recipeInstructionParagraphs(metadata.rawText)
                    item(key = "detail-summary") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (recipe.id.startsWith("demo-")) "SAMPLE RECIPE" else "RECIPE",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(recipe.title, Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.SansSerif))
                            Text(listOf(recipe.category, recipe.cuisine,
                                recipe.timeLabel()).filter { it.isNotBlank() }.joinToString(" · "),
                                Modifier.testTag("detail-metadata"), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item(key = "detail-image") {
                        if (imageUnavailable) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmptyState("Image unavailable · sample", "You can still read the recipe and review its steps.")
                            SecondaryAction("Restore sample illustration", onRetryImage)
                        } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            RecipeImage(recipe, Modifier.fillMaxWidth().height(190.dp))
                            if (recipe.id.startsWith("demo-")) Text("Illustration of this sample recipe", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (preferenceIssues.isNotEmpty()) item(key = "detail-preference-issues") {
                        Notice("Missing information: ${preferenceIssues.joinToString("; ") { it.description() }}")
                    }
                    item(key = "detail-data") { RecipeFacts(recipe, selectedFlavors, showSources = true) }
                    if (recipe.description.isNotBlank()) item { Text(recipe.description, style = MaterialTheme.typography.bodyMedium) }
                    if (preparing) item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LoadingState("Preparing steps · fixed sample display, no AI request")
                            SecondaryAction("Show prepared sample", onFinishPreparing)
                        }
                    }
                    metadata.preparationNotice?.let { item { Notice(it) } }
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Ingredients", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                            Text("${recipe.ingredients.size} ${if (recipe.ingredients.size == 1) "item" else "items"}",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item {
                        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                if (recipe.ingredients.isEmpty()) Text("No ingredients listed in the source.")
                                recipe.ingredients.forEachIndexed { index, ingredient ->
                                    val amount = ingredient.amount.ifBlank { "Amount not specified" }
                                    if (largeText) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(ingredient.name.replaceFirstChar { it.uppercase() })
                                        Text(amount, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        Text(ingredient.name.replaceFirstChar { it.uppercase() }, Modifier.weight(1f))
                                        Text(amount, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (index < recipe.ingredients.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Preparation steps", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                            Text("${instructions.size} steps from the recipe source. Expand a step to read it in full.", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    instructions.forEachIndexed { index, paragraph -> item(key = "detail-step-${paragraph.id}-${paragraph.start}") {
                        RecipeInstructionCard(index + 1, paragraph.text)
                    } }
                    item(key = "detail-original-disclosure") {
                        TextButton({ showOriginal = !showOriginal }, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .testTag("detail-original-toggle").semantics { stateDescription = if (showOriginal) "Expanded" else "Collapsed" },
                            shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(if (showOriginal) "Hide original text" else "View original text", Modifier.weight(1f))
                            Icon(if (showOriginal) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
                        }
                    }
                    if (showOriginal) item(key = "detail-original-text") {
                        Text(metadata.rawText, Modifier.testTag("detail-original"), style = MaterialTheme.typography.bodyMedium)
                    }
                    if (preparationControls != null) item(key = "detail-preparation") { preparationControls() }
                    item(key = "detail-source") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({ showSource = !showSource }, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .testTag("detail-source-toggle").semantics { stateDescription = if (showSource) "Expanded" else "Collapsed" },
                                shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                                Text("Recipe source", Modifier.weight(1f))
                                Icon(if (showSource) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
                            }
                            if (showSource) {
                                Text("${metadata.source}\nVersion: ${metadata.version}", Modifier.testTag("detail-source"), style = MaterialTheme.typography.bodySmall)
                                rawSourceTags?.takeIf { it.isNotBlank() }?.let { Text("Source tags (not reviewed for dietary filtering): $it", style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                }
            }
        }
        if (ready) Surface(shadowElevation = 6.dp) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Review first. Timers start separately.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PrimaryAction("Review & start", { onStart(checkNotNull(recipe)) }, Modifier.testTag("start-cooking"),
                        enabled = !preparing, minHeight = 56.dp)
                }
            }
        }
    }
}

@Composable
private fun RecipeInstructionCard(number: Int, instruction: String) {
    var expanded by rememberSaveable(instruction) { mutableStateOf(false) }
    var canExpand by remember(instruction) { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Step $number", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
            Text(instruction, Modifier.testTag("detail-step-$number"), style = MaterialTheme.typography.bodyLarge,
                maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) canExpand = it.hasVisualOverflow })
            if (expanded || canExpand) TextButton({ expanded = !expanded },
                Modifier.heightIn(min = 48.dp).testTag("detail-step-toggle-$number")
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
                shape = MaterialTheme.shapes.medium) {
                Text(if (expanded) "Show less" else "Read full step")
                Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
            }
        }
    }
}
