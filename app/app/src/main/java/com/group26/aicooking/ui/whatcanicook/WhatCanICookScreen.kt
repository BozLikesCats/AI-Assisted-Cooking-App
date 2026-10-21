package com.group26.aicooking.ui.whatcanicook

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.prototype.CandidateExplanation
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ai.AiTaskState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhatCanICookScreen(state: IngredientsUiState, recipes: List<Recipe>, onEvent: (IngredientsEvent) -> Unit,
    explanations: List<CandidateExplanation>? = null, aiTask: AiTaskState = AiTaskState(),
    aiLabel: String = "Fixed AI sample", onCancelAi: () -> Unit = {}, onRetryAi: () -> Unit = {},
    voiceControls: (@Composable () -> Unit)? = null, onRecipe: (Recipe) -> Unit) {
    ScreenList("ingredients-screen") {
        item { DemoBanner("Local recipe matching · $aiLabel extraction") }
        item { PageHeading("A good place to start", "What can I cook?", "Tell us what you have. We’ll find a little inspiration in the sample collection.") }
        item { OutlinedTextField(state.description, { onEvent(IngredientsEvent.Description(it)) },
            Modifier.fillMaxWidth().testTag("ingredient-description"), label = { Text("Describe your ingredients (English)") }, minLines = 2) }
        item { PrimaryAction("Extract ingredients", { onEvent(IngredientsEvent.Extract) }, Modifier.testTag("extract-ingredients"),
            enabled = state.description.isNotBlank() && !aiTask.running) }
        item { AiRequestPanel(aiTask, onCancelAi, onRetryAi) }
        state.candidates?.let { draft ->
            item { Text("Candidate ingredients · edit and confirm together") }
            draft.items.forEachIndexed { index, candidate -> item(key = "candidate-${draft.id}-$index") {
                Column {
                    OutlinedTextField(candidate.name, { onEvent(IngredientsEvent.EditCandidate(draft.id, index, it)) },
                        Modifier.fillMaxWidth().testTag("ingredient-candidate-$index"), label = { Text("Candidate ${index + 1}") },
                        supportingText = { Text("Source: ${candidate.quote}") })
                    SecondaryAction("Remove candidate ${index + 1}", { onEvent(IngredientsEvent.RemoveCandidate(draft.id, index)) })
                }
            } }
            item { PrimaryAction("Confirm all candidates", { onEvent(IngredientsEvent.ConfirmCandidates(draft.id, draft.revision)) },
                Modifier.testTag("confirm-candidates")) }
        }
        if (voiceControls != null) item { voiceControls() }
        item {
            OutlinedTextField(state.input, { onEvent(IngredientsEvent.Input(it)) }, Modifier.fillMaxWidth().testTag("ingredient-input"),
                label = { Text("An ingredient") }, placeholder = { Text("e.g. tomato") }, singleLine = true,
                shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onEvent(IngredientsEvent.Add) }))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryAction("Add ingredient", { onEvent(IngredientsEvent.Add) }, Modifier.weight(1f))
                if (voiceControls == null) SecondaryAction("Use voice", { onEvent(IngredientsEvent.Voice) }, Modifier.weight(1f))
            }
        }
        state.message?.let { item { Notice(it) } }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Try a sample ingredient", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("tomato", "garlic", "egg", "mushroom").forEach { ingredient ->
                        SuggestionChip({ onEvent(IngredientsEvent.AddSuggestion(ingredient)) }, label = { Text(ingredient) })
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("On your counter", style = MaterialTheme.typography.titleLarge)
                if (state.ingredients.isEmpty()) Text("Your ingredient list is empty.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.ingredients.forEach { ingredient ->
                        IngredientTag(ingredient) { onEvent(IngredientsEvent.Remove(ingredient)) }
                    }
                }
            }
        }
        item { PrimaryAction("Find sample recipes", { onEvent(IngredientsEvent.Find(recipes)) }, enabled = state.ingredients.isNotEmpty() && recipes.isNotEmpty()) }
        item { Notice("Matching uses local ingredient-name rules. AI extraction needs review; combined preference matching is not connected. Canonical names await the agreed vocabulary.") }
        state.results?.let { results ->
            item { Text("${results.size} sample suggestions", style = MaterialTheme.typography.titleLarge) }
            if (results.isEmpty()) item { EmptyState("Nothing in this sample collection", "Try tomato, garlic, egg or mushroom, or change your ingredients.") }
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
