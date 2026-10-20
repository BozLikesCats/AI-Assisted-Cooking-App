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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhatCanICookScreen(state: IngredientsUiState, recipes: List<Recipe>, onEvent: (IngredientsEvent) -> Unit,
    explanations: List<CandidateExplanation>? = null, onRecipe: (Recipe) -> Unit) {
    ScreenList("ingredients-screen") {
        item { DemoBanner() }
        item { PageHeading("A good place to start", "What can I cook?", "Tell us what you have. We’ll find a little inspiration in the sample collection.") }
        item {
            OutlinedTextField(state.input, { onEvent(IngredientsEvent.Input(it)) }, Modifier.fillMaxWidth().testTag("ingredient-input"),
                label = { Text("An ingredient") }, placeholder = { Text("e.g. tomato") }, singleLine = true,
                shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onEvent(IngredientsEvent.Add) }))
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryAction("Add ingredient", { onEvent(IngredientsEvent.Add) }, Modifier.weight(1f))
                SecondaryAction("Use voice", { onEvent(IngredientsEvent.Voice) }, Modifier.weight(1f))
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
        item { Notice("This preview matches ingredient names in four fixed recipes. AI extraction and combined preference matching are not connected yet.") }
        state.results?.let { results ->
            item { Text("${results.size} sample suggestions", style = MaterialTheme.typography.titleLarge) }
            if (results.isEmpty()) item { EmptyState("Nothing in this sample collection", "Try tomato, garlic, egg or mushroom, or change your ingredients.") }
            results.forEach { recipe -> item(key = recipe.id) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (explanations != null) {
                        Text("Rule: this candidate matched at least one entered ingredient name.")
                        val explanation = explanations.firstOrNull { it.recipeId == recipe.id && it.sourceVersion == PrototypeFixtures.VERSION && it.reason.isNotBlank() }
                        if (explanation != null) Notice("Fixed explanation sample: ${explanation.reason}")
                        else Notice("No valid explanation for this candidate and source version. The rule and recipe remain available.", Modifier.testTag("explanation-fallback"))
                    }
                    RecipeCard(recipe, { onRecipe(recipe) })
                }
            } }
        }
    }
}
