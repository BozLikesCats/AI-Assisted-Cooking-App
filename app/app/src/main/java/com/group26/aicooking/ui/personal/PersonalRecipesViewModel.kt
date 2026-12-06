package com.group26.aicooking.ui.personal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.PersonalRecipeRepository
import com.group26.aicooking.ui.prototype.StepDraft
import com.group26.aicooking.ui.prototype.OriginalStep
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.recipe.recipeInstructionParagraphs
import com.group26.aicooking.ui.components.matchesRecipeSearch
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID

internal const val PERSONAL_RECIPE_DELETE_FAILED = "PERSONAL_RECIPE_DELETE_FAILED"

private fun personalSteps(initial: Recipe, original: SavedRecipe): List<StepDraft> {
    val sourceSteps = original.recipe.steps.associateBy { it.id }
    return initial.steps.map { step ->
        StepDraft.from(step, sourceSteps[step.id]?.let { OriginalStep(it, "", originalQuote = it.instruction) })
    }
}

data class PersonalEditor(
    val id: String, val base: PersonalRecipe?, val original: SavedRecipe, val initial: Recipe,
    val title: String = initial.title, val ingredients: List<Ingredient> = initial.ingredients,
    val steps: List<StepDraft> = personalSteps(initial, original),
) {
    fun content(): Recipe {
        require(title.isNotBlank()) { "NAME_REQUIRED" }
        require(ingredients.all { it.name.isNotBlank() }) { "INGREDIENT_REQUIRED" }
        require(steps.isNotEmpty() && steps.all { it.instruction.isNotBlank() }) { "STEP_REQUIRED" }
        val existing = initial.steps.associateBy(Step::id)
        val converted = steps.map {
            val seconds = it.timer.duration
            require(!it.timer.configured || seconds != null) { "TIMER_INVALID" }
            require(seconds == null || it.condition.isNotBlank()) { "TIMER_INVALID" }
            val unchanged = existing[it.stepId]?.takeIf { step -> step.instruction.trim() == it.instruction.trim() }
            Step(it.stepId, it.instruction, timerSeconds = seconds, startCondition = it.condition.takeIf { _ -> seconds != null },
                heatSetting = it.heatSetting, completionCue = it.completionCue, aiTip = unchanged?.aiTip, aiTipZh = unchanged?.aiTipZh)
        }
        return initial.copy(id = id, title = title, ingredients = ingredients, steps = converted).asPersonalContent()
    }
    val dirty get() = title != initial.title || ingredients != initial.ingredients ||
        steps != personalSteps(initial, original) ||
        base == null && hasRecipeChanges(initial, original.recipe)
}

data class PersonalRecipesState(val recipes: List<PersonalRecipe> = emptyList(), val loading: Boolean = true,
    val error: String? = null, val query: String = "", val editor: PersonalEditor? = null, val busy: Boolean = false) {
    val visible get() = recipes.filter { matchesRecipeSearch(query, it.recipe.title, it.original.recipe.title) }
        .sortedWith(compareByDescending<PersonalRecipe> { it.updatedAt }.thenBy { it.id })
}

class PersonalRecipesViewModel(private val repository: PersonalRecipeRepository) : ViewModel() {
    private val mutable = MutableStateFlow(PersonalRecipesState())
    val state = mutable.asStateFlow()
    private var observer: Job? = null
    private val sources = mutableMapOf<String, RecipeSourceInput>()
    init { load() }
    fun load() {
        observer?.cancel()
        mutable.update { it.copy(loading = true, error = null) }
        observer = viewModelScope.launch {
            try { repository.observeAll().collect { rows -> mutable.update { it.copy(recipes = rows, loading = false) } } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { mutable.update { it.copy(loading = false, error = "LOCAL_STORAGE") } }
        }
    }
    fun search(text: String) { mutable.update { it.copy(query = text) } }
    fun source(key: String) = sources[key]
    fun reviewInput(value: PersonalRecipe) = RecipeSourceInput.fromPersonal(value).also { sources[it.key] = it }
    fun open(input: RecipeSourceInput, working: Recipe = input.recipe, force: Boolean = false): Boolean {
        if (state.value.busy || state.value.editor?.dirty == true && !force) return false
        val base = input.personal
        val id = base?.id ?: "personal-${UUID.randomUUID()}"
        val original = base?.original ?: SavedRecipe(input.recipe.copy(steps = input.recipe.steps.ifEmpty {
            recipeInstructionParagraphs(input.rawText).mapIndexed { index, paragraph ->
                Step("${input.recipe.id}-paragraph-${index + 1}", paragraph.text)
            }
        }), 0, input.metadata())
        val initial = working.copy(id = id, ingredients = working.ingredients.filter { it.name.isNotBlank() }.map {
            it.copy(id = if (base == null) UUID.randomUUID().toString() else it.id ?: UUID.randomUUID().toString())
        }, steps = working.steps.ifEmpty { original.recipe.steps })
        mutable.update { it.copy(error = null, editor = PersonalEditor(id, base, original, initial)) }
        return true
    }
    fun edit(transform: (PersonalEditor) -> PersonalEditor) {
        if (!state.value.busy) mutable.update { it.copy(editor = it.editor?.let(transform), error = null) }
    }
    fun copyAsNew() = edit { it.copy(id = "personal-${UUID.randomUUID()}", base = null) }
    fun closeEditor() { if (!state.value.busy) mutable.update { it.copy(editor = null, error = null) } }
    fun save(onSaved: (String) -> Unit) {
        val editor = state.value.editor ?: return
        if (state.value.busy) return
        val value = try {
            PersonalRecipe(editor.content(), editor.original, createdAt = editor.base?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()).also { it.validate() }
        } catch (e: IllegalArgumentException) { mutable.update { it.copy(error = e.message) }; return }
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                repository.save(value, create = editor.base == null)
                // Keep navigation consistent even before the Room observer emits the committed row.
                mutable.update { it.copy(editor = null, recipes = it.recipes.filterNot { row -> row.id == value.id } + value) }
                onSaved(value.id)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutable.update { it.copy(error = e.message ?: "LOCAL_STORAGE") } }
            finally { mutable.update { it.copy(busy = false) } }
        }
    }
    fun remove(id: String, onRemoved: () -> Unit = {}) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                repository.remove(id)
                mutable.update { it.copy(recipes = it.recipes.filterNot { row -> row.id == id }) }
                onRemoved()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { mutable.update { it.copy(error = PERSONAL_RECIPE_DELETE_FAILED) } }
            finally { mutable.update { it.copy(busy = false) } }
        }
    }
}
