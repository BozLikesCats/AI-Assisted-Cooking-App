package com.group26.aicooking.ui.cooking

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.R
import com.group26.aicooking.ui.components.*

@Composable
fun CookingSourceMenu(state: CookingUiState) {
    val step = state.step ?: return
    val preview = state.preview ?: return
    val source = preview.stepSources[step.id] ?: return
    if (state.completed) return
    var menuOpen by rememberSaveable(state.previewId, step.id) { mutableStateOf(false) }
    var sourceOpen by rememberSaveable(state.previewId, step.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box {
        FilledTonalIconButton({ menuOpen = true }, Modifier.testTag("cooking-more-options"),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = colors.primaryContainer.copy(alpha = .55f), contentColor = colors.primary)) {
            Icon(Icons.Default.Menu, stringResource(R.string.settings_more_options))
        }
        DropdownMenu(menuOpen, { menuOpen = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.cooking_step_source)) },
                leadingIcon = { Icon(Icons.Default.Menu, null) },
                modifier = Modifier.testTag("cooking-source-toggle"),
                onClick = { menuOpen = false; sourceOpen = true })
        }
    }
    if (sourceOpen) AlertDialog(onDismissRequest = { sourceOpen = false },
        modifier = Modifier.testTag("cooking-source-dialog"),
        title = { Text(stringResource(R.string.cooking_step_source)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("cooking-source-content"),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(appLabel(preview.source), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                source.original?.originalQuote?.let {
                    Text(stringResource(R.string.ui_from_the_original, it),
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp))
                }
                val location = source.original?.let { localSourceLocation(it.sourceLocation) }
                    ?: stringResource(R.string.review_user_added_step)
                Text("${appLabel(source.instructionOrigin.label)} · $location", Modifier.testTag("cooking-source"),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                source.original?.durationRange?.let { Text(stringResource(R.string.cooking_original_range, it)) }
                if (step.timerSeconds != null) Text(stringResource(R.string.cooking_reminder_source,
                    appLabel(source.reminderOrigin.label), source.original?.reminderEvidence?.let { appLabel(it.label) }
                        ?: stringResource(R.string.detail_not_available)))
            }
        },
        confirmButton = {
            TonalToolButton(stringResource(R.string.action_close), { sourceOpen = false },
                { Icon(Icons.Default.Close, null, Modifier.size(20.dp)) }, Modifier.testTag("cooking-source-close"))
        })
}
