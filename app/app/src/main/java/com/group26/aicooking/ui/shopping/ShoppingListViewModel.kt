package com.group26.aicooking.ui.shopping

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.ShoppingListRepository
import com.group26.aicooking.ui.recipe.ContentStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class ShoppingEditor(val entry: ShoppingEntry, val isNew: Boolean, val name: String = entry.name, val amount: String = entry.amount)
data class ShoppingMessage(val id: Long, val text: String, val action: String? = null)
data class ShoppingUiState(
    val items: List<ShoppingItem> = emptyList(), val status: ContentStatus = ContentStatus.LOADING,
    val busy: Boolean = false, val editor: ShoppingEditor? = null, val editorError: String? = null,
    val message: ShoppingMessage? = null,
    val replacement: ShoppingChange.ReplaceRecipeEntries? = null,
) {
    val canChange get() = status == ContentStatus.READY && !busy
}

class ShoppingListViewModel(private val repository: ShoppingListRepository) : ViewModel() {
    private val mutable = MutableStateFlow(ShoppingUiState())
    val state = mutable.asStateFlow()
    private var loadJob: Job? = null
    private var messageId = 0L
    private var retry: ShoppingChange? = null
    init { load() }

    fun load() {
        loadJob?.cancel()
        mutable.update { it.copy(status = ContentStatus.LOADING) }
        loadJob = viewModelScope.launch {
            try { repository.observe().collect { rows -> mutable.update { it.copy(items = rows, status = ContentStatus.READY) } } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { mutable.update { it.copy(status = ContentStatus.ERROR) } }
        }
    }

    fun add(entries: List<ShoppingEntry>) {
        if (entries.isEmpty()) { notice("No ingredients to add"); return }
        if (entries.first().recipeId.orEmpty().startsWith("personal-")) { addPersonal(entries); return }
        change(ShoppingChange.Add(entries.toList()))
    }
    fun addPersonal(entries: List<ShoppingEntry>, replaceAll: Boolean = false, recipeId: String? = entries.firstOrNull()?.recipeId) {
        if (!state.value.canChange || recipeId == null) return
        val before = state.value.items.flatMap { it.entries }.filter { it.recipeId == recipeId }
        val incoming = entries.associateBy { it.id }
        val changed = before.any { old ->
            val next = incoming[old.id]
            if (next == null) replaceAll else next.originalName != old.originalName || next.originalAmount != old.originalAmount || next.recipeTitle != old.recipeTitle
        }
        if (changed) mutable.update { it.copy(replacement = ShoppingChange.ReplaceRecipeEntries(recipeId, entries.toList(), replaceAll)) }
        else change(ShoppingChange.Add(entries.toList()))
    }
    fun dismissReplacement() { mutable.update { it.copy(replacement = null) } }
    fun confirmReplacement() {
        val command = state.value.replacement ?: return
        if (!state.value.canChange) return
        dismissReplacement(); change(command)
    }
    /** The preparation picker excludes existing ingredients; retries keep the frozen selection. */
    fun addMissing(entries: List<ShoppingEntry>) {
        if (entries.isEmpty()) return
        add(entries)
    }
    fun notice(text: String) { mutable.update { it.copy(message = ShoppingMessage(++messageId, text)) } }
    fun dismissMessage(id: Long) { if (state.value.message?.id == id) mutable.update { it.copy(message = null) } }
    fun retryMessage(id: Long) {
        if (state.value.message?.id != id || !state.value.canChange) return
        val command = retry ?: return
        dismissMessage(id)
        change(command)
    }
    fun openEditor(entry: ShoppingEntry? = null) {
        if (!state.value.canChange) return
        mutable.update { it.copy(editor = ShoppingEditor(entry ?: manualShoppingEntry("", ""), entry == null), editorError = null) }
    }
    fun editName(value: String) { mutable.update { it.copy(editor = it.editor?.copy(name = value), editorError = null) } }
    fun editAmount(value: String) { mutable.update { it.copy(editor = it.editor?.copy(amount = value), editorError = null) } }
    fun closeEditor() { if (!state.value.busy) mutable.update { it.copy(editor = null, editorError = null) } }
    fun saveEditor() {
        val editor = state.value.editor ?: return
        if (editor.name.isBlank()) { mutable.update { it.copy(editorError = "Enter an ingredient name.") }; return }
        val name = editor.name.trim().replace(Regex("\\s+"), " ")
        change(if (editor.isNew) ShoppingChange.Add(listOf(editor.entry.copy(name = name, amount = editor.amount.trim(),
            originalName = name, originalAmount = editor.amount.trim())))
            else ShoppingChange.Edit(editor.entry.id, editor.name, editor.amount), editor.entry.id)
    }

    fun change(command: ShoppingChange, editorId: String? = null) {
        if (!state.value.canChange) return
        retry = null
        mutable.update { it.copy(busy = true, message = null, editorError = null) }
        viewModelScope.launch {
            try {
                val added = repository.change(command)
                if (editorId != null && state.value.editor?.entry?.id == editorId)
                    mutable.update { it.copy(editor = null) }
                // Local edits are already visible in the list. Only external additions need a View shortcut.
                mutable.update { it.copy(message = if (command is ShoppingChange.Add && editorId == null)
                    ShoppingMessage(++messageId, if (added > 0) "Added $added items to shopping list"
                        else if (command.markToBuy) "Selected ingredients are in To buy" else "Already in shopping list", "View")
                    else null) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (editorId != null) mutable.update { it.copy(editorError = "Could not save. Check the item still exists, then try again.") }
                else {
                    retry = command
                    mutable.update { it.copy(message = ShoppingMessage(++messageId, "Could not update shopping list", "Retry")) }
                }
            } finally { mutable.update { it.copy(busy = false) } }
        }
    }
}
