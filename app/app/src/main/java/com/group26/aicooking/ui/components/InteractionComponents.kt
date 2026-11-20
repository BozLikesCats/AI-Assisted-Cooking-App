package com.group26.aicooking.ui.components

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Velocity

fun matchesRecipeSearch(query: String, vararg names: String): Boolean =
    names.any { it.contains(query.trim(), ignoreCase = true) }

@Composable
fun RecipeSearchField(query: String, onQueryChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(query, onQueryChange, Modifier.fillMaxWidth().testTag("recipe-search")
        .semantics { contentDescription = "Search recipes" },
        placeholder = { Text(stringResource(R.string.browse_search_hint)) }, singleLine = true,
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        trailingIcon = { if (query.isNotEmpty()) IconButton({ onQueryChange("") }) { Icon(Icons.Default.Close, stringResource(R.string.browse_clear_search)) } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium)
}

@Composable
fun IngredientTag(ingredient: String, onRemove: () -> Unit) {
    val name = catalogLabel(ingredient)
    InputChip(true, onRemove, label = { Text(name) },
        modifier = Modifier.heightIn(min = 48.dp).testTag("ingredient-$ingredient"),
        shape = MaterialTheme.shapes.medium,
        colors = InputChipDefaults.inputChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
        border = null,
        trailingIcon = { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.ui_remove, name), modifier = Modifier.size(18.dp)) })
}

@Composable
fun StepCard(instruction: String, stepKey: String) {
    val scroll = rememberScrollState()
    val colors = MaterialTheme.colorScheme
    // 长说明滑到顶部或底部时，手势仍留在卡片内。
    val scrollBoundary = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = Offset(0f, available.y)
            override suspend fun onPostFling(consumed: Velocity, available: Velocity) = Velocity(0f, available.y)
        }
    }
    LaunchedEffect(stepKey, instruction) { scroll.scrollTo(0) }
    Surface(Modifier.fillMaxWidth().heightIn(max = 320.dp).testTag("step-card"),
        shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.ui_your_current_step), style = MaterialTheme.typography.labelSmall, color = colors.primary)
            Box(Modifier.weight(1f, fill = false).fillMaxWidth().then(if (scroll.maxValue > 0) Modifier.nestedScroll(scrollBoundary) else Modifier)) {
                Box(Modifier.fillMaxWidth().verticalScroll(scroll).padding(end = 12.dp).testTag("step-instruction-scroll")) {
                    Text(instruction, Modifier.testTag("step-instruction"),
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 30.sp))
                }
                if (scroll.maxValue > 0) Canvas(Modifier.matchParentSize().testTag("step-scrollbar")) {
                    val width = 3.dp.toPx()
                    val left = size.width - width
                    val thumb = (size.height * scroll.viewportSize / (scroll.viewportSize + scroll.maxValue))
                        .coerceIn(minOf(24.dp.toPx(), size.height), size.height)
                    val top = (size.height - thumb) * scroll.value / scroll.maxValue
                    val radius = CornerRadius(width / 2)
                    drawRoundRect(colors.primary.copy(alpha = 0.12f), topLeft = Offset(left, 0f),
                        size = Size(width, size.height), cornerRadius = radius)
                    drawRoundRect(colors.primary.copy(alpha = 0.5f), topLeft = Offset(left, top),
                        size = Size(width, thumb), cornerRadius = radius)
                }
            }
            Text(stringResource(R.string.ui_take_your_time_you_decide_when_to_move_on), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Presentation only: the caller supplies status and actions; this component never starts a clock. */
@Composable
fun TimerStatusCard(seconds: Int, status: String, finished: Boolean = false, actions: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.large,
        color = if (finished) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(if (finished) R.string.ui_timer_finished else R.string.ui_step_timer), style = MaterialTheme.typography.titleMedium)
            Text("%02d:%02d".format(seconds / 60, seconds % 60), Modifier.testTag("timer-remaining"), style = MaterialTheme.typography.headlineMedium)
            Text(appLabel(status), Modifier.testTag("timer-status"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.ui_check_here_for_reminders_no_background_alerts_resets), style = MaterialTheme.typography.bodySmall)
            actions()
        }
    }
}

@Composable
fun ChatBubble(text: String, fromUser: Boolean, assistantLabel: String = "PRESET DEMO") {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start) {
        Surface(Modifier.widthIn(max = 500.dp),
            color = if (fromUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.medium) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (fromUser) stringResource(R.string.chat_you) else appLabel(assistantLabel), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(text)
            }
        }
    }
}
