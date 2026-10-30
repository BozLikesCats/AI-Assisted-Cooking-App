package com.group26.aicooking.ui.whatcanicook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.ui.recipe.description
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.prototype.CandidateExplanation
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ai.AiTaskState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhatCanICookScreen(state: IngredientsUiState, onEvent: (IngredientsEvent) -> Unit,
    explanations: List<CandidateExplanation>? = null, aiTask: AiTaskState = AiTaskState(),
    onCancelAi: () -> Unit = {}, onRetryAi: () -> Unit = {},
    voiceControls: (@Composable () -> Unit)? = null, onPreferences: () -> Unit = {}, onRecipe: (Recipe) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var showAssistant by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxWidth().testTag("ingredients-screen").semantics {
            stateDescription = if (state.loading) "Checking recipes" else "Ready for ingredients"
        },
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(key = "heading") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Choose ingredients", Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.SansSerif,
                            fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp))
                    Text("Start with what’s in your kitchen.", style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    IngredientInput(state.input, { onEvent(IngredientsEvent.Input(it)) }) {
                        onEvent(IngredientsEvent.Add)
                        focus.clearFocus()
                    }
                    Text("Quick add", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("tomato", "garlic", "egg", "mushroom").forEach { ingredient ->
                            val selected = ingredient in state.ingredients
                            FilterChip(selected, {
                                onEvent(if (selected) IngredientsEvent.Remove(ingredient) else IngredientsEvent.AddSuggestion(ingredient))
                                focus.clearFocus()
                            }, label = { Text(ingredient, fontWeight = FontWeight.Medium) },
                                leadingIcon = if (selected) { { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) } } else null,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("suggestion-$ingredient"),
                                shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(containerColor = colors.surface, labelColor = colors.onSurfaceVariant,
                                    selectedContainerColor = colors.primary, selectedLabelColor = colors.onPrimary, selectedLeadingIconColor = colors.onPrimary),
                                border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant))
                        }
                    }
                }
            }
            item(key = "selected") {
                Surface(shape = RoundedCornerShape(20.dp), color = colors.surface,
                    border = BorderStroke(1.dp, colors.outlineVariant)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Your ingredients", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        if (state.ingredients.isEmpty()) Text("No ingredients added yet.", style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant)
                        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.ingredients.forEach { ingredient ->
                                IngredientTag(ingredient) { onEvent(IngredientsEvent.Remove(ingredient)) }
                            }
                        }
                        PrimaryAction("Find recipes", { focus.clearFocus(); onEvent(IngredientsEvent.Find) },
                            Modifier.testTag("find-ingredient-recipes"), enabled = state.ingredients.isNotEmpty() && !state.loading)
                        Text("Find recipes using at least one listed ingredient and your saved preferences. Missing ingredients are allowed.",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp), color = colors.onSurfaceVariant)
                        SecondaryAction(if (state.catalogDescription == null) "Refresh recipes" else "Recheck catalogue", { onEvent(IngredientsEvent.Refresh) }, Modifier.testTag("refresh-ingredient-recipes"),
                            enabled = state.ingredients.isNotEmpty() && !state.loading)
                    }
                }
            }
            state.message?.let { item { Notice(it) } }
            item(key = "preferences") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val preferences = state.savedPreferences
                    val conditions = buildList {
                        if (preferences.cuisines.isNotEmpty()) add("Cuisines: ${preferences.cuisines.sorted().joinToString()}")
                        if (preferences.time != PreferenceOptions.ANY_TIME) add("Time: ${preferences.time}")
                        if (preferences.diets.isNotEmpty()) add("Dietary choices: ${preferences.diets.sorted().joinToString()}")
                        if (preferences.flavors.isNotEmpty()) add("Flavor: ${preferences.flavors.sorted().joinToString()}")
                    }
                    if (conditions.isNotEmpty()) Text("Saved conditions: ${conditions.joinToString("; ")}", Modifier.testTag("ingredient-preferences"))
                    if (state.appliedCuisines.isNotEmpty()) Text("Applied cuisines: ${state.appliedCuisines.joinToString()}")
                    if (state.appliedCuisines.isNotEmpty() && state.unsupportedCuisines.isNotEmpty())
                        Notice("Not supported: ${state.unsupportedCuisines.joinToString()}. Cuisine coverage is incomplete.")
                    if (state.unappliedPreferences.isNotEmpty()) Notice("Not applied to these results: ${state.unappliedPreferences.joinToString("; ")}")
                    if (preferences.diets.any { it == "Vegetarian" || it == "Halal-friendly" })
                        Text("Ingredient rules are limited and do not provide dietary or religious certification.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onPreferences, Modifier.testTag("edit-ingredient-preferences")) { Text("Edit preferences") }
                }
            }
            item(key = "assistant-toggle") {
                Surface({ showAssistant = !showAssistant }, Modifier.fillMaxWidth().testTag("ingredient-assistant-toggle")
                    .semantics { stateDescription = if (showAssistant) "Expanded" else "Collapsed" },
                    shape = RoundedCornerShape(16.dp), color = colors.surfaceVariant) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Add with AI or voice", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                            color = colors.primary)
                        Icon(if (showAssistant) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            null, tint = colors.primary)
                    }
                }
            }
            if (showAssistant) {
                item {
                    OutlinedTextField(state.description, { onEvent(IngredientsEvent.Description(it)) },
                        Modifier.fillMaxWidth().testTag("ingredient-description"), label = { Text("Describe what you have (English)") },
                        placeholder = { Text("e.g. I have tomatoes, garlic and two eggs") }, minLines = 2,
                        shape = MaterialTheme.shapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant,
                            unfocusedContainerColor = colors.surface, focusedContainerColor = colors.surface))
                }
                if (voiceControls != null) item { voiceControls() }
                item {
                    PrimaryAction("Extract ingredients", { focus.clearFocus(); onEvent(IngredientsEvent.Extract) },
                        Modifier.testTag("extract-ingredients"), enabled = state.description.isNotBlank() && !aiTask.running)
                }
                if (aiTask.running || aiTask.error != null || aiTask.canRetry) item { AiRequestPanel(aiTask, onCancelAi, onRetryAi) }
                state.candidates?.let { draft ->
                    item { Text("Review before adding", style = MaterialTheme.typography.titleLarge) }
                    draft.items.forEachIndexed { index, candidate -> item(key = "candidate-${draft.id}-$index") {
                        OutlinedTextField(candidate.name, { onEvent(IngredientsEvent.EditCandidate(draft.id, index, it)) },
                            Modifier.fillMaxWidth().testTag("ingredient-candidate-$index"), label = { Text("Ingredient ${index + 1}") },
                            supportingText = { Text("From: “${candidate.quote}”") }, shape = MaterialTheme.shapes.medium,
                            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant,
                                unfocusedContainerColor = colors.surface, focusedContainerColor = colors.surface),
                            trailingIcon = { IconButton({ onEvent(IngredientsEvent.RemoveCandidate(draft.id, index)) }) {
                                Icon(Icons.Default.Close, "Remove candidate ${index + 1}")
                            } })
                    } }
                    item { PrimaryAction("Add to ingredients", { focus.clearFocus(); onEvent(IngredientsEvent.ConfirmCandidates(draft.id, draft.revision)) },
                        Modifier.testTag("confirm-candidates"), enabled = draft.items.isNotEmpty()) }
                }
            }
            if (state.emptyIngredients.isNotEmpty()) item {
                Notice("No candidates returned for: ${state.emptyIngredients.joinToString()}. Try another ingredient name if needed.")
            }
            state.errorMessage?.let { item { ErrorState(message = it) { onEvent(IngredientsEvent.Retry) } } }
            state.results?.let { results ->
                item { Text("Recipe matches", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
                if (state.savedPreferences.cuisines.isNotEmpty() && state.appliedCuisines.isEmpty()) item {
                    EmptyState("No supported cuisines", "Not supported: ${state.unsupportedCuisines.joinToString()}. Edit your preferences.")
                } else {
                    item {
                        state.catalogDescription?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        Text("Checked ${state.evaluatedCount} of ${minOf(state.totalCandidateCount, state.candidateLimit)} · Excluded ${state.excludedCount} · Not checked ${state.pendingCount}",
                            Modifier.testTag("ingredient-progress"))
                        DataCoverage(state.dataCoverage, state.evaluatedCount)
                        if (state.savedPreferences.diets.any { it == "High protein" || it == "Low calorie" })
                            Text(NUTRITION_RULES, style = MaterialTheme.typography.bodySmall)
                    }
                    item { Text("Selected flavors filter results. Sorted by fewest missing types, then most matched. Estimates are labelled; quantities still need checking.",
                        style = MaterialTheme.typography.bodySmall) }
                    if (state.totalCandidateCount > state.candidateLimit) item {
                        Notice("Only the first 60 of ${state.totalCandidateCount} candidates can be checked, selected by title. Change ingredients or preferences to narrow the search.")
                    }
                    item { Text("Matches your preferences (${results.size})", Modifier.testTag("ingredient-passed-results").semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
                    if (results.isEmpty()) item {
                        EmptyState("No matching recipes", when {
                            state.unverified.isNotEmpty() -> "No matches yet. Some recipes below are missing information."
                            state.pendingCount > 0 -> "No matches yet. There are more recipes to check."
                            else -> "Change your ingredients or preferences, then tap Find recipes."
                        })
                    }
                    results.forEach { match -> item(key = match.recipe.id) {
                        IngredientResultCard(match.recipe, match, emptyList(), explanations, state.savedPreferences.flavors, onRecipe)
                    } }
                    if (state.unverified.isNotEmpty()) item {
                        Text("Missing information (${state.unverified.size})", Modifier.testTag("ingredient-unverified-results").semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    }
                    state.unverified.forEach { preview -> item(key = preview.id) {
                        IngredientResultCard(preview, state.unverifiedIngredientMatches[preview.id],
                            state.unverifiedReasons[preview.id].orEmpty(), null, state.savedPreferences.flavors, onRecipe)
                    } }
                }
            }
            if (state.loading) item { LoadingState("Checking recipes…") }
            else if (state.batchError != null) item { ErrorState("Batch not checked", state.batchError) { onEvent(IngredientsEvent.Retry) } }
            else if (state.results != null && state.pendingCount > 0) item {
                SecondaryAction("Continue checking (up to 20)", { onEvent(IngredientsEvent.ContinueChecking) }, Modifier.testTag("continue-ingredient-checking"))
            }
        }
    }
}

@Composable
private fun IngredientResultCard(preview: RecipePreview, match: MissingIngredientMatch?, issues: List<PreferenceIssue>,
    explanations: List<CandidateExplanation>?, selectedFlavors: Set<String>, onRecipe: (Recipe) -> Unit) {
    var expanded by rememberSaveable(preview.id, match?.missingIngredients) { mutableStateOf(false) }
    val recipe = preview.toDisplayRecipe()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (explanations != null) {
            Text("Rule: this candidate matched at least one entered ingredient name.")
            val explanation = explanations.firstOrNull { it.recipeId == preview.id && it.sourceVersion == PrototypeFixtures.VERSION && it.reason.isNotBlank() && it.reviewedRejection == null }
            if (explanation != null) Notice("Fixed explanation sample: ${explanation.reason}")
            else Notice("No valid explanation for this candidate and source version. The rule and recipe remain available.", Modifier.testTag("explanation-fallback"))
        }
        RecipeCard(recipe, { onRecipe(recipe) })
        RecipeFacts(recipe, selectedFlavors)
        if (match == null) Text("Ingredient match and missing counts are unknown.", Modifier.testTag("ingredient-counts-${preview.id}"))
        else {
            Text("Matched ${match.matchedIngredientCount} of ${match.totalIngredientCount} ingredient types · Missing ${match.missingIngredientCount}", Modifier.testTag("ingredient-counts-${preview.id}"))
            if (match.missingIngredients.isNotEmpty()) {
                TextButton({ expanded = !expanded }, Modifier.testTag("missing-ingredients-${preview.id}")) {
                    Text(if (expanded) "Hide missing ingredients" else "Show missing ingredients")
                }
                if (expanded) Text(match.missingIngredients.joinToString(), Modifier.testTag("missing-list-${preview.id}"))
            } else Text("All listed ingredient names matched. Check quantities before cooking.", style = MaterialTheme.typography.bodySmall)
        }
        if (issues.isNotEmpty()) Notice("Missing information: ${issues.joinToString("; ") { it.description() }}", Modifier.testTag("ingredient-issues-${preview.id}"))
    }
}

@Composable
private fun IngredientInput(value: String, onChange: (String) -> Unit, onAdd: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    val field: @Composable (Modifier) -> Unit = { modifier ->
        OutlinedTextField(value, onChange, modifier.testTag("ingredient-input"),
            label = { Text("Ingredient (English)") }, placeholder = { Text("e.g. tomato") }, singleLine = true,
            shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (value.isNotBlank()) onAdd() }),
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface, focusedContainerColor = MaterialTheme.colorScheme.surface))
    }
    BoxWithConstraints {
        if (maxWidth < 330.dp || fontScale > 1.2f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field(Modifier.fillMaxWidth())
                SecondaryAction("Add ingredient", onAdd, Modifier.testTag("add-ingredient"), enabled = value.isNotBlank())
            }
        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            field(Modifier.weight(1f))
            FilledTonalButton(onAdd, Modifier.heightIn(min = 56.dp).padding(top = 6.dp).testTag("add-ingredient"),
                enabled = value.isNotBlank(), shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(horizontal = 14.dp)) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add")
            }
        }
    }
}
