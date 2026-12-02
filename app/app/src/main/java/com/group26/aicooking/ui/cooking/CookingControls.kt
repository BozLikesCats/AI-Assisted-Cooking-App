package com.group26.aicooking.ui.cooking

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.group26.aicooking.R
import com.group26.aicooking.ui.components.*
import java.util.Locale

@Composable
internal fun CookingStepHeading(state: CookingUiState, compact: Boolean = false) {
    val recipe = state.recipe ?: return
    val colors = MaterialTheme.colorScheme
    val progress by animateFloatAsState((state.stepIndex + 1f) / recipe.steps.size, label = "Cooking step progress")
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp, bottomStart = 24.dp),
        color = colors.surfaceContainerLow, shadowElevation = 1.dp,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .65f))) {
        Column(Modifier.background(Brush.linearGradient(listOf(colors.surface, colors.primaryContainer.copy(alpha = .3f))))
            .padding(if (compact) 14.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp)) {
            val titleStyle = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold, fontSize = if (compact) 24.sp else 30.sp, lineHeight = if (compact) 30.sp else 36.sp)
            val counter = stringResource(R.string.ui_step_of_2, state.stepIndex + 1, recipe.steps.size)
            val compactCounter = stringResource(R.string.ui_step_fraction, state.stepIndex + 1, recipe.steps.size)
            val counterModifier = Modifier.testTag("step-counter").clearAndSetSemantics { text = AnnotatedString(counter) }
            val remaining = stringResource(R.string.cooking_steps_remaining, recipe.steps.size - state.stepIndex - 1)
            if (compact) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(recipeTitle(recipe), Modifier.weight(1f).semantics { heading() }, style = titleStyle)
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(shape = RoundedCornerShape(11.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                        Text(compactCounter, counterModifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                    Text(remaining, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            } else {
                Text(recipeTitle(recipe), Modifier.semantics { heading() }, style = titleStyle)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(11.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                        Text(compactCounter, counterModifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                    Text(remaining, Modifier.weight(1f), textAlign = TextAlign.End,
                        style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
            LinearProgressIndicator(progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp), color = colors.primary,
                trackColor = colors.outlineVariant.copy(alpha = .6f))
        }
    }
}

@Composable
internal fun CookingStepConfirmation(state: CookingUiState, onConfirm: () -> Unit, onDismiss: () -> Unit,
    voiceActions: (@Composable (Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val action = state.pending ?: return
    val targetIndex = state.confirmationStepIndex
    val target = targetIndex?.let { state.recipe?.steps?.getOrNull(it) }
    val label = when (action) {
        PendingCookingAction.NEXT, PendingCookingAction.GO_TO_STEP -> stringResource(R.string.cooking_go_to_step, checkNotNull(targetIndex) + 1)
        PendingCookingAction.PREVIOUS -> stringResource(R.string.cooking_return_to_step, checkNotNull(targetIndex) + 1)
        PendingCookingAction.FINISH -> stringResource(R.string.cooking_finish)
        PendingCookingAction.END -> stringResource(R.string.cooking_end_session)
        PendingCookingAction.RESTART -> stringResource(R.string.cooking_start_again)
        PendingCookingAction.START_TIMER -> stringResource(R.string.cooking_start_timer)
        PendingCookingAction.CANCEL_TIMER -> stringResource(R.string.cooking_cancel_timer)
    }
    var expanded by remember(state.confirmationId) { mutableStateOf(false) }
    Column(modifier.widthIn(max = 760.dp).fillMaxWidth().testTag("step-confirmation-footer").padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).testTag("cooking-confirm-details"),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(appLabel(state.confirmationTitle), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.primary)
            Text(appLabel(state.confirmationDescription), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (target != null) {
                val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
                Surface({ expanded = !expanded }, Modifier.fillMaxWidth().testTag("cooking-confirm-preview-toggle")
                    .semantics { stateDescription = expansion }, shape = RoundedCornerShape(16.dp),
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
        TonalToolButton(stringResource(R.string.personal_cancel), onDismiss,
            { Icon(Icons.Default.Close, null, Modifier.size(20.dp)) },
            Modifier.weight(1f).testTag("cooking-confirm-cancel"))
        Button(onConfirm, Modifier.weight(1f).heightIn(min = 56.dp).testTag("cooking-confirm-action"),
            shape = RoundedCornerShape(16.dp), elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
            colors = primaryActionColors()) {
            Icon(Icons.Default.Check, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label)
        }
    }
}
