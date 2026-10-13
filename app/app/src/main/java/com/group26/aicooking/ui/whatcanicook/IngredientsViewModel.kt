package com.group26.aicooking.ui.whatcanicook

import androidx.lifecycle.ViewModel
import com.group26.aicooking.domain.model.Recipe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class IngredientsUiState(
    val input: String = "",
    val ingredients: List<String> = emptyList(),
    val results: List<Recipe>? = null,
    val message: String? = null,
)

sealed interface IngredientsEvent {
    data class Input(val value: String) : IngredientsEvent
    data object Add : IngredientsEvent
    data class AddSuggestion(val value: String) : IngredientsEvent
    data class Remove(val value: String) : IngredientsEvent
    data class Find(val recipes: List<Recipe>) : IngredientsEvent
    data object Voice : IngredientsEvent
}

class IngredientsViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(IngredientsUiState())
    val state = mutableState.asStateFlow()

    fun onEvent(event: IngredientsEvent) {
        when (event) {
            is IngredientsEvent.Input -> mutableState.update { it.copy(input = event.value, message = null) }
            IngredientsEvent.Add -> add(mutableState.value.input)
            is IngredientsEvent.AddSuggestion -> add(event.value)
            is IngredientsEvent.Remove -> mutableState.update { it.copy(ingredients = it.ingredients - event.value, results = null, message = null) }
            is IngredientsEvent.Find -> mutableState.update { state ->
                if (state.ingredients.isEmpty()) state.copy(message = "Add at least one ingredient first.", results = null)
                else state.copy(results = event.recipes.map { recipe ->
                    recipe to state.ingredients.count { input ->
                        recipe.ingredients.any { it.name.contains(input, ignoreCase = true) }
                    }
                }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }, message = null)
            }
            IngredientsEvent.Voice -> mutableState.update { it.copy(message = "Voice input is not connected yet. Type an ingredient below.") }
        }
    }

    private fun add(value: String) = mutableState.update { state ->
        val ingredient = value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
        when {
            ingredient.isBlank() -> state.copy(message = "Enter an ingredient before adding it.")
            ingredient.length > 40 -> state.copy(message = "Use a short ingredient name, up to 40 characters.")
            ingredient in state.ingredients -> state.copy(input = "", message = "That ingredient is already in your list.")
            state.ingredients.size >= 12 -> state.copy(message = "This demo supports up to 12 ingredients.")
            else -> state.copy(input = "", ingredients = state.ingredients + ingredient, results = null, message = null)
        }
    }
}
