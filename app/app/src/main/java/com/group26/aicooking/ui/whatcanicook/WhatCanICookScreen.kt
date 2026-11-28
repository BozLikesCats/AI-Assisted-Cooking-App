package com.group26.aicooking.ui.whatcanicook

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.usecase.priorityMatches
import com.group26.aicooking.ui.recipe.description
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.preferences.unappliedDescription
import com.group26.aicooking.ui.prototype.CandidateExplanation
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ai.AiTaskState

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun WhatCanICookScreen(state: IngredientsUiState, onEvent: (IngredientsEvent) -> Unit,
    explanations: List<CandidateExplanation>? = null, aiTask: AiTaskState = AiTaskState(),
    onCancelAi: () -> Unit = {}, onRetryAi: () -> Unit = {},
    voiceControls: (@Composable () -> Unit)? = null, onPreferences: () -> Unit = {},
    shoppingEnabled: Boolean = false, onAddMissing: ((String) -> Unit)? = null,
    onDismissDiscovery: () -> Unit = {}, onSaveFlavors: ((Set<String>) -> Unit)? = null,
    canSaveFlavors: Boolean = true, templates: List<SavedIngredientSearch> = emptyList(),
    onSaveTemplate: ((SavedIngredientSearch, Boolean) -> Unit)? = null,
    onDeleteTemplate: ((String) -> Unit)? = null,
    onRecipeFeedback: ((String, Boolean) -> Unit)? = null, onRecipe: (Recipe) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var showAssistant by rememberSaveable { mutableStateOf(false) }
    var showTemplates by rememberSaveable { mutableStateOf(false) }
    var templateOrigin by rememberSaveable { mutableStateOf(IngredientSearchOrigin.MANUAL) }
    var revealResults by remember { mutableStateOf(false) }
    val ingredientList = rememberLazyListState()
    val discoveryList = rememberLazyListState()
    val hasSearchStatus = state.loading || state.results != null || state.errorMessage != null || state.batchError != null
    val hasInlineMessage = (!state.discoveryEnabled || !showAssistant) && state.message != null
    LaunchedEffect(revealResults, state.loading, hasSearchStatus, hasInlineMessage) {
        if (revealResults && !state.loading) {
            if (hasSearchStatus) ingredientList.animateScrollToItem(if (hasInlineMessage) 5 else 4)
            if (hasSearchStatus || hasInlineMessage) revealResults = false
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxWidth().testTag("ingredients-screen").semantics {
            stateDescription = if (state.loading) "Checking recipes" else "Ready for ingredients"
        },
            state = ingredientList,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = if (state.discoveryEnabled) 88.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(key = "heading") {
                Text(stringResource(R.string.browse_choose_ingredients), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.SansSerif,
                        fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp))
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    IngredientInput(state.input, { onEvent(IngredientsEvent.Input(it)) }) {
                        onEvent(IngredientsEvent.Add)
                        focus.clearFocus()
                    }
                    IngredientPicker(state.ingredients) { ingredient ->
                        onEvent(if (ingredient in state.ingredients) IngredientsEvent.Remove(ingredient)
                            else IngredientsEvent.AddSuggestion(ingredient))
                    }
                }
            }
            item(key = "selected") {
                Surface(shape = RoundedCornerShape(20.dp), color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.preparation_group_count, stringResource(R.string.ingredients_your_list), state.ingredients.size),
                            Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        if (state.ingredients.isEmpty()) Text(stringResource(R.string.ingredients_none_added), style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant)
                        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.ingredients.forEach { ingredient ->
                                IngredientTag(ingredient) { onEvent(IngredientsEvent.Remove(ingredient)) }
                            }
                        }
                        PrimaryAction(stringResource(R.string.ingredients_find_recipes), {
                            focus.clearFocus()
                            revealResults = true
                            onEvent(IngredientsEvent.Find)
                        },
                            Modifier.testTag("find-ingredient-recipes"), enabled = state.ingredients.isNotEmpty() && !state.loading)
                        SecondaryAction(stringResource(R.string.browse_shuffle_recipes), { onEvent(IngredientsEvent.Shuffle) }, Modifier.testTag("refresh-ingredient-recipes"),
                            enabled = state.searchOrigin == IngredientSearchOrigin.MANUAL && !state.loading && state.results != null &&
                                (state.results.size > 1 || state.unverified.size > 1))
                    }
                }
            }
            if (!state.discoveryEnabled || !showAssistant) state.message?.let { item { IngredientNotice(it) } }
            item(key = "preferences") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val preferences = state.savedPreferences
                    SavedConditionsSummary(state.filterPreferences)
                    IngredientSearchActions(onEditConditions = {
                            showAssistant = true
                            onEvent(IngredientsEvent.EditConditionsFor(IngredientSearchOrigin.MANUAL))
                        }, onTemplates = if (onSaveTemplate == null) null else ({
                            templateOrigin = IngredientSearchOrigin.MANUAL
                            showTemplates = true
                        }), onPreferences = onPreferences)
                    if (state.searchConditions.flavors.isNotEmpty()) {
                        Text(stringResource(R.string.ingredients_temporary_flavors_hint))
                        TemporaryFlavorActions(state.searchConditions.flavors, canSaveFlavors && preferences.flavors != state.searchConditions.flavors,
                            { onEvent(IngredientsEvent.ClearTemporaryFlavors) }, onSaveFlavors)
                    }
                    if (state.searchConditions.active) {
                        SearchConditionsSummary(state.searchConditions, Modifier.testTag("ingredient-search-conditions"))
                        FlowRow {
                            TextButton({ onEvent(IngredientsEvent.ClearSearchConditions) },
                                Modifier.testTag("clear-ingredient-search-conditions")) { Text(stringResource(R.string.ui_clear_conditions)) }
                        }
                    }
                    if (preferences.diets.any { it == "Vegetarian" || it == "Halal-friendly" })
                        Text(stringResource(R.string.ui_ingredient_rules_are_limited_and_do_not_provide_diet), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (state.searchOrigin == IngredientSearchOrigin.MANUAL) {
                ingredientSearchResultItems(state, onEvent, explanations, onRecipe, shoppingEnabled, onAddMissing, onRecipeFeedback)
            }
            if (!state.discoveryEnabled) {
                item(key = "assistant-toggle") {
                    val expansion = stringResource(if (showAssistant) R.string.detail_expanded else R.string.detail_collapsed)
                    Surface({ showAssistant = !showAssistant }, Modifier.fillMaxWidth().testTag("ingredient-assistant-toggle")
                        .semantics { stateDescription = expansion },
                        shape = RoundedCornerShape(16.dp), color = colors.surfaceVariant) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.ingredients_add_with_ai_voice),
                                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                                color = colors.primary)
                            Icon(if (showAssistant) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                null, tint = colors.primary)
                        }
                    }
                }
                if (showAssistant) ingredientAssistantItems(state, onEvent, aiTask, onCancelAi, onRetryAi, voiceControls) {
                    onEvent(IngredientsEvent.ConfirmCandidates(it.id, it.revision))
                }
            }
        }
        if (state.discoveryEnabled) {
            AiAssistantButton(
                description = stringResource(R.string.ui_find_recipes_with_ai),
                onClick = {
                    focus.clearFocus()
                    showAssistant = true
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
                    .testTag("ingredient-discovery-open"),
            )
            if (showAssistant) {
                var confirmingRevision by remember { mutableStateOf<Long?>(null) }
                val manualReview = state.candidates?.targetOrigin == IngredientSearchOrigin.MANUAL
                val dismiss = {
                    showAssistant = false
                    onDismissDiscovery()
                }
                LaunchedEffect(state.candidates?.id, state.inputRevision, state.searchOrigin) {
                    if (state.candidates != null) {
                        discoveryList.scrollToItem(if (manualReview) 0 else 1)
                    } else if (confirmingRevision == state.inputRevision) {
                        confirmingRevision = null
                        if (state.searchOrigin == IngredientSearchOrigin.DISCOVERY) discoveryList.scrollToItem(1)
                        else {
                            showAssistant = false
                            revealResults = true
                        }
                    }
                }
                ModalBottomSheet(
                    onDismissRequest = dismiss,
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    modifier = Modifier.testTag("ingredient-discovery-sheet"),
                    containerColor = colors.surface,
                ) {
                    Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(if (manualReview) R.string.ui_edit_conditions else R.string.ui_find_recipes_with_ai),
                                Modifier.weight(1f).semantics { heading() },
                                style = MaterialTheme.typography.titleLarge)
                            IconButton(dismiss, Modifier.testTag("ingredient-discovery-close")) {
                                Icon(Icons.Default.Close, stringResource(R.string.ui_close_ai_recipe_search))
                            }
                        }
                        if (onSaveTemplate != null && !manualReview) TextButton({
                            templateOrigin = IngredientSearchOrigin.DISCOVERY
                            showTemplates = true
                        },
                            Modifier.padding(horizontal = 16.dp).testTag("open-discovery-templates")) {
                            Text(stringResource(R.string.ingredients_search_templates))
                        }
                        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("ingredient-discovery-list"),
                            state = discoveryList, contentPadding = PaddingValues(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ingredientAssistantItems(state, onEvent, aiTask, onCancelAi, onRetryAi, voiceControls) {
                                confirmingRevision = it.inputRevision
                                onEvent(IngredientsEvent.ConfirmCandidates(it.id, it.revision))
                            }
                            if (state.candidates == null && state.searchOrigin == IngredientSearchOrigin.DISCOVERY &&
                                !aiTask.running) {
                                item(key = "discovery-search-status") {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        state.message?.let { IngredientNotice(it) }
                                        TextButton({ onEvent(IngredientsEvent.EditSearchConditions) },
                                            Modifier.testTag("edit-discovery-flavors")) { Text(stringResource(R.string.ui_edit_conditions)) }
                                        if (state.searchConditions.active) {
                                            SearchConditionsSummary(state.searchConditions, Modifier.testTag("ingredient-discovery-conditions"))
                                            if (state.searchConditions.flavors.isNotEmpty()) {
                                                Text(stringResource(R.string.ingredients_temporary_flavors_hint))
                                                TemporaryFlavorActions(state.searchConditions.flavors,
                                                    canSaveFlavors && state.savedPreferences.flavors != state.searchConditions.flavors,
                                                    { onEvent(IngredientsEvent.ClearTemporaryFlavors) }, onSaveFlavors)
                                            }
                                        }
                                        if (state.results != null && !state.loading &&
                                            (state.results.size > 1 || state.unverified.size > 1)) {
                                            SecondaryAction(stringResource(R.string.browse_shuffle_recipes), { onEvent(IngredientsEvent.Shuffle) })
                                        }
                                    }
                                }
                                ingredientSearchResultItems(state, onEvent, explanations, onRecipe,
                                    shoppingEnabled, onAddMissing, onRecipeFeedback, inDiscovery = true)
                            } else {
                                state.message?.let { item(key = "discovery-message") { IngredientNotice(it) } }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showTemplates && onSaveTemplate != null && onDeleteTemplate != null) {
        SearchTemplatesDialog(templates, state.searchConditions, onSaveTemplate, onDeleteTemplate, onLoad = {
            showTemplates = false
            showAssistant = true
            onEvent(IngredientsEvent.LoadTemplate(it, templateOrigin))
        }, onDismiss = { showTemplates = false })
    }
}

@Composable
private fun IngredientSearchActions(onEditConditions: () -> Unit, onTemplates: (() -> Unit)?, onPreferences: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val depth by animateFloatAsState(if (pressed) 1f else 0f, label = "Ingredient conditions press")
    Surface(Modifier.fillMaxWidth().testTag("ingredient-search-actions"),
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 24.dp, bottomEnd = 24.dp, bottomStart = 24.dp),
        color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .8f))) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Surface(onClick = onEditConditions, modifier = Modifier.fillMaxWidth().testTag("edit-temporary-flavors")
                .graphicsLayer { scaleX = 1f - .015f * depth; scaleY = scaleX },
                interactionSource = interaction, shape = RoundedCornerShape(16.dp), color = colors.primaryContainer,
                shadowElevation = if (pressed) 0.dp else 2.dp) {
                Row(Modifier.background(Brush.linearGradient(listOf(colors.primaryContainer, colors.surfaceContainerHigh)))
                    .heightIn(min = 66.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).background(colors.surface.copy(alpha = .8f), RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_filter), null, Modifier.size(21.dp), tint = colors.primary)
                    }
                    Text(stringResource(R.string.ui_edit_conditions), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp),
                        fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(21.dp)
                        .graphicsLayer { translationX = 3.dp.toPx() * depth }, tint = colors.primary)
                }
            }
            onTemplates?.let { open ->
                TextButton(open, Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("open-search-templates"),
                    shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(21.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.ingredients_search_templates), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(12.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                }
                HorizontalDivider(Modifier.padding(start = 62.dp, end = 14.dp), color = colors.outlineVariant.copy(alpha = .55f))
            }
            TextButton(onPreferences, Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("edit-ingredient-preferences"),
                shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant)) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Person, null, Modifier.size(21.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.action_edit_preferences), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.width(12.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SavedConditionsSummary(preferences: UserPreferences) {
    val conditions = buildList {
        if (preferences.cuisines.isNotEmpty()) add(stringResource(R.string.ingredients_saved_cuisines,
            preferences.cuisines.sorted().map { catalogLabel(it) }.joinToString()))
        if (preferences.time != PreferenceOptions.ANY_TIME) add(stringResource(R.string.ingredients_saved_time, appLabel(preferences.time)))
        if (preferences.diets.isNotEmpty()) add(stringResource(R.string.ingredients_saved_diets,
            preferences.diets.sorted().map { appLabel(it) }.joinToString()))
        if (preferences.flavors.isNotEmpty()) add(stringResource(R.string.ingredients_saved_flavors,
            preferences.flavors.sorted().map { appLabel(it) }.joinToString()))
        if (preferences.difficulties.isNotEmpty()) add(stringResource(R.string.ingredients_saved_difficulties,
            preferences.difficulties.sorted().map { appLabel(it) }.joinToString()))
    }
    if (conditions.isNotEmpty()) {
        val separator = if (chineseUi()) "；" else "; "
        Text(stringResource(R.string.ingredients_saved_conditions, conditions.joinToString(separator)),
            Modifier.testTag("ingredient-preferences"))
    }
}

@Composable
private fun SearchConditionsSummary(conditions: IngredientSearchConditions, modifier: Modifier) {
    val cuisine = conditions.cuisine?.let { catalogLabel(it) }
    val time = conditions.minutes?.let {
        stringResource(if (conditions.inclusive) R.string.ingredients_time_at_most else R.string.ingredients_time_under, it)
    }
    val flavors = conditions.flavors.takeIf { it.isNotEmpty() }?.let { selected ->
        stringResource(R.string.ingredients_temporary_flavor_summary, selected.sorted().map { appLabel(it) }.joinToString())
    }
    val priorities = conditions.priorityIngredients.takeIf { it.isNotEmpty() }?.let {
        stringResource(R.string.ingredients_priority_summary, it.map { name -> catalogLabel(name) }.joinToString())
    }
    val exclusions = conditions.excludedIngredients.takeIf { it.isNotEmpty() }?.let {
        stringResource(R.string.ingredients_exclusion_summary, it.map { name -> catalogLabel(name) }.joinToString())
    }
    Text(stringResource(R.string.ui_this_search, listOfNotNull(cuisine, time, flavors, priorities, exclusions).joinToString(" · ")), modifier)
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun TemporaryFlavorActions(flavors: Set<String>, canSave: Boolean, onClear: () -> Unit,
    onSave: ((Set<String>) -> Unit)?) {
    var requested by remember { mutableStateOf<Set<String>?>(null) }
    FlowRow {
        TextButton(onClear, Modifier.testTag("clear-temporary-flavors")) { Text(stringResource(R.string.ingredients_clear_temporary_flavors)) }
        if (onSave != null) TextButton({ requested = flavors.toSet() }, Modifier.testTag("save-temporary-flavors"), enabled = canSave) {
            Text(stringResource(R.string.ingredients_save_temporary_flavors))
        }
    }
    requested?.let { selected ->
        ConfirmationDialog(stringResource(R.string.ingredients_save_flavors_title),
            stringResource(R.string.ingredients_save_flavors_message, selected.sorted().map { appLabel(it) }.joinToString()),
            stringResource(R.string.preferences_save), { onSave?.invoke(selected); requested = null }, { requested = null })
    }
}

@Composable
private fun IngredientNotice(message: IngredientMessage) {
    val text = when (message) {
        is IngredientMessage.Text -> message.value
        is IngredientMessage.Resource -> message.limit?.let { stringResource(message.id, it) } ?: stringResource(message.id)
        is IngredientMessage.CuisineConflict -> stringResource(
            if (message.supportedByCatalogue) R.string.ingredients_cuisine_conflict else R.string.ingredients_cuisine_unavailable,
            catalogLabel(message.cuisine))
    }
    Notice(text)
}

@Composable
private fun SearchPreferenceNotices(state: IngredientsUiState) {
    if (state.appliedCuisines.isNotEmpty()) Text(stringResource(R.string.browse_applied_cuisines, state.appliedCuisines.map { catalogLabel(it) }.joinToString()))
    if (state.appliedCuisines.isNotEmpty() && state.unsupportedCuisines.isNotEmpty()) {
        Notice(stringResource(R.string.browse_unsupported_cuisines, state.unsupportedCuisines.map { catalogLabel(it) }.joinToString()))
    }
    state.savedPreferences.unappliedDescription()?.let {
        Notice(stringResource(R.string.ui_not_applied_to_these_results, it))
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.ingredientAssistantItems(
    state: IngredientsUiState, onEvent: (IngredientsEvent) -> Unit, aiTask: AiTaskState,
    onCancelAi: () -> Unit, onRetryAi: () -> Unit, voiceControls: (@Composable () -> Unit)?,
    onConfirm: (IngredientCandidateDraft) -> Unit,
) {
    if (state.candidates?.targetOrigin != IngredientSearchOrigin.MANUAL || !state.discoveryEnabled) item(key = "assistant-input") {
        val focus = LocalFocusManager.current
        val colors = MaterialTheme.colorScheme
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(state.description, { onEvent(IngredientsEvent.Description(it)) },
                Modifier.fillMaxWidth().testTag("ingredient-description"), label = {
                    Text(if (state.discoveryEnabled) stringResource(R.string.language_describe_search) else appLabel("Describe what you have (English)"))
                }, placeholder = {
                    Text(if (state.discoveryEnabled) stringResource(R.string.language_discovery_example)
                        else "I have tomatoes, garlic and two eggs")
                }, minLines = 2, maxLines = if (state.discoveryEnabled) 5 else Int.MAX_VALUE,
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant,
                    unfocusedContainerColor = colors.surface, focusedContainerColor = colors.surface))
            voiceControls?.invoke()
            PrimaryAction(stringResource(if (state.discoveryEnabled) R.string.ingredients_review_search_conditions else R.string.ingredients_extract),
                { focus.clearFocus(); onEvent(IngredientsEvent.Extract) },
                Modifier.testTag("extract-ingredients"), enabled = state.description.isNotBlank() && !aiTask.running)
            if (aiTask.running || aiTask.error != null || aiTask.canRetry) AiRequestPanel(aiTask, onCancelAi, onRetryAi)
        }
    }
    state.candidates?.let { draft ->
        item(key = "assistant-review") { Text(stringResource(if (state.discoveryEnabled || draft.editingConditions)
            R.string.ui_review_search_candidates else R.string.ingredients_review_candidates),
            style = MaterialTheme.typography.titleLarge) }
        if (draft.editingConditions) item(key = "review-available-input") {
            val focus = LocalFocusManager.current
            IngredientInput(state.input, { onEvent(IngredientsEvent.Input(it)) }, tagPrefix = "review-") {
                onEvent(IngredientsEvent.Add)
                focus.clearFocus()
            }
        }
        draft.items.forEachIndexed { index, candidate -> item(key = "candidate-${draft.id}-$index") {
            val colors = MaterialTheme.colorScheme
            OutlinedTextField(candidate.name, { onEvent(IngredientsEvent.EditCandidate(draft.id, index, it)) },
                Modifier.fillMaxWidth().testTag("ingredient-candidate-$index"), label = { Text(stringResource(R.string.ui_ingredient, index + 1)) },
                supportingText = { Text(stringResource(R.string.ingredients_candidate_source, candidate.quote)) }, shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant,
                    unfocusedContainerColor = colors.surface, focusedContainerColor = colors.surface),
                trailingIcon = { IconButton({ onEvent(IngredientsEvent.RemoveCandidate(draft.id, index)) }) {
                    Icon(Icons.Default.Close, stringResource(R.string.ui_remove_candidate, index + 1))
                } })
        } }
        if (state.discoveryEnabled || draft.editingConditions) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(draft.timeInput, { onEvent(IngredientsEvent.EditTime(draft.id, it)) },
                    Modifier.fillMaxWidth().testTag("ingredient-draft-time"),
                    label = { Text(stringResource(R.string.ui_time_limit_minutes_optional)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { draft.discovery?.timeLimit?.let { Text(stringResource(R.string.ingredients_candidate_source, it.quote)) } })
                if (draft.timeInput.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(draft.inclusive, { onEvent(IngredientsEvent.IncludeTimeLimit(draft.id, it)) },
                        Modifier.testTag("ingredient-draft-inclusive").semantics { stateDescription =
                            if (draft.inclusive) "At most" else "Under" })
                    Text(stringResource(R.string.ui_include_the_limit))
                }
                OutlinedTextField(draft.cuisineInput, { onEvent(IngredientsEvent.EditCuisine(draft.id, it)) },
                    Modifier.fillMaxWidth().testTag("ingredient-draft-cuisine"), label = { Text(stringResource(R.string.ui_cuisine_optional)) },
                    singleLine = true, supportingText = { draft.discovery?.cuisine?.let { Text(stringResource(R.string.ingredients_candidate_source, it.quote)) } })
                val unapplied = draft.discovery?.unapplied.orEmpty()
                if (unapplied.isNotEmpty()) Notice(stringResource(R.string.ui_not_applied_to_this_search, unapplied.joinToString(" · ")))
            }
        }
        if (state.discoveryEnabled || draft.editingConditions) item(key = "ingredient-use-exclude-review") {
            IngredientUseAndExclusionFields(state.ingredients, draft, onEvent)
        }
        item(key = "temporary-flavor-review") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ingredients_temporary_flavors), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreferenceOptions.flavors.forEach { flavor ->
                        FilterChip(selected = flavor in draft.flavors,
                            onClick = { onEvent(IngredientsEvent.ToggleFlavor(draft.id, flavor)) },
                            label = { Text(appLabel(flavor)) }, modifier = Modifier.testTag("temporary-flavor-$flavor"))
                    }
                }
                draft.discovery?.flavors.orEmpty().forEach { flavor ->
                    Text(stringResource(R.string.ingredients_flavor_source, appLabel(flavor.name), flavor.quote),
                        Modifier.testTag("temporary-flavor-source-${flavor.name}"))
                }
                TextButton({ onEvent(IngredientsEvent.ClearDraftFlavors(draft.id)) }, Modifier.testTag("clear-draft-flavors"),
                    enabled = draft.flavors.isNotEmpty()) { Text(stringResource(R.string.ingredients_clear_temporary_flavors)) }
            }
        }
        item {
            val focus = LocalFocusManager.current
            PrimaryAction(stringResource(if (state.discoveryEnabled || draft.editingConditions)
                R.string.ingredients_confirm_discovery else R.string.ingredients_add_candidates),
                { focus.clearFocus(); onConfirm(draft) },
                Modifier.testTag("confirm-candidates"),
                enabled = draft.items.isNotEmpty() || ((state.discoveryEnabled || draft.editingConditions) && state.ingredients.isNotEmpty()))
        }
    }
}

private fun LazyListScope.ingredientSearchResultItems(
    state: IngredientsUiState, onEvent: (IngredientsEvent) -> Unit, explanations: List<CandidateExplanation>?,
    onRecipe: (Recipe) -> Unit, shoppingEnabled: Boolean, onAddMissing: ((String) -> Unit)?,
    onRecipeFeedback: ((String, Boolean) -> Unit)?, inDiscovery: Boolean = false,
) {
    val checking = state.loading ||
        (inDiscovery && state.catalogDescription != null && state.pendingCount > 0 && state.batchError == null)
    if (checking || state.results != null || state.errorMessage != null || state.batchError != null) {
        item(key = "ingredient-results-summary") {
            Column(Modifier.fillMaxWidth().testTag("ingredient-results-summary")
                .semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ingredients_results_title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                state.results?.let { results ->
                    Text(stringResource(R.string.ingredients_results_counts, results.size, state.unverified.size),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    if (results.isNotEmpty() || state.unverified.isNotEmpty()) {
                        Text(stringResource(R.string.ingredients_results_hint),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                SearchPreferenceNotices(state)
                val minutes = state.suggestedMinutes
                if (minutes != null || state.canSuggestClearingCuisine) {
                    SearchAdjustmentSuggestions(minutes, state.canSuggestClearingCuisine, onEvent)
                }
            }
        }
    }
    if (checking) item { LoadingState(stringResource(R.string.ingredients_checking_recipes)) }
    if (state.emptyIngredients.isNotEmpty()) item {
        Notice(stringResource(R.string.ingredients_no_candidates_for, state.emptyIngredients.map { catalogLabel(it) }.joinToString()))
    }
    state.errorMessage?.let { item { ErrorState(message = it, recoveryLabel = stringResource(R.string.preferences_try_again)) {
        onEvent(IngredientsEvent.Retry)
    } } }
    state.results?.let { results ->
        if (state.savedPreferences.cuisines.isNotEmpty() && state.appliedCuisines.isEmpty()) item {
            EmptyState(stringResource(R.string.browse_no_supported_cuisines), stringResource(R.string.ui_not_supported_edit_your_preferences, state.unsupportedCuisines.map { catalogLabel(it) }.joinToString()))
        } else {
            if (state.totalCandidateCount > state.candidateLimit) item {
                Notice(stringResource(R.string.ui_only_the_first_60_of_candidates_can_be_checked_selec, state.totalCandidateCount))
            }
            if (results.isNotEmpty()) item { Text(stringResource(R.string.ingredients_confirmed_results, results.size),
                Modifier.testTag("ingredient-passed-results").semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
            if (results.isEmpty() && state.unverified.isEmpty() && !checking && state.batchError == null) item {
                EmptyState(stringResource(R.string.ingredients_no_matching_recipes), stringResource(when {
                    state.pendingCount > 0 -> R.string.browse_no_matches_pending
                    inDiscovery -> R.string.ingredients_edit_discovery_hint
                    state.searchConditions.active -> R.string.ingredients_edit_active_conditions_hint
                    else -> R.string.ingredients_change_search_hint
                }))
            }
            results.forEach { match -> item(key = match.recipe.id) {
                IngredientResultCard(match.recipe, match, emptyList(), explanations, onRecipe, shoppingEnabled, onAddMissing,
                    state.recommendationSignals, match.recipe.support.matchedFlavors(state.rankingFlavors),
                    state.searchConditions, onRecipeFeedback)
            } }
            if (state.unverified.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.ingredients_unverified_results, state.unverified.size),
                        Modifier.testTag("ingredient-unverified-results").semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.ingredients_unverified_hint),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            state.unverified.forEach { preview -> item(key = preview.id) {
                IngredientResultCard(preview, state.unverifiedIngredientMatches[preview.id],
                    state.unverifiedReasons[preview.id].orEmpty(), null, onRecipe, shoppingEnabled, onAddMissing,
                    state.recommendationSignals, preview.support.matchedFlavors(state.rankingFlavors),
                    state.searchConditions, onRecipeFeedback)
            } }
        }
    }
    if (!checking && state.batchError != null) item {
        ErrorState(stringResource(R.string.browse_batch_not_checked), state.batchError, stringResource(R.string.preferences_try_again)) {
            onEvent(IngredientsEvent.Retry)
        }
    }
    else if (!checking && state.results != null && state.pendingCount > 0) item {
        SecondaryAction(stringResource(R.string.ui_continue_checking_up_to_20), { onEvent(IngredientsEvent.ContinueChecking) }, Modifier.testTag("continue-ingredient-checking"))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngredientResultCard(preview: RecipePreview, match: MissingIngredientMatch?, issues: List<PreferenceIssue>,
    explanations: List<CandidateExplanation>?, onRecipe: (Recipe) -> Unit,
    shoppingEnabled: Boolean, onAddMissing: ((String) -> Unit)?,
    signals: RecommendationSignals, flavors: Set<String>, conditions: IngredientSearchConditions,
    onRecipeFeedback: ((String, Boolean) -> Unit)?) {
    var expanded by rememberSaveable(preview.id, match?.missingIngredients) { mutableStateOf(false) }
    val recipe = preview.toDisplayRecipe()
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (explanations != null) {
            Text(stringResource(R.string.ingredients_candidate_rule))
            val explanation = explanations.firstOrNull { it.recipeId == preview.id && it.sourceVersion == PrototypeFixtures.VERSION && it.reason.isNotBlank() && it.reviewedRejection == null }
            if (explanation != null) Notice(stringResource(R.string.ui_fixed_explanation_sample, explanation.reason))
            else Notice(stringResource(R.string.ui_no_valid_explanation_for_this_candidate_and_source_v), Modifier.testTag("explanation-fallback"))
        }
        RecipeCard(recipe, { onRecipe(recipe) })
        RecommendationReasons(preview.id, signals, flavors, match?.availableIngredients.orEmpty(),
            temporaryFlavors = conditions.flavors.isNotEmpty(),
            priorityIngredients = match?.priorityMatches(conditions.priorityIngredients).orEmpty())
        if (onRecipeFeedback != null) {
            val marked = preview.id in signals.lessRecommendedIds
            TextButton({ onRecipeFeedback(preview.id, !marked) }, Modifier.testTag("recipe-feedback-${preview.id}")) {
                Text(stringResource(if (marked) R.string.ingredients_undo_feedback else R.string.ingredients_less_recommend))
            }
        }
        if (match != null) {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val detailState = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ingredient_match_available, match.matchedIngredientCount),
                            Modifier.padding(start = 4.dp).testTag("available-ingredients-${preview.id}"),
                            style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
                        FilledTonalButton({ expanded = !expanded }, Modifier.heightIn(min = 48.dp)
                            .testTag("missing-ingredients-${preview.id}").semantics { stateDescription = detailState },
                            shape = IngredientLabelShape, contentPadding = PaddingValues(horizontal = 12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer)) {
                            Text(if (match.missingIngredientCount == 0) stringResource(R.string.ui_all_ingredients_available)
                                else stringResource(R.string.ingredient_match_missing, match.missingIngredientCount))
                            Spacer(Modifier.width(6.dp))
                            Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                null, Modifier.size(18.dp))
                        }
                    }
                    if (expanded) {
                        HorizontalDivider(color = colors.outlineVariant)
                        if (match.availableIngredients.isNotEmpty()) Text(
                            stringResource(R.string.ui_you_have, match.availableIngredients.map { catalogLabel(it) }.joinToString()),
                            style = MaterialTheme.typography.bodyMedium)
                        if (match.missingIngredients.isNotEmpty()) {
                            Text(stringResource(R.string.ui_missing_ingredients), style = MaterialTheme.typography.labelLarge)
                            FlowRow(Modifier.fillMaxWidth().testTag("missing-list-${preview.id}").semantics(mergeDescendants = true) {},
                                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                match.missingIngredients.forEach { ingredient ->
                                    Surface(shape = IngredientLabelShape, color = colors.surfaceVariant, contentColor = colors.onSurfaceVariant) {
                                        Text(catalogLabel(ingredient), Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                    if (onAddMissing != null && match.missingIngredients.isNotEmpty()) {
                        SecondaryAction(stringResource(R.string.preparation_add_missing_ingredients), { onAddMissing(preview.id) },
                            Modifier.testTag("add-missing-${preview.id}"), enabled = shoppingEnabled)
                    }
                }
            }
        }
        if (issues.isNotEmpty()) Notice(stringResource(R.string.ingredients_confirmation_reasons,
            issues.map { it.description() }.joinToString(if (chineseUi()) "；" else "; ")),
            Modifier.testTag("ingredient-issues-${preview.id}"))
    }
}

@Composable
private fun IngredientInput(value: String, onChange: (String) -> Unit, tagPrefix: String = "", onAdd: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    val field: @Composable (Modifier) -> Unit = { modifier ->
        OutlinedTextField(value, onChange, modifier.testTag("${tagPrefix}ingredient-input"),
            label = { Text(stringResource(R.string.ui_ingredient_english)) }, placeholder = { Text(stringResource(R.string.ui_e_g_tomato)) }, singleLine = true,
            shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (value.isNotBlank()) onAdd() }),
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface, focusedContainerColor = MaterialTheme.colorScheme.surface))
    }
    BoxWithConstraints {
        if (maxWidth < 330.dp || fontScale > 1.2f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field(Modifier.fillMaxWidth())
                SecondaryAction(stringResource(R.string.personal_add_ingredient), onAdd, Modifier.testTag("${tagPrefix}add-ingredient"), enabled = value.isNotBlank())
            }
        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            field(Modifier.weight(1f))
            FilledTonalButton(onAdd, Modifier.heightIn(min = 56.dp).padding(top = 6.dp).testTag("${tagPrefix}add-ingredient"),
                enabled = value.isNotBlank(), shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(horizontal = 14.dp)) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_add))
            }
        }
    }
}
