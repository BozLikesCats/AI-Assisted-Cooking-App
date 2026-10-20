package com.group26.aicooking.ui.visual

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.components.*

@Composable
fun ObservationPanel(state: VisualPreviewState, recipe: Recipe, onEvent: (VisualEvent) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("observation-panel"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Visual observation", style = MaterialTheme.typography.titleLarge)
        Text(state.phase.label, Modifier.testTag("visual-status"), color = MaterialTheme.colorScheme.primary)
        if (state.phase == VisualPhase.CLOSED) {
            Notice("Optional visual sample. Your cooking controls work with observation off.")
            SecondaryAction("Open observation demo", { onEvent(VisualEvent.Open) }, Modifier.testTag("visual-open"))
        } else {
            RecipeArtwork(recipe, Modifier.fillMaxWidth().height(140.dp))
            Text("Illustration only · not a camera frame. No recording or upload.", style = MaterialTheme.typography.bodyMedium)
            state.observation?.let { observation ->
                Text("${if (state.historical) "Historical sample" else "Sample"} #${observation.target.observationId} · ${observation.time}", Modifier.testTag("observation-identity"))
                Text("Evidence: fixed demonstration; no live visual evidence.")
                when (observation.kind) {
                    ObservationKind.NORMAL -> {
                        Text("Observation: the sample shows a prepared bowl. It cannot confirm the current cooking action.")
                        Text("Check: temperature, internal doneness and unseen actions are unknown.")
                        Text("Suggestion: inspect your actual food and use the step controls when ready.")
                    }
                    ObservationKind.INSUFFICIENT -> {
                        Text("Not enough evidence to describe the action. No cooking condition has been confirmed.")
                        Text("Try a clearer angle, check again, or continue using the manual step controls.")
                    }
                    ObservationKind.FAILURE -> {
                        Text("The sample observation failed. Your step, question and reminder are unchanged.")
                        Text("Check again to recover the sample, or use manual controls.")
                    }
                }
                SecondaryAction("Correct this observation", { onEvent(VisualEvent.Correct) }, Modifier.testTag("visual-correct"))
            }
            when (state.phase) {
                VisualPhase.PAUSED -> SecondaryAction("Resume observation", { onEvent(VisualEvent.Resume) }, Modifier.testTag("visual-resume"))
                VisualPhase.DENIED -> Notice("This is a denied-permission sample. Close observation and continue manually; no actual permission is requested here.")
                VisualPhase.SAMPLING, VisualPhase.ANALYZING -> Notice("Fixed process-state display. Pause, then resume to return to a checkable state. No request is running.")
                else -> PrimaryAction(if (state.observation == null) "Check once" else "Check again", { onEvent(VisualEvent.Check) }, Modifier.testTag("visual-check"))
            }
            if (state.phase != VisualPhase.PAUSED) SecondaryAction("Pause observation", { onEvent(VisualEvent.Pause) }, Modifier.testTag("visual-pause"))
            SecondaryAction("Close observation", { onEvent(VisualEvent.Close) }, Modifier.testTag("visual-close"))
            state.feedback?.let { feedback ->
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(16.dp).testTag("visual-feedback"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${if (state.historical || feedback.historicalAtSubmission) "Historical observation" else "Observation"} #${feedback.target.observationId} feedback")
                        feedback.actualStepId?.let { id -> Text("Reported actual step: ${recipe.steps.indexOfFirst { it.id == id } + 1}") }
                        if (feedback.note.isNotBlank()) Text(feedback.note)
                        Text("Demo feedback recorded. The current step has not changed. Use the main controls to confirm any step action.")
                    }
                }
            }
            Text("Only the latest feedback for this observation is kept in memory. Checking again, closing, changing steps or ending the demo clears it.", style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (state.disclosure) ConfirmationDialog("Open a visual sample?",
        "This prototype uses a fixed illustration and local text. It does not activate the camera or microphone and does not upload anything. Real visual observations will require a separate explanation and permission.",
        "Open sample", { onEvent(VisualEvent.AcceptDisclosure) }, { onEvent(VisualEvent.CancelDisclosure) })
    state.correction?.let { draft ->
        AlertDialog(onDismissRequest = { onEvent(VisualEvent.CancelCorrection(draft.target)) },
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = androidx.compose.ui.window.DialogProperties(decorFitsSystemWindows = false),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()).testTag("correction-form"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Correct observation #${draft.target.observationId}", style = MaterialTheme.typography.headlineSmall)
                    Text("Feedback refers to the observation opened here. It does not move your cooking step.")
                    if (state.historical) Text("This observation is historical; your feedback will keep its original identity.")
                    recipe.steps.forEachIndexed { index, step ->
                        FilterChip(selected = draft.actualStepId == step.id,
                            onClick = { onEvent(VisualEvent.SelectStep(draft.target, if (draft.actualStepId == step.id) null else step.id)) },
                            label = { Text("Actual step ${index + 1}: ${step.instruction}") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("correction-step-${step.id}"))
                    }
                    OutlinedTextField(draft.note, { onEvent(VisualEvent.Note(draft.target, it)) }, Modifier.fillMaxWidth().testTag("correction-note"),
                        label = { Text("Your note") }, minLines = 2, isError = draft.error != null,
                        supportingText = { Text(draft.error ?: "Select a step or enter a note.") })
                }
            }, confirmButton = { TextButton({ onEvent(VisualEvent.Submit(draft.target)) }, Modifier.testTag("correction-submit")) { Text("Record feedback") } },
            dismissButton = { TextButton({ onEvent(VisualEvent.CancelCorrection(draft.target)) }) { Text("Cancel") } })
    }
}
