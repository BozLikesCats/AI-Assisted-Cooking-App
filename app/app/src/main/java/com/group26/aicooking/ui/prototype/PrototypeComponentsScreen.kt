package com.group26.aicooking.ui.prototype

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.group26.aicooking.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatePicker(labels: List<String>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEach { label -> FilterChip(selected == label, { onSelect(label) }, label = { Text(label) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("sample-state-$label")) }
    }
}

@Composable
fun PrototypeComponentsScreen(id: String) {
    var selected by rememberSaveable(id) { mutableStateOf(when (id) {
        "component-timers" -> "No reminder"
        "component-voice" -> "Idle"
        "component-permissions" -> "Not requested"
        else -> "Normal"
    }) }
    var transcript by rememberSaveable { mutableStateOf("Is the soup simmering?") }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    val labels = when (id) {
        "component-timers" -> listOf("No reminder", "Waiting", "Active", "Paused", "Resumed", "Cancelled", "Expired", "Recovery unavailable")
        "component-voice" -> listOf("Idle", "Listening", "Recognizing", "Transcript", "Waiting for answer", "Speaking", "Interrupted", "Failed", "Permission denied", "Service missing")
        "component-permissions" -> listOf("Not requested", "Allowed", "Denied", "Revoked", "Not applicable", "Unknown")
        else -> listOf("Normal", "Disabled", "Loading", "Empty", "Error", "Long text")
    }
    ScreenList("component-states") {
        item { DemoBanner() }
        item { PageHeading(stringResource(R.string.ui_component_checks_only), when (id) {
            "component-timers" -> "Timer displays"
            "component-voice" -> "Voice displays"
            "component-permissions" -> "Permission displays"
            else -> "Common states"
        }, stringResource(R.string.ui_these_controls_switch_fixed_examples_they_do_not_req)) }
        item { StatePicker(labels, selected) { selected = it; notice = null } }
        item { Text(stringResource(R.string.ui_sample_state, selected), Modifier.testTag("component-status"), style = MaterialTheme.typography.titleLarge) }
        when (id) {
            "component-timers" -> item {
                if (selected == "No reminder") Notice(stringResource(R.string.ui_no_reminder_is_set_no_start_timer_action_is_offered))
                else if (selected == "Recovery unavailable") ErrorState(stringResource(R.string.ui_timer_cannot_be_recovered), stringResource(R.string.ui_no_saved_timer_was_found_return_to_the_recipe_and_ch), "Return to waiting sample") { selected = "Waiting" }
                else TimerStatusCard(180, selected) {
                    when (selected) {
                        "Waiting", "Cancelled" -> SecondaryAction(stringResource(R.string.ui_preview_condition_confirmed), { selected = "Active" })
                        "Active", "Resumed" -> {
                            SecondaryAction(stringResource(R.string.ui_preview_pause), { selected = "Paused" })
                            SecondaryAction(stringResource(R.string.ui_preview_cancel), { selected = "Cancelled" })
                            SecondaryAction(stringResource(R.string.ui_preview_expiry), { selected = "Expired" })
                        }
                        "Paused" -> {
                            SecondaryAction(stringResource(R.string.ui_preview_resume), { selected = "Resumed" })
                            SecondaryAction(stringResource(R.string.ui_preview_cancel), { selected = "Cancelled" })
                        }
                        "Expired" -> Text(stringResource(R.string.ui_check_the_food_and_confirm_the_step_separately_a_rem))
                    }
                }
            }
            "component-voice" -> item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (selected) {
                        "Idle" -> SecondaryAction(stringResource(R.string.ui_preview_listening), { selected = "Listening" })
                        "Listening" -> { Notice(stringResource(R.string.ui_sample_microphone_listening_state)); SecondaryAction(stringResource(R.string.ui_preview_recognition), { selected = "Recognizing" }) }
                        "Recognizing" -> { Notice(stringResource(R.string.ui_sample_recognition_state)); SecondaryAction(stringResource(R.string.ui_show_sample_transcript), { selected = "Transcript" }) }
                        "Transcript" -> {
                            OutlinedTextField(transcript, { transcript = it }, Modifier.fillMaxWidth().testTag("sample-transcript"), label = { Text(stringResource(R.string.ui_correct_the_sample_transcript)) })
                            PrimaryAction(stringResource(R.string.ui_preview_confirmed_transcript), { selected = "Waiting for answer" }, enabled = transcript.isNotBlank())
                        }
                        "Waiting for answer" -> { Notice(stringResource(R.string.ui_waiting_display_only_no_ai_call)); SecondaryAction(stringResource(R.string.ui_show_sample_spoken_answer), { selected = "Speaking" }) }
                        "Speaking" -> { Notice(stringResource(R.string.ui_text_fallback_check_the_current_step_no_audio_is_pla)); SecondaryAction(stringResource(R.string.ui_preview_interrupt), { selected = "Interrupted" }) }
                        "Interrupted" -> { Notice(stringResource(R.string.ui_speech_display_interrupted_step_and_timer_remain_unc)); SecondaryAction(stringResource(R.string.ui_return_to_text_input), { selected = "Transcript" }) }
                        "Failed", "Permission denied", "Service missing" -> {
                            Notice(stringResource(R.string.ui_voice_is_unavailable_in_this_sample_use_editable_tex))
                            SecondaryAction(stringResource(R.string.ui_use_text_sample), { selected = "Transcript" })
                            SecondaryAction(stringResource(R.string.ui_preview_voice_recovery), { selected = "Idle" })
                        }
                    }
                }
            }
            "component-permissions" -> {
                listOf(
                    "Camera" to "Used for foreground observations. When unavailable, keep manual step controls; a future Settings return can retry after permission changes.",
                    "Microphone" to "Used only for user-triggered speech input. Editable text and buttons remain available.",
                    "Notifications" to "Controls reminder notifications. Allowing notifications does not authorize exact alarms or guarantee punctual background delivery.",
                    "Exact alarms" to "Separate authorization for precise background scheduling. Without access, punctual background reminders cannot be promised. Future Settings/recheck wording requires the timer owner's review.",
                ).forEach { (title, explanation) -> item {
                    Surface(shape = MaterialTheme.shapes.large) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("$title · $selected", style = MaterialTheme.typography.titleMedium)
                            Text(explanation)
                            Text(stringResource(R.string.ui_fixed_display_not_your_device_s_actual_status), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                } }
                item { SecondaryAction(stringResource(R.string.ui_preview_allowed_status), { selected = "Allowed" }) }
            }
            else -> item {
                when (selected) {
                    "Normal" -> PrimaryAction(stringResource(R.string.ui_sample_action), { notice = "Sample action received. Main-flow state is unchanged." })
                    "Disabled" -> PrimaryAction(stringResource(R.string.ui_unavailable_action), {}, enabled = false)
                    "Loading" -> Column { LoadingState(stringResource(R.string.ui_loading_sample)); SecondaryAction(stringResource(R.string.ui_show_sample_result), { selected = "Normal" }) }
                    "Empty" -> Column { EmptyState(stringResource(R.string.ui_no_matching_sample), stringResource(R.string.ui_adjust_the_input_or_return_to_an_available_sample)); SecondaryAction(stringResource(R.string.ui_choose_an_available_sample), { selected = "Normal" }) }
                    "Error" -> ErrorState(onRetry = { selected = "Normal" })
                    "Long text" -> Notice("A long explanation should wrap and remain scrollable. ".repeat(10) + "Use the recovery action when ready.")
                }
            }
        }
        notice?.let { item { Notice(it) } }
    }
}
