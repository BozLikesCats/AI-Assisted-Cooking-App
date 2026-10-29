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
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.prototype.CandidateExplanation
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ai.AiTaskState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhatCanICookScreen(state: IngredientsUiState, recipes: List<Recipe>, onEvent: (IngredientsEvent) -> Unit,
    explanations: List<CandidateExplanation>? = null, aiTask: AiTaskState = AiTaskState(),
    onCancelAi: () -> Unit = {}, onRetryAi: () -> Unit = {},
    voiceControls: (@Composable () -> Unit)? = null, onRecipe: (Recipe) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var showAssistant by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxWidth().testTag("ingredients-screen"),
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
                        PrimaryAction("Find recipes", { focus.clearFocus(); onEvent(IngredientsEvent.Find(recipes)) },
                            enabled = state.ingredients.isNotEmpty() && recipes.isNotEmpty())
                        Text(if (recipes.isEmpty()) "Open Browse to load recipes first." else "Matches recipes you’ve loaded in Browse.",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp), color = colors.onSurfaceVariant)
                        Text("Cuisine preferences currently apply to Browse only.",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            state.message?.let { item { Notice(it) } }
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
            state.results?.let { results ->
                item { Text("Recipe matches", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
                if (results.isEmpty()) item { EmptyState("No matching recipes", "Browse more recipes or change your ingredients.") }
                results.forEach { recipe -> item(key = recipe.id) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (explanations != null) {
                            Text("Rule: this candidate matched at least one entered ingredient name.")
                            val explanation = explanations.firstOrNull { it.recipeId == recipe.id && it.sourceVersion == PrototypeFixtures.VERSION && it.reason.isNotBlank() && it.reviewedRejection == null }
                            if (explanation != null) Notice("Fixed explanation sample: ${explanation.reason}")
                            else Notice("No valid explanation for this candidate and source version. The rule and recipe remain available.", Modifier.testTag("explanation-fallback"))
                        }
                        RecipeCard(recipe, { onRecipe(recipe) })
                    }
                } }
            }
        }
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
