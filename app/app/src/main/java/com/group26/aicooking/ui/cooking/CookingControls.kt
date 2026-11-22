package com.group26.aicooking.ui.cooking

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.group26.aicooking.R
import com.group26.aicooking.ui.components.*
import java.util.Locale

@Composable
internal fun CookingStepHeading(state: CookingUiState) {
    val recipe = state.recipe ?: return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(recipeTitle(recipe), style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.ui_step_of_2, state.stepIndex + 1, recipe.steps.size), Modifier.weight(1f).testTag("step-counter"),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.cooking_steps_remaining, recipe.steps.size - state.stepIndex - 1),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator(progress = { (state.stepIndex + 1f) / recipe.steps.size },
            modifier = Modifier.fillMaxWidth().height(6.dp), color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun CookingStepConfirmation(state: CookingUiState, onConfirm: () -> Unit, onDismiss: () -> Unit,
    voiceActions: (@Composable (Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val action = state.pending ?: return
    val targetIndex = when (action) {
        PendingCookingAction.NEXT -> state.stepIndex + 1
        PendingCookingAction.PREVIOUS -> state.stepIndex - 1
        else -> state.stepIndex
    }
    val target = state.recipe?.steps?.getOrNull(targetIndex)
    val label = when (action) {
        PendingCookingAction.NEXT -> stringResource(R.string.cooking_go_to_step, targetIndex + 1)
        PendingCookingAction.PREVIOUS -> stringResource(R.string.cooking_return_to_step, targetIndex + 1)
        PendingCookingAction.FINISH -> stringResource(R.string.cooking_finish)
        PendingCookingAction.START_TIMER -> stringResource(R.string.cooking_start_timer)
    }
    var expanded by remember(state.confirmationId) { mutableStateOf(false) }
    Column(modifier.widthIn(max = 760.dp).fillMaxWidth().testTag("step-confirmation-footer").padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).testTag("cooking-confirm-details"),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(appLabel(state.confirmationTitle), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (target != null && action != PendingCookingAction.FINISH) {
                val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
                Surface({ expanded = !expanded }, Modifier.fillMaxWidth().testTag("cooking-confirm-preview-toggle")
                    .semantics { stateDescription = expansion }, shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stepInstruction(target, state.preview?.originalRecipe?.id ?: state.recipe!!.id),
                            Modifier.weight(1f).testTag("cooking-confirm-step-preview"),
                            maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium)
                        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null,
                            Modifier.size(20.dp))
                    }
                }
            }
            Text(appLabel(state.confirmationDescription), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (voiceActions != null) {
                voiceActions(true)
                Text(stringResource(R.string.cooking_confirm_by_voice_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        CookingConfirmationButtons(label, onConfirm, onDismiss)
    }
}

@Composable
internal fun CookingTimerConfirmation(state: CookingUiState, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.safeDrawingPadding().imePadding().padding(20.dp)) {
            Surface(Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = maxHeight).testTag("step-confirmation-dialog"),
                shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(appLabel(state.confirmationTitle), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif), color = MaterialTheme.colorScheme.primary)
                        val seconds = state.step?.timerSeconds ?: 0
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60),
                                    style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Monospace, fontSize = 38.sp))
                                state.step?.let { stepCondition(it) }?.takeIf(String::isNotBlank)?.let { Text(it) }
                            }
                        }
                        Text(stringResource(R.string.cooking_countdown_after_confirmation), style = MaterialTheme.typography.bodyMedium)
                    }
                    CookingConfirmationButtons(stringResource(R.string.cooking_start_timer), onConfirm, onDismiss)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CookingConfirmationButtons(label: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onDismiss, Modifier.weight(1f).heightIn(min = 52.dp).testTag("cooking-confirm-cancel")) {
            Text(stringResource(R.string.personal_cancel))
        }
        Button(onConfirm, Modifier.weight(1f).heightIn(min = 52.dp).testTag("cooking-confirm-action"),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) { Text(label) }
    }
}
