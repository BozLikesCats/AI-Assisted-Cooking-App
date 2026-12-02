package com.group26.aicooking.ui.review

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import com.group26.aicooking.R
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.ai.AiTaskState
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.prototype.*
import com.group26.aicooking.ui.cooking.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.recipe.RecipePrimaryAction

@Composable
fun RecipeReviewScreen(
    state: RecipeReviewState,
    onInstruction: (String, String) -> Unit,
    onReminder: (String, String) -> Unit,
    onCondition: (String, String) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: () -> Unit,
    onStart: () -> Unit,
    onConfirmReplacement: (String, String) -> Unit,
    onCancelReplacement: () -> Unit,
    onOpenOrganization: (() -> Unit)? = null,
    startLabel: String = stringResource(R.string.review_confirm_start),
    savePersonal: (() -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val sourceId = state.source?.let { "${it.sourceKey}|${it.version}|${it.preparationId}" }
    var editingStep by rememberSaveable(sourceId) { mutableStateOf<String?>(null) }
    var focusStep by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(state.validationAttempt) {
        if (state.validationAttempt > 0) {
            val index = state.steps.indexOfFirst { it.stepId in state.errors }
            if (index >= 0) {
                editingStep = state.steps[index].stepId
                listState.scrollToItem(index + 1)
                focusStep = state.steps[index].stepId
            } else listState.scrollToItem(0)
        }
    }
    LaunchedEffect(state.steps.lastOrNull()?.stepId) {
        state.steps.lastOrNull()?.takeIf { it.original == null && it.instruction.isBlank() }?.let {
            editingStep = it.stepId
            listState.scrollToItem(state.steps.size)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            ScreenList("review-screen", listState) {
                item(key = "review-header") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ReviewOverview(state)
                        state.source?.let { ReviewPreparationNotice(it) }
                        state.notice?.let {
                            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(16.dp)) {
                                Text(appLabel(it), Modifier.padding(14.dp).testTag("review-notice"), color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                    }
                }
                state.steps.forEachIndexed { index, draft -> item(key = draft.stepId) {
                    ReviewStepCard(draft, index, state.errors[draft.stepId] ?: StepErrors(),
                        expanded = editingStep == draft.stepId, focusRequested = focusStep == draft.stepId,
                        validationAttempt = state.validationAttempt, onFocused = { focusStep = null },
                        onToggle = {
                            focusManager.clearFocus()
                            editingStep = if (editingStep == draft.stepId) null else draft.stepId
                        }, onInstruction = { onInstruction(draft.stepId, it) },
                        onReminder = { onReminder(draft.stepId, it) }, onCondition = { onCondition(draft.stepId, it) },
                        onRemove = { focusManager.clearFocus(); onRemove(draft.stepId) }, recipeId = state.source?.recipe?.id.orEmpty())
                } }
                item(key = "review-tools") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TonalToolButton(stringResource(R.string.personal_add_step), onAdd,
                            { Icon(Icons.Default.Add, null, Modifier.size(20.dp)) },
                            Modifier.fillMaxWidth().testTag("add-step"))
                        savePersonal?.let { save ->
                            TonalToolButton(stringResource(R.string.personal_save_review), save,
                                { Icon(Icons.Default.Check, null, Modifier.size(20.dp)) },
                                Modifier.fillMaxWidth().testTag("review-save-personal"))
                        }
                    }
                }
            }
        }
        ActionFooter {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.errors.isNotEmpty()) Text(stringResource(R.string.language_review_footer_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        RecipePrimaryAction(if (state.acceptedId == null) startLabel else stringResource(R.string.browse_continue_cooking),
                            { focusManager.clearFocus(); onStart() }, Modifier.weight(1f).heightIn(min = 60.dp).testTag("confirm-review"))
                        if (onOpenOrganization != null) AiAssistantButton(stringResource(R.string.ui_open_ai_recipe_organization), {
                            focusManager.clearFocus()
                            onOpenOrganization()
                        }, Modifier.size(60.dp).testTag("review-organize-ai-open"))
                    }
                }
            }
        }
    }
    val pendingId = state.replacementForId
    val activeId = state.replacementOfId
    if (pendingId != null && activeId != null) ConfirmationDialog(
        stringResource(R.string.review_replace_session_title), stringResource(R.string.review_replace_session_message),
        stringResource(R.string.review_replace_start), { onConfirmReplacement(pendingId, activeId) }, onCancelReplacement)
}

@Composable
private fun ReviewOverview(state: RecipeReviewState) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp, bottomStart = 24.dp),
        color = colors.surfaceContainerLow, border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .65f)), shadowElevation = 1.dp) {
        Column(Modifier.background(Brush.linearGradient(listOf(colors.surfaceContainerLow, colors.surfaceContainerHigh)))
            .padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(20.dp, 3.dp).background(colors.primary, RoundedCornerShape(2.dp)))
                Text(stringResource(R.string.review_header), style = MaterialTheme.typography.labelMedium, color = colors.primary)
            }
            Text(state.source?.recipe?.let { recipeTitle(it) } ?: stringResource(R.string.nav_recipe_check),
                Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge.copy(
                    fontFamily = FontFamily.Serif, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold))
        }
    }
}

@Composable
internal fun ReviewStepCard(draft: StepDraft, index: Int, errors: StepErrors, expanded: Boolean,
    focusRequested: Boolean, validationAttempt: Int, onFocused: () -> Unit, onToggle: () -> Unit,
    onInstruction: (String) -> Unit, onReminder: (String) -> Unit, onCondition: (String) -> Unit, onRemove: () -> Unit,
    showOrigin: Boolean = true, recipeId: String = "") {
    val colors = MaterialTheme.colorScheme
    val seconds = draft.reminderInput.trim().toIntOrNull()?.takeIf { it > 0 }
    val original = draft.original?.step
    val instruction = if (original != null && original.instruction == draft.instruction)
        stepInstruction(original, recipeId) else draft.instruction
    val condition = if (original != null && original.startCondition == draft.condition)
        stepCondition(original).orEmpty() else draft.condition
    Surface(Modifier.fillMaxWidth().animateContentSize().testTag("review-step-${draft.stepId}"),
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp),
        color = if (expanded) colors.surfaceContainerLow else colors.surface, shadowElevation = if (expanded) 2.dp else 1.dp,
        border = BorderStroke(if (expanded) 1.5.dp else 1.dp,
            when { errors != StepErrors() -> colors.error; expanded -> colors.primary.copy(alpha = .6f); else -> colors.outlineVariant })) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StepNumber(index + 1, Modifier.testTag("review-step-number-${draft.stepId}"))
                if (!expanded) Text(instruction.ifBlank { appLabel("Add an instruction to this step.") },
                    Modifier.weight(1f).testTag("step-summary-${draft.stepId}"),
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp))
            }
            if (expanded) {
                if (showOrigin && draft.original == null) Text(stringResource(R.string.review_user_added_step), style = MaterialTheme.typography.bodySmall)
                val focus = remember { FocusRequester() }
                val fieldToFocus = when { errors.instruction != null -> "instruction"; errors.reminder != null -> "reminder"; else -> "condition" }
                LaunchedEffect(focusRequested, validationAttempt) {
                    if (focusRequested) { focus.requestFocus(); onFocused() }
                }
                fun fieldModifier(field: String) = Modifier.fillMaxWidth().testTag("$field-${draft.stepId}")
                    .then(if (fieldToFocus == field) Modifier.focusRequester(focus) else Modifier)
                val fieldColors = OutlinedTextFieldDefaults.colors(focusedContainerColor = colors.surface,
                    unfocusedContainerColor = colors.surface, unfocusedBorderColor = colors.outlineVariant)
                OutlinedTextField(instruction, onInstruction, fieldModifier("instruction"),
                    label = { Text(stringResource(R.string.review_instruction_label)) }, minLines = 4, maxLines = 8,
                    shape = RoundedCornerShape(16.dp), colors = fieldColors,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp), isError = errors.instruction != null,
                    supportingText = errors.instruction?.let { { Text(appLabel(it)) } })
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_cover_time), null, Modifier.size(17.dp), tint = colors.primary)
                    Text(stringResource(R.string.review_design_timing), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                }
                draft.original?.durationRange?.let {
                    Notice(stringResource(R.string.review_original_range, it))
                }
                draft.original?.let { originalSource ->
                    (if (chineseUi()) originalSource.durationHintZh ?: originalSource.durationHint else originalSource.durationHint)
                        ?.let { Notice(it) }
                }
                OutlinedTextField(draft.reminderInput, onReminder, fieldModifier("reminder"),
                    label = { Text(stringResource(R.string.review_timer_seconds_label)) }, singleLine = true,
                    shape = RoundedCornerShape(16.dp), colors = fieldColors,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = errors.reminder != null,
                    supportingText = { Text(errors.reminder?.let { appLabel(it) } ?: stringResource(R.string.review_timer_help)) })
                if (draft.reminderInput.isNotBlank()) {
                    OutlinedTextField(condition, onCondition, fieldModifier("condition"),
                        label = { Text(stringResource(R.string.review_start_when_label)) }, minLines = 2, maxLines = 4, isError = errors.condition != null,
                        shape = RoundedCornerShape(16.dp), colors = fieldColors,
                        supportingText = { Text(errors.condition?.let { appLabel(it) } ?: stringResource(R.string.review_start_condition_help)) })
                }
            }
            val timerLabel = when {
                seconds != null -> {
                    val label = when {
                        draft.reminderOrigin == ValueOrigin.USER_SET -> "Your timer"
                        draft.original?.reminderEvidence == Evidence.ESTIMATED -> "Suggested timer"
                        else -> "Timer"
                    }
                    stringResource(R.string.review_timer_duration, appLabel(label), seconds / 60, seconds % 60)
                }
                draft.reminderInput.isNotBlank() -> stringResource(R.string.review_timer_needs_checking)
                else -> stringResource(R.string.review_no_timer)
            }
            if (!expanded && seconds != null) Text(stringResource(R.string.review_start_when, condition.ifBlank { appLabel("Add a starting condition.") }),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            if (expanded) HorizontalDivider(color = colors.outlineVariant.copy(alpha = .55f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(Modifier.testTag("review-step-timer-${draft.stepId}"), shape = RoundedCornerShape(12.dp),
                        color = if (seconds != null) colors.primaryContainer else colors.surfaceContainerHigh,
                        contentColor = if (seconds != null) colors.onPrimaryContainer else colors.onSurfaceVariant) {
                        Row(Modifier.padding(horizontal = 11.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_cover_time), null, Modifier.size(16.dp))
                            Text(timerLabel, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (expanded) TextButton(onRemove, Modifier.testTag("delete-${draft.stepId}"),
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) {
                        Icon(Icons.Default.Delete, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(stringResource(R.string.ui_delete_step, index + 1))
                    }
                }
                val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
                OutlinedButton(onToggle, Modifier.heightIn(min = 48.dp).testTag("edit-${draft.stepId}")
                    .semantics { stateDescription = expansion }, shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.dp, if (expanded) colors.primary else colors.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (expanded) colors.primaryContainer else colors.primaryContainer.copy(alpha = .35f),
                        contentColor = if (expanded) colors.onPrimaryContainer else colors.primary)) {
                    Icon(if (expanded) Icons.Default.Check else Icons.Default.Edit, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (expanded) R.string.action_done else R.string.action_edit))
                }
            }
        }
    }
}

@Composable
private fun ReviewPreparationNotice(candidate: PrototypeRecipe) {
    val checksZh = candidate.preparationChecksZh
    if (chineseUi() && checksZh != null) {
        Notice((listOf(stringResource(R.string.language_review_organized)) + checksZh).joinToString("\n"))
    } else candidate.preparationNotice?.let { Notice(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecipeOrganizationSheet(input: RecipeSourceInput, review: RecipeReviewViewModel,
    onDismiss: () -> Unit, onUse: (PrototypeRecipe) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val state by review.state.collectAsStateWithLifecycle()
    val aiState by review.aiState.collectAsStateWithLifecycle()
    val candidate = state.preparedCandidate?.takeIf { it.sourceKey == input.key && it.version == input.version }
    val dismiss = {
        review.dismissPreparation(input.key)
        onDismiss()
    }
    ModalBottomSheet(onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("recipe-organize-sheet"), containerColor = colors.background) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val contentHeight = maxHeight * .92f
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().then(
                if (candidate == null) Modifier.heightIn(max = contentHeight) else Modifier.height(contentHeight))) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.ic_cooking), null, Modifier.size(40.dp).clip(CircleShape))
                    Text(stringResource(R.string.ui_organize_recipe_steps), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge)
                    FilledTonalIconButton(dismiss, Modifier.size(48.dp).testTag("recipe-organize-close"),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colors.primaryContainer.copy(alpha = .55f), contentColor = colors.primary)) {
                        Icon(Icons.Default.Close, stringResource(R.string.ui_close_recipe_organization), Modifier.size(20.dp))
                    }
                }
                LazyColumn(Modifier.weight(1f, fill = candidate != null).fillMaxWidth().testTag("organized-recipe-preview"),
                    contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item(key = "organization-controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = colors.surface,
                                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .75f))) {
                                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(recipeTitle(input.recipe), style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = FontFamily.Serif, fontSize = 26.sp, lineHeight = 32.sp))
                                    if (candidate == null) Text(stringResource(R.string.ui_create_a_step_by_step_draft_from_the_original_recipe),
                                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                }
                            }
                            if (aiState.running || aiState.error != null) OrganizationRequestPanel(aiState, review::cancelAi, review::retryAi)
                            if (!aiState.running && !aiState.canRetry) TonalToolButton(
                                stringResource(if (candidate == null) R.string.detail_organize_steps else R.string.review_organize_again),
                                { review.prepare(input) },
                                { Icon(if (candidate == null) Icons.AutoMirrored.Filled.List else Icons.Default.Refresh, null, Modifier.size(20.dp)) },
                                Modifier.fillMaxWidth().testTag("organize-recipe-steps"))
                        }
                    }
                    if (candidate != null) {
                        item(key = "organization-result-title") {
                            Text(stringResource(if (aiState.running || aiState.error != null) R.string.ui_previous_organized_draft else R.string.ui_organized_draft),
                                Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        }
                        itemsIndexed(candidate.recipe.steps, key = { _, step -> step.id }) { index, step ->
                            val original = candidate.originals.getValue(step.id)
                            Surface(Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp),
                                color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant)) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        StepNumber(index + 1, Modifier.testTag("organized-step-number-${step.id}"))
                                        Text(stepInstruction(step, candidate.recipe.id), Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp))
                                    }
                                    original.originalQuote?.let {
                                        Surface(shape = RoundedCornerShape(12.dp), color = colors.surfaceContainerLow) {
                                            Text(stringResource(R.string.ui_from_the_original, it), Modifier.fillMaxWidth().padding(12.dp),
                                                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                        }
                                    }
                                    val timing = step.timerSeconds?.let { stringResource(R.string.language_step_timing, it, stepCondition(step).orEmpty()) }
                                        ?: (if (chineseUi()) original.durationHintZh ?: original.durationHint else original.durationHint)
                                    timing?.let {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                                            Icon(painterResource(R.drawable.ic_cover_time), null, Modifier.padding(top = 2.dp).size(18.dp), tint = colors.primary)
                                            Text(it, style = MaterialTheme.typography.bodySmall, color = colors.primary)
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "organization-review-note") { ReviewPreparationNotice(candidate) }
                    }
                }
                if (candidate != null) {
                    Surface(Modifier.fillMaxWidth(), shadowElevation = 6.dp) {
                        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                            Button({
                                if (!review.aiState.value.running && review.state.value.preparedCandidate === candidate) onUse(candidate)
                            }, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("use-organized-recipe"), enabled = !aiState.running,
                                shape = RoundedCornerShape(16.dp), colors = primaryActionColors(),
                                border = BorderStroke(1.dp, if (aiState.running) colors.outlineVariant else colors.outline),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)) {
                                Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.review_use_organized_draft))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrganizationRequestPanel(state: AiTaskState, onCancel: () -> Unit, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.running) {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                color = colors.primaryContainer.copy(alpha = .35f), contentColor = colors.primary) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.review_organizing_steps), Modifier.testTag("ai-waiting"),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            TonalToolButton(stringResource(R.string.review_ai_cancel), onCancel,
                { Icon(Icons.Default.Close, null, Modifier.size(20.dp)) }, Modifier.fillMaxWidth().testTag("ai-cancel"))
        }
        state.error?.let {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                color = colors.errorContainer, contentColor = colors.onErrorContainer) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Info, null, Modifier.size(20.dp))
                    Text(appLabel(it), Modifier.weight(1f).testTag("ai-error"), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (state.canRetry) TonalToolButton(stringResource(R.string.review_ai_retry_once), onRetry,
            { Icon(Icons.Default.Refresh, null, Modifier.size(20.dp)) }, Modifier.fillMaxWidth().testTag("ai-retry"))
    }
}

/** Main and isolated hosts share the exact same submit/replace behavior. */
@Composable
fun ReviewFlow(review: RecipeReviewViewModel, cooking: CookingViewModel, onAccepted: (String) -> Unit,
    failFirstHandoff: Boolean = false, sourceInput: RecipeSourceInput? = null,
    onPreparationRequested: ((ReviewedRecipePreview) -> Unit)? = null,
    onSavePersonal: ((ReviewedRecipePreview) -> Unit)? = null) {
    val state by review.state.collectAsStateWithLifecycle()
    var shouldFail by rememberSaveable { mutableStateOf(failFirstHandoff) }
    val eligibleSource = sourceInput?.takeIf(review::canPrepare)
    var showOrganization by rememberSaveable(eligibleSource?.key) { mutableStateOf(false) }
    var requestedDraft by remember(eligibleSource?.key) { mutableStateOf<PrototypeRecipe?>(null) }
    LaunchedEffect(sourceInput?.key) { review.activatePreparationSource(sourceInput) }
    AiPageOperations(review::enterPage)
    fun submit(id: String, replaceId: String? = null) {
        val pending = review.state.value.pending?.takeIf { it.previewId == id } ?: return
        if (shouldFail) {
            shouldFail = false
            review.handoffFailed(id, "Simulated handoff failure. Your draft and submission ID are kept; try again.")
            return
        }
        if (handoffReviewedRecipe(review, cooking, pending.previewId, replaceId)) onAccepted(id)
    }
    RecipeReviewScreen(state, review::instruction, review::reminder, review::condition, review::remove, review::add, {
        val accepted = review.state.value.acceptedId
        if (accepted != null) {
            if (cooking.state.value.previewId == accepted) onAccepted(accepted)
            else review.showNotice("The accepted demo has expired. Edit your draft and start a new one.")
        } else review.beginSubmission(sourceInput)?.let { pending ->
            if (onPreparationRequested != null) onPreparationRequested(pending) else submit(pending.previewId)
        }
    }, { id, activeId ->
        if (review.state.value.replacementForId == id && review.state.value.replacementOfId == activeId) submit(id, activeId)
    }, { review.cancelReplacement() },
        onOpenOrganization = eligibleSource?.let { { showOrganization = true } },
        startLabel = stringResource(if (onPreparationRequested == null) R.string.review_confirm_start
            else R.string.review_continue_preparation),
        savePersonal = onSavePersonal?.let { save -> { review.beginSubmission(sourceInput, forPersonal = true)?.let(save); Unit } })
    if (showOrganization && eligibleSource != null) RecipeOrganizationSheet(eligibleSource, review, { showOrganization = false }) {
        showOrganization = false
        if (!review.open(it)) requestedDraft = it
    }
    requestedDraft?.let { target -> ConfirmationDialog(stringResource(R.string.review_replace_draft_title),
        stringResource(R.string.review_replace_draft_message), stringResource(R.string.review_replace_draft),
        { review.open(target, discardConfirmed = true); requestedDraft = null }, { requestedDraft = null }) }
}

/** Both the original prototype and preparation page use the same guarded cooking handoff. */
fun handoffReviewedRecipe(review: RecipeReviewViewModel, cooking: CookingViewModel, id: String, replaceId: String? = null): Boolean {
    val snapshot = review.state.value.pending?.takeIf { it.previewId == id } ?: return false
    when (cooking.acceptPreview(snapshot, replaceId)) {
        PreviewAcceptance.ACCEPTED, PreviewAcceptance.ALREADY_ACCEPTED -> return review.accepted(id)
        PreviewAcceptance.REPLACE_REQUIRED -> cooking.state.value.previewId?.let { review.requestReplacement(id, it) }
        PreviewAcceptance.EXPIRED -> review.handoffFailed(id, "This submission has expired. Edit your draft and start again.")
        PreviewAcceptance.INVALID -> review.handoffFailed(id, "The recipe could not be accepted. Check the steps and reminder conditions.")
    }
    return false
}
