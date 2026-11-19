package com.group26.aicooking.ui.visual

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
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
        Text(stringResource(R.string.ui_visual_observation), style = MaterialTheme.typography.titleLarge)
        Text(state.phase.label, Modifier.testTag("visual-status"), color = MaterialTheme.colorScheme.primary)
        if (state.phase == VisualPhase.CLOSED) {
            Notice(stringResource(R.string.ui_optional_visual_sample_your_cooking_controls_work_wi))
            SecondaryAction(stringResource(R.string.ui_open_observation_demo), { onEvent(VisualEvent.Open) }, Modifier.testTag("visual-open"))
        } else {
            RecipeArtwork(recipe, Modifier.fillMaxWidth().height(140.dp))
            Text(stringResource(R.string.ui_illustration_only_not_a_camera_frame_no_recording_or), style = MaterialTheme.typography.bodyMedium)
            state.observation?.let { observation ->
                Text("${if (state.historical) "Historical sample" else "Sample"} #${observation.target.observationId} · ${observation.time}", Modifier.testTag("observation-identity"))
                Text(stringResource(R.string.ui_evidence_fixed_demonstration_no_live_visual_evidence))
                when (observation.kind) {
                    ObservationKind.NORMAL -> {
                        Text(stringResource(R.string.ui_observation_the_sample_shows_a_prepared_bowl_it_cann))
                        Text(stringResource(R.string.ui_check_temperature_internal_doneness_and_unseen_actio))
                        Text(stringResource(R.string.ui_suggestion_inspect_your_actual_food_and_use_the_step))
                    }
                    ObservationKind.INSUFFICIENT -> {
                        Text(stringResource(R.string.ui_not_enough_evidence_to_describe_the_action_no_cookin))
                        Text(stringResource(R.string.ui_try_a_clearer_angle_check_again_or_continue_using_th))
                    }
                    ObservationKind.FAILURE -> {
                        Text(stringResource(R.string.ui_the_sample_observation_failed_your_step_question_and))
                        Text(stringResource(R.string.ui_check_again_to_recover_the_sample_or_use_manual_cont))
                    }
                }
                SecondaryAction(stringResource(R.string.ui_correct_this_observation), { onEvent(VisualEvent.Correct) }, Modifier.testTag("visual-correct"))
            }
            when (state.phase) {
                VisualPhase.PAUSED -> SecondaryAction(stringResource(R.string.ui_resume_observation), { onEvent(VisualEvent.Resume) }, Modifier.testTag("visual-resume"))
                VisualPhase.DENIED -> Notice(stringResource(R.string.ui_this_is_a_denied_permission_sample_close_observation))
                VisualPhase.SAMPLING, VisualPhase.ANALYZING -> Notice(stringResource(R.string.ui_fixed_process_state_display_pause_then_resume_to_ret))
                else -> PrimaryAction(if (state.observation == null) "Check once" else "Check again", { onEvent(VisualEvent.Check) }, Modifier.testTag("visual-check"))
            }
            if (state.phase != VisualPhase.PAUSED) SecondaryAction(stringResource(R.string.ui_pause_observation), { onEvent(VisualEvent.Pause) }, Modifier.testTag("visual-pause"))
            SecondaryAction(stringResource(R.string.ui_close_observation), { onEvent(VisualEvent.Close) }, Modifier.testTag("visual-close"))
            state.feedback?.let { feedback ->
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(16.dp).testTag("visual-feedback"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.ui_feedback, if (state.historical || feedback.historicalAtSubmission) "Historical observation" else "Observation", feedback.target.observationId))
                        feedback.actualStepId?.let { id -> Text(stringResource(R.string.ui_reported_actual_step, recipe.steps.indexOfFirst { it.id == id } + 1)) }
                        if (feedback.note.isNotBlank()) Text(feedback.note)
                        Text(stringResource(R.string.ui_demo_feedback_recorded_the_current_step_has_not_chan))
                    }
                }
            }
            Text(stringResource(R.string.ui_only_the_latest_feedback_for_this_observation_is_kep), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (state.disclosure) ConfirmationDialog(stringResource(R.string.ui_open_a_visual_sample),
        stringResource(R.string.ui_this_prototype_uses_a_fixed_illustration_and_local_t),
        stringResource(R.string.ui_open_sample), { onEvent(VisualEvent.AcceptDisclosure) }, { onEvent(VisualEvent.CancelDisclosure) })
    state.correction?.let { draft ->
        AlertDialog(onDismissRequest = { onEvent(VisualEvent.CancelCorrection(draft.target)) },
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = androidx.compose.ui.window.DialogProperties(decorFitsSystemWindows = false),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()).testTag("correction-form"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ui_correct_observation, draft.target.observationId), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.ui_feedback_refers_to_the_observation_opened_here_it_do))
                    if (state.historical) Text(stringResource(R.string.ui_this_observation_is_historical_your_feedback_will_ke))
                    recipe.steps.forEachIndexed { index, step ->
                        FilterChip(selected = draft.actualStepId == step.id,
                            onClick = { onEvent(VisualEvent.SelectStep(draft.target, if (draft.actualStepId == step.id) null else step.id)) },
                            label = { Text(stringResource(R.string.ui_actual_step, index + 1, step.instruction)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("correction-step-${step.id}"))
                    }
                    OutlinedTextField(draft.note, { onEvent(VisualEvent.Note(draft.target, it)) }, Modifier.fillMaxWidth().testTag("correction-note"),
                        label = { Text(stringResource(R.string.ui_your_note)) }, minLines = 2, isError = draft.error != null,
                        supportingText = { Text(draft.error ?: "Select a step or enter a note.") })
                }
            }, confirmButton = { TextButton({ onEvent(VisualEvent.Submit(draft.target)) }, Modifier.testTag("correction-submit")) { Text(stringResource(R.string.ui_record_feedback)) } },
            dismissButton = { TextButton({ onEvent(VisualEvent.CancelCorrection(draft.target)) }) { Text(stringResource(R.string.personal_cancel)) } })
    }
}
