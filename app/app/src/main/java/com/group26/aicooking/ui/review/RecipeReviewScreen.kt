package com.group26.aicooking.ui.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
    preparationControls: @Composable () -> Unit = {},
    startLabel: String = "Confirm & start",
    savePersonal: (() -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val sourceId = state.source?.let { "${it.sourceKey}|${it.version}|${it.preparationId}" }
    var showTools by rememberSaveable(sourceId) { mutableStateOf(false) }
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
                        Text("CHECK BEFORE YOU BEGIN", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                        Text(state.source?.recipe?.title ?: "Review recipe", Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.SansSerif))
                        val timers = state.steps.count { (it.reminderInput.trim().toIntOrNull() ?: 0) > 0 }
                        Text("${state.steps.size} steps · $timers ${if (timers == 1) "timer" else "timers"}",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text("Check the steps below. Tap Edit to make a change.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        state.source?.preparationNotice?.let { Notice(it) }
                        state.notice?.let { Text(it, Modifier.testTag("review-notice"), color = MaterialTheme.colorScheme.error) }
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
                        onRemove = { focusManager.clearFocus(); onRemove(draft.stepId) })
                } }
                item { SecondaryAction("Add step", onAdd, Modifier.testTag("add-step")) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewDisclosure("Preparation tools", showTools, "review-tools-toggle") { showTools = !showTools }
                        if (showTools) preparationControls()
                    }
                }
            }
        }
        ActionFooter {
            Box(contentAlignment = Alignment.Center) {
                Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (state.errors.isNotEmpty()) "Check the highlighted fields before starting."
                        else "Session only · Timers start separately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.errors.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    PrimaryAction(if (state.acceptedId == null) startLabel else "Continue cooking",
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
        "Replace the current cooking session?", "Starting this edited recipe resets your current progress. Cancel keeps your draft and cooking session.",
        "Replace & start", { onConfirmReplacement(pendingId, activeId) }, onCancelReplacement)
}

@Composable
private fun ReviewDisclosure(label: String, expanded: Boolean, tag: String, onClick: () -> Unit) {
    TextButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)
        .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
    }
}

@Composable
internal fun ReviewStepCard(draft: StepDraft, index: Int, errors: StepErrors, expanded: Boolean,
    focusRequested: Boolean, validationAttempt: Int, onFocused: () -> Unit, onToggle: () -> Unit,
    onInstruction: (String) -> Unit, onReminder: (String) -> Unit, onCondition: (String) -> Unit, onRemove: () -> Unit,
    showOrigin: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val seconds = draft.reminderInput.trim().toIntOrNull()?.takeIf { it > 0 }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surface,
        border = BorderStroke(1.dp, if (errors != StepErrors()) colors.error else colors.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = CircleShape, color = colors.primaryContainer) {
                    Box(Modifier.defaultMinSize(32.dp, 32.dp).padding(6.dp), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer)
                    }
                }
                Text("Step ${index + 1}", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                TextButton(onToggle, Modifier.testTag("edit-${draft.stepId}")
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }) { Text(if (expanded) "Done" else "Edit") }
            }
            if (expanded) {
                if (showOrigin && draft.original == null) Text("User added · no original sentence", style = MaterialTheme.typography.bodySmall)
                val focus = remember { FocusRequester() }
                val fieldToFocus = when { errors.instruction != null -> "instruction"; errors.reminder != null -> "reminder"; else -> "condition" }
                LaunchedEffect(focusRequested, validationAttempt) {
                    if (focusRequested) { focus.requestFocus(); onFocused() }
                }
                fun fieldModifier(field: String) = Modifier.fillMaxWidth().testTag("$field-${draft.stepId}")
                    .then(if (fieldToFocus == field) Modifier.focusRequester(focus) else Modifier)
                OutlinedTextField(draft.instruction, onInstruction, fieldModifier("instruction"),
                    label = { Text("Instruction") }, minLines = 2, maxLines = 6, isError = errors.instruction != null,
                    supportingText = errors.instruction?.let { { Text(it) } })
                draft.original?.durationRange?.let {
                    Notice("Original range: $it. Choose a reminder separately; it does not mean cooking is complete.")
                }
                draft.original?.durationHint?.let { Notice(it) }
                OutlinedTextField(draft.reminderInput, onReminder, fieldModifier("reminder"),
                    label = { Text("Timer (seconds)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = errors.reminder != null,
                    supportingText = { Text(errors.reminder ?: "Optional · 300 seconds = 5 min. Leave blank for no timer.") })
                if (draft.reminderInput.isNotBlank()) {
                    OutlinedTextField(draft.condition, onCondition, fieldModifier("condition"),
                        label = { Text("Start when") }, minLines = 2, maxLines = 4, isError = errors.condition != null,
                        supportingText = { Text(errors.condition ?: "You will confirm this condition before starting the timer.") })
                }
            } else Text(draft.instruction.ifBlank { "Add an instruction to this step." },
                Modifier.testTag("step-summary-${draft.stepId}"), style = MaterialTheme.typography.bodyLarge)
            Text(when {
                seconds != null -> {
                    val label = when {
                        draft.reminderOrigin == ValueOrigin.USER_SET -> "Your timer"
                        draft.original?.reminderEvidence == Evidence.ESTIMATED -> "Estimated timer"
                        else -> "Timer"
                    }
                    "$label · ${seconds / 60} min ${seconds % 60} sec"
                }
                draft.reminderInput.isNotBlank() -> "Timer needs checking"
                else -> "No timer"
            }, style = MaterialTheme.typography.labelLarge, color = colors.primary)
            if (!expanded && seconds != null) Text("Start when: ${draft.condition.ifBlank { "Add a starting condition." }}",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            if (expanded) {
                TextButton(onRemove, Modifier.testTag("delete-${draft.stepId}"),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) { Text("Delete step ${index + 1}") }
            }
        }
    }
}

@Composable
internal fun OrganizedRecipeDraftDialog(candidate: PrototypeRecipe, onDismiss: () -> Unit, onUse: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Organized recipe draft") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("organized-recipe-preview"),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                candidate.recipe.steps.forEachIndexed { index, step ->
                    val original = candidate.originals.getValue(step.id)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${index + 1}. ${step.instruction}", style = MaterialTheme.typography.titleSmall)
                        original.originalQuote?.let { Text("From the original: “$it”") }
                        val timing = step.timerSeconds?.let { "$it seconds · ${step.startCondition}" } ?: original.durationHint
                        timing?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                candidate.preparationNotice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onUse, Modifier.testTag("use-organized-recipe")) { Text("Use organized draft") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** Main and isolated hosts share the exact same submit/replace behavior. */
@Composable
fun ReviewFlow(review: RecipeReviewViewModel, cooking: CookingViewModel, onAccepted: (String) -> Unit,
    failFirstHandoff: Boolean = false, sourceInput: RecipeSourceInput? = null,
    onPreparationRequested: ((ReviewedRecipePreview) -> Unit)? = null,
    onSavePersonal: ((ReviewedRecipePreview) -> Unit)? = null) {
    val state by review.state.collectAsStateWithLifecycle()
    var shouldFail by rememberSaveable { mutableStateOf(failFirstHandoff) }
    val aiState by review.aiState.collectAsStateWithLifecycle()
    val candidate = state.preparedCandidate?.takeIf {
        sourceInput != null && it.sourceKey == sourceInput.key && it.version == sourceInput.version
    }
    var previewDraft by remember(candidate) { mutableStateOf(false) }
    var requestedDraft by remember(candidate) { mutableStateOf<PrototypeRecipe?>(null) }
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
    }, { review.cancelReplacement() }, preparationControls = {
        if (sourceInput != null && review.canPrepare(sourceInput)) {
            SecondaryAction("Organize steps with AI", { review.prepare(sourceInput) },
                Modifier.testTag("review-organize-steps"), enabled = !aiState.running)
            AiRequestPanel(aiState, review::cancelAi, review::retryAi)
            if (candidate != null) SecondaryAction("Review organized draft", { previewDraft = true },
                Modifier.testTag("review-organized-draft"))
        }
    }, startLabel = if (onPreparationRequested == null) "Confirm & start" else "Continue to preparation",
        savePersonal = onSavePersonal?.let { save -> { review.beginSubmission(sourceInput, forPersonal = true)?.let(save); Unit } })
    if (previewDraft && candidate != null) OrganizedRecipeDraftDialog(candidate, { previewDraft = false }) {
        previewDraft = false
        if (!review.open(candidate)) requestedDraft = candidate
    }
    requestedDraft?.let { target -> ConfirmationDialog("Replace the editable draft?",
        "The organized candidate replaces your draft. Your accepted cooking snapshot is kept.", "Replace draft",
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
