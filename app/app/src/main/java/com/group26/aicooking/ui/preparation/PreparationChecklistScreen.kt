package com.group26.aicooking.ui.preparation

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.review.*
import com.group26.aicooking.domain.model.shoppingItemFor
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.recipe.RecipePrimaryAction
import com.group26.aicooking.ui.shopping.ShoppingListViewModel
import com.group26.aicooking.ui.shopping.ShoppingUiState
import kotlin.math.roundToInt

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
                    PreparationOverview(state)
                }
                handoffNotice?.let { notice -> item { Text(notice, color = MaterialTheme.colorScheme.error) } }
                ChecklistGroup.entries.forEach { group ->
                    val items = state.items.filter { it.group == group }
                    if (items.isNotEmpty()) {
                        item(key = group.name) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                PreparationGroupHeading(group, items.size, state.canChange)
                                if (group == ChecklistGroup.INGREDIENTS) {
                                    val enabled = state.canChange && shoppingState.canChange && state.shoppingCandidates.isNotEmpty()
                                    val colors = MaterialTheme.colorScheme
                                    Surface(onClick = model::openShoppingSelection, enabled = enabled,
                                        modifier = Modifier.fillMaxWidth().padding(end = if (state.canChange) 56.dp else 0.dp)
                                            .heightIn(min = 56.dp).testTag("preparation-add-missing")
                                            .semantics { role = Role.Button },
                                        shape = RoundedCornerShape(16.dp), shadowElevation = if (enabled) 1.dp else 0.dp,
                                        color = if (enabled) colors.surface else colors.surfaceVariant.copy(alpha = 0.4f),
                                        contentColor = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f),
                                        border = BorderStroke(1.dp, if (enabled) colors.primary.copy(alpha = 0.28f) else colors.outlineVariant)) {
                                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(32.dp).background(colors.primaryContainer.copy(alpha = .65f), CircleShape),
                                                contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.ShoppingCart, null, Modifier.size(19.dp))
                                            }
                                            Text(stringResource(R.string.preparation_add_missing_ingredients), Modifier.weight(1f),
                                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
                                        }
                                    }
                                    if (shoppingState.status == ContentStatus.ERROR)
                                        TextButton(onReloadShopping, Modifier.testTag("preparation-shopping-reload")) { Text(stringResource(R.string.preparation_retry_shopping)) }
                                }
                            }
                        }
                        if (group == ChecklistGroup.INGREDIENTS) item(key = "preparation-ingredients-table") {
                            PreparationIngredientGrid(items, state, model::toggle)
                        } else items.forEach { item -> item(key = item.id) {
                            PreparationItem(item, state, { model.openEditor(item.id) }, { model.delete(item.id) },
                                onToggle = { model.toggle(item.id) }, reserveFabSpace = state.canChange)
                        } }
                    }
                }
            }
            if (state.canChange) AiAssistantButton(stringResource(R.string.ui_open_ai_preparation_suggestions), { showSuggestions = true },
                Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("preparation-ai-open"))
        }
        ActionFooter {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                val stackActions = LocalDensity.current.fontScale > 1.3f
                val footerModifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)
                if (stackActions) {
                    Column(footerModifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PreparationAddTaskAction({ model.openEditor() }, state.canChange, Modifier.fillMaxWidth())
                        RecipePrimaryAction(stringResource(R.string.preparation_start_cooking), { onStart(false) },
                            Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("preparation-start"), enabled = state.canChange)
                    }
                } else {
                    Row(footerModifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PreparationAddTaskAction({ model.openEditor() }, state.canChange, Modifier.weight(.85f))
                        RecipePrimaryAction(stringResource(R.string.preparation_start_cooking), { onStart(false) },
                            Modifier.weight(1.35f).heightIn(min = 60.dp).testTag("preparation-start"), enabled = state.canChange)
                    }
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
    if (state.confirmStart) PreparationStartDialog(state, { onStart(true) }, model::dismissStart)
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
        val originalItem = (state.items + state.pendingSuggestions.orEmpty()).firstOrNull { it.id == editor.id }
        val text = if (chineseUi() && originalItem?.edited == false && originalItem.text == editor.text)
            originalItem.textZh ?: editor.text else editor.text
        PreparationTaskDialog(editor, text, model::editText, model::editGroup, model::saveEditor, model::closeEditor)
    }
}

@Composable
private fun PreparationStartDialog(state: PreparationChecklistState, onStart: () -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = stringResource(R.string.preparation_start_now_title)
    val remainingDescription = stringResource(R.string.ui_checklist_items_are_not_marked_ready, state.remaining)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(24.dp).widthIn(max = 520.dp).fillMaxWidth().testTag("preparation-start-dialog")
            .semantics { paneTitle = title },
            shape = RoundedCornerShape(topStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp, bottomStart = 28.dp),
            color = colors.surface, shadowElevation = 12.dp, border = BorderStroke(1.dp, colors.outlineVariant)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BasicText(title, Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, color = colors.onSurface),
                        maxLines = 1, softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 26.sp, stepSize = 1.sp))
                    IconButton(onDismiss, Modifier.size(48.dp).testTag("preparation-start-close")) {
                        Icon(Icons.Default.Close, stringResource(R.string.action_close), Modifier.size(21.dp), tint = colors.primary)
                    }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (state.remaining > 0) Surface(Modifier.fillMaxWidth().testTag("preparation-unready-count")
                        .clearAndSetSemantics { contentDescription = remainingDescription; liveRegion = LiveRegionMode.Polite },
                        shape = RoundedCornerShape(18.dp), color = colors.primaryContainer.copy(alpha = .55f),
                        border = BorderStroke(1.dp, colors.outlineVariant)) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(state.remaining.toString(),
                                Modifier.background(colors.surface, RoundedCornerShape(14.dp)).widthIn(min = 64.dp)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 44.sp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = colors.primary)
                            Text(stringResource(R.string.checklist_not_ready), Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium, color = colors.onPrimaryContainer)
                        }
                    }
                    if (state.generation == ChecklistGeneration.GENERATING) Row(Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                        CircularProgressIndicator(Modifier.padding(top = 3.dp).size(18.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.preparation_ai_still_generating), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = .65f))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RecipePrimaryAction(stringResource(R.string.preparation_start_anyway), onStart,
                        Modifier.testTag("preparation-start-anyway"), enabled = state.canChange, centerLabel = true)
                    OutlinedButton(onDismiss, Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .testTag("preparation-keep-preparing"), shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(stringResource(R.string.preparation_keep_preparing))
                    }
                }
            }
        }
    }
}

@Composable
private fun PreparationTaskDialog(editor: PreparationTaskEditor, text: String, onText: (String) -> Unit,
    onGroup: (ChecklistGroup) -> Unit, onSave: () -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = stringResource(if (editor.id == null) R.string.preparation_add_task else R.string.preparation_edit_task)
    val lengthHint = stringResource(R.string.preparation_task_max_length)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(24.dp).widthIn(max = 520.dp).fillMaxWidth().testTag("preparation-task-editor")
            .semantics { paneTitle = title },
            shape = RoundedCornerShape(topStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp, bottomStart = 28.dp),
            color = colors.surface, shadowElevation = 12.dp, border = BorderStroke(1.dp, colors.outlineVariant)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (editor.id == null) Icons.Default.Add else Icons.Default.Edit, null, Modifier.size(22.dp), tint = colors.primary)
                    }
                    Text(title, Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp))
                    IconButton(onDismiss, Modifier.size(48.dp).testTag("preparation-editor-close")) {
                        Icon(Icons.Default.Close, stringResource(R.string.action_close), Modifier.size(21.dp), tint = colors.primary)
                    }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (editor.id == null) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(ChecklistGroup.PREPARATION, ChecklistGroup.EQUIPMENT).forEach { group ->
                                val selected = editor.group == group
                                val background by animateColorAsState(if (selected) colors.primaryContainer else colors.surface,
                                    label = "Task category selection")
                                Surface(Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(15.dp),
                                    color = background, shadowElevation = if (selected) 1.dp else 0.dp,
                                    border = BorderStroke(1.dp, if (selected) colors.primary.copy(alpha = .5f) else colors.outlineVariant)) {
                                    Column(Modifier.fillMaxWidth().heightIn(min = 82.dp)
                                        .testTag("preparation-task-group-${group.name}")
                                        .selectable(selected, role = Role.RadioButton, onClick = { onGroup(group) })
                                        .padding(horizontal = 10.dp, vertical = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                                        Icon(if (group == ChecklistGroup.PREPARATION) Icons.AutoMirrored.Filled.List else Icons.Default.Settings,
                                            null, Modifier.size(23.dp), tint = colors.primary)
                                        Text(appLabel(group.label), style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    OutlinedTextField(text, onText, Modifier.fillMaxWidth().testTag("preparation-task-text"),
                        label = { Text(if (editor.group == ChecklistGroup.EQUIPMENT) appLabel(editor.group.label)
                            else stringResource(R.string.preparation_task_label)) },
                        minLines = 3, maxLines = 6, shape = RoundedCornerShape(16.dp),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = colors.surfaceContainerLowest,
                            focusedContainerColor = colors.surfaceContainerLowest, errorContainerColor = colors.surfaceContainerLowest,
                            unfocusedBorderColor = colors.outlineVariant, focusedBorderColor = colors.primary),
                        supportingText = {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                                if (editor.error != null) Text(appLabel(editor.error), Modifier.weight(1f)
                                    .semantics { liveRegion = LiveRegionMode.Polite }, color = colors.error)
                                else Spacer(Modifier.weight(1f))
                                Text("${text.length} / 200", Modifier.testTag("preparation-task-count")
                                    .semantics { contentDescription = "${text.length} / 200. $lengthHint" },
                                    color = if (text.length > 200) colors.error else colors.onSurfaceVariant)
                            }
                        }, isError = editor.error != null)
                }
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = .65f))
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onDismiss, Modifier.weight(1f).fillMaxHeight().heightIn(min = 58.dp)
                        .testTag("preparation-editor-cancel"), shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant), contentPadding = PaddingValues(12.dp)) {
                        Text(stringResource(R.string.personal_cancel))
                    }
                    RecipePrimaryAction(stringResource(R.string.action_save), onSave,
                        Modifier.weight(1.3f).fillMaxHeight().testTag("preparation-save"))
                }
            }
        }
    }
}

@Composable
private fun PreparationAddTaskAction(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    OutlinedButton(onClick, modifier.heightIn(min = 60.dp).testTag("preparation-add"),
        enabled = enabled, shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.preparation_add_task))
    }
}

@Composable
private fun PreparationOverview(state: PreparationChecklistState) {
    val colors = MaterialTheme.colorScheme
    val fraction = if (state.items.isEmpty()) 0f else state.ready.toFloat() / state.items.size
    val progress by animateFloatAsState(fraction, label = "Preparation readiness")
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 8.dp, topEnd = 24.dp,
        bottomEnd = 24.dp, bottomStart = 24.dp), color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .65f)), shadowElevation = 1.dp) {
        Column(Modifier.background(Brush.linearGradient(listOf(colors.surfaceContainerLow, colors.surfaceContainerHigh)))
            .padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(state.snapshot?.recipe?.let { recipeTitle(it) }.orEmpty(), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Serif,
                            fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold))
                    Text(stringResource(R.string.ui_of_ready, state.ready, state.items.size),
                        Modifier.testTag("preparation-progress").semantics {
                            liveRegion = LiveRegionMode.Polite
                            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                        }, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
                Box(Modifier.size(72.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(64.dp), color = colors.primary,
                        trackColor = colors.outlineVariant.copy(alpha = .6f), strokeWidth = 4.dp, strokeCap = StrokeCap.Round)
                    Text("${(fraction * 100).roundToInt()}%", style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif),
                        color = colors.primary)
                }
            }
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .65f))
            Text(stringResource(R.string.preparation_intro), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun PreparationGroupHeading(group: ChecklistGroup, count: Int, reserveFabSpace: Boolean) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.preparation_group_count, appLabel(group.label), count)
    Row(Modifier.fillMaxWidth().padding(end = if (reserveFabSpace) 56.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(appLabel(group.label), Modifier.weight(1f).clearAndSetSemantics { contentDescription = description; heading() },
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif, fontSize = 25.sp, lineHeight = 30.sp))
        Box(Modifier.defaultMinSize(38.dp, 38.dp).background(colors.primaryContainer, RoundedCornerShape(13.dp))
            .padding(horizontal = 10.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            Text(count.toString(), style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif), color = colors.primary)
        }
    }
}

@Composable
private fun PreparationIngredientGrid(items: List<PreparationChecklistItem>, state: PreparationChecklistState, onToggle: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(end = if (state.canChange) 56.dp else 0.dp)) {
        val columns = if (maxWidth >= 300.dp && LocalDensity.current.fontScale <= 1.3f) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items.chunked(columns).forEachIndexed { rowIndex, entries ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    entries.forEachIndexed { columnIndex, entry ->
                        PreparationIngredientTile(entry, state, rowIndex * columns + columnIndex,
                            Modifier.weight(1f).fillMaxHeight().heightIn(min = if (columns == 2) 148.dp else 112.dp)) {
                            onToggle(entry.id)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreparationIngredientTile(item: PreparationChecklistItem, state: PreparationChecklistState, index: Int,
    modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .975f else 1f, label = "Ingredient card press")
    val background by animateColorAsState(if (item.checked) colors.primaryContainer else colors.surface, label = "Ingredient card readiness")
    val readiness = stringResource(if (item.checked) R.string.checklist_ready else R.string.checklist_not_ready)
    val amount = item.amount?.let { catalogLabel(it).ifBlank { stringResource(R.string.shopping_amount_unspecified) } }
    Surface(modifier.graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 21.dp, bottomEnd = 21.dp, bottomStart = 21.dp),
        color = background, shadowElevation = if (item.checked) 0.dp else 2.dp,
        border = BorderStroke(1.dp, if (item.checked) colors.primary.copy(alpha = .65f) else colors.outlineVariant.copy(alpha = .75f))) {
        Column(Modifier.fillMaxSize().testTag("preparation-check-${item.id}")
            .toggleable(value = item.checked, interactionSource = interaction, indication = LocalIndication.current,
                enabled = state.canChange, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { stateDescription = readiness }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text((index + 1).toString().padStart(2, '0'), Modifier.weight(1f).clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelSmall, color = colors.primary.copy(alpha = .65f))
                ChecklistCheckbox(item.checked, enabled = state.canChange)
            }
            Text(catalogLabel(item.text), style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp), fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            if (amount != null) Text(amount,
                Modifier.background(if (item.checked) colors.surface else colors.primaryContainer.copy(alpha = .45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif, fontSize = 18.sp, lineHeight = 22.sp),
                color = colors.primary)
        }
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
    onEdit: () -> Unit, onDelete: () -> Unit, onToggle: (() -> Unit)? = null,
    reserveFabSpace: Boolean = false) {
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
    val sourceRotation by animateFloatAsState(if (sourceExpanded) 180f else 0f, label = "Preparation source disclosure")
    Surface(Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(22.dp), color = background, contentColor = colors.onSurface,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, if (item.checked) colors.outline else colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val row = if (onToggle == null) Modifier else Modifier.testTag("preparation-check-${item.id}")
                .toggleable(item.checked, enabled = state.canChange, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { stateDescription = readiness }
            Box(row.fillMaxWidth().heightIn(min = 64.dp).padding(start = 12.dp,
                end = if (reserveFabSpace) 68.dp else 12.dp, top = 12.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (onToggle != null) ChecklistCheckbox(item.checked, enabled = state.canChange)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp), fontWeight = FontWeight.Medium)
                        if (amount != null) Text(amount,
                            Modifier.background(if (item.checked) colors.surface else colors.surfaceContainerLow, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (item.group != ChecklistGroup.INGREDIENTS) Column(Modifier.padding(start = 14.dp,
                end = if (reserveFabSpace) 70.dp else 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(when { item.originalSuggestion == null -> R.string.preparation_added_by_you; item.edited -> R.string.preparation_ai_suggested_edited; else -> R.string.preparation_ai_suggested }),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onEdit, Modifier.testTag("preparation-edit-${item.id}"), enabled = state.canChange) {
                        Icon(Icons.Default.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text(stringResource(R.string.action_edit))
                    }
                    TextButton(onDelete, Modifier.testTag("preparation-delete-${item.id}"), enabled = state.canChange,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) {
                        Icon(Icons.Default.Delete, null, Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text(stringResource(R.string.personal_remove))
                    }
                    if (item.sources.isNotEmpty()) {
                        val expansion = stringResource(if (sourceExpanded) R.string.detail_expanded else R.string.detail_collapsed)
                        TextButton({ sourceExpanded = !sourceExpanded },
                            Modifier.testTag("preparation-source-${item.id}").semantics { stateDescription = expansion }) {
                            Text(stringResource(if (sourceExpanded) R.string.preparation_hide_source else R.string.preparation_view_source))
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(17.dp).graphicsLayer { rotationZ = sourceRotation })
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
