package com.group26.aicooking.ui.preparation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.components.TonalToolButton
import com.group26.aicooking.ui.components.appLabel
import com.group26.aicooking.ui.components.recipeTitle
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview

private val suggestionCard = Color(0xFFFFFEFA)
private val suggestionInk = Color(0xFF433C31)
private val suggestionMuted = Color(0xFF6B6356)
private val suggestionAccent = Color(0xFF806B48)
private val suggestionSoft = Color(0xFFFAF7EF)
private val suggestionBorder = Color(0xFFEEE7D9)
private val suggestionAction = Color(0xFFF3CE7E)
private val suggestionActionInk = Color(0xFF4A321A)
private val recipeCoverTint = Color(0xFFFFEEC7)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PreparationSuggestionsSheet(state: PreparationChecklistState, model: PreparationChecklistViewModel,
    onDismiss: () -> Unit, onSettings: (() -> Unit)?, onAdd: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val suggestions = state.pendingSuggestions.orEmpty()
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag("preparation-ai-sheet"), containerColor = colors.background) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val contentHeight = maxHeight * .92f
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().heightIn(max = contentHeight)) {
                SuggestionsHeader(onDismiss)
                LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth().testTag("preparation-suggestions-list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.snapshot?.recipe?.let { recipe ->
                        item(key = "suggestions-recipe") { SuggestionsRecipeCover(recipe) }
                    }
                    item(key = "suggestions-generation") {
                        Column(Modifier.testTag("preparation-generation").semantics { liveRegion = LiveRegionMode.Polite },
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            PreparationGenerationStatus(state, suggestions.size)
                            if (state.canGenerate) TonalToolButton(
                                stringResource(if (state.attempts == 0) R.string.preparation_generate_suggestions else R.string.preparation_try_once_more),
                                model::generate,
                                { Icon(if (state.attempts == 0) Icons.AutoMirrored.Filled.List else Icons.Default.Refresh, null, Modifier.size(20.dp)) },
                                Modifier.fillMaxWidth().testTag("preparation-generate"))
                            if (state.generation == ChecklistGeneration.UNAVAILABLE && onSettings != null)
                                TonalToolButton(stringResource(R.string.preparation_open_settings), { onDismiss(); onSettings() },
                                    { Icon(Icons.Default.Settings, null, Modifier.size(20.dp)) },
                                    Modifier.fillMaxWidth().testTag("preparation-settings"))
                            if (state.generation in setOf(ChecklistGeneration.FAILED, ChecklistGeneration.CANCELLED) && !state.canGenerate)
                                Text(stringResource(R.string.preparation_manual_fallback), style = MaterialTheme.typography.bodySmall,
                                    color = suggestionMuted)
                        }
                    }
                    suggestions.groupBy { it.group }.forEach { (group, groupSuggestions) ->
                        item(key = "suggestions-group-${group.name}") {
                            Text(appLabel(group.label), Modifier.animateItem(fadeInSpec = null, fadeOutSpec = tween(150))
                                .semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = suggestionInk)
                        }
                        items(groupSuggestions, key = { it.id }) { suggestion ->
                            PreparationSuggestionCard(suggestion, state.snapshot, state.canChange,
                                onEdit = { model.openEditor(suggestion.id) }, onRemove = { model.delete(suggestion.id) },
                                modifier = Modifier.animateItem(fadeInSpec = null, placementSpec = tween(220), fadeOutSpec = tween(180)))
                        }
                    }
                }
                if (suggestions.isNotEmpty()) {
                    Surface(Modifier.fillMaxWidth(), color = colors.background) {
                        Column {
                            HorizontalDivider(color = suggestionBorder)
                            Button(onAdd, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                                .heightIn(min = 52.dp).testTag("preparation-apply-suggestions")
                                .semantics { liveRegion = LiveRegionMode.Polite }, enabled = state.canChange,
                                shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(
                                    containerColor = suggestionAction, contentColor = suggestionActionInk)) {
                                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                AnimatedContent(suggestions.size, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
                                    label = "Preparation suggestion count") { count ->
                                    Text(pluralStringResource(R.plurals.preparation_add_suggestions, count, count))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionsHeader(onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_cooking), null, Modifier.size(40.dp).clip(CircleShape))
        Text(stringResource(R.string.ui_ai_preparation_suggestions), Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge)
        FilledTonalIconButton(onDismiss, Modifier.size(48.dp).testTag("preparation-ai-close"),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = colors.primaryContainer.copy(alpha = .55f), contentColor = colors.primary)) {
            Icon(Icons.Default.Close, stringResource(R.string.ui_close_preparation_suggestions), Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SuggestionsRecipeCover(recipe: Recipe) {
    val coverShape = RoundedCornerShape(20.dp)
    Surface(Modifier.fillMaxWidth(), shape = coverShape, color = recipeCoverTint,
        border = BorderStroke(1.dp, Color(0xFFEBD7A7))) {
        BoxWithConstraints(Modifier.fillMaxWidth().background(Brush.horizontalGradient(
            listOf(Color(0xFFFFF8E8), recipeCoverTint)))) {
            val illustrationSize = (maxWidth * .25f).coerceIn(56.dp, 100.dp)
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, top = 10.dp, end = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(recipeTitle(recipe), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 27.sp),
                    color = suggestionInk)
                val fallback = painterResource(R.drawable.prep_recipe_art)
                Box(Modifier.size(illustrationSize), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.matchParentSize()) {
                        drawCircle(Color(0x45E3AF43), radius = size.width * .39f)
                        drawArc(Color(0xFFE5BA64), startAngle = 162f, sweepAngle = 96f, useCenter = false,
                            topLeft = Offset(size.width * .03f, size.height * .05f), size = Size(size.width * .85f, size.height * .85f),
                            style = Stroke(1.dp.toPx()))
                        drawCircle(Color(0xFFD39442), 2.dp.toPx(), Offset(size.width * .91f, size.height * .25f))
                    }
                    if (recipe.imageUrl.isNullOrBlank()) {
                        Image(fallback, null, Modifier.fillMaxSize())
                    } else {
                        AsyncImage(model = recipe.imageUrl, contentDescription = null, contentScale = ContentScale.Crop,
                            placeholder = fallback, error = fallback, fallback = fallback,
                            modifier = Modifier.size(illustrationSize * .78f).clip(CircleShape)
                                .border(1.dp, Color(0xFFE4C179), CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun PreparationGenerationStatus(state: PreparationChecklistState, suggestions: Int) {
    val colors = MaterialTheme.colorScheme
    val label = when (state.generation) {
        ChecklistGeneration.NOT_STARTED -> stringResource(R.string.preparation_suggestions_intro)
        ChecklistGeneration.GENERATING -> stringResource(R.string.preparation_generating)
        ChecklistGeneration.READY -> stringResource(when {
            state.suggestedCount == 0 -> R.string.preparation_no_extra_tasks
            state.pendingSuggestions == null -> R.string.language_preparation_added
            suggestions == 0 -> R.string.language_preparation_removed
            else -> R.string.preparation_suggestions_review_hint
        })
        else -> state.message?.let { appLabel(it) }
    } ?: return
    if (state.generation == ChecklistGeneration.NOT_STARTED || state.generation == ChecklistGeneration.READY && suggestions > 0) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = suggestionMuted)
        return
    }
    val error = state.generation in setOf(ChecklistGeneration.FAILED, ChecklistGeneration.UNAVAILABLE)
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = if (error) colors.errorContainer else suggestionSoft,
        contentColor = if (error) colors.onErrorContainer else suggestionAccent) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            if (state.generation == ChecklistGeneration.GENERATING)
                CircularProgressIndicator(Modifier.padding(top = 2.dp).size(20.dp), strokeWidth = 2.dp, color = suggestionAccent)
            else Icon(if (state.generation == ChecklistGeneration.READY) Icons.Default.Check else Icons.Default.Info,
                null, Modifier.size(20.dp))
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private val suggestionSize = Regex(
    """\b\d+(?:[.,]\d+)?\s*(?:cm(?:\s*/\s*\d+(?:[.,]\d+)?\s*in(?:ches)?)?|qts?|quarts?)\b""",
    RegexOption.IGNORE_CASE,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreparationSuggestionCard(item: PreparationChecklistItem, snapshot: ReviewedRecipePreview?, enabled: Boolean,
    onEdit: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(item.id) { mutableStateOf(false) }
    var revealSource by remember(item.id) { mutableStateOf(false) }
    val sourceRequester = remember { BringIntoViewRequester() }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "Preparation source disclosure")
    val text = preparationItemText(item)
    val instruction = remember(text) {
        buildAnnotatedString {
            append(text)
            suggestionSize.findAll(text).forEach { size ->
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, color = suggestionActionInk), size.range.first, size.range.last + 1)
            }
        }
    }
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = suggestionCard, contentColor = suggestionInk, border = BorderStroke(1.dp, suggestionBorder), shadowElevation = 1.dp) {
        Column(Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 2.dp)) {
            Text(instruction, Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
                fontWeight = FontWeight.SemiBold)
            if (item.edited) Text(stringResource(R.string.preparation_ai_suggested_edited), Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.labelSmall, color = suggestionMuted)
            HorizontalDivider(Modifier.padding(top = 10.dp), color = suggestionBorder)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Center) {
                if (item.sources.isNotEmpty()) {
                    val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
                    SuggestionAction(stringResource(if (expanded) R.string.preparation_hide_source else R.string.preparation_view_source),
                        Icons.Default.KeyboardArrowDown, {
                            expanded = !expanded
                            revealSource = expanded
                        },
                        Modifier.testTag("preparation-source-${item.id}").semantics { stateDescription = expansion },
                        tint = suggestionAccent, iconRotation = rotation)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    SuggestionAction(stringResource(R.string.action_edit), Icons.Default.Edit, onEdit,
                        Modifier.testTag("preparation-edit-${item.id}"), enabled = enabled)
                    SuggestionAction(stringResource(R.string.personal_remove), Icons.Default.Delete, onRemove,
                        Modifier.testTag("preparation-delete-${item.id}"), enabled = enabled)
                }
            }
            AnimatedVisibility(expanded, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
                val sourceVisible = transition.currentState == EnterExitState.Visible
                LaunchedEffect(sourceVisible, revealSource) {
                    if (sourceVisible && revealSource) {
                        sourceRequester.bringIntoView()
                        revealSource = false
                    }
                }
                Surface(Modifier.fillMaxWidth().padding(bottom = 7.dp).bringIntoViewRequester(sourceRequester)
                    .testTag("preparation-source-content-${item.id}"),
                    shape = RoundedCornerShape(12.dp), color = suggestionSoft, contentColor = suggestionMuted,
                    border = BorderStroke(1.dp, suggestionBorder)) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.preparation_suggestion_recipe_source),
                            style = MaterialTheme.typography.labelMedium, color = suggestionAccent)
                        PreparationItemSources(item, snapshot, showRepeatedInstruction = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionAction(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier,
    enabled: Boolean = true, tint: Color = suggestionMuted, iconRotation: Float = 0f) {
    TextButton(onClick, modifier.widthIn(min = 48.dp).heightIn(min = 48.dp), enabled = enabled,
        shape = RoundedCornerShape(9.dp), colors = ButtonDefaults.textButtonColors(contentColor = tint),
        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 8.dp)) {
        Icon(icon, null, Modifier.size(15.dp).rotate(iconRotation))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}
