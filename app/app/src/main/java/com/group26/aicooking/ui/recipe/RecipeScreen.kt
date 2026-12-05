package com.group26.aicooking.ui.recipe

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.domain.model.PreferenceIssue
import com.group26.aicooking.domain.model.PreferenceIssueKind
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.preferences.unappliedDescription
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.prototype.PrototypeRecipe
import com.group26.aicooking.ui.startup.StartupRecommendationState
import com.group26.aicooking.ui.startup.StartupRecommendationStatus

@Composable
internal fun PreferenceIssue.description(): String {
    if (condition == "Excluded ingredients" && kind == PreferenceIssueKind.MISSING_INGREDIENTS)
        return stringResource(R.string.ingredients_exclusion_unverified, ingredients.map { catalogLabel(it) }.joinToString())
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
    recommendation: StartupRecommendationState? = null, onDismissRecommendation: () -> Unit = {},
    onRecommend: (() -> Unit)? = null,
    cookingRecipe: Recipe? = null, onResume: (() -> Unit)? = null, onIngredients: () -> Unit,
    onPreferences: () -> Unit = {},
    favoriteControls: @Composable (recipe: Recipe, animateSelection: Boolean) -> Unit = { _, _ -> },
    allowStartupRecommendationSheet: Boolean = false,
    launching: Boolean = false,
    onRecipe: (Recipe) -> Unit) {
    val searchFiltered = state.query.isNotBlank() || state.category != "All"
    val filtered = searchFiltered || state.hasPreferenceFilters
    val unappliedPreferences = state.savedPreferences.unappliedDescription()
    // Null keeps the automatic opening pending until the launch recommendation is ready.
    var showRecommendation by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val startupRecommendationReady = !launching && allowStartupRecommendationSheet && !searchFiltered &&
        recommendation?.status == StartupRecommendationStatus.READY
    LaunchedEffect(startupRecommendationReady) {
        if (startupRecommendationReady && showRecommendation == null) showRecommendation = true
    }
    val canRecommend = recommendation?.status != StartupRecommendationStatus.LOADING
    val requestRecommendation = onRecommend?.let { request ->
        {
            showRecommendation = true
            request()
        }
    }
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
            item(key = "search") {
                RecipeSearchField(state.query) { onEvent(RecipeEvent.Search(it)) }
            }
            if (cookingRecipe != null && onResume != null) item(key = "resume") {
                BrowseResumeCooking(cookingRecipe, onResume)
            }
            if (!searchFiltered) item(key = "cover") {
                val suggestedRecipe = recommendation?.recipe
                when {
                    recommendation != null && suggestedRecipe != null -> BrowseCover(
                        label = recommendationLabel(recommendation.kind),
                        recipe = suggestedRecipe, action = stringResource(R.string.action_view_recipe),
                        onOpen = { onRecipe(suggestedRecipe) }, onDismiss = onDismissRecommendation,
                        modifier = Modifier.testTag("startup-recommendation"), actionTag = "startup-recommendation-open",
                        favorite = { favoriteControls(suggestedRecipe, true) },
                        onRecommend = requestRecommendation, canRecommend = canRecommend,
                        reasons = { com.group26.aicooking.ui.components.StartupRecommendationReasons(recommendation) },
                    )
                    recommendation?.status == StartupRecommendationStatus.NO_MATCH -> BrowseNoRecommendation(
                        onAdjust = { onDismissRecommendation(); onPreferences() }, onDismiss = onDismissRecommendation,
                        onRecommend = requestRecommendation,
                    )
                    else -> BrowseCover(label = stringResource(R.string.nav_ingredients),
                        onRecommend = requestRecommendation, canRecommend = canRecommend)
                }
            }
            item(key = "browse-tools") {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val onCategory: (String) -> Unit = { onEvent(RecipeEvent.SelectCategory(it)) }
                    if (maxWidth < 320.dp || LocalDensity.current.fontScale > 1.3f) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BrowseIngredientsAction(onIngredients, Modifier.fillMaxWidth())
                            RecipeCategoryFilter(state.categories, state.category, Modifier.fillMaxWidth(), onCategory)
                        }
                    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BrowseIngredientsAction(onIngredients, Modifier.weight(1f))
                        RecipeCategoryFilter(state.categories, state.category, Modifier.weight(1f), onCategory)
                    }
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
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(when { state.evaluationActive -> R.string.browse_recipes_for_you; state.hasCuisineSelection -> R.string.browse_cuisine_results; filtered -> R.string.browse_search_results; else -> R.string.browse_recipe_collection }),
                            Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        if (state.status == ContentStatus.READY && !state.evaluationActive) {
                            Text(stringResource(R.string.ui_recipes, state.visibleRecipes.size), Modifier.testTag("recipe-count"),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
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
                            trailingAction = { favoriteControls(recipe, false) }) { onRecipe(recipe) }
                    }
                    if (state.evaluationActive && !(state.hasCuisineSelection && state.appliedCuisines.isEmpty() && state.unsupportedCuisines.isNotEmpty())) {
                        if (state.unverified.isNotEmpty()) item {
                            Text(stringResource(R.string.ui_missing_information, state.unverified.size), Modifier.testTag("unverified-results").semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        }
                        items(state.unverified, key = { it.id }) { recipe ->
                            CollectionRecipeCard(recipe, state.unverifiedReasons[recipe.id].orEmpty(), state.savedPreferences.flavors,
                                trailingAction = { favoriteControls(recipe, false) }) { onRecipe(recipe) }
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
    if (!launching && showRecommendation == true && recommendation != null && onRecommend != null) {
        BrowseRecommendationSheet(recommendation, onClose = { showRecommendation = false }, onRecommend = onRecommend,
            onOpen = { recipe -> showRecommendation = false; onRecipe(recipe) },
            onAdjust = { showRecommendation = false; onPreferences() })
    }
}

@Composable
private fun RecipeCategoryFilter(categories: List<String>, selectedCategory: String, modifier: Modifier, onSelect: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
    val filtered = selectedCategory != "All"
    val categoryTitle = if (filtered) catalogLabel(selectedCategory) else stringResource(R.string.browse_all_categories)
    val categoryState = stringResource(R.string.browse_selected_category, categoryTitle)
    OutlinedButton({ focus.clearFocus(); expanded = true },
        modifier.heightIn(min = 52.dp).testTag("recipe-category-filter")
            .semantics { stateDescription = categoryState },
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        border = BorderStroke(1.dp, if (filtered) colors.primary else colors.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (filtered) colors.primaryContainer else colors.surface,
            contentColor = colors.primary)) {
        Icon(painterResource(R.drawable.ic_filter), null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(categoryTitle, Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(16.dp))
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
                                    selectedContainerColor = colors.primaryContainer, selectedLabelColor = colors.onPrimaryContainer),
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
fun RecipeDetailScreen(recipe: Recipe?, loading: Boolean, source: PrototypeRecipe? = null,
    loadFailed: Boolean = false, onRetry: () -> Unit = {},
    imageUnavailable: Boolean = false, onRetryImage: () -> Unit = {},
    preparing: Boolean = false, onFinishPreparing: () -> Unit = {},
    preparationControls: (@Composable () -> Unit)? = null,
    shoppingControls: (@Composable (Recipe) -> Unit)? = null,
    preferenceIssues: List<PreferenceIssue> = emptyList(), selectedFlavors: Set<String> = emptySet(),
    onOpenOrganization: (() -> Unit)? = null, onEditStep: ((String?) -> Unit)? = null, onStart: (Recipe) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val ready = !loading && !loadFailed && recipe != null
    val organize = onOpenOrganization.takeIf { ready }
    val organizeDescription = stringResource(R.string.ui_open_ai_recipe_organization)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            ScreenList("recipe-detail-screen", state = listState) {
                if (loading) item { LoadingState(stringResource(R.string.detail_loading)) }
                else if (loadFailed) item { ErrorState(stringResource(R.string.detail_load_failed), stringResource(R.string.browse_connection_retry), onRetry = onRetry) }
                else if (recipe == null) item { EmptyState(stringResource(R.string.detail_unavailable), stringResource(R.string.detail_choose_another)) }
                else {
                    val metadata = source ?: PrototypeFixtures.recipe(recipe)
                    val instructions = recipeInstructionParagraphs(metadata.rawText)
                    val matchingSteps = instructions.mapIndexed { index, paragraph ->
                        metadata.recipe.steps.getOrNull(index)?.takeIf { it.instruction == paragraph.text }
                            ?: metadata.recipe.steps.singleOrNull { it.instruction == paragraph.text }
                    }
                    // These positions follow the fixed intro, ingredients heading/table, and optional shopping group.
                    val stepsIndex = 3 + if (shoppingControls != null) 1 else 0
                    item(key = "detail-summary") {
                        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                            if (imageUnavailable) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                EmptyState(stringResource(R.string.detail_image_unavailable), stringResource(R.string.detail_image_unavailable_hint))
                                SecondaryAction(stringResource(R.string.detail_restore_illustration), onRetryImage)
                            } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                RecipeHeroImage(recipe)
                                if (recipe.id.startsWith("demo-")) Text(stringResource(R.string.detail_sample_illustration),
                                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                            Text(recipeTitle(recipe), Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Serif,
                                    fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold))
                            Box(Modifier.testTag("detail-metadata").semantics(mergeDescendants = true) {}) {
                                CollectionRecipeAttributes(recipe, details = {
                                    RecipeInformationCard(recipe, selectedFlavors, showOverview = false, embedded = true)
                                    RecipeDataSources(recipe, includeOriginal = true, embedded = true)
                                })
                            }
                            RecipeDetailJumps { target ->
                                scope.launch { listState.animateScrollToItem(if (target == 0) 1 else stepsIndex) }
                            }
                            if (recipe.description.isNotBlank()) Text(appLabel(recipe.description),
                                style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                            if (preferenceIssues.isNotEmpty()) Notice(stringResource(R.string.browse_missing_information,
                                preferenceIssues.map { it.description() }.joinToString("; ")))
                            if (preparing) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                LoadingState(stringResource(R.string.detail_preparing_sample))
                                SecondaryAction(stringResource(R.string.detail_show_prepared_sample), onFinishPreparing)
                            }
                            metadata.preparationNotice?.let { Notice(it) }
                        }
                    }
                    item(key = "detail-ingredients-heading") {
                        RecipeDetailSection(1, stringResource(R.string.nav_ingredients),
                            pluralStringResource(R.plurals.detail_ingredient_count, recipe.ingredients.size, recipe.ingredients.size))
                    }
                    item(key = "detail-ingredients") { RecipeIngredientTable(recipe) }
                    if (shoppingControls != null) item(key = "detail-shopping") {
                        Surface(shape = RoundedCornerShape(22.dp), color = colors.surface,
                            border = BorderStroke(1.dp, colors.outlineVariant)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(stringResource(R.string.recipe_detail_plan), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                                shoppingControls(recipe)
                            }
                        }
                    }
                    item(key = "detail-steps-heading") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            RecipeDetailSection(2, stringResource(R.string.detail_preparation_steps),
                                pluralStringResource(R.plurals.recipe_detail_step_count, instructions.size, instructions.size))
                            if (instructions.isEmpty()) Notice(stringResource(R.string.recipe_detail_no_instructions))
                            if (onEditStep != null && (matchingSteps.isEmpty() || matchingSteps.any { it == null })) {
                                TonalToolButton(stringResource(R.string.review_edit_steps), { onEditStep(null) },
                                    { Icon(Icons.Default.Edit, null, Modifier.size(20.dp)) },
                                    Modifier.fillMaxWidth().testTag("detail-edit-steps"))
                            }
                        }
                    }
                    instructions.forEachIndexed { index, paragraph -> item(key = "detail-step-${paragraph.id}-${paragraph.start}") {
                        val step = matchingSteps[index]
                        val edit = step?.let { row ->
                            onEditStep?.let { open -> { open(row.id) } }
                        }
                        RecipeInstructionCard(index + 1, recipe.id, paragraph.text, step, edit)
                    } }
                    item(key = "detail-data") {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            preparationControls?.invoke()
                            TonalToolButton(stringResource(R.string.recipe_detail_back_to_top),
                                { scope.launch { listState.animateScrollToItem(0) } },
                                { Icon(Icons.Default.KeyboardArrowUp, null, Modifier.size(20.dp)) },
                                Modifier.fillMaxWidth().testTag("detail-back-to-top"))
                        }
                    }
                }
            }
        }
        if (ready) ActionFooter {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                BoxWithConstraints(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    val stacked = maxWidth < 330.dp || LocalDensity.current.fontScale > 1.3f
                    val start: @Composable (Modifier) -> Unit = { modifier ->
                        RecipePrimaryAction(stringResource(R.string.review_continue_preparation), { onStart(checkNotNull(recipe)) },
                            modifier.testTag("start-cooking"), enabled = !preparing)
                    }
                    if (stacked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        start(Modifier.fillMaxWidth())
                        if (organize != null) AiAssistantButton(organizeDescription, organize,
                            Modifier.align(Alignment.End).testTag("detail-organize-ai-open"))
                    } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        start(Modifier.weight(1f))
                        if (organize != null) AiAssistantButton(organizeDescription, organize,
                            Modifier.testTag("detail-organize-ai-open"))
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeInstructionCard(number: Int, recipeId: String, source: String, step: Step?, onEdit: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(source) { mutableStateOf(false) }
    var canExpand by remember(source) { mutableStateOf(false) }
    var showOriginal by rememberSaveable(source) { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "Instruction chevron")
    val instruction = if (!showOriginal && chineseUi())
        com.group26.aicooking.data.remote.themealdb.CatalogTranslations.instruction(recipeId, source) else source
    Surface(Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp),
        color = colors.surface, shadowElevation = 1.dp, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                StepNumber(number, Modifier.testTag("detail-step-number-$number"))
                if (onEdit != null) {
                    val editDescription = stringResource(R.string.review_edit_step, number)
                    TextButton(onEdit, Modifier.heightIn(min = 48.dp).testTag("detail-edit-step-$number")
                        .semantics { contentDescription = editDescription },
                        shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 10.dp)) {
                        Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_edit))
                    }
                }
            }
            Text(instruction, Modifier.fillMaxWidth().testTag("detail-step-$number"),
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
                maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) canExpand = it.hasVisualOverflow })
            if (step != null) StepCues(step.heatSetting, step.completionCue)
            if (!showOriginal && chineseUi() &&
                com.group26.aicooking.data.remote.themealdb.CatalogTranslations.needsQuantityReview(recipeId, source)) {
                Notice(stringResource(R.string.language_recipe_translation_review))
            }
            if (chineseUi() && recipeId.startsWith("themealdb-")) {
                TextButton({ showOriginal = !showOriginal }, Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                    Text(stringResource(if (showOriginal) R.string.language_show_translation else R.string.language_view_original))
                }
            }
            if (expanded || canExpand) {
                val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
                TextButton({ expanded = !expanded },
                    Modifier.align(Alignment.End).heightIn(min = 48.dp).testTag("detail-step-toggle-$number")
                        .semantics { stateDescription = expansion },
                    shape = RoundedCornerShape(12.dp)) {
                    Text(stringResource(if (expanded) R.string.detail_show_less else R.string.detail_read_full_step))
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp).graphicsLayer { rotationZ = rotation })
                }
            }
        }
    }
}

@Composable
internal fun EditRecipeStepButton(number: Int, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    FilledTonalIconButton(onClick, modifier.size(48.dp), enabled = enabled,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = colors.primaryContainer.copy(alpha = .5f), contentColor = colors.primary)) {
        Icon(Icons.Default.Edit, stringResource(R.string.review_edit_step, number), Modifier.size(18.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeDetailJumps(onJump: (Int) -> Unit) {
    val labels = listOf(R.string.nav_ingredients, R.string.recipe_detail_method)
    val tags = listOf("ingredients", "steps")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f) 1 else 2
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = columns, horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { index, label ->
                OutlinedButton({ onJump(index) }, Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail-jump-${tags[index]}"),
                    shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    if (index == 0) Icon(painterResource(R.drawable.ic_ingredient_carrot), null, Modifier.size(17.dp))
                    else Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun RecipeDetailSection(number: Int, title: String, count: String? = null) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(colors.primaryContainer, RoundedCornerShape(topStart = 5.dp, topEnd = 14.dp,
            bottomEnd = 14.dp, bottomStart = 14.dp)), contentAlignment = Alignment.Center) {
            Text(number.toString().padStart(2, '0'), style = MaterialTheme.typography.labelLarge, color = colors.primary)
        }
        Text(title, Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif, fontSize = 23.sp, lineHeight = 28.sp))
        if (count != null) Text(count, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun RecipeIngredientTable(recipe: Recipe) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.3f
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant)) {
            Column {
                if (recipe.ingredients.isEmpty()) Text(stringResource(R.string.detail_no_ingredients), Modifier.padding(18.dp))
                recipe.ingredients.forEachIndexed { index, ingredient ->
                    val amount = catalogLabel(ingredient.amount).ifBlank { stringResource(R.string.shopping_amount_unspecified) }
                    val name = catalogLabel(ingredient.name).replaceFirstChar { it.uppercase() }
                    Row(Modifier.fillMaxWidth().background(if (index % 2 == 0) colors.surface else colors.surfaceContainerLow)
                        .padding(horizontal = 14.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text((index + 1).toString().padStart(2, '0'), Modifier.width(22.dp),
                            style = MaterialTheme.typography.labelMedium, color = colors.primary.copy(alpha = .7f))
                        if (stacked) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            RecipeIngredientAmount(amount)
                        } else Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            RecipeIngredientAmount(amount, Modifier.widthIn(max = 164.dp))
                        }
                    }
                    if (index < recipe.ingredients.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 14.dp),
                        color = colors.outlineVariant.copy(alpha = .55f))
                }
            }
        }
    }
}

@Composable
private fun RecipeIngredientAmount(amount: String, modifier: Modifier = Modifier) {
    Text(amount, modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .55f), RoundedCornerShape(10.dp))
        .padding(horizontal = 10.dp, vertical = 7.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onPrimaryContainer)
}
