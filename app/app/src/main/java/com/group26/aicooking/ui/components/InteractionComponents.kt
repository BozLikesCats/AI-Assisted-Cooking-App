package com.group26.aicooking.ui.components

import com.group26.aicooking.domain.model.Step
import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.Canvas
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Velocity

fun matchesRecipeSearch(query: String, vararg names: String): Boolean =
    names.any { it.contains(query.trim(), ignoreCase = true) }

@Composable
fun RecipeSearchField(query: String, onQueryChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    val searchHint = stringResource(R.string.browse_search_hint)
    OutlinedTextField(query, onQueryChange, Modifier.fillMaxWidth().testTag("recipe-search")
        .semantics { contentDescription = searchHint },
        placeholder = { Text(searchHint) }, singleLine = true,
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
        shape = IngredientLabelShape,
        colors = InputChipDefaults.inputChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimaryContainer),
        border = null,
        trailingIcon = { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.ui_remove, name), modifier = Modifier.size(18.dp)) })
}

internal val IngredientLabelShape = RoundedCornerShape(topStart = 13.dp, topEnd = 5.dp, bottomEnd = 5.dp, bottomStart = 13.dp)

@Composable
internal fun StepNumber(number: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.ui_step_2, number)
    Box(modifier.size(40.dp).background(colors.primaryContainer, RoundedCornerShape(13.dp))
        .clearAndSetSemantics { contentDescription = label; heading() }, contentAlignment = Alignment.Center) {
        Text(number.toString().padStart(2, '0'),
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif), color = colors.onPrimaryContainer)
    }
}

@Composable
fun StepCard(instruction: String, stepKey: String, compact: Boolean = false, maxHeight: Dp = 340.dp) {
    val scroll = rememberScrollState()
    // 长说明滑到顶部或底部时，手势仍留在卡片内。
    val scrollBoundary = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = Offset(0f, available.y)
            override suspend fun onPostFling(consumed: Velocity, available: Velocity) = Velocity(0f, available.y)
        }
    }
    LaunchedEffect(stepKey, instruction) { scroll.scrollTo(0) }
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface
    val paper = colors.surface
    Surface(Modifier.fillMaxWidth().heightIn(max = maxHeight).testTag("step-card"),
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 24.dp, bottomEnd = 24.dp, bottomStart = 24.dp),
        color = paper, contentColor = ink, shadowElevation = 2.dp,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .75f))) {
        Column(Modifier.background(Brush.linearGradient(listOf(paper, colors.primaryContainer.copy(alpha = .25f))))
            .padding(if (compact) 16.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp)) {
            Box(Modifier.weight(1f, fill = false).fillMaxWidth().then(if (scroll.maxValue > 0) Modifier.nestedScroll(scrollBoundary) else Modifier)) {
                Box(Modifier.fillMaxWidth().verticalScroll(scroll).padding(end = 12.dp).testTag("step-instruction-scroll")) {
                    AnimatedContent(instruction, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(100)) },
                        label = "Cooking instruction") { text ->
                        Text(text, Modifier.testTag("step-instruction"),
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium))
                    }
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
                    drawRoundRect(colors.primary.copy(alpha = 0.6f), topLeft = Offset(left, top),
                        size = Size(width, thumb), cornerRadius = radius)
                }
            }
        }
    }
}

@Composable
internal fun StepCues(heat: String?, completionCue: String?) {
    if (heat.isNullOrBlank() && completionCue.isNullOrBlank()) return
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().testTag("step-cues"), shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow, contentColor = colors.onSurfaceVariant) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!heat.isNullOrBlank()) Text(stringResource(R.string.step_heat_summary, heat),
                style = MaterialTheme.typography.bodyMedium)
            if (!completionCue.isNullOrBlank()) Text(stringResource(R.string.step_completion_summary, completionCue),
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun AiStepTip(step: Step, organizedPreview: Boolean = false) {
    val tip = if (chineseUi()) step.aiTipZh ?: step.aiTip else step.aiTip
    if (tip.isNullOrBlank()) return
    val colors = MaterialTheme.colorScheme
    val background = if (organizedPreview) lerp(colors.surface, colors.secondaryContainer, .35f) else colors.surfaceContainerLow
    Surface(Modifier.fillMaxWidth().testTag("ai-step-tip"), shape = RoundedCornerShape(if (organizedPreview) 12.dp else 14.dp),
        color = background) {
        Column(Modifier.padding(horizontal = if (organizedPreview) 12.dp else 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (organizedPreview) Text("✦", Modifier.clearAndSetSemantics {}, fontSize = 11.sp, color = colors.tertiary)
                Text(stringResource(R.string.ui_ai_step_tip), style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
            Text(tip, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

/** Presentation only: the caller supplies status and actions; this component never starts a clock. */
@Composable
fun TimerStatusCard(seconds: Int, status: String, finished: Boolean = false, actions: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), shadowElevation = if (finished) 0.dp else 1.dp,
        border = BorderStroke(1.dp, if (finished) colors.primary.copy(alpha = .45f) else colors.outlineVariant),
        color = if (finished) colors.primaryContainer else colors.surface) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(painterResource(R.drawable.ic_cover_time), null, Modifier.size(20.dp), tint = colors.primary)
                Text(stringResource(if (finished) R.string.ui_timer_finished else R.string.ui_step_timer),
                    style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
            Text("%02d:%02d".format(java.util.Locale.ROOT, seconds / 60, seconds % 60), Modifier.testTag("timer-remaining"),
                style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium, fontSize = 42.sp, lineHeight = 48.sp), color = MaterialTheme.colorScheme.primary)
            Surface(shape = RoundedCornerShape(12.dp), color = colors.primaryContainer.copy(alpha = .6f)) {
                Text(appLabel(status), Modifier.testTag("timer-status").padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onPrimaryContainer)
            }
            Text(stringResource(R.string.ui_check_here_for_reminders_no_background_alerts_resets),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .6f))
            actions()
        }
    }
}

@Composable
fun ChatBubble(text: String, fromUser: Boolean, assistantLabel: String = "PRESET DEMO") {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val bubbleWidth = minOf(maxWidth * .86f, 500.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start) {
            Surface(Modifier.widthIn(max = bubbleWidth),
                color = if (fromUser) colors.primaryContainer else colors.surface, contentColor = colors.onSurface,
                border = if (fromUser) null else BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .7f)),
                shape = RoundedCornerShape(topStart = if (fromUser) 18.dp else 4.dp, topEnd = if (fromUser) 4.dp else 18.dp,
                    bottomStart = 18.dp, bottomEnd = 18.dp)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (fromUser) stringResource(R.string.chat_you) else appLabel(assistantLabel),
                        style = MaterialTheme.typography.labelSmall, color = colors.primary)
                    Text(text, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
