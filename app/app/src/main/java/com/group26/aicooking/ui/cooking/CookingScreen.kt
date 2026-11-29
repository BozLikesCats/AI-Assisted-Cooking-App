package com.group26.aicooking.ui.cooking

import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.visual.*
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.ai.AiTaskState
import com.group26.aicooking.camera.CameraPreviewPanel
import com.group26.aicooking.voice.CookingVoiceControls
import com.group26.aicooking.voice.CookingVoiceActions
import com.group26.aicooking.voice.CookingVoiceSummary
import com.group26.aicooking.voice.appVoiceLanguage
import com.group26.aicooking.voice.rememberCookingVoice
import com.group26.aicooking.voice.utterance
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.recipe.RecipePrimaryAction

// Test-only semantics record actual route-root constraints, before page padding/max-width.
val CookingLayoutMode = SemanticsPropertyKey<String>("CookingLayoutMode")
val CookingRootWidth = SemanticsPropertyKey<Float>("CookingRootWidthDp")
val CookingRootHeight = SemanticsPropertyKey<Float>("CookingRootHeightDp")
val CookingFontScale = SemanticsPropertyKey<Float>("CookingFontScale")
fun cookingUsesColumns(width: Float, height: Float, fontScale: Float): Boolean = width >= 840 && height >= 480 && fontScale <= 1.3f

fun CookingUiState.visualContext(): VisualContext? = if (completed) null else {
    val snapshot = preview
    val current = step
    if (snapshot == null || current == null) null else VisualContext(snapshot.previewId, snapshot.recipe.id,
        current.id, snapshot.recipe.steps.map { it.id }.toSet())
}

/** Used by both the real route and isolated whole-page fixtures. */
@Composable
fun CookingRoute(cooking: CookingViewModel, visual: VisualPreviewViewModel) {
    val state by cooking.state.collectAsStateWithLifecycle()
    var showChat by rememberSaveable(state.sessionId, state.step?.id) { mutableStateOf(false) }
    val visualState by visual.state.collectAsStateWithLifecycle()
    val ai by cooking.aiState.collectAsStateWithLifecycle()
    AiPageOperations(cooking::enterPage)
    PageOperations(cooking::onCookingVisible, {})
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, visual) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) visual.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); visual.pause() }
    }
    CookingScreen(state, if (visualState.context == state.visualContext()) visualState else VisualPreviewState(), {
        if (it == CookingEvent.Restart) visual.close()
        cooking.onEvent(it)
    }, visual::onEvent, showChat, { showChat = it }, cooking::dismissChat, aiState = ai,
        onCancelAi = cooking::cancelAi, onRetryAi = cooking::retryAi)
}

@Composable
fun LiveCookingRoute(cooking: CookingViewModel, dependencies: AppDependencies, favoriteControls: (@Composable () -> Unit)? = null) {
    val state by cooking.state.collectAsStateWithLifecycle()
    val ai by cooking.aiState.collectAsStateWithLifecycle()
    var showChat by rememberSaveable(state.sessionId, state.step?.id) { mutableStateOf(false) }
    val voice = rememberCookingVoice(cooking, dependencies, onQuestionSubmitted = { showChat = true })
    val audio by cooking.voiceState.collectAsStateWithLifecycle()
    val language = appVoiceLanguage()
    val identity = "${state.previewId}|${state.contextGeneration}"
    CookingScreen(state, VisualPreviewState(), cooking::onEvent, {}, showChat, { showChat = it },
        cooking::dismissChat, aiState = ai,
        favoriteControls = favoriteControls,
        onCancelAi = cooking::cancelAi, onRetryAi = cooking::retryAi,
        onStopVoice = voice.stop.takeIf { voice.active },
        voiceActions = { confirmation -> CookingVoiceActions(voice, confirmation) },
        footerVoiceActions = { CookingVoiceActions(voice, toolbar = true) },
        footerVoiceStatus = { CookingVoiceSummary(voice) },
        chatVoiceActions = { CookingVoiceActions(voice, fullStatus = true) },
        devicePanel = { CameraPreviewPanel(dependencies, identity) },
        pageVoiceControls = {
            val instruction = state.step?.let { step ->
                val recipeId = state.preview?.originalRecipe?.id ?: state.recipe?.id.orEmpty()
                val translation = stepInstruction(step, recipeId).takeUnless { it == step.instruction }
                stringResource(R.string.voice_read_current_step) to language.utterance(step.instruction, translation)
            }
            CookingVoiceControls(voice, listOfNotNull(instruction), audio.transcript.takeIf { state.notice != null })
        },
        chatVoiceControls = {
            val answer = state.messages.lastOrNull { !it.fromUser && it.label == cooking.aiLabel }?.let { message ->
                stringResource(R.string.voice_read_latest_answer) to language.utterance(message.text, message.textZh)
            }
            CookingVoiceControls(voice, listOfNotNull(answer), audio.transcript.takeIf { state.notice != null }, showStatus = false)
        })
}

@Composable
private fun CookingScreen(state: CookingUiState, visual: VisualPreviewState, onEvent: (CookingEvent) -> Unit, onVisual: (VisualEvent) -> Unit,
    showChat: Boolean, onChatVisible: (Boolean) -> Unit, onDismissChat: () -> Unit,
    aiState: AiTaskState = AiTaskState(), onCancelAi: () -> Unit = {}, onRetryAi: () -> Unit = {},
    devicePanel: (@Composable () -> Unit)? = null, pageVoiceControls: (@Composable () -> Unit)? = null,
    chatVoiceControls: (@Composable () -> Unit)? = null, chatVoiceActions: (@Composable () -> Unit)? = null,
    onStopVoice: (() -> Unit)? = null, voiceActions: (@Composable (Boolean) -> Unit)? = null,
    footerVoiceActions: (@Composable () -> Unit)? = null, footerVoiceStatus: (@Composable () -> Unit)? = null,
    favoriteControls: (@Composable () -> Unit)? = null) {
    var showSource by rememberSaveable(state.previewId, state.step?.id) { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val canOpenChat = state.step != null && !state.completed && state.pending == null
    val chatVisible = canOpenChat && showChat
    val pageVoiceActions = voiceActions.takeUnless { chatVisible }
    val stepConfirmation = state.hasStepConfirmation
    BackHandler(stepConfirmation) { onEvent(CookingEvent.Dismiss) }
    LaunchedEffect(state.pending, state.completed) {
        if (state.pending != null || state.completed) onChatVisible(false)
    }
    LaunchedEffect(state.previewId, state.step?.id, state.completed) { listState.scrollToItem(0) }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = state.recipe != null && !state.completed && cookingUsesColumns(maxWidth.value, maxHeight.value, fontScale)
        val compactFooter = maxWidth >= 600.dp && maxHeight < 480.dp
        val separateFooterProgress = compactFooter || fontScale > 1.3f || maxWidth < 360.dp
        val confirmationMaxHeight = (maxHeight * .6f).coerceAtMost(360.dp)
        val showFooterProgress = !compactFooter || maxHeight >= 180.dp
        val root = Modifier.fillMaxSize().testTag("cooking-layout").semantics {
            this[CookingLayoutMode] = if (columns) "side-by-side" else "single-column"
            this[CookingRootWidth] = maxWidth.value
            this[CookingRootHeight] = maxHeight.value
            this[CookingFontScale] = fontScale
        }
        Column(root) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Row(Modifier.fillMaxSize()) {
                    BoxWithConstraints(Modifier.weight(1f)) {
                        val instructionHeight = (maxHeight - 40.dp).coerceIn(96.dp, 340.dp)
                        ScreenList("cooking-screen", listState) {
                            cookingContent(state, onEvent, showSource, { showSource = !showSource }, chatVisible,
                                pageVoiceControls, favoriteControls, compactFooter, instructionHeight) {
                                if (!columns) item(key = "device-panel") {
                                    if (devicePanel != null) CookingToolsCard { devicePanel() }
                                    else ObservationPanel(visual, state.recipe!!, onVisual)
                                }
                            }
                        }
                    }
                    if (columns) Box(Modifier.weight(1f)) {
                        ScreenList("visual-screen") {
                            item {
                                if (devicePanel != null) CookingToolsCard { devicePanel() }
                                else ObservationPanel(visual, state.recipe!!, onVisual)
                            }
                        }
                    }
                }
            }
            if (state.step != null && !state.completed) ActionFooter {
                if (stepConfirmation) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        CookingStepConfirmation(state, { onEvent(CookingEvent.Confirm) }, { onEvent(CookingEvent.Dismiss) },
                            voiceActions, Modifier.heightIn(max = confirmationMaxHeight))
                    }
                } else Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (compactFooter) 8.dp else 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val timer = state.timer
                    val timerSummary = when (timer?.status) {
                        TimerStatus.RUNNING -> " " + stringResource(R.string.language_compact_timer, timer.remainingSeconds / 60, timer.remainingSeconds % 60)
                        TimerStatus.FINISHED -> " " + stringResource(R.string.language_compact_timer_finished)
                        else -> ""
                    }
                    val progress = stringResource(R.string.ui_step_of, state.stepIndex + 1, state.recipe!!.steps.size, timerSummary)
                    val progressModifier = Modifier.testTag("cooking-progress").semantics {
                        if (timer?.status == TimerStatus.FINISHED) liveRegion = LiveRegionMode.Polite
                    }
                    if (showFooterProgress && separateFooterProgress) Row(Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(progress, progressModifier, style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                    }
                    if (compactFooter && pageVoiceActions != null && state.pending == null) {
                        Row(Modifier.widthIn(max = 760.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { pageVoiceActions(false) }
                            if (canOpenChat) AiAssistantButton(stringResource(R.string.cooking_ask_assistant), { onChatVisible(true) },
                                Modifier.testTag("cooking-ai-open"))
                            CookingStepButtons(state, onEvent, Modifier.weight(1f))
                        }
                    } else {
                        Row(Modifier.widthIn(max = 760.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (showFooterProgress && !separateFooterProgress) Surface(Modifier.widthIn(max = 100.dp).heightIn(min = 56.dp),
                                shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .35f)) {
                                Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                                    Text(progress, progressModifier, style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                                }
                            }
                            if (pageVoiceActions != null && state.pending == null) Box(Modifier.weight(1f)) {
                                if (footerVoiceActions != null) footerVoiceActions() else pageVoiceActions(false)
                            }
                            else if (!chatVisible && onStopVoice != null) TextButton(onStopVoice, Modifier.testTag("voice-stop")) { Text(stringResource(R.string.voice_stop)) }
                            else Spacer(Modifier.weight(1f))
                            if (canOpenChat) AiAssistantButton(stringResource(R.string.cooking_ask_assistant), { onChatVisible(true) },
                                Modifier.testTag("cooking-ai-open"))
                        }
                        if (pageVoiceActions != null && state.pending == null && footerVoiceStatus != null)
                            Box(Modifier.widthIn(max = 760.dp).fillMaxWidth()) { footerVoiceStatus() }
                        CookingStepButtons(state, onEvent, Modifier.widthIn(max = 760.dp).fillMaxWidth())
                    }
                }
            }
            if (state.completed && onStopVoice != null) TextButton(onStopVoice,
                Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("voice-stop")) { Text(stringResource(R.string.voice_stop)) }
        }
    }
    if (chatVisible) CookingChatSheet(state, aiState, onEvent, onCancelAi, onRetryAi, chatVoiceActions, chatVoiceControls) {
        onChatVisible(false)
        onDismissChat()
    }
    if (state.pending == PendingCookingAction.START_TIMER) {
        CookingTimerConfirmation(state, { onEvent(CookingEvent.Confirm) }, { onEvent(CookingEvent.Dismiss) })
    }
}

@Composable
private fun CookingStepButtons(state: CookingUiState, onEvent: (CookingEvent) -> Unit, modifier: Modifier) {
    val focus = LocalFocusManager.current
    BoxWithConstraints(modifier) {
        val previousWidth = maxWidth * .44f
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.stepIndex > 0) FilledTonalButton({ focus.clearFocus(); onEvent(CookingEvent.Previous) },
                Modifier.widthIn(max = previousWidth).heightIn(min = 60.dp).testTag("previous-step"),
                shape = RoundedCornerShape(18.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .45f),
                    contentColor = MaterialTheme.colorScheme.primary)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.cooking_previous_step), textAlign = TextAlign.Center)
            }
            RecipePrimaryAction(stringResource(if (state.isLastStep) R.string.cooking_finish else R.string.cooking_step_to_next),
                { focus.clearFocus(); onEvent(CookingEvent.Next) }, Modifier.weight(1f).heightIn(min = 60.dp).testTag("complete-step"))
        }
    }
}

private fun LazyListScope.cookingContent(state: CookingUiState, onEvent: (CookingEvent) -> Unit,
     showSource: Boolean, toggleSource: () -> Unit, chatVisible: Boolean, voiceControls: (@Composable () -> Unit)?,
    favoriteControls: (@Composable () -> Unit)? = null, compact: Boolean = false, instructionHeight: Dp = 340.dp,
    visualPanel: LazyListScope.() -> Unit = {}) {
    val recipe = state.recipe
    val step = state.step
    if (recipe == null || step == null) item { EmptyState(stringResource(R.string.cooking_choose_recipe), stringResource(R.string.cooking_choose_recipe_hint)) }
    else if (state.completed) {
        item {
            val colors = MaterialTheme.colorScheme
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.primaryContainer.copy(alpha = .45f),
                border = BorderStroke(1.dp, colors.outlineVariant), shadowElevation = 1.dp) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(R.string.cooking_completed_title), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    Text(recipeTitle(recipe), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Serif, fontSize = 30.sp, lineHeight = 36.sp))
                    Text(stringResource(R.string.cooking_completed_message), style = MaterialTheme.typography.bodyLarge)
                    HorizontalDivider(color = colors.outlineVariant)
                    Text(stringResource(R.string.cooking_timer_stopped_notice), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
        if (favoriteControls != null) item { favoriteControls() }
        item { RecipePrimaryAction(stringResource(R.string.cooking_start_again), { onEvent(CookingEvent.Restart) }) }
    } else {
        item { CookingStepHeading(state, compact) }
        item {
            val recipeId = state.preview?.originalRecipe?.id ?: recipe.id
            StepCard(stepInstruction(step, recipeId), "${state.previewId}|${step.id}", compact, instructionHeight)
            if (chineseUi() && com.group26.aicooking.data.remote.themealdb.CatalogTranslations.needsQuantityReview(recipeId, step.instruction)) {
                Notice(stringResource(R.string.language_recipe_translation_review))
            }
        }
        if (step.timerSeconds != null || state.timer != null) item {
            TimerStatusCard(state.timer?.remainingSeconds ?: step.timerSeconds!!, when (state.timer?.status) {
                null -> stringResource(R.string.cooking_timer_waiting)
                TimerStatus.RUNNING -> stringResource(R.string.cooking_timer_counting)
                TimerStatus.PAUSED -> stringResource(R.string.cooking_timer_paused)
                TimerStatus.CANCELLED -> stringResource(R.string.cooking_timer_cancelled)
                TimerStatus.FINISHED -> stringResource(R.string.cooking_timer_reached)
            }, finished = state.timer?.status == TimerStatus.FINISHED) {
                when (state.timer?.status) {
                    null -> PrimaryAction(stringResource(R.string.cooking_confirm_timer_condition), { onEvent(CookingEvent.StartTimer) }, minHeight = 56.dp)
                    TimerStatus.RUNNING -> {
                        SecondaryAction(stringResource(R.string.cooking_pause_timer), { onEvent(CookingEvent.PauseTimer) })
                        SecondaryAction(stringResource(R.string.cooking_cancel_timer), { onEvent(CookingEvent.CancelTimer) })
                    }
                    TimerStatus.PAUSED -> {
                        PrimaryAction(stringResource(R.string.cooking_resume_timer), { onEvent(CookingEvent.ResumeTimer) })
                        SecondaryAction(stringResource(R.string.cooking_cancel_timer), { onEvent(CookingEvent.CancelTimer) })
                    }
                    TimerStatus.CANCELLED -> PrimaryAction(stringResource(R.string.cooking_restart_timer), { onEvent(CookingEvent.StartTimer) })
                    TimerStatus.FINISHED -> {
                        Text(stringResource(R.string.cooking_timer_not_completion))
                        SecondaryAction(stringResource(R.string.cooking_restart_timer), { onEvent(CookingEvent.StartTimer) })
                    }
                }
            }
        }
        state.preview?.stepSources?.get(step.id)?.let { source -> item {
            Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val colors = MaterialTheme.colorScheme
                val sourceState = stringResource(if (showSource) R.string.detail_expanded else R.string.detail_collapsed)
                Surface(toggleSource, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("cooking-source-toggle").semantics {
                    stateDescription = sourceState
                }, shape = RoundedCornerShape(18.dp), color = colors.primaryContainer.copy(alpha = .4f),
                    contentColor = colors.primary, border = BorderStroke(1.dp, colors.outlineVariant)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(21.dp))
                        Text(stringResource(R.string.cooking_step_source), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Icon(if (showSource) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
                    }
                }
                if (showSource) {
                    CookingToolsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(appLabel(state.preview.source), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                            source.original?.originalQuote?.let {
                                Text(stringResource(R.string.ui_from_the_original, it), style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp))
                            }
                            val location = source.original?.let { localSourceLocation(it.sourceLocation) }
                                ?: stringResource(R.string.review_user_added_step)
                            Text("${appLabel(source.instructionOrigin.label)} · $location", Modifier.testTag("cooking-source"),
                                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            source.original?.durationRange?.let { Text(stringResource(R.string.cooking_original_range, it)) }
                            if (step.timerSeconds != null) Text(stringResource(R.string.cooking_reminder_source, appLabel(source.reminderOrigin.label),
                                source.original?.reminderEvidence?.let { appLabel(it.label) } ?: stringResource(R.string.detail_not_available)))
                        }
                    }
                }
            }
        } }
        if (!chatVisible) {
            if (voiceControls != null) item(key = "cooking-voice-details") { CookingToolsCard { voiceControls() } }
            state.notice?.let { item { Notice(it) } }
        }
        visualPanel()
    }
}

@Composable
private fun CookingToolsCard(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f))) {
        Box(Modifier.padding(14.dp)) { content() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CookingChatSheet(state: CookingUiState, aiState: AiTaskState, onEvent: (CookingEvent) -> Unit,
    onCancelAi: () -> Unit, onRetryAi: () -> Unit, voiceActions: (@Composable () -> Unit)?,
    voiceControls: (@Composable () -> Unit)?, dismiss: () -> Unit) {
    val listState = rememberLazyListState()
    val newest = state.messages.lastOrNull()
    var previousNewest by remember { mutableStateOf(newest?.id) }
    LaunchedEffect(newest?.id) {
        if (newest?.fromUser == true || listState.firstVisibleItemIndex == 0 ||
            listState.layoutInfo.visibleItemsInfo.any { it.key == previousNewest }) listState.scrollToItem(0)
        previousNewest = newest?.id
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), dragHandle = null,
        modifier = Modifier.testTag("cooking-ai-sheet"), containerColor = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
            val compact = maxHeight < 300.dp
            val tight = maxHeight < 156.dp
            val closeButton: @Composable () -> Unit = {
                IconButton(dismiss, Modifier.size(48.dp).testTag("cooking-ai-close")) {
                    Icon(Icons.Default.Close, stringResource(R.string.ui_close_cooking_ai))
                }
            }
            Column(Modifier.fillMaxSize()) {
                if (!tight) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.ui_cooking_ai_step, state.stepIndex + 1), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge)
                    closeButton()
                }
                if (tight) Spacer(Modifier.weight(1f))
                else LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("cooking-chat-list"), state = listState,
                    reverseLayout = true, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (aiState.running || aiState.error != null || state.notice != null) item(key = "chat-status") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (aiState.running || aiState.error != null) AiRequestPanel(aiState, onCancelAi, onRetryAi)
                            state.notice?.let { Notice(it) }
                        }
                    }
                    items(state.messages.asReversed(), key = ChatMessage::id) { message ->
                        val content = if (chineseUi()) message.textZh ?: message.text else message.text
                        ChatBubble(if (message.fromUser) content else appLabel(content), message.fromUser, message.label)
                    }
                    item(key = "chat-controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistChip({ onEvent(CookingEvent.Explain) }, label = { Text(stringResource(R.string.cooking_explain_step)) }, enabled = !aiState.running)
                                AssistChip({ onEvent(CookingEvent.Repeat) }, label = { Text(stringResource(R.string.cooking_repeat_instruction)) })
                            }
                            if (compact) voiceActions?.invoke()
                            voiceControls?.invoke()
                        }
                    }
                }
                val focus = LocalFocusManager.current
                val canSend = state.question.isNotBlank() && !aiState.running
                val send = { if (canSend) { focus.clearFocus(); onEvent(CookingEvent.Send) } }
                Surface(Modifier.fillMaxWidth(), shadowElevation = 6.dp) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!compact) voiceActions?.invoke()
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(state.question, { onEvent(CookingEvent.Question(it)) },
                                Modifier.weight(1f).testTag("cooking-question"),
                                label = { Text(stringResource(R.string.cooking_ask_step_label)) },
                                minLines = 1, maxLines = if (compact) 1 else 4, shape = MaterialTheme.shapes.medium,
                                trailingIcon = {
                                    IconButton(send, Modifier.size(48.dp).testTag("cooking-ai-send"), enabled = canSend) {
                                        Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.cooking_send))
                                    }
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { send() }))
                            if (tight) closeButton()
                        }
                    }
                }
            }
        }
    }
}
