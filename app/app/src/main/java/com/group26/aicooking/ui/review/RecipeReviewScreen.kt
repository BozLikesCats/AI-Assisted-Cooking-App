package com.group26.aicooking.ui.review

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.prototype.*
import com.group26.aicooking.ui.cooking.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.ui.recipe.RecipeSourceInput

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
            ScreenList("review-screen", listState, bottomPadding = if (onOpenOrganization != null) 88.dp else 20.dp) {
                item(key = "review-header") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.review_header), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                        Text(state.source?.recipe?.let { recipeTitle(it) } ?: stringResource(R.string.nav_recipe_check),
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.SansSerif))
                        val timers = state.steps.count { (it.reminderInput.trim().toIntOrNull() ?: 0) > 0 }
                        Text(stringResource(R.string.ui_steps, state.steps.size, timers, if (chineseUi()) "项计时" else if (timers == 1) "timer" else "timers"),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.review_check_steps_hint),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        state.source?.let { ReviewPreparationNotice(it) }
                        state.notice?.let { Text(appLabel(it), Modifier.testTag("review-notice"), color = MaterialTheme.colorScheme.error) }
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
                item { SecondaryAction(stringResource(R.string.personal_add_step), onAdd, Modifier.testTag("add-step")) }
            }
            if (onOpenOrganization != null) AiAssistantButton(stringResource(R.string.ui_open_ai_recipe_organization), {
                focusManager.clearFocus()
                onOpenOrganization()
            }, Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("review-organize-ai-open"))
        }
        ActionFooter {
            Box(contentAlignment = Alignment.Center) {
                Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(if (state.errors.isNotEmpty()) R.string.language_review_footer_error
                        else R.string.language_review_footer_ready),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.errors.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    PrimaryAction(if (state.acceptedId == null) startLabel else stringResource(R.string.browse_continue_cooking),
                        { focusManager.clearFocus(); onStart() }, Modifier.testTag("confirm-review"), minHeight = 56.dp)
                    savePersonal?.let { save -> TextButton(save, Modifier.testTag("review-save-personal")) {
                        Text(androidx.compose.ui.res.stringResource(com.group26.aicooking.R.string.personal_save_review))
                    } }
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
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surface,
        border = BorderStroke(1.dp, if (errors != StepErrors()) colors.error else colors.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = CircleShape, color = colors.primaryContainer) {
                    Box(Modifier.defaultMinSize(32.dp, 32.dp).padding(6.dp), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer)
                    }
                }
                Text(stringResource(R.string.ui_step_2, index + 1), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
                TextButton(onToggle, Modifier.testTag("edit-${draft.stepId}")
                    .semantics { stateDescription = expansion }) { Text(stringResource(if (expanded) R.string.action_done else R.string.action_edit)) }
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
                OutlinedTextField(instruction, onInstruction, fieldModifier("instruction"),
                    label = { Text(stringResource(R.string.review_instruction_label)) }, minLines = 2, maxLines = 6, isError = errors.instruction != null,
                    supportingText = errors.instruction?.let { { Text(appLabel(it)) } })
                draft.original?.durationRange?.let {
                    Notice(stringResource(R.string.review_original_range, it))
                }
                draft.original?.let { originalSource ->
                    (if (chineseUi()) originalSource.durationHintZh ?: originalSource.durationHint else originalSource.durationHint)
                        ?.let { Notice(it) }
                }
                OutlinedTextField(draft.reminderInput, onReminder, fieldModifier("reminder"),
                    label = { Text(stringResource(R.string.review_timer_seconds_label)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = errors.reminder != null,
                    supportingText = { Text(errors.reminder?.let { appLabel(it) } ?: stringResource(R.string.review_timer_help)) })
                if (draft.reminderInput.isNotBlank()) {
                    OutlinedTextField(condition, onCondition, fieldModifier("condition"),
                        label = { Text(stringResource(R.string.review_start_when_label)) }, minLines = 2, maxLines = 4, isError = errors.condition != null,
                        supportingText = { Text(errors.condition?.let { appLabel(it) } ?: stringResource(R.string.review_start_condition_help)) })
                }
            } else Text(instruction.ifBlank { appLabel("Add an instruction to this step.") },
                Modifier.testTag("step-summary-${draft.stepId}"), style = MaterialTheme.typography.bodyLarge)
            Text(when {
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
            }, style = MaterialTheme.typography.labelLarge, color = colors.primary)
            if (!expanded && seconds != null) Text(stringResource(R.string.review_start_when, condition.ifBlank { appLabel("Add a starting condition.") }),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            if (expanded) {
                TextButton(onRemove, Modifier.testTag("delete-${draft.stepId}"),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) { Text(stringResource(R.string.ui_delete_step, index + 1)) }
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
    val state by review.state.collectAsStateWithLifecycle()
    val aiState by review.aiState.collectAsStateWithLifecycle()
    val candidate = state.preparedCandidate?.takeIf { it.sourceKey == input.key && it.version == input.version }
    val dismiss = {
        review.dismissPreparation(input.key)
        onDismiss()
    }
    ModalBottomSheet(onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("recipe-organize-sheet"), containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ui_organize_recipe_steps), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                IconButton(dismiss, Modifier.size(48.dp).testTag("recipe-organize-close")) {
                    Icon(Icons.Default.Close, stringResource(R.string.ui_close_recipe_organization))
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("organized-recipe-preview"),
                contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "organization-controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(recipeTitle(input.recipe), style = MaterialTheme.typography.titleMedium)
                        if (candidate == null) Text(stringResource(R.string.ui_create_a_step_by_step_draft_from_the_original_recipe))
                        if (aiState.running || aiState.error != null) AiRequestPanel(aiState, review::cancelAi, review::retryAi)
                        if (!aiState.running && !aiState.canRetry) SecondaryAction(
                            if (candidate == null) "Organize steps with AI" else "Organize again",
                            { review.prepare(input) }, Modifier.testTag("organize-recipe-steps"))
                    }
                }
                if (candidate != null) {
                    item(key = "organization-result-title") {
                        Text(stringResource(if (aiState.running || aiState.error != null) R.string.ui_previous_organized_draft else R.string.ui_organized_draft),
                            Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    }
                    itemsIndexed(candidate.recipe.steps, key = { _, step -> step.id }) { index, step ->
                        val original = candidate.originals.getValue(step.id)
                        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("${index + 1}. ${stepInstruction(step, candidate.recipe.id)}", style = MaterialTheme.typography.titleSmall)
                                original.originalQuote?.let { Text(stringResource(R.string.ui_from_the_original, it)) }
                                val timing = step.timerSeconds?.let { stringResource(R.string.language_step_timing, it, stepCondition(step).orEmpty()) }
                                    ?: (if (chineseUi()) original.durationHintZh ?: original.durationHint else original.durationHint)
                                timing?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                    item(key = "organization-review-note") { ReviewPreparationNotice(candidate) }
                }
            }
            if (candidate != null) {
                Surface(Modifier.fillMaxWidth(), shadowElevation = 6.dp) {
                    Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        PrimaryAction(stringResource(R.string.review_use_organized_draft), {
                            if (!review.aiState.value.running && review.state.value.preparedCandidate === candidate) onUse(candidate)
                        }, Modifier.testTag("use-organized-recipe"), enabled = !aiState.running)
                    }
                }
            }
        }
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
