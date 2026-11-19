package com.group26.aicooking.ui.preparation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.ShoppingEntry
import com.group26.aicooking.domain.model.ShoppingItem
import com.group26.aicooking.domain.model.shoppingEntries
import com.group26.aicooking.domain.model.shoppingItemFor
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class ChecklistGroup(val label: String) { INGREDIENTS("Ingredients"), PREPARATION("Preparation tasks"), EQUIPMENT("Equipment") }
enum class ChecklistGeneration { NOT_STARTED, UNAVAILABLE, GENERATING, READY, FAILED, CANCELLED }
data class PreparationChecklistItem(
    val id: String, val group: ChecklistGroup, val text: String, val amount: String? = null,
    val checked: Boolean = false, val originalSuggestion: String? = null,
    val sources: List<PreparationSourceReference> = emptyList(), val edited: Boolean = false,
    val textZh: String? = null,
)
data class PreparationTaskEditor(val id: String? = null, val group: ChecklistGroup = ChecklistGroup.PREPARATION,
    val text: String = "", val error: String? = null)

data class PreparationShoppingSelection(val selectedIds: Set<String> = emptySet())
data class PreparationChecklistState(
    val snapshot: ReviewedRecipePreview? = null, val items: List<PreparationChecklistItem> = emptyList(),
    val generation: ChecklistGeneration = ChecklistGeneration.NOT_STARTED, val message: String? = null,
    val attempts: Int = 0, val requestId: String? = null, val suggestedCount: Int = 0,
    val retryAllowed: Boolean = false,
    val editor: PreparationTaskEditor? = null, val confirmStart: Boolean = false,
    val starting: Boolean = false, val started: Boolean = false,
    val shoppingSelection: PreparationShoppingSelection? = null,
    val pendingSuggestions: List<PreparationChecklistItem>? = null,
) {
    val previewId get() = snapshot?.previewId
    val ready get() = items.count { it.checked }
    val remaining get() = items.size - ready
    val canChange get() = snapshot != null && !starting && !started
    val canGenerate get() = canChange && when (generation) {
        ChecklistGeneration.NOT_STARTED, ChecklistGeneration.UNAVAILABLE -> attempts == 0
        ChecklistGeneration.FAILED, ChecklistGeneration.CANCELLED -> attempts == 1 && retryAllowed
        else -> false
    }
    val shoppingCandidates: List<ShoppingEntry> get() {
        val recipe = snapshot?.recipe ?: return emptyList()
        val indices = items.filter { it.group == ChecklistGroup.INGREDIENTS && !it.checked }
            .mapNotNull { it.id.removePrefix("ingredient:").toIntOrNull() }.toSet()
        return shoppingEntries(recipe, ingredientIndices = indices)
    }
    val selectedShoppingEntries get() = shoppingCandidates.filter { it.id in shoppingSelection?.selectedIds.orEmpty() }
    fun shoppingEntriesToAdd(items: List<ShoppingItem>) = selectedShoppingEntries.filter { shoppingItemFor(it, items) == null }
}

/** One reviewed submission owns this checklist and its request, independently of page recreation. */
class PreparationChecklistViewModel(private val client: AiGatewayClient, private var configurationRevision: Long = 0) : ViewModel() {
    private val mutable = MutableStateFlow(PreparationChecklistState())
    val state = mutable.asStateFlow()
    private val task = AiTask(viewModelScope, client)
    val attempts = task.attempts
    private var input: AiRequest? = null

    init {
        viewModelScope.launch {
            task.state.collect { status ->
                if (status.requestId != null && status.requestId == state.value.requestId && state.value.canChange) {
                    if (status.running) mutable.update { it.copy(generation = ChecklistGeneration.GENERATING) }
                    else if (status.error != null) mutable.update { it.copy(generation = ChecklistGeneration.FAILED,
                        message = status.error, retryAllowed = status.canRetry) }
                }
            }
        }
    }

    fun open(snapshot: ReviewedRecipePreview, sourceKey: String, draftRevision: Long) {
        if (state.value.previewId == snapshot.previewId) return
        clear()
        val copy = snapshot.copy(recipe = snapshot.recipe.copy(ingredients = snapshot.recipe.ingredients.map { it.copy() },
            steps = snapshot.recipe.steps.map { it.copy() }), stepSources = snapshot.stepSources.toMap(),
            originalRecipe = snapshot.originalRecipe?.let { it.copy(ingredients = it.ingredients.map { row -> row.copy() }, steps = it.steps.map { row -> row.copy() }) })
        input = AiRequest(operation = "prepareChecklist", promptVersion = client.checklistPromptVersion,
            context = AiContext(sourceKey = sourceKey, sourceVersion = copy.sourceVersion, draftRevision = draftRevision, previewId = copy.previewId),
            input = preparationChecklistInput(copy.recipe))
        mutable.value = PreparationChecklistState(snapshot = copy, items = copy.recipe.ingredients.mapIndexedNotNull { index, ingredient ->
            ingredient.takeIf { it.name.isNotBlank() }?.let {
                PreparationChecklistItem("ingredient:$index", ChecklistGroup.INGREDIENTS, it.name, it.amount)
            }
        })
    }

    fun clearIfDifferent(pendingId: String?) { if (state.value.previewId != null && state.value.previewId != pendingId) clear() }
    fun clear() { task.invalidate(); input = null; mutable.value = PreparationChecklistState() }

    fun generate() {
        if (!state.value.canGenerate) return
        val frozen = input ?: return
        try { client.checkChecklistConfiguration() }
        catch (failure: AiFailure) {
            mutable.update { it.copy(generation = ChecklistGeneration.UNAVAILABLE, message = failure.message) }
            return
        }
        val request = if (state.value.attempts == 0) frozen else frozen.copy(requestId = UUID.randomUUID().toString(), retryOfRequestId = frozen.requestId)
        mutable.update { it.copy(attempts = it.attempts + 1, requestId = request.requestId,
            generation = ChecklistGeneration.GENERATING, message = null, retryAllowed = false) }
        task.start(request, current = {
            state.value.previewId == request.context.previewId && state.value.requestId == request.requestId && state.value.canChange
        }) { reply ->
            val draft = AiResponseParser.checklist(reply, frozen.input)
            val suggestions = draft.tasks.mapIndexed { index, suggestion ->
                PreparationChecklistItem("ai:${request.requestId}:$index",
                    if (suggestion.group == PreparationTaskGroup.EQUIPMENT) ChecklistGroup.EQUIPMENT else ChecklistGroup.PREPARATION,
                    suggestion.text, originalSuggestion = suggestion.text, sources = suggestion.sources.toList(), textZh = suggestion.textZh)
            }
            mutable.update { it.copy(pendingSuggestions = suggestions, generation = ChecklistGeneration.READY,
                suggestedCount = suggestions.size, message = null) }
        }
    }

    fun addSuggestions(previewId: String): Boolean {
        val current = state.value
        val suggestions = current.pendingSuggestions.orEmpty()
        if (current.previewId != previewId || !current.canChange ||
            current.generation != ChecklistGeneration.READY || suggestions.isEmpty()) return false
        mutable.value = current.copy(items = current.items + suggestions, pendingSuggestions = null, editor = null)
        return true
    }

    fun dismissSuggestions(previewId: String) {
        val current = state.value
        if (current.previewId != previewId) return
        if (current.pendingSuggestions.orEmpty().any { it.id == current.editor?.id }) closeEditor()
        if (current.generation != ChecklistGeneration.GENERATING) return
        task.invalidate()
        mutable.update { it.copy(generation = ChecklistGeneration.CANCELLED, requestId = null,
            retryAllowed = true, message = "Suggestions stopped. $AI_USAGE_NOTICE") }
    }

    fun onAiConfigurationChanged(revision: Long) {
        if (configurationRevision == revision) return
        configurationRevision = revision
        if (state.value.snapshot == null || state.value.generation == ChecklistGeneration.READY) return
        val running = state.value.generation == ChecklistGeneration.GENERATING
        task.invalidate()
        mutable.update { it.copy(generation = if (running) ChecklistGeneration.CANCELLED else it.generation,
            retryAllowed = running || it.retryAllowed,
            message = if (running) "AI settings changed. Suggestions stopped. $AI_USAGE_NOTICE" else it.message) }
    }

    fun toggle(id: String) {
        if (state.value.canChange) mutable.update { it.copy(items = it.items.map { item -> if (item.id == id) item.copy(checked = !item.checked) else item }) }
    }
    fun openShoppingSelection() {
        if (state.value.canChange && state.value.shoppingCandidates.isNotEmpty())
            mutable.update { it.copy(shoppingSelection = PreparationShoppingSelection()) }
    }
    fun toggleShoppingSelection(id: String, items: List<ShoppingItem> = emptyList()) {
        val entry = state.value.shoppingCandidates.firstOrNull { it.id == id } ?: return
        if (!state.value.canChange || shoppingItemFor(entry, items) != null) return
        mutable.update { state -> state.copy(shoppingSelection = state.shoppingSelection?.let {
            it.copy(selectedIds = if (id in it.selectedIds) it.selectedIds - id else it.selectedIds + id)
        }) }
    }
    fun onShoppingListChanged(items: List<ShoppingItem>) {
        mutable.update { state -> state.copy(shoppingSelection = state.shoppingSelection?.copy(
            selectedIds = state.shoppingEntriesToAdd(items).map { it.id }.toSet())) }
    }
    fun closeShoppingSelection() { mutable.update { it.copy(shoppingSelection = null) } }
    fun openEditor(id: String? = null) {
        val current = state.value
        if (!current.canChange) return
        val item = id?.let { key ->
            current.items.find { it.id == key } ?: current.pendingSuggestions.orEmpty().find { it.id == key } ?: return
        }
        if (item?.group == ChecklistGroup.INGREDIENTS) return
        mutable.update { it.copy(editor = PreparationTaskEditor(item?.id, item?.group ?: ChecklistGroup.PREPARATION, item?.text.orEmpty())) }
    }
    fun editText(text: String) { mutable.update { it.copy(editor = it.editor?.copy(text = text, error = null)) } }
    fun editGroup(group: ChecklistGroup) {
        if (group != ChecklistGroup.INGREDIENTS && state.value.editor?.id == null)
            mutable.update { it.copy(editor = it.editor?.copy(group = group)) }
    }
    fun closeEditor() { mutable.update { it.copy(editor = null) } }
    fun saveEditor() {
        if (!state.value.canChange) return
        val editor = state.value.editor ?: return
        val text = editor.text.trim()
        if (text.isEmpty() || text.length > 200) {
            mutable.update { it.copy(editor = editor.copy(error = "Enter 1–200 characters.")) }; return
        }
        if (editor.id == null) mutable.update { it.copy(editor = null, items = it.items +
            PreparationChecklistItem("manual:${UUID.randomUUID()}", editor.group, text)) }
        else {
            fun edit(item: PreparationChecklistItem) = if (item.id == editor.id && item.text != text)
                item.copy(text = text, checked = false, edited = true) else item
            mutable.update { current ->
                when {
                    current.pendingSuggestions.orEmpty().any { it.id == editor.id } ->
                        current.copy(editor = null, pendingSuggestions = current.pendingSuggestions?.map(::edit))
                    current.items.any { it.id == editor.id } -> current.copy(editor = null, items = current.items.map(::edit))
                    else -> current.copy(editor = editor.copy(error = "This task no longer exists."))
                }
            }
        }
    }
    fun delete(id: String) {
        if (state.value.canChange) mutable.update { current ->
            current.copy(
                pendingSuggestions = current.pendingSuggestions?.filterNot { it.id == id },
                items = current.items.filterNot { it.id == id && it.group != ChecklistGroup.INGREDIENTS },
            )
        }
    }

    /** Returns true once it is safe to attempt the existing cooking handoff. */
    fun beginStart(confirmed: Boolean = false): Boolean {
        if (!state.value.canChange) return false
        if (!confirmed && (state.value.remaining > 0 || state.value.generation == ChecklistGeneration.GENERATING)) {
            mutable.update { it.copy(confirmStart = true) }; return false
        }
        val running = state.value.generation == ChecklistGeneration.GENERATING
        task.invalidate()
        mutable.update { it.copy(starting = true, confirmStart = false, editor = null, shoppingSelection = null,
            generation = if (running) ChecklistGeneration.CANCELLED else it.generation,
            retryAllowed = running || it.retryAllowed,
            message = if (running) "Suggestions stopped before starting. $AI_USAGE_NOTICE" else it.message) }
        return true
    }
    fun dismissStart() { mutable.update { it.copy(confirmStart = false) } }
    fun handoffCancelled() { mutable.update { it.copy(starting = false) } }
    fun handoffAccepted() {
        task.invalidate()
        mutable.update { it.copy(starting = false, started = true, pendingSuggestions = null) }
    }
}
