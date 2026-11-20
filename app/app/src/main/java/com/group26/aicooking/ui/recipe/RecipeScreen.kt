package com.group26.aicooking.ui.recipe

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import androidx.compose.ui.semantics.onClick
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
import com.group26.aicooking.domain.model.PreferenceIssue
import com.group26.aicooking.domain.model.PreferenceIssueKind
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.preferences.unappliedDescription
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.prototype.PrototypeRecipe

@Composable
internal fun PreferenceIssue.description(): String {
    val status = when (kind) {
        PreferenceIssueKind.UNKNOWN_TIME -> stringResource(R.string.browse_issue_unknown_time)
        PreferenceIssueKind.TIME_RANGE_OVERLAP -> stringResource(R.string.language_time_overlap)
        PreferenceIssueKind.INVALID_TIME -> stringResource(R.string.browse_issue_invalid_time)
        PreferenceIssueKind.MISSING_NUTRITION -> stringResource(R.string.browse_issue_missing_nutrition)
        PreferenceIssueKind.MISSING_INGREDIENTS -> stringResource(R.string.browse_issue_missing_ingredients)
        PreferenceIssueKind.UNKNOWN_INGREDIENT -> stringResource(R.string.browse_issue_unknown_ingredient,
            ingredients.map { catalogLabel(it) }.joinToString())
        PreferenceIssueKind.AMBIGUOUS_INGREDIENT -> stringResource(R.string.browse_issue_ambiguous_ingredient,
            ingredients.map { catalogLabel(it) }.joinToString())
        PreferenceIssueKind.MISSING_DETAIL -> stringResource(R.string.browse_issue_missing_detail)
        PreferenceIssueKind.UNKNOWN_OPTION -> stringResource(R.string.browse_issue_unknown_option)
        PreferenceIssueKind.INVALID_NUTRITION -> stringResource(R.string.browse_issue_invalid_nutrition)
        PreferenceIssueKind.MISSING_PORTION -> stringResource(R.string.browse_issue_missing_portion)
        PreferenceIssueKind.STALE_SUPPLEMENT -> stringResource(R.string.browse_issue_stale_supplement)
        PreferenceIssueKind.UNKNOWN_FLAVOR -> stringResource(R.string.browse_issue_unknown_flavor)
    }
    return "${appLabel(condition)} — $status"
}

@Composable
fun RecipeScreen(state: RecipeUiState, onEvent: (RecipeEvent) -> Unit,
    currentPreviewId: String? = null, onResume: (String) -> Unit = {}, onIngredients: () -> Unit,
    onPreferences: () -> Unit = {},
    favoriteControls: @Composable (Recipe) -> Unit = {},
    onRecipe: (Recipe) -> Unit) {
    val searchFiltered = state.query.isNotBlank() || state.category != "All"
    val filtered = searchFiltered || state.hasPreferenceFilters
    val unappliedPreferences = state.savedPreferences.unappliedDescription()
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
                SecondaryAction(stringResource(R.string.browse_continue_cooking), { onResume(id) })
            } }
            item(key = "search") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecipeSearchField(state.query) { onEvent(RecipeEvent.Search(it)) }
                    RecipeCategoryFilter(state.categories, state.category) { onEvent(RecipeEvent.SelectCategory(it)) }
                }
            }
            if (state.hasPreferenceFilters || unappliedPreferences != null) item(key = "preferences") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.hasCuisineSelection) Text(stringResource(R.string.browse_selected_cuisines, state.savedPreferences.cuisines.sorted().map { catalogLabel(it) }.joinToString()),
                        Modifier.testTag("selected-cuisines"), style = MaterialTheme.typography.bodyMedium)
                    if (state.status == ContentStatus.READY && state.appliedCuisines.isNotEmpty())
                        Text(stringResource(R.string.browse_applied_cuisines, state.appliedCuisines.map { catalogLabel(it) }.joinToString()), Modifier.testTag("applied-cuisines"))
                    if (state.status == ContentStatus.READY && state.appliedCuisines.isNotEmpty() && state.unsupportedCuisines.isNotEmpty())
                        Notice(stringResource(R.string.browse_unsupported_cuisines, state.unsupportedCuisines.map { catalogLabel(it) }.joinToString()))
                    unappliedPreferences?.let { Notice(stringResource(R.string.browse_unapplied_preferences, it)) }
                    if (state.checkedPreferences.isNotEmpty()) Text(stringResource(R.string.browse_checked_preferences, state.checkedPreferences.map { appLabel(it) }.joinToString("; ")),
                        Modifier.testTag("checked-preferences"))
                    if (state.savedPreferences.diets.any { it == "Vegetarian" || it == "Halal-friendly" })
                        Notice(stringResource(R.string.browse_dietary_notice))
                    TextButton(onPreferences, Modifier.testTag("edit-recipe-preferences")) { Text(stringResource(R.string.action_edit_preferences)) }
                }
            }
            item(key = "collection-heading") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(when { state.evaluationActive -> R.string.browse_recipes_for_you; state.hasCuisineSelection -> R.string.browse_cuisine_results; filtered -> R.string.browse_search_results; else -> R.string.browse_recipe_collection }),
                        Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    if (searchFiltered) TextButton({
                        onEvent(RecipeEvent.ClearFilters)
                    }, Modifier.testTag("clear-recipe-filters")) { Text(stringResource(R.string.browse_clear_search)) }
                    IconButton({ onEvent(RecipeEvent.Shuffle) }, Modifier.testTag("refresh-recipes"),
                        enabled = state.status == ContentStatus.READY && !state.batchLoading &&
                            (state.visibleRecipes.size > 1 || state.unverified.size > 1)) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.browse_shuffle_recipes))
                    }
                }
            }
            when (state.status) {
                ContentStatus.LOADING -> item { LoadingState(stringResource(R.string.browse_loading_recipes)) }
                ContentStatus.ERROR -> item { ErrorState(message = state.errorMessage ?: "Check your connection and try again.") { onEvent(RecipeEvent.Retry) } }
                ContentStatus.READY -> {
                    if (!state.evaluationActive) item {
                        Text(stringResource(R.string.ui_recipes, state.visibleRecipes.size), Modifier.testTag("recipe-count"),
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp))
                    }
                    if (state.hasCuisineSelection && state.appliedCuisines.isEmpty() && state.unsupportedCuisines.isNotEmpty())
                        item { EmptyState(stringResource(R.string.browse_no_supported_cuisines), stringResource(R.string.browse_change_unsupported_cuisines, state.unsupportedCuisines.map { catalogLabel(it) }.joinToString())) }
                    else if (state.evaluationActive && state.totalCandidateCount == 0)
                        item { EmptyState(stringResource(R.string.browse_no_recipes), stringResource(R.string.browse_no_recipes_hint)) }
                    else if (state.evaluationActive) {
                        if (state.totalCandidateCount > state.candidateLimit) item {
                            Notice(stringResource(R.string.ui_only_the_first_60_of_candidates_can_be_checked_order, state.totalCandidateCount))
                        }
                        item { Text(stringResource(R.string.ui_matches_your_preferences, state.visibleRecipes.size), Modifier.testTag("passed-results").semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
                        if (state.recipes.isEmpty()) item {
                            Text(stringResource(when {
                                state.unverified.isNotEmpty() -> R.string.browse_no_matches_missing_info
                                state.pendingCount > 0 -> R.string.browse_no_matches_pending
                                else -> R.string.browse_no_matches
                            }))
                        }
                    } else if (state.visibleRecipes.isEmpty()) item { EmptyState(stringResource(R.string.browse_no_recipes), stringResource(R.string.browse_no_recipes_hint)) }
                    if (!state.evaluationActive && state.hasCuisineSelection && state.totalCandidateCount > state.recipes.size)
                        item { Notice(stringResource(R.string.ui_showing_60_of_cuisine_candidates_selected_by_title_n, state.totalCandidateCount)) }
                    items(state.visibleRecipes, key = { it.id }) { recipe ->
                        CollectionRecipeCard(recipe, selectedFlavors = state.savedPreferences.flavors,
                            trailingAction = { favoriteControls(recipe) }) { onRecipe(recipe) }
                    }
                    if (state.evaluationActive && !(state.hasCuisineSelection && state.appliedCuisines.isEmpty() && state.unsupportedCuisines.isNotEmpty())) {
                        if (state.unverified.isNotEmpty()) item {
                            Text(stringResource(R.string.ui_missing_information, state.unverified.size), Modifier.testTag("unverified-results").semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        }
                        items(state.unverified, key = { it.id }) { recipe ->
                            CollectionRecipeCard(recipe, state.unverifiedReasons[recipe.id].orEmpty(), state.savedPreferences.flavors,
                                trailingAction = { favoriteControls(recipe) }) { onRecipe(recipe) }
                        }
                        if (state.batchLoading) item { LoadingState(stringResource(R.string.browse_checking_next_batch)) }
                        else if (state.batchError != null) item {
                            ErrorState(stringResource(R.string.browse_batch_not_checked), state.batchError) { onEvent(RecipeEvent.Retry) }
                        }
                        else if (state.pendingCount > 0) item {
                            SecondaryAction(stringResource(R.string.ui_continue_checking_up_to_20), { onEvent(RecipeEvent.ContinueChecking) }, Modifier.testTag("continue-checking"))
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
        Text(if (filtered) catalogLabel(selectedCategory) else stringResource(R.string.browse_all_categories), Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(12.dp))
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(22.dp))
    }
    if (expanded) AlertDialog(
        onDismissRequest = { expanded = false },
        modifier = Modifier.testTag("recipe-category-dialog"),
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.background,
        title = { Text(stringResource(R.string.browse_choose_category), style = MaterialTheme.typography.titleLarge) },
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
                                Text(if (category == "All") stringResource(R.string.browse_all_categories) else catalogLabel(category),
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
            TextButton({ expanded = false }, Modifier.testTag("close-category-dialog")) { Text(stringResource(R.string.action_close)) }
        })
}

@Composable
private fun IngredientsShortcut(onClick: () -> Unit) {
    Card(onClick, Modifier.fillMaxWidth().testTag("home-ingredients"), shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.browse_ingredients_shortcut_title), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
                    fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.5).sp))
                Image(painterResource(R.drawable.ic_cooking), null,
                    Modifier.size(80.dp).clip(RoundedCornerShape(20.dp)).testTag("home-app-icon"))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.browse_choose_ingredients), Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.labelLarge)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun CollectionRecipeCard(recipe: Recipe, issues: List<PreferenceIssue> = emptyList(), selectedFlavors: Set<String> = emptySet(),
    trailingAction: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    Card(onClick, Modifier.fillMaxWidth().testTag("recipe-card-${recipe.id}")
        .semantics { onClick(label = "Open ${recipe.title}", action = null) },
        shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        BoxWithConstraints(Modifier.padding(12.dp)) {
            if (maxWidth < 300.dp || fontScale > 1.2f) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExpandableRecipeImage(recipe, Modifier.fillMaxWidth().height(120.dp))
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) { CollectionRecipeInfo(recipe, issues, selectedFlavors) }
                        trailingAction?.invoke()
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ExpandableRecipeImage(recipe, Modifier.size(100.dp))
                    Column(Modifier.weight(1f)) { CollectionRecipeInfo(recipe, issues, selectedFlavors) }
                    trailingAction?.invoke()
                }
            }
        }
    }
}

@Composable
private fun CollectionRecipeInfo(recipe: Recipe, issues: List<PreferenceIssue>, selectedFlavors: Set<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (recipe.category.isNotBlank()) Text(catalogLabel(recipe.category), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(recipeTitle(recipe), Modifier.testTag("recipe-card-title-${recipe.id}"),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp))
        val metadata = listOf(catalogLabel(recipe.cuisine), localRecipeTime(recipe)).filter(String::isNotBlank).joinToString(" · ")
        if (metadata.isNotBlank()) Text(metadata, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        RecipeFacts(recipe, selectedFlavors)
        if (issues.isNotEmpty()) Text(stringResource(R.string.browse_missing_information, issues.map { it.description() }.joinToString("; ")),
            Modifier.testTag("recipe-issues-${recipe.id}"), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun RecipeDetailScreen(recipe: Recipe?, loading: Boolean, source: PrototypeRecipe? = null,
    loadFailed: Boolean = false, onRetry: () -> Unit = {},
    imageUnavailable: Boolean = false, onRetryImage: () -> Unit = {},
    preparing: Boolean = false, onFinishPreparing: () -> Unit = {},
    preparationControls: (@Composable () -> Unit)? = null,
    shoppingControls: (@Composable (Recipe) -> Unit)? = null,
    preferenceIssues: List<PreferenceIssue> = emptyList(), selectedFlavors: Set<String> = emptySet(),
    onOpenOrganization: (() -> Unit)? = null, onStart: (Recipe) -> Unit) {
    val largeText = LocalDensity.current.fontScale > 1.3f
    val ready = !loading && !loadFailed && recipe != null
    val organize = onOpenOrganization.takeIf { ready }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            ScreenList("recipe-detail-screen", bottomPadding = if (organize != null) 88.dp else 20.dp) {
                if (loading) item { LoadingState(stringResource(R.string.detail_loading)) }
                else if (loadFailed) item { ErrorState(stringResource(R.string.detail_load_failed), stringResource(R.string.browse_connection_retry), onRetry = onRetry) }
                else if (recipe == null) item { EmptyState(stringResource(R.string.detail_unavailable), stringResource(R.string.detail_choose_another)) }
                else {
                    val metadata = source ?: PrototypeFixtures.recipe(recipe)
                    val instructions = recipeInstructionParagraphs(metadata.rawText)
                    item(key = "detail-summary") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(recipeTitle(recipe), Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.SansSerif))
                            Text(listOf(catalogLabel(recipe.category), catalogLabel(recipe.cuisine),
                                localRecipeTime(recipe)).filter { it.isNotBlank() }.joinToString(" · "),
                                Modifier.testTag("detail-metadata"), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item(key = "detail-image") {
                        if (imageUnavailable) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EmptyState(stringResource(R.string.detail_image_unavailable), stringResource(R.string.detail_image_unavailable_hint))
                            SecondaryAction(stringResource(R.string.detail_restore_illustration), onRetryImage)
                        } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            RecipeImage(recipe, Modifier.fillMaxWidth().height(190.dp))
                            if (recipe.id.startsWith("demo-")) Text(stringResource(R.string.detail_sample_illustration), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (preferenceIssues.isNotEmpty()) item(key = "detail-preference-issues") {
                        Notice(stringResource(R.string.browse_missing_information, preferenceIssues.map { it.description() }.joinToString("; ")))
                    }
                    item(key = "detail-data") { RecipeInformationCard(recipe, selectedFlavors) }
                    if (recipe.description.isNotBlank()) item { Text(appLabel(recipe.description), style = MaterialTheme.typography.bodyMedium) }
                    if (preparing) item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LoadingState(stringResource(R.string.detail_preparing_sample))
                            SecondaryAction(stringResource(R.string.detail_show_prepared_sample), onFinishPreparing)
                        }
                    }
                    metadata.preparationNotice?.let { item { Notice(it) } }
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.nav_ingredients), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                            Text(pluralStringResource(R.plurals.detail_ingredient_count, recipe.ingredients.size, recipe.ingredients.size),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item {
                        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                if (recipe.ingredients.isEmpty()) Text(stringResource(R.string.detail_no_ingredients))
                                recipe.ingredients.forEachIndexed { index, ingredient ->
                                    val amount = catalogLabel(ingredient.amount).ifBlank { stringResource(R.string.shopping_amount_unspecified) }
                                    val name = catalogLabel(ingredient.name).replaceFirstChar { it.uppercase() }
                                    if (largeText) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(name)
                                        Text(amount, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        Text(name, Modifier.weight(1f))
                                        Text(amount, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (index < recipe.ingredients.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                    if (shoppingControls != null) item(key = "detail-shopping") { shoppingControls(recipe) }
                    item {
                        Text(stringResource(R.string.detail_preparation_steps), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    }
                    instructions.forEachIndexed { index, paragraph -> item(key = "detail-step-${paragraph.id}-${paragraph.start}") {
                        RecipeInstructionCard(index + 1, recipe.id, paragraph.text)
                    } }
                    if (preparationControls != null) item(key = "detail-preparation") { preparationControls() }
                }
            }
            if (organize != null) AiAssistantButton(stringResource(R.string.ui_open_ai_recipe_organization), organize,
                Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("detail-organize-ai-open"))
        }
        if (ready) ActionFooter {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryAction(stringResource(R.string.detail_review_and_start), { onStart(checkNotNull(recipe)) }, Modifier.testTag("start-cooking"),
                        enabled = !preparing, minHeight = 56.dp)
                }
            }
        }
    }
}

@Composable
private fun RecipeInstructionCard(number: Int, recipeId: String, source: String) {
    var expanded by rememberSaveable(source) { mutableStateOf(false) }
    var canExpand by remember(source) { mutableStateOf(false) }
    var showOriginal by rememberSaveable(source) { mutableStateOf(false) }
    val instruction = if (!showOriginal && chineseUi())
        com.group26.aicooking.data.remote.themealdb.CatalogTranslations.instruction(recipeId, source) else source
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.ui_step_2, number), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary)
            Text(instruction, Modifier.testTag("detail-step-$number"), style = MaterialTheme.typography.bodyLarge,
                maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) canExpand = it.hasVisualOverflow })
            if (!showOriginal && chineseUi() &&
                com.group26.aicooking.data.remote.themealdb.CatalogTranslations.needsQuantityReview(recipeId, source)) {
                Notice(stringResource(R.string.language_recipe_translation_review))
            }
            if (expanded || canExpand) TextButton({ expanded = !expanded },
                Modifier.heightIn(min = 48.dp).testTag("detail-step-toggle-$number")
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
                shape = MaterialTheme.shapes.medium) {
                Text(stringResource(if (expanded) R.string.detail_show_less else R.string.detail_read_full_step))
                Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
            }
            if (chineseUi() && recipeId.startsWith("themealdb-")) {
                TextButton({ showOriginal = !showOriginal }) {
                    Text(stringResource(if (showOriginal) R.string.language_show_translation else R.string.language_view_original))
                }
            }
        }
    }
}
