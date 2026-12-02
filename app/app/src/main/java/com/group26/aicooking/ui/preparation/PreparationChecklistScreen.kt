package com.group26.aicooking.ui.preparation

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import com.group26.aicooking.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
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
                        items.forEach { item -> item(key = item.id) {
                            if (group == ChecklistGroup.INGREDIENTS) PreparationIngredientRow(item, state,
                                Modifier.fillMaxWidth().padding(end = if (state.canChange) 56.dp else 0.dp)) { model.toggle(item.id) }
                            else PreparationItem(item, state, { model.openEditor(item.id) }, { model.delete(item.id) },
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
    state.shoppingSelection?.let {
        PreparationShoppingSheet(state, model, shoppingState, onReloadShopping, onAddMissing)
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
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val compactHeight = with(LocalDensity.current) { windowHeight.toDp() < 480.dp }
    val title = stringResource(R.string.preparation_start_now_title)
    val remainingDescription = stringResource(R.string.ui_checklist_items_are_not_marked_ready, state.remaining)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(24.dp).widthIn(max = 520.dp).fillMaxWidth().testTag("preparation-start-dialog")
            .semantics { paneTitle = title },
            shape = RoundedCornerShape(topStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp, bottomStart = 28.dp),
            color = colors.surface, shadowElevation = 12.dp, border = BorderStroke(1.dp, colors.outlineVariant)) {
            Column(Modifier.padding(if (compactHeight) 12.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 12.dp else 20.dp)) {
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
                FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (compactHeight) 2 else 1,
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RecipePrimaryAction(stringResource(R.string.preparation_start_anyway), onStart,
                        Modifier.weight(1f).testTag("preparation-start-anyway"), enabled = state.canChange, centerLabel = true)
                    OutlinedButton(onDismiss, Modifier.weight(1f).heightIn(min = 52.dp)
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
private fun PreparationIngredientRow(item: PreparationChecklistItem, state: PreparationChecklistState,
    modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .985f else 1f, label = "Ingredient row press")
    val background by animateColorAsState(if (item.checked) colors.primaryContainer else colors.surface, label = "Ingredient card readiness")
    val readiness = stringResource(if (item.checked) R.string.checklist_ready else R.string.checklist_not_ready)
    val amount = item.amount?.let { catalogLabel(it).ifBlank { stringResource(R.string.shopping_amount_unspecified) } }
    val amountStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif, fontSize = 17.sp, lineHeight = 22.sp)
    Surface(modifier.graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp),
        color = background, shadowElevation = if (item.checked) 0.dp else 1.dp,
        border = BorderStroke(1.dp, if (item.checked) colors.primary.copy(alpha = .65f) else colors.outlineVariant.copy(alpha = .75f))) {
        Row(Modifier.fillMaxWidth().testTag("preparation-check-${item.id}")
            .toggleable(value = item.checked, interactionSource = interaction, indication = LocalIndication.current,
                enabled = state.canChange, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { stateDescription = readiness }.heightIn(min = 80.dp).padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(
                if (item.checked) colors.surface.copy(alpha = .65f) else colors.primaryContainer.copy(alpha = .4f),
                RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                ChecklistCheckbox(item.checked, enabled = state.canChange)
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val amountWidth = maxWidth * .6f
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(catalogLabel(item.text), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp), fontWeight = FontWeight.Medium)
                    if (amount != null) PreparationIngredientAmount(amount, item.checked, amountStyle, Modifier.widthIn(max = amountWidth))
                }
            }
        }
    }
}

@Composable
private fun PreparationIngredientAmount(amount: String, checked: Boolean, style: TextStyle, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Text(amount, modifier.background(if (checked) colors.surface else colors.primaryContainer.copy(alpha = .45f), RoundedCornerShape(10.dp))
        .padding(horizontal = 10.dp, vertical = 6.dp),
        style = style, color = colors.primary, textAlign = androidx.compose.ui.text.style.TextAlign.End)
}

@Composable
private fun PreparationSheetHeader(title: String, closeLabel: String, closeTag: String, onClose: () -> Unit,
    icon: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(colors.primaryContainer.copy(alpha = .55f), CircleShape),
            contentAlignment = Alignment.Center) { icon() }
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        FilledTonalIconButton(onClose, Modifier.size(48.dp).testTag(closeTag),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = colors.primaryContainer.copy(alpha = .55f), contentColor = colors.primary)) {
            Icon(Icons.Default.Close, closeLabel, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PreparationSheetRecipe(state: PreparationChecklistState, description: String? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .75f))) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.snapshot?.recipe?.let { Text(recipeTitle(it), style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = FontFamily.Serif, fontSize = 26.sp, lineHeight = 32.sp)) }
            description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
        }
    }
}

@Composable
private fun PreparationSheetAction(label: String, onClick: () -> Unit, icon: ImageVector,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick, modifier.heightIn(min = 56.dp), enabled = enabled, shape = RoundedCornerShape(16.dp),
        colors = primaryActionColors(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Icon(icon, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreparationShoppingSheet(state: PreparationChecklistState, model: PreparationChecklistViewModel,
    shoppingState: ShoppingUiState, onReloadShopping: () -> Unit, onAdd: () -> Unit) {
    val selection = state.shoppingSelection ?: return
    val colors = MaterialTheme.colorScheme
    val selected = state.shoppingEntriesToAdd(shoppingState.items)
    val canAdd = state.canChange && shoppingState.canChange && selected.isNotEmpty()
    ModalBottomSheet(onDismissRequest = model::closeShoppingSelection,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("preparation-shopping-sheet"), containerColor = colors.background) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val contentHeight = maxHeight * .92f
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().heightIn(max = contentHeight)) {
                PreparationSheetHeader(stringResource(R.string.preparation_add_missing_ingredients),
                    stringResource(R.string.preparation_shopping_close), "preparation-shopping-close", model::closeShoppingSelection) {
                    Icon(Icons.Default.ShoppingCart, null, Modifier.size(20.dp), tint = colors.primary)
                }
                LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth().testTag("preparation-shopping-picker"),
                    contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item(key = "shopping-recipe") {
                        PreparationSheetRecipe(state, stringResource(R.string.preparation_shopping_selection_hint))
                    }
                    if (shoppingState.status == ContentStatus.ERROR) item(key = "shopping-error") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(shape = RoundedCornerShape(16.dp), color = colors.errorContainer,
                                contentColor = colors.onErrorContainer) {
                                Text(stringResource(R.string.preparation_shopping_load_failed), Modifier.fillMaxWidth().padding(16.dp))
                            }
                            TonalToolButton(stringResource(R.string.preparation_retry_shopping), onReloadShopping,
                                { Icon(Icons.Default.Refresh, null, Modifier.size(20.dp)) },
                                Modifier.fillMaxWidth().testTag("preparation-shopping-retry"))
                        }
                    }
                    if (shoppingState.status == ContentStatus.LOADING) item(key = "shopping-loading") {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.preparation_shopping_loading), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (state.shoppingCandidates.isEmpty()) item(key = "shopping-empty") {
                        Notice(stringResource(R.string.preparation_shopping_empty))
                    }
                    state.shoppingCandidates.forEachIndexed { index, entry -> item(key = "shopping-$index-${entry.id}") {
                        val inShopping = shoppingItemFor(entry, shoppingState.items) != null
                        val enabled = state.canChange && shoppingState.canChange && !inShopping
                        val checked = !inShopping && entry.id in selection.selectedIds
                        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                            color = if (checked) colors.primaryContainer else colors.surface,
                            contentColor = if (enabled) colors.onSurface else colors.onSurfaceVariant,
                            border = BorderStroke(1.dp, if (checked) colors.primary else colors.outlineVariant)) {
                            Row(Modifier.fillMaxWidth().testTag("preparation-shopping-pick-${entry.id}")
                                .toggleable(checked, enabled = enabled, role = Role.Checkbox,
                                    onValueChange = { model.toggleShoppingSelection(entry.id, shoppingState.items) })
                                .heightIn(min = 72.dp).padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                ChecklistCheckbox(checked, enabled = enabled)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(shoppingEntryName(entry), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                    Text(entry.amountLabel, Modifier.background(colors.primaryContainer.copy(alpha = .45f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
                                    if (inShopping) Text(stringResource(R.string.preparation_already_in_shopping),
                                        style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    } }
                }
                Surface(Modifier.fillMaxWidth(), shadowElevation = 6.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TonalToolButton(stringResource(R.string.personal_cancel), model::closeShoppingSelection,
                            { Icon(Icons.Default.Close, null, Modifier.size(20.dp)) },
                            Modifier.weight(1f).fillMaxHeight().testTag("preparation-shopping-cancel"))
                        PreparationSheetAction(stringResource(R.string.preparation_add_selected, selected.size), onAdd,
                            Icons.Default.ShoppingCart, Modifier.weight(1.5f).fillMaxHeight()
                                .testTag("preparation-shopping-add-selected"), enabled = canAdd)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreparationGenerationStatus(state: PreparationChecklistState, suggestions: Int) {
    val colors = MaterialTheme.colorScheme
    val label = when (state.generation) {
        ChecklistGeneration.NOT_STARTED -> null
        ChecklistGeneration.GENERATING -> stringResource(R.string.preparation_generating)
        ChecklistGeneration.READY -> stringResource(when {
            state.suggestedCount == 0 -> R.string.preparation_no_extra_tasks
            state.pendingSuggestions == null -> R.string.language_preparation_added
            suggestions == 0 -> R.string.language_preparation_removed
            else -> R.string.preparation_review_suggestions
        })
        else -> state.message?.let { appLabel(it) }
    } ?: return
    val error = state.generation in setOf(ChecklistGeneration.FAILED, ChecklistGeneration.UNAVAILABLE)
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = if (error) colors.errorContainer else colors.primaryContainer.copy(alpha = .35f),
        contentColor = if (error) colors.onErrorContainer else colors.primary) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            if (state.generation == ChecklistGeneration.GENERATING)
                CircularProgressIndicator(Modifier.padding(top = 2.dp).size(20.dp), strokeWidth = 2.dp)
            else Icon(if (state.generation == ChecklistGeneration.READY) Icons.Default.Check else Icons.Default.Info,
                null, Modifier.size(20.dp))
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreparationSuggestionsSheet(state: PreparationChecklistState, model: PreparationChecklistViewModel,
    onDismiss: () -> Unit, onSettings: (() -> Unit)?, onAdd: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val suggestions = state.pendingSuggestions.orEmpty()
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("preparation-ai-sheet"), containerColor = colors.background) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val contentHeight = maxHeight * .92f
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().heightIn(max = contentHeight)) {
                PreparationSheetHeader(stringResource(R.string.ui_ai_preparation_suggestions),
                    stringResource(R.string.ui_close_preparation_suggestions), "preparation-ai-close", onDismiss) {
                    Image(painterResource(R.drawable.ic_cooking), null, Modifier.size(40.dp).clip(CircleShape))
                }
                LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth().testTag("preparation-suggestions-list"),
                    contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item(key = "suggestions-recipe") {
                        PreparationSheetRecipe(state, if (state.generation == ChecklistGeneration.NOT_STARTED)
                            stringResource(R.string.preparation_suggestions_intro) else null)
                    }
                    item(key = "suggestions-generation") {
                        Column(Modifier.testTag("preparation-generation").semantics { liveRegion = LiveRegionMode.Polite },
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            PreparationGenerationStatus(state, suggestions.size)
                            if (state.canGenerate) TonalToolButton(
                                stringResource(if (state.attempts == 0) R.string.preparation_generate_suggestions else R.string.preparation_try_once_more),
                                model::generate,
                                { Icon(if (state.attempts == 0) Icons.AutoMirrored.Filled.List else Icons.Default.Refresh, null, Modifier.size(20.dp)) },
                                Modifier.fillMaxWidth().testTag("preparation-generate"))
                            if (state.generation == ChecklistGeneration.UNAVAILABLE && onSettings != null)
                                TonalToolButton(stringResource(R.string.preparation_open_settings), { onDismiss(); onSettings() },
                                    { Icon(Icons.Default.Settings, null, Modifier.size(20.dp)) },
                                    Modifier.fillMaxWidth().testTag("preparation-settings"))
                            if (state.generation in setOf(ChecklistGeneration.FAILED, ChecklistGeneration.CANCELLED) && !state.canGenerate)
                                Text(stringResource(R.string.preparation_manual_fallback), style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant)
                        }
                    }
                    listOf(ChecklistGroup.PREPARATION, ChecklistGroup.EQUIPMENT).forEach { group ->
                        val items = suggestions.filter { it.group == group }
                        if (items.isNotEmpty()) {
                            item(key = group.name) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (group == ChecklistGroup.PREPARATION) Icons.AutoMirrored.Filled.List else Icons.Default.Settings,
                                        null, Modifier.size(20.dp), tint = colors.primary)
                                    Text(appLabel(group.label), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                            items.forEach { item -> item(key = item.id) {
                                PreparationItem(item, state, { model.openEditor(item.id) }, { model.delete(item.id) })
                            } }
                        }
                    }
                }
                if (suggestions.isNotEmpty()) Surface(Modifier.fillMaxWidth(), shadowElevation = 6.dp) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                        PreparationSheetAction(pluralStringResource(R.plurals.preparation_add_suggestions, suggestions.size, suggestions.size),
                            onAdd, Icons.Default.Add, Modifier.fillMaxWidth().testTag("preparation-apply-suggestions"), enabled = state.canChange)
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
    val preview = onToggle == null
    val previewButtonColors = ButtonDefaults.textButtonColors(
        containerColor = colors.primaryContainer.copy(alpha = .55f), contentColor = colors.primary,
        disabledContainerColor = colors.primaryContainer.copy(alpha = .25f),
        disabledContentColor = colors.primary.copy(alpha = .38f))
    val actionShape = if (preview) RoundedCornerShape(16.dp) else RoundedCornerShape(50)
    val actionSize = if (preview) 20.dp else 16.dp
    val actionHeight = if (preview) Modifier.heightIn(min = 56.dp) else Modifier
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
                    Modifier.then(if (preview) Modifier.background(colors.primaryContainer.copy(alpha = .35f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp) else Modifier),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(if (preview) 8.dp else 0.dp)) {
                    TextButton(onEdit, Modifier.then(actionHeight).testTag("preparation-edit-${item.id}"), enabled = state.canChange,
                        shape = actionShape, colors = if (preview) previewButtonColors else ButtonDefaults.textButtonColors()) {
                        Icon(Icons.Default.Edit, null, Modifier.size(actionSize)); Spacer(Modifier.width(if (preview) 8.dp else 5.dp)); Text(stringResource(R.string.action_edit))
                    }
                    TextButton(onDelete, Modifier.then(actionHeight).testTag("preparation-delete-${item.id}"), enabled = state.canChange,
                        shape = actionShape, colors = if (preview) previewButtonColors else ButtonDefaults.textButtonColors(contentColor = colors.error)) {
                        Icon(Icons.Default.Delete, null, Modifier.size(actionSize)); Spacer(Modifier.width(if (preview) 8.dp else 5.dp)); Text(stringResource(R.string.personal_remove))
                    }
                    if (item.sources.isNotEmpty()) {
                        val expansion = stringResource(if (sourceExpanded) R.string.detail_expanded else R.string.detail_collapsed)
                        TextButton({ sourceExpanded = !sourceExpanded },
                            Modifier.then(actionHeight).testTag("preparation-source-${item.id}").semantics { stateDescription = expansion },
                            shape = actionShape, colors = if (preview) previewButtonColors else ButtonDefaults.textButtonColors()) {
                            Text(stringResource(if (sourceExpanded) R.string.preparation_hide_source else R.string.preparation_view_source))
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(if (preview) 20.dp else 17.dp).graphicsLayer { rotationZ = sourceRotation })
                        }
                    }
                }
                if (sourceExpanded) Column(Modifier.then(if (preview) Modifier.background(colors.surfaceContainerLow, RoundedCornerShape(12.dp))
                    .padding(12.dp) else Modifier), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
