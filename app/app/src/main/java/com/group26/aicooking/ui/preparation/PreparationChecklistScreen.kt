package com.group26.aicooking.ui.preparation

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.review.*
import com.group26.aicooking.domain.model.shoppingItemFor
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.shopping.ShoppingListViewModel
import com.group26.aicooking.ui.shopping.ShoppingUiState

@Composable
fun PreparationChecklistRoute(model: PreparationChecklistViewModel, review: RecipeReviewViewModel,
    cooking: CookingViewModel, shopping: ShoppingListViewModel, onAccepted: (String) -> Unit, onSettings: (() -> Unit)? = null) {
    val state by model.state.collectAsStateWithLifecycle()
    val reviewState by review.state.collectAsStateWithLifecycle()
    val shoppingState by shopping.state.collectAsStateWithLifecycle()
    LaunchedEffect(shoppingState.items, state.previewId) { model.onShoppingListChanged(shoppingState.items) }
    fun handoff(replaceId: String? = null) {
        val id = state.previewId ?: return
        if (handoffReviewedRecipe(review, cooking, id, replaceId)) {
            model.handoffAccepted(); onAccepted(id)
        } else if (review.state.value.replacementForId != id) model.handoffCancelled()
    }
    fun addMissing() {
        if (!model.state.value.canChange || !shopping.state.value.canChange) return
        val entries = model.state.value.shoppingEntriesToAdd(shopping.state.value.items)
        if (entries.isEmpty()) return
        shopping.addMissing(entries)
        model.closeShoppingSelection()
    }
    PreparationChecklistScreen(state, model, reviewState.notice, onSettings, shoppingState, shopping::load, ::addMissing) { confirmed ->
        if (model.beginStart(confirmed)) handoff()
    }
    if (reviewState.replacementForId == state.previewId && reviewState.replacementOfId != null && state.starting) {
        val id = checkNotNull(state.previewId)
        val activeId = checkNotNull(reviewState.replacementOfId)
        ConfirmationDialog(stringResource(R.string.review_replace_session_title),
            stringResource(R.string.preparation_replace_session_message), stringResource(R.string.review_replace_start), {
                if (review.state.value.pending?.previewId == id && review.state.value.replacementOfId == activeId) handoff(activeId)
            }, { review.cancelReplacement(keepPending = true); model.handoffCancelled() })
    }
}

@Composable
private fun PreparationChecklistScreen(state: PreparationChecklistState, model: PreparationChecklistViewModel,
    handoffNotice: String?, onSettings: (() -> Unit)?, shoppingState: ShoppingUiState, onReloadShopping: () -> Unit,
    onAddMissing: () -> Unit, onStart: (Boolean) -> Unit) {
    val previewId = state.previewId
    var showSuggestions by rememberSaveable(previewId) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            ScreenList("preparation-screen", bottomPadding = if (state.canChange) 88.dp else 20.dp) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(state.snapshot?.recipe?.let { recipeTitle(it) }.orEmpty(), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium)
                        ChecklistProgress(stringResource(R.string.ui_of_ready, state.ready, state.items.size), state.ready, state.items.size,
                            Modifier.testTag("preparation-progress").semantics { liveRegion = LiveRegionMode.Polite })
                        Text(stringResource(R.string.preparation_intro), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                handoffNotice?.let { notice -> item { Text(notice, color = MaterialTheme.colorScheme.error) } }
                ChecklistGroup.entries.forEach { group ->
                    val items = state.items.filter { it.group == group }
                    if (items.isNotEmpty()) {
                        item(key = group.name) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                                    Text(stringResource(R.string.preparation_group_count, appLabel(group.label), items.size), Modifier.fillMaxWidth().padding(16.dp).semantics { heading() },
                                        style = MaterialTheme.typography.titleLarge)
                                }
                                if (group == ChecklistGroup.INGREDIENTS) {
                                    val enabled = state.canChange && shoppingState.canChange && state.shoppingCandidates.isNotEmpty()
                                    val colors = MaterialTheme.colorScheme
                                    Surface(onClick = model::openShoppingSelection, enabled = enabled,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag("preparation-add-missing")
                                            .semantics { role = Role.Button },
                                        shape = MaterialTheme.shapes.large,
                                        color = if (enabled) colors.primaryContainer.copy(alpha = 0.45f) else colors.surfaceVariant.copy(alpha = 0.4f),
                                        contentColor = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f),
                                        border = BorderStroke(1.dp, if (enabled) colors.primary.copy(alpha = 0.28f) else colors.outlineVariant)) {
                                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.ShoppingCart, null, Modifier.size(28.dp))
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(stringResource(R.string.preparation_add_missing_ingredients), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                                Text(stringResource(R.string.preparation_select_shopping_items), style = MaterialTheme.typography.bodyMedium,
                                                    color = if (enabled) colors.onSurfaceVariant else LocalContentColor.current)
                                            }
                                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(24.dp))
                                        }
                                    }
                                    if (shoppingState.status == ContentStatus.ERROR)
                                        TextButton(onReloadShopping, Modifier.testTag("preparation-shopping-reload")) { Text(stringResource(R.string.preparation_retry_shopping)) }
                                }
                            }
                        }
                        items.forEach { item -> item(key = item.id) {
                            PreparationItem(item, state, { model.openEditor(item.id) }, { model.delete(item.id) },
                                onToggle = { model.toggle(item.id) })
                        } }
                    }
                }
            }
            if (state.canChange) AiAssistantButton(stringResource(R.string.ui_open_ai_preparation_suggestions), { showSuggestions = true },
                Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("preparation-ai-open"))
        }
        ActionFooter {
            Box(contentAlignment = Alignment.Center) {
                FlowRow(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryAction(stringResource(R.string.preparation_add_task), { model.openEditor() }, Modifier.weight(1f).testTag("preparation-add"), enabled = state.canChange)
                    PrimaryAction(stringResource(R.string.preparation_start_cooking), { onStart(false) }, Modifier.weight(1f).testTag("preparation-start"), enabled = state.canChange)
                }
            }
        }
    }
    state.shoppingSelection?.let { selection ->
        val selected = state.shoppingEntriesToAdd(shoppingState.items)
        val canAdd = state.canChange && shoppingState.canChange && selected.isNotEmpty()
        AlertDialog(onDismissRequest = model::closeShoppingSelection,
            title = { Text(stringResource(R.string.preparation_add_missing_ingredients)) },
            text = { Column(Modifier.testTag("preparation-shopping-picker").verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.preparation_shopping_selection_hint))
                state.shoppingCandidates.forEach { entry ->
                    val inShopping = shoppingItemFor(entry, shoppingState.items) != null
                    val enabled = state.canChange && shoppingState.canChange && !inShopping
                    val checked = !inShopping && entry.id in selection.selectedIds
                    val textColor = if (enabled) LocalContentColor.current else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    Row(Modifier.fillMaxWidth().testTag("preparation-shopping-pick-${entry.id}")
                        .toggleable(checked, enabled = enabled,
                            role = Role.Checkbox, onValueChange = { model.toggleShoppingSelection(entry.id, shoppingState.items) })
                        .heightIn(min = 48.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked, null, enabled = enabled)
                        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(shoppingEntryName(entry), style = MaterialTheme.typography.bodyLarge, color = textColor)
                            Text(entry.amountLabel, style = MaterialTheme.typography.bodyMedium, color = textColor)
                        }
                    }
                }
            } },
            confirmButton = { TextButton(onAddMissing, Modifier.testTag("preparation-shopping-add-selected"), enabled = canAdd) {
                Text(stringResource(R.string.ui_add_selected, selected.size))
            } },
            dismissButton = { TextButton(model::closeShoppingSelection) { Text(stringResource(R.string.personal_cancel)) } })
    }
    if (state.confirmStart) AlertDialog(onDismissRequest = model::dismissStart,
        title = { Text(stringResource(R.string.preparation_start_now_title)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.remaining > 0) Text(stringResource(R.string.ui_checklist_items_are_not_marked_ready, state.remaining))
                if (state.generation == ChecklistGeneration.GENERATING)
                    Text(stringResource(R.string.preparation_ai_still_generating))
            }
        }, confirmButton = { TextButton({ onStart(true) }, Modifier.testTag("preparation-start-anyway")) { Text(stringResource(R.string.preparation_start_anyway)) } },
        dismissButton = { TextButton(model::dismissStart) { Text(stringResource(R.string.preparation_keep_preparing)) } })
    if (showSuggestions && previewId != null && state.canChange) {
        val dismiss = {
            model.dismissSuggestions(previewId)
            showSuggestions = false
        }
        PreparationSuggestionsSheet(state, model, dismiss, onSettings) {
            if (model.addSuggestions(previewId)) showSuggestions = false
        }
    }
    state.editor?.let { editor ->
        AlertDialog(onDismissRequest = model::closeEditor, title = { Text(stringResource(if (editor.id == null) R.string.preparation_add_task else R.string.preparation_edit_task)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (editor.id == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ChecklistGroup.PREPARATION, ChecklistGroup.EQUIPMENT).forEach { group ->
                        FilterChip(editor.group == group, { model.editGroup(group) }, { Text(appLabel(group.label)) })
                    }
                }
                val originalItem = (state.items + state.pendingSuggestions.orEmpty()).firstOrNull { it.id == editor.id }
                val text = if (chineseUi() && originalItem?.edited == false && originalItem.text == editor.text)
                    originalItem.textZh ?: editor.text else editor.text
                OutlinedTextField(text, model::editText, Modifier.fillMaxWidth().testTag("preparation-task-text"),
                    label = { Text(stringResource(R.string.preparation_task_label)) },
                    supportingText = { Text(editor.error?.let { appLabel(it) } ?: stringResource(R.string.preparation_task_max_length)) },
                    isError = editor.error != null)
            } }, confirmButton = { TextButton(model::saveEditor, Modifier.testTag("preparation-save")) { Text(stringResource(R.string.action_save)) } },
            dismissButton = { TextButton(model::closeEditor) { Text(stringResource(R.string.personal_cancel)) } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreparationSuggestionsSheet(state: PreparationChecklistState, model: PreparationChecklistViewModel,
    onDismiss: () -> Unit, onSettings: (() -> Unit)?, onAdd: () -> Unit) {
    val suggestions = state.pendingSuggestions.orEmpty()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("preparation-ai-sheet"),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ui_ai_preparation_suggestions), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                IconButton(onDismiss, Modifier.testTag("preparation-ai-close")) {
                    Icon(Icons.Default.Close, stringResource(R.string.ui_close_preparation_suggestions))
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("preparation-suggestions-list"),
                contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Column(Modifier.testTag("preparation-generation")
                        .semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (state.generation) {
                            ChecklistGeneration.NOT_STARTED -> Text(stringResource(R.string.ui_generate_preparation_tasks_and_equipment_suggestions))
                            ChecklistGeneration.GENERATING -> {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text(stringResource(R.string.preparation_generating))
                            }
                            ChecklistGeneration.READY -> Text(when {
                                state.suggestedCount == 0 -> stringResource(R.string.preparation_no_extra_tasks)
                                state.pendingSuggestions == null -> stringResource(R.string.language_preparation_added)
                                suggestions.isEmpty() -> stringResource(R.string.language_preparation_removed)
                                else -> stringResource(R.string.preparation_review_suggestions)
                            })
                            else -> state.message?.let { Text(appLabel(it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        if (state.canGenerate) PrimaryAction(
                            if (state.attempts == 0) "Generate suggestions" else "Try once more",
                            model::generate, Modifier.testTag("preparation-generate"))
                        if (state.generation == ChecklistGeneration.UNAVAILABLE && onSettings != null) {
                            TextButton({ onDismiss(); onSettings() }, Modifier.testTag("preparation-settings")) {
                                Text(stringResource(R.string.preparation_open_settings))
                            }
                        }
                        if (state.generation in setOf(ChecklistGeneration.FAILED, ChecklistGeneration.CANCELLED) &&
                            !state.canGenerate) Text(stringResource(R.string.preparation_manual_fallback), style = MaterialTheme.typography.bodySmall)
                    }
                }
                listOf(ChecklistGroup.PREPARATION, ChecklistGroup.EQUIPMENT).forEach { group ->
                    val items = suggestions.filter { it.group == group }
                    if (items.isNotEmpty()) {
                        item(key = group.name) {
                            Text(appLabel(group.label), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        }
                        items.forEach { item -> item(key = item.id) {
                            PreparationItem(item, state, { model.openEditor(item.id) }, { model.delete(item.id) })
                        } }
                    }
                }
            }
            if (suggestions.isNotEmpty()) {
                Surface(Modifier.fillMaxWidth(), shadowElevation = 6.dp) {
                    Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        val label = if (suggestions.size == 1) "Add 1 suggestion" else "Add ${suggestions.size} suggestions"
                        PrimaryAction(label, onAdd, Modifier.testTag("preparation-apply-suggestions"), enabled = state.canChange)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreparationItem(item: PreparationChecklistItem, state: PreparationChecklistState,
    onEdit: () -> Unit, onDelete: () -> Unit, onToggle: (() -> Unit)? = null) {
    var sourceExpanded by rememberSaveable(item.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(if (item.checked) colors.primaryContainer else colors.surface,
        label = "Preparation item background")
    val readiness = stringResource(if (item.checked) R.string.checklist_ready else R.string.checklist_not_ready)
    val text = when {
        item.group == ChecklistGroup.INGREDIENTS -> catalogLabel(item.text)
        chineseUi() && !item.edited -> item.textZh ?: item.text
        else -> item.text
    }
    val amount = item.amount?.let { catalogLabel(it).ifBlank { stringResource(R.string.shopping_amount_unspecified) } }
    Surface(shape = MaterialTheme.shapes.medium, color = background, contentColor = colors.onSurface,
        border = BorderStroke(1.dp, if (item.checked) colors.outline else colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val row = if (onToggle == null) Modifier else Modifier.testTag("preparation-check-${item.id}")
                .toggleable(item.checked, enabled = state.canChange, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { stateDescription = readiness }
            BoxWithConstraints(row.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
                val stackAmount = maxWidth < 288.dp || LocalDensity.current.fontScale > 1.3f
                val amountWidth = maxWidth * .4f
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (onToggle != null) ChecklistCheckbox(item.checked, enabled = state.canChange)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text, style = MaterialTheme.typography.bodyLarge)
                        if (stackAmount && amount != null) Text(amount, style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant)
                    }
                    if (!stackAmount && amount != null) Text(amount, Modifier.widthIn(max = amountWidth),
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, color = colors.onSurfaceVariant)
                }
            }
            if (item.group != ChecklistGroup.INGREDIENTS) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                Text(stringResource(when { item.originalSuggestion == null -> R.string.preparation_added_by_you; item.edited -> R.string.preparation_ai_suggested_edited; else -> R.string.preparation_ai_suggested }),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onEdit, Modifier.testTag("preparation-edit-${item.id}"), enabled = state.canChange) { Text(stringResource(R.string.action_edit)) }
                    TextButton(onDelete, Modifier.testTag("preparation-delete-${item.id}"), enabled = state.canChange) { Text(stringResource(R.string.personal_remove)) }
                    if (item.sources.isNotEmpty()) {
                        val expansion = stringResource(if (sourceExpanded) R.string.detail_expanded else R.string.detail_collapsed)
                        TextButton({ sourceExpanded = !sourceExpanded },
                            Modifier.testTag("preparation-source-${item.id}").semantics { stateDescription = expansion }) {
                            Text(stringResource(if (sourceExpanded) R.string.preparation_hide_source else R.string.preparation_view_source))
                        }
                    }
                }
                if (sourceExpanded) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (item.edited) {
                        val original = if (chineseUi()) item.textZh ?: item.originalSuggestion else item.originalSuggestion
                        Text(stringResource(R.string.preparation_original_suggestion, original.orEmpty()), style = MaterialTheme.typography.bodySmall)
                    }
                    item.sources.forEach { source ->
                        val index = state.snapshot?.recipe?.steps?.indexOfFirst { it.id == source.stepId } ?: -1
                        Text(stringResource(R.string.ui_step, index + 1, source.quote), style = MaterialTheme.typography.bodyMedium)
                        state.snapshot?.let { snapshot -> snapshot.recipe.steps.getOrNull(index)?.let {
                            Text(stepInstruction(it, snapshot.originalRecipe?.id ?: snapshot.recipe.id), style = MaterialTheme.typography.bodySmall)
                        } }
                    }
                }
            }
        }
    }
}
