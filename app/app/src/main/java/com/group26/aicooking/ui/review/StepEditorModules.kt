package com.group26.aicooking.ui.review

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.group26.aicooking.R
import com.group26.aicooking.ui.components.ConfirmationDialog
import com.group26.aicooking.ui.components.Notice
import com.group26.aicooking.ui.components.appLabel
import com.group26.aicooking.ui.components.chineseUi
import com.group26.aicooking.ui.prototype.StepDraft
import com.group26.aicooking.ui.prototype.StepTimerInput

@Composable
internal fun StepEditorModules(draft: StepDraft, instruction: String, condition: String, errors: StepErrors,
    focusRequested: Boolean, validationAttempt: Int, onFocused: () -> Unit,
    onChange: ((StepDraft) -> StepDraft) -> Unit, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var timerOpen by rememberSaveable(draft.stepId) { mutableStateOf(false) }
    var cuesOpen by rememberSaveable(draft.stepId) { mutableStateOf(false) }
    var sourceOpen by rememberSaveable(draft.stepId) { mutableStateOf(false) }
    var restoreRequested by rememberSaveable(draft.stepId) { mutableStateOf(false) }
    val fieldToFocus = when {
        errors.instruction != null -> "instruction"
        errors.reminder != null && (draft.timer.minutes.isBlank() || !draft.timer.secondsValid) -> "reminder"
        errors.reminder != null -> "timer-minutes"
        else -> "condition"
    }
    val showTimer = timerOpen || (focusRequested && fieldToFocus != "instruction")
    LaunchedEffect(focusRequested, validationAttempt) {
        if (focusRequested) {
            if (fieldToFocus != "instruction") timerOpen = true
            focus.requestFocus()
            onFocused()
        }
    }
    fun field(field: String, modifier: Modifier = Modifier) = modifier.testTag("$field-${draft.stepId}")
        .then(if (fieldToFocus == field) Modifier.focusRequester(focus) else Modifier)
    val fieldColors = OutlinedTextFieldDefaults.colors(focusedContainerColor = colors.surface,
        unfocusedContainerColor = colors.surface, unfocusedBorderColor = colors.outlineVariant)
    val shape = RoundedCornerShape(16.dp)
    OutlinedTextField(instruction, { value -> onChange { it.copy(instruction = value) } },
        field("instruction", Modifier.fillMaxWidth()), enabled = enabled,
        label = { Text(stringResource(R.string.review_instruction_label)) }, minLines = 2, maxLines = 8,
        shape = shape, colors = fieldColors, textStyle = MaterialTheme.typography.bodyLarge,
        isError = errors.instruction != null, supportingText = errors.instruction?.let { { Text(appLabel(it)) } })
    StepModuleToggle(R.string.review_design_timing, showTimer, Modifier.testTag("timer-module-${draft.stepId}")) {
        focusManager.clearFocus()
        timerOpen = !showTimer
    }
    AnimatedVisibility(showTimer) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            draft.original?.durationRange?.let { Notice(stringResource(R.string.review_original_range, it)) }
            draft.original?.let { original ->
                (if (chineseUi()) original.durationHintZh ?: original.durationHint else original.durationHint)?.let { Notice(it) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (duration in listOf(30, 60, 180, 300)) {
                    val label = if (duration < 60) stringResource(R.string.review_timer_preset_seconds, duration)
                    else stringResource(R.string.review_timer_preset_minutes, duration / 60)
                    FilterChip(draft.timer.duration == duration, {
                        onChange { it.copy(timer = StepTimerInput.from(duration)) }
                    }, label = { Text(label) }, enabled = enabled,
                        modifier = Modifier.testTag("timer-preset-${draft.stepId}-$duration"))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(draft.timer.minutes, { value -> onChange { it.copy(timer = it.timer.copy(minutes = value)) } },
                    field("timer-minutes", Modifier.weight(1f)), enabled = enabled, singleLine = true,
                    label = { Text(stringResource(R.string.review_timer_minutes_field)) },
                    shape = shape, colors = fieldColors, isError = errors.reminder != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(draft.timer.seconds, { value -> onChange { it.copy(timer = it.timer.copy(seconds = value)) } },
                    field("reminder", Modifier.weight(1f)), enabled = enabled, singleLine = true,
                    label = { Text(stringResource(R.string.review_timer_seconds_field)) },
                    shape = shape, colors = fieldColors, isError = errors.reminder != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Text(errors.reminder?.let { appLabel(it) } ?: stringResource(R.string.review_timer_help),
                style = MaterialTheme.typography.bodySmall,
                color = if (errors.reminder != null) colors.error else colors.onSurfaceVariant)
            if (draft.timer.configured) {
                OutlinedTextField(condition, { value -> onChange { it.copy(condition = value) } },
                    field("condition", Modifier.fillMaxWidth()), enabled = enabled,
                    label = { Text(stringResource(R.string.review_start_when_label)) }, minLines = 2, maxLines = 4,
                    isError = errors.condition != null, shape = shape, colors = fieldColors,
                    supportingText = { Text(errors.condition?.let { appLabel(it) } ?: stringResource(R.string.review_start_condition_help)) })
                TextButton({ onChange { it.copy(timer = StepTimerInput()) } }, enabled = enabled,
                    modifier = Modifier.testTag("timer-clear-${draft.stepId}")) {
                    Text(stringResource(R.string.review_clear_timer))
                }
            }
        }
    }
    StepModuleToggle(R.string.review_step_cues, cuesOpen, Modifier.testTag("cues-module-${draft.stepId}")) {
        focusManager.clearFocus()
        cuesOpen = !cuesOpen
    }
    AnimatedVisibility(cuesOpen) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(draft.heatSetting, { value -> onChange { it.copy(heatSetting = value) } },
                Modifier.fillMaxWidth().testTag("heat-${draft.stepId}"), enabled = enabled, singleLine = true,
                label = { Text(stringResource(R.string.step_heat_setting)) },
                placeholder = { Text(stringResource(R.string.review_heat_example)) }, shape = shape, colors = fieldColors)
            OutlinedTextField(draft.completionCue, { value -> onChange { it.copy(completionCue = value) } },
                Modifier.fillMaxWidth().testTag("completion-cue-${draft.stepId}"), enabled = enabled, maxLines = 4,
                label = { Text(stringResource(R.string.step_completion_cue)) },
                placeholder = { Text(stringResource(R.string.review_completion_example)) }, shape = shape, colors = fieldColors)
        }
    }
    draft.sourceInstruction?.let { source ->
        StepModuleToggle(R.string.review_step_original, sourceOpen, Modifier.testTag("source-module-${draft.stepId}")) {
            focusManager.clearFocus()
            sourceOpen = !sourceOpen
        }
        AnimatedVisibility(sourceOpen) {
            Surface(shape = shape, color = colors.surface, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(source, Modifier.testTag("step-source-text-${draft.stepId}"), style = MaterialTheme.typography.bodyMedium)
                    TextButton({ restoreRequested = true }, enabled = enabled && draft.instruction != source,
                        modifier = Modifier.align(Alignment.End).testTag("restore-step-${draft.stepId}")) {
                        Text(stringResource(R.string.review_restore_instruction))
                    }
                }
            }
        }
        if (restoreRequested) ConfirmationDialog(
            stringResource(R.string.review_restore_instruction), stringResource(R.string.review_restore_instruction_message),
            stringResource(R.string.review_restore_instruction), {
                restoreRequested = false
                onChange { it.copy(instruction = source) }
            }, { restoreRequested = false })
    }
}

@Composable
private fun StepModuleToggle(label: Int, expanded: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "Step module disclosure")
    val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
    Surface(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { stateDescription = expansion },
        shape = RoundedCornerShape(14.dp), color = colors.primaryContainer.copy(alpha = .28f),
        contentColor = colors.primary) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(20.dp).graphicsLayer { rotationZ = rotation })
        }
    }
}
