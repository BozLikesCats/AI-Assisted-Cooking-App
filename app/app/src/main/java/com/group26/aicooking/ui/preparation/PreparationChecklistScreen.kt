package com.group26.aicooking.ui.preparation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.review.*

@Composable
fun PreparationChecklistRoute(model: PreparationChecklistViewModel, review: RecipeReviewViewModel,
    cooking: CookingViewModel, onAccepted: (String) -> Unit, onSettings: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val reviewState by review.state.collectAsStateWithLifecycle()
    fun handoff(replaceId: String? = null) {
        val id = state.previewId ?: return
        if (handoffReviewedRecipe(review, cooking, id, replaceId)) {
            model.handoffAccepted(); onAccepted(id)
        } else if (review.state.value.replacementForId != id) model.handoffCancelled()
    }
    PreparationChecklistScreen(state, model, reviewState.notice, onSettings) { confirmed ->
        if (model.beginStart(confirmed)) handoff()
    }
    if (reviewState.replacementForId == state.previewId && reviewState.replacementOfId != null && state.starting) {
        val id = checkNotNull(state.previewId)
        val activeId = checkNotNull(reviewState.replacementOfId)
        ConfirmationDialog("Replace the current cooking session?",
            "Starting this recipe resets your current cooking progress and cancels its timer. Cancel keeps this checklist and your current cooking progress.", "Replace & start", {
                if (review.state.value.pending?.previewId == id && review.state.value.replacementOfId == activeId) handoff(activeId)
            }, { review.cancelReplacement(keepPending = true); model.handoffCancelled() })
    }
}

@Composable
private fun PreparationChecklistScreen(state: PreparationChecklistState, model: PreparationChecklistViewModel,
    handoffNotice: String?, onSettings: () -> Unit, onStart: (Boolean) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            ScreenList("preparation-screen") {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(state.snapshot?.recipe?.title.orEmpty(), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                        Text("${state.ready} of ${state.items.size} ready", Modifier.testTag("preparation-progress")
                            .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary)
                        Text("Check your ingredients and tasks before cooking. Timers start separately.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item {
                    Column(Modifier.testTag("preparation-generation"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (state.generation) {
                            ChecklistGeneration.GENERATING -> {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text("Generating preparation suggestions…")
                            }
                            ChecklistGeneration.READY -> Text(if (state.suggestedCount == 0) "No additional preparation tasks found"
                                else "Review AI suggestions and their sources. You can edit or remove them.")
                            else -> state.message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        if (state.canGenerate) TextButton(model::generate, Modifier.testTag("preparation-generate")) {
                            Text(if (state.attempts == 0) "Generate suggestions" else "Try once more")
                        }
                        if (state.generation == ChecklistGeneration.UNAVAILABLE)
                            TextButton(onSettings, Modifier.testTag("preparation-settings")) { Text("Open Settings") }
                        if (state.attempts >= 2 && state.generation != ChecklistGeneration.READY && state.generation != ChecklistGeneration.GENERATING)
                            Text("You can finish this checklist manually.", style = MaterialTheme.typography.bodySmall)
                        handoffNotice?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
                ChecklistGroup.entries.forEach { group ->
                    val items = state.items.filter { it.group == group }
                    if (items.isNotEmpty()) {
                        item(key = group.name) {
                            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                                Text("${group.label} (${items.size})", Modifier.fillMaxWidth().padding(16.dp).semantics { heading() },
                                    style = MaterialTheme.typography.titleLarge)
                            }
                        }
                        items.forEach { item -> item(key = item.id) {
                            PreparationItem(item, state, { model.toggle(item.id) }, { model.openEditor(item.id) }, { model.delete(item.id) })
                        } }
                    }
                }
            }
        }
        ActionFooter {
            Box(contentAlignment = Alignment.Center) {
                FlowRow(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryAction("Add task", { model.openEditor() }, Modifier.weight(1f).testTag("preparation-add"), enabled = state.canChange)
                    PrimaryAction("Start cooking", { onStart(false) }, Modifier.weight(1f).testTag("preparation-start"), enabled = state.canChange)
                }
            }
        }
    }
    if (state.confirmStart) AlertDialog(onDismissRequest = model::dismissStart,
        title = { Text("Start cooking now?") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.remaining > 0) Text("${state.remaining} checklist items are not marked ready.")
                if (state.generation != ChecklistGeneration.READY) Text(if (state.generation == ChecklistGeneration.GENERATING)
                    "AI suggestions are still being generated. Starting now stops that request."
                    else "AI preparation suggestions are not available. Continue with your current checklist?")
            }
        }, confirmButton = { TextButton({ onStart(true) }, Modifier.testTag("preparation-start-anyway")) { Text("Start anyway") } },
        dismissButton = { TextButton(model::dismissStart) { Text("Keep preparing") } })
    state.editor?.let { editor ->
        AlertDialog(onDismissRequest = model::closeEditor, title = { Text(if (editor.id == null) "Add task" else "Edit task") },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (editor.id == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ChecklistGroup.PREPARATION, ChecklistGroup.EQUIPMENT).forEach { group ->
                        FilterChip(editor.group == group, { model.editGroup(group) }, { Text(group.label) })
                    }
                }
                OutlinedTextField(editor.text, model::editText, Modifier.fillMaxWidth().testTag("preparation-task-text"),
                    label = { Text("Task") }, supportingText = { Text(editor.error ?: "Up to 200 characters") }, isError = editor.error != null)
            } }, confirmButton = { TextButton(model::saveEditor, Modifier.testTag("preparation-save")) { Text("Save") } },
            dismissButton = { TextButton(model::closeEditor) { Text("Cancel") } })
    }
}

@Composable
private fun PreparationItem(item: PreparationChecklistItem, state: PreparationChecklistState,
    onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var sourceExpanded by rememberSaveable(item.id) { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, tonalElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().testTag("preparation-check-${item.id}")
                .toggleable(item.checked, enabled = state.canChange, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { stateDescription = if (item.checked) "Ready" else "Not ready" }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(item.checked, null, enabled = state.canChange)
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.text, style = MaterialTheme.typography.bodyLarge)
                    item.amount?.let { Text(it.ifBlank { "Amount not specified" }, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            if (item.group != ChecklistGroup.INGREDIENTS) {
                Text(if (item.originalSuggestion == null) "Added by you" else if (item.edited) "AI suggested · Edited by you" else "AI suggested",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onEdit, Modifier.testTag("preparation-edit-${item.id}"), enabled = state.canChange) { Text("Edit") }
                    TextButton(onDelete, Modifier.testTag("preparation-delete-${item.id}"), enabled = state.canChange) { Text("Remove") }
                    if (item.sources.isNotEmpty()) TextButton({ sourceExpanded = !sourceExpanded },
                        Modifier.testTag("preparation-source-${item.id}").semantics { stateDescription = if (sourceExpanded) "Expanded" else "Collapsed" }) {
                        Text(if (sourceExpanded) "Hide source" else "View source")
                    }
                }
                if (sourceExpanded) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (item.edited) Text("Original suggestion: ${item.originalSuggestion}", style = MaterialTheme.typography.bodySmall)
                    item.sources.forEach { source ->
                        val index = state.snapshot?.recipe?.steps?.indexOfFirst { it.id == source.stepId } ?: -1
                        Text("Step ${index + 1}: ${source.quote}", style = MaterialTheme.typography.bodyMedium)
                        state.snapshot?.recipe?.steps?.getOrNull(index)?.let { Text(it.instruction, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}
