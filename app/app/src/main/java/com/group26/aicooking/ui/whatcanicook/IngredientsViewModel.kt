package com.group26.aicooking.ui.whatcanicook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import kotlinx.serialization.json.*
import java.util.UUID
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.UserPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class IngredientsUiState(
    val input: String = "",
    val ingredients: List<String> = emptyList(),
    val results: List<Recipe>? = null,
    val message: String? = null,
    val description: String = "",
    val inputRevision: Long = 0,
    val candidates: IngredientCandidateDraft? = null,
)

data class IngredientCandidateDraft(val id: String, val revision: Long, val inputRevision: Long,
    val items: List<ExtractedIngredient>)

sealed interface IngredientsEvent {
    data class Input(val value: String) : IngredientsEvent
    data object Add : IngredientsEvent
    data class AddSuggestion(val value: String) : IngredientsEvent
    data class Remove(val value: String) : IngredientsEvent
    data class Find(val recipes: List<Recipe>) : IngredientsEvent
    data object Voice : IngredientsEvent
    data class Description(val value: String) : IngredientsEvent
    data object Extract : IngredientsEvent
    data class EditCandidate(val id: String, val index: Int, val value: String) : IngredientsEvent
    data class RemoveCandidate(val id: String, val index: Int) : IngredientsEvent
    data class ConfirmCandidates(val id: String, val revision: Long) : IngredientsEvent
}

class IngredientsViewModel(private val ai: AiGatewayClient) : ViewModel() {
    private val mutableState = MutableStateFlow(IngredientsUiState())
    val state = mutableState.asStateFlow()
    private var savedPreferences = UserPreferences()
    fun onPreferencesSaved(preferences: UserPreferences) {
        if (preferences == savedPreferences) return
        savedPreferences = preferences
        mutableState.update { it.copy(results = null,
            message = "Preferences changed. Your ingredients are kept. Find recipes still matches loaded recipes without applying preferences.") }
    }
    private val task = AiTask(viewModelScope, ai)
    val aiState = task.state
    fun enterPage() = task.enterPage()
    val attempts = task.attempts
    fun cancelAi() = task.invalidate("Extraction cancelled. Your description and list are kept.")
    fun retryAi() = task.retry()
    fun onAiConfigurationChanged() = task.invalidate()

    fun onEvent(event: IngredientsEvent) {
        when (event) {
            is IngredientsEvent.Description -> {
                task.invalidate()
                mutableState.update { it.copy(description = event.value, inputRevision = it.inputRevision + 1, candidates = null) }
            }
            IngredientsEvent.Extract -> extract()
            is IngredientsEvent.EditCandidate -> {
                if (state.value.candidates?.let { it.id == event.id && event.index in it.items.indices } == true) task.invalidate()
                mutableState.update { current ->
                val draft = current.candidates
                if (draft?.id != event.id || event.index !in draft.items.indices) current else current.copy(candidates = draft.copy(
                    revision = draft.revision + 1, items = draft.items.mapIndexed { index, item -> if (index == event.index) item.copy(name = event.value) else item }))
                }
            }
            is IngredientsEvent.RemoveCandidate -> {
                if (state.value.candidates?.let { it.id == event.id && event.index in it.items.indices } == true) task.invalidate()
                mutableState.update { current ->
                val draft = current.candidates
                if (draft?.id != event.id) current else current.copy(candidates = draft.copy(revision = draft.revision + 1,
                    items = draft.items.filterIndexed { index, _ -> index != event.index }))
                }
            }
            is IngredientsEvent.ConfirmCandidates -> confirmCandidates(event.id, event.revision)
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

    private fun extract() {
        val snapshot = state.value
        if (snapshot.description.isBlank() || snapshot.description.length > 1000) {
            mutableState.update { it.copy(message = "Describe ingredients in 1–1000 characters. Input is not truncated.") }; return
        }
        val request = AiRequest(operation = "extractIngredients", context = AiContext(inputRevision = snapshot.inputRevision),
            input = buildJsonObject { put("description", snapshot.description); put("vocabularyVersion", JsonNull); put("aliasVersion", JsonNull) })
        task.start(request, { state.value.inputRevision == snapshot.inputRevision &&
            state.value.candidates?.id == snapshot.candidates?.id && state.value.candidates?.revision == snapshot.candidates?.revision }) { reply ->
            val result = AiResponseParser.ingredients(reply, snapshot.description)
            mutableState.update { it.copy(candidates = IngredientCandidateDraft(UUID.randomUUID().toString(), 0,
                snapshot.inputRevision, result.ingredients), message = if (result.ingredients.isEmpty()) "No ingredients extracted. Edit your description or add manually." else null) }
        }
    }

    private fun confirmCandidates(id: String, revision: Long) {
        val current = state.value
        val draft = current.candidates?.takeIf { it.id == id && it.revision == revision && it.inputRevision == current.inputRevision } ?: return
        val names = draft.items.map { normalize(it.name) }
        val merged = (current.ingredients + names).distinct()
        val error = when {
            names.isEmpty() -> "Keep at least one candidate or continue manually."
            names.any { it.isBlank() || it.length > 40 } -> "Every candidate must contain 1–40 characters. Nothing was imported."
            merged.size > 12 -> "The combined list exceeds 12 ingredients. Nothing was imported."
            else -> null
        }
        if (error == null) task.invalidate()
        mutableState.value = if (error != null) current.copy(message = error)
        else current.copy(ingredients = merged, candidates = null, results = null, message = null)
    }

    private fun normalize(value: String) = value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    private fun add(value: String) = mutableState.update { state ->
        val ingredient = normalize(value)
        when {
            ingredient.isBlank() -> state.copy(message = "Enter an ingredient before adding it.")
            ingredient.length > 40 -> state.copy(message = "Use a short ingredient name, up to 40 characters.")
            ingredient in state.ingredients -> state.copy(input = "", message = "That ingredient is already in your list.")
            state.ingredients.size >= 12 -> state.copy(message = "You can add up to 12 ingredients.")
            else -> state.copy(input = "", ingredients = state.ingredients + ingredient, results = null, message = null)
        }
    }
}
