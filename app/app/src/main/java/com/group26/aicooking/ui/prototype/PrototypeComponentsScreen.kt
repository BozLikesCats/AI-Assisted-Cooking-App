package com.group26.aicooking.ui.prototype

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
        item { PageHeading("Component checks only", when (id) {
            "component-timers" -> "Timer displays"
            "component-voice" -> "Voice displays"
            "component-permissions" -> "Permission displays"
            else -> "Common states"
        }, "These controls switch fixed examples. They do not request permissions, run timers or access speech services.") }
        item { StatePicker(labels, selected) { selected = it; notice = null } }
        item { Text("Sample state: $selected", Modifier.testTag("component-status"), style = MaterialTheme.typography.titleLarge) }
        when (id) {
            "component-timers" -> item {
                if (selected == "No reminder") Notice("No reminder is set. No start-timer action is offered.")
                else if (selected == "Recovery unavailable") ErrorState("Timer cannot be recovered", "No saved timer was found. Return to the recipe and check the step; do not assume a timer is running.", "Return to waiting sample") { selected = "Waiting" }
                else TimerStatusCard(180, selected) {
                    when (selected) {
                        "Waiting", "Cancelled" -> SecondaryAction("Preview condition confirmed", { selected = "Active" })
                        "Active", "Resumed" -> {
                            SecondaryAction("Preview pause", { selected = "Paused" })
                            SecondaryAction("Preview cancel", { selected = "Cancelled" })
                            SecondaryAction("Preview expiry", { selected = "Expired" })
                        }
                        "Paused" -> {
                            SecondaryAction("Preview resume", { selected = "Resumed" })
                            SecondaryAction("Preview cancel", { selected = "Cancelled" })
                        }
                        "Expired" -> Text("Check the food and confirm the step separately. A reminder does not prove cooking is complete.")
                    }
                }
            }
            "component-voice" -> item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (selected) {
                        "Idle" -> SecondaryAction("Preview listening", { selected = "Listening" })
                        "Listening" -> { Notice("Sample microphone listening state."); SecondaryAction("Preview recognition", { selected = "Recognizing" }) }
                        "Recognizing" -> { Notice("Sample recognition state."); SecondaryAction("Show sample transcript", { selected = "Transcript" }) }
                        "Transcript" -> {
                            OutlinedTextField(transcript, { transcript = it }, Modifier.fillMaxWidth().testTag("sample-transcript"), label = { Text("Correct the sample transcript") })
                            PrimaryAction("Preview confirmed transcript", { selected = "Waiting for answer" }, enabled = transcript.isNotBlank())
                        }
                        "Waiting for answer" -> { Notice("Waiting display only; no AI call."); SecondaryAction("Show sample spoken answer", { selected = "Speaking" }) }
                        "Speaking" -> { Notice("Text fallback: Check the current step. No audio is playing."); SecondaryAction("Preview interrupt", { selected = "Interrupted" }) }
                        "Interrupted" -> { Notice("Speech display interrupted. Step and timer remain unchanged."); SecondaryAction("Return to text input", { selected = "Transcript" }) }
                        "Failed", "Permission denied", "Service missing" -> {
                            Notice("Voice is unavailable in this sample. Use editable text and step buttons; current cooking progress is kept.")
                            SecondaryAction("Use text sample", { selected = "Transcript" })
                            SecondaryAction("Preview voice recovery", { selected = "Idle" })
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
                            Text("Fixed display, not your device's actual status.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                } }
                item { SecondaryAction("Preview allowed status", { selected = "Allowed" }) }
            }
            else -> item {
                when (selected) {
                    "Normal" -> PrimaryAction("Sample action", { notice = "Sample action received. Main-flow state is unchanged." })
                    "Disabled" -> PrimaryAction("Unavailable action", {}, enabled = false)
                    "Loading" -> Column { LoadingState("Loading sample…"); SecondaryAction("Show sample result", { selected = "Normal" }) }
                    "Empty" -> Column { EmptyState("No matching sample", "Adjust the input or return to an available sample."); SecondaryAction("Choose an available sample", { selected = "Normal" }) }
                    "Error" -> ErrorState(onRetry = { selected = "Normal" })
                    "Long text" -> Notice("A long explanation should wrap and remain scrollable. ".repeat(10) + "Use the recovery action when ready.")
                }
            }
        }
        notice?.let { item { Notice(it) } }
    }
}
