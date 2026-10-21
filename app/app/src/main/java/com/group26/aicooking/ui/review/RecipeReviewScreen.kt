package com.group26.aicooking.ui.review

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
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
) {
    val listState = rememberLazyListState()
    var showOriginal by rememberSaveable(state.source?.recipe?.id, state.source?.version) { mutableStateOf(false) }
    var focusStep by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.validationAttempt) {
        if (state.validationAttempt > 0) {
            val index = state.steps.indexOfFirst { it.stepId in state.errors }
            if (index >= 0) {
                listState.scrollToItem(index + 1)
                focusStep = state.steps[index].stepId
            } else listState.scrollToItem(0)
        }
    }
    ScreenList("review-screen", listState) {
        item(key = "review-header") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DemoBanner(state.source?.preparationLabel ?: "Local original / fixed sample")
                PageHeading("Check before you begin", "Review & start", state.source?.recipe?.title)
                Text(state.source?.source.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                Text("Source version: ${state.source?.version.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
                Notice("This saves an in-memory demo only. Accepting this recipe does not confirm any physical timer condition.")
                state.source?.preparationNotice?.let { Notice(it) }
                SecondaryAction(if (showOriginal) "Hide original text" else "Read original text", { showOriginal = !showOriginal })
                if (showOriginal) Text(state.source?.rawText.orEmpty(), Modifier.testTag("review-original"))
                preparationControls()
                state.notice?.let { Text(it, Modifier.testTag("review-notice"), color = MaterialTheme.colorScheme.error) }
            }
        }
        state.steps.forEachIndexed { index, draft -> item(key = draft.stepId) {
            val errors = state.errors[draft.stepId] ?: StepErrors()
            val focus = remember { FocusRequester() }
            val fieldToFocus = when { errors.instruction != null -> "instruction"; errors.reminder != null -> "reminder"; else -> "condition" }
            LaunchedEffect(focusStep, state.validationAttempt) {
                if (focusStep == draft.stepId) { focus.requestFocus(); focusStep = null }
            }
            fun fieldModifier(field: String) = Modifier.fillMaxWidth().testTag("$field-${draft.stepId}")
                .then(if (fieldToFocus == field) Modifier.focusRequester(focus) else Modifier)
            Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Step ${index + 1}", style = MaterialTheme.typography.titleLarge)
                    Text(draft.original?.sourceLocation ?: "User added · no original sentence", Modifier.testTag("source-${draft.stepId}"))
                    draft.original?.let {
                        Text("Source quotation: ${it.originalQuote ?: it.step.instruction}", style = MaterialTheme.typography.bodyMedium)
                        Text("Initial instruction: ${it.step.instruction}", style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedTextField(draft.instruction, { onInstruction(draft.stepId, it) }, fieldModifier("instruction"),
                        label = { Text("Instruction") }, minLines = 2, isError = errors.instruction != null,
                        supportingText = { Text(errors.instruction ?: "${draft.instructionOrigin.label}; original: ${draft.original?.instructionEvidence?.label ?: "none"}") })
                    draft.original?.durationRange?.let {
                        Notice("Original range: $it. Choose a reminder separately; it does not mean cooking is complete.")
                    }
                    OutlinedTextField(draft.reminderInput, { onReminder(draft.stepId, it) }, fieldModifier("reminder"),
                        label = { Text("Reminder (s)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = errors.reminder != null,
                        supportingText = { Text(errors.reminder ?: "${draft.reminderOrigin.label}; original: ${draft.original?.step?.timerSeconds?.let { "$it seconds" } ?: "not set"} (${draft.original?.reminderEvidence?.label ?: "none"}). Clear for no timer.") })
                    draft.reminderInput.trim().toIntOrNull()?.takeIf { it > 0 }?.let {
                        Text("Reminder at ${it / 60} min ${it % 60} sec · check the step, not automatic completion.")
                    }
                    if (draft.reminderInput.isNotBlank()) {
                        OutlinedTextField(draft.condition, { onCondition(draft.stepId, it) }, fieldModifier("condition"),
                            label = { Text("Start when") }, minLines = 2, isError = errors.condition != null,
                            supportingText = { Text(errors.condition ?: "${draft.conditionOrigin.label}; original: ${draft.original?.conditionEvidence?.label ?: "none"}") })
                    } else Text("No reminder. A starting condition is not required; any condition draft is kept.")
                    SecondaryAction("Delete step ${index + 1}", { onRemove(draft.stepId) }, Modifier.testTag("delete-${draft.stepId}"))
                }
            }
        } }
        item { SecondaryAction("Add step", onAdd, Modifier.testTag("add-step")) }
        item { PrimaryAction(if (state.acceptedId == null) "Confirm & start demo" else "Return to accepted demo", onStart,
            Modifier.testTag("confirm-review"), minHeight = 56.dp) }
    }
    val pendingId = state.replacementForId
    val activeId = state.replacementOfId
    if (pendingId != null && activeId != null) ConfirmationDialog(
        "Replace the current demo?", "Starting this edited recipe resets the current walkthrough. Cancel keeps your draft and the existing demo.",
        "Replace & start", { onConfirmReplacement(pendingId, activeId) }, onCancelReplacement)
}

/** Main and isolated hosts share the exact same submit/replace behavior. */
@Composable
fun ReviewFlow(review: RecipeReviewViewModel, cooking: CookingViewModel, onAccepted: (String) -> Unit,
    failFirstHandoff: Boolean = false, sourceInput: RecipeSourceInput? = null) {
    val state by review.state.collectAsStateWithLifecycle()
    var shouldFail by rememberSaveable { mutableStateOf(failFirstHandoff) }
    val aiState by review.aiState.collectAsStateWithLifecycle()
    var requestedDraft by remember { mutableStateOf<PrototypeRecipe?>(null) }
    AiPageOperations(review::enterPage)
    fun submit(id: String, replaceId: String? = null) {
        val pending = review.state.value.pending?.takeIf { it.previewId == id } ?: return
        if (shouldFail) {
            shouldFail = false
            review.handoffFailed(id, "Simulated handoff failure. Your draft and submission ID are kept; try again.")
            return
        }
        when (cooking.acceptPreview(pending, replaceId)) {
            PreviewAcceptance.ACCEPTED, PreviewAcceptance.ALREADY_ACCEPTED -> if (review.accepted(id)) onAccepted(id)
            PreviewAcceptance.REPLACE_REQUIRED -> cooking.state.value.previewId?.let { review.requestReplacement(id, it) }
            PreviewAcceptance.EXPIRED -> review.handoffFailed(id, "This submission has expired. Edit your draft and start again.")
            PreviewAcceptance.INVALID -> review.handoffFailed(id, "The sample could not be accepted. Check the steps and reminder conditions.")
        }
    }
    RecipeReviewScreen(state, review::instruction, review::reminder, review::condition, review::remove, review::add, {
        val accepted = review.state.value.acceptedId
        if (accepted != null) {
            if (cooking.state.value.previewId == accepted) onAccepted(accepted)
            else review.showNotice("The accepted demo has expired. Edit your draft and start a new one.")
        } else review.beginSubmission()?.let { submit(it.previewId) }
    }, { id, activeId ->
        if (review.state.value.replacementForId == id && review.state.value.replacementOfId == activeId) submit(id, activeId)
    }, review::cancelReplacement, preparationControls = {
        if (sourceInput != null) {
            SecondaryAction("Organize steps with AI", { review.prepare(sourceInput) }, enabled = !aiState.running)
            AiRequestPanel(aiState, review::cancelAi, review::retryAi)
            state.preparedCandidate?.takeIf { it.sourceKey == sourceInput.key }?.let { candidate ->
                SecondaryAction("Use organized draft", { if (!review.open(candidate)) requestedDraft = candidate })
            }
        }
    })
    requestedDraft?.let { target -> ConfirmationDialog("Replace the editable draft?",
        "The organized candidate replaces your draft. Your accepted cooking snapshot is kept.", "Replace draft",
        { review.open(target, discardConfirmed = true); requestedDraft = null }, { requestedDraft = null }) }
}
