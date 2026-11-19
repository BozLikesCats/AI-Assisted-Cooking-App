package com.group26.aicooking.ui.cooking

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.unit.dp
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
import com.group26.aicooking.voice.rememberCookingVoice
import com.group26.aicooking.domain.model.TimerStatus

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
    val identity = "${state.previewId}|${state.contextGeneration}"
    CookingScreen(state, VisualPreviewState(), cooking::onEvent, {}, showChat, { showChat = it },
        cooking::dismissChat, aiState = ai,
        favoriteControls = favoriteControls,
        onCancelAi = cooking::cancelAi, onRetryAi = cooking::retryAi,
        onStopVoice = voice.stop.takeIf { voice.active },
        voiceActions = { confirmation -> CookingVoiceActions(voice, confirmation) },
        chatVoiceActions = { CookingVoiceActions(voice, fullStatus = true) },
        devicePanel = { CameraPreviewPanel(dependencies, identity) },
        pageVoiceControls = { CookingVoiceControls(voice, listOf("Read current step" to state.step?.instruction.orEmpty()),
            audio.transcript.takeIf { state.notice != null }) },
        chatVoiceControls = { CookingVoiceControls(voice,
            listOf("Read latest answer" to state.messages.lastOrNull { !it.fromUser && it.label == cooking.aiLabel }?.text.orEmpty()),
            audio.transcript.takeIf { state.notice != null }, showStatus = false) })
}

@Composable
private fun CookingScreen(state: CookingUiState, visual: VisualPreviewState, onEvent: (CookingEvent) -> Unit, onVisual: (VisualEvent) -> Unit,
    showChat: Boolean, onChatVisible: (Boolean) -> Unit, onDismissChat: () -> Unit,
    aiState: AiTaskState = AiTaskState(), onCancelAi: () -> Unit = {}, onRetryAi: () -> Unit = {},
    devicePanel: (@Composable () -> Unit)? = null, pageVoiceControls: (@Composable () -> Unit)? = null,
    chatVoiceControls: (@Composable () -> Unit)? = null, chatVoiceActions: (@Composable () -> Unit)? = null,
    onStopVoice: (() -> Unit)? = null, voiceActions: (@Composable (Boolean) -> Unit)? = null,
    favoriteControls: (@Composable () -> Unit)? = null) {
    var showSource by rememberSaveable(state.previewId, state.step?.id) { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val canOpenChat = state.step != null && !state.completed && state.pending == null
    val chatVisible = canOpenChat && showChat
    val pageVoiceActions = voiceActions.takeUnless { chatVisible }
    LaunchedEffect(state.pending, state.completed) {
        if (state.pending != null || state.completed) onChatVisible(false)
    }
    LaunchedEffect(state.previewId, state.step?.id, state.completed) { listState.scrollToItem(0) }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = state.recipe != null && !state.completed && cookingUsesColumns(maxWidth.value, maxHeight.value, fontScale)
        val compactFooter = maxWidth >= 600.dp && maxHeight < 480.dp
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
                    Box(Modifier.weight(1f)) {
                        ScreenList("cooking-screen", listState, bottomPadding = if (canOpenChat && !columns) 88.dp else 20.dp) {
                            cookingContent(state, onEvent, showSource, { showSource = !showSource }, chatVisible,
                                pageVoiceControls, favoriteControls) {
                                if (!columns) item(key = "device-panel") { if (devicePanel != null) devicePanel() else ObservationPanel(visual, state.recipe!!, onVisual) }
                            }
                        }
                    }
                    if (columns) Box(Modifier.weight(1f)) {
                        ScreenList("visual-screen", bottomPadding = if (canOpenChat) 88.dp else 20.dp) {
                            item { if (devicePanel != null) devicePanel() else ObservationPanel(visual, state.recipe!!, onVisual) }
                        }
                    }
                }
                if (canOpenChat) AiAssistantButton("Open cooking AI", { onChatVisible(true) },
                    Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("cooking-ai-open"))
            }
            if (state.step != null && !state.completed) ActionFooter {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (compactFooter) 8.dp else 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val timer = state.timer
                    val timerSummary = when (timer?.status) {
                        TimerStatus.RUNNING -> " · Timer %02d:%02d".format(timer.remainingSeconds / 60, timer.remainingSeconds % 60)
                        TimerStatus.FINISHED -> " · Timer finished — check your food"
                        else -> ""
                    }
                    if (showFooterProgress) Text("Step ${state.stepIndex + 1} of ${state.recipe!!.steps.size}$timerSummary",
                        Modifier.testTag("cooking-progress").semantics {
                            if (timer?.status == TimerStatus.FINISHED) liveRegion = LiveRegionMode.Polite
                        }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    if (compactFooter && pageVoiceActions != null && state.pending == null) {
                        Row(Modifier.widthIn(max = 760.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { pageVoiceActions(false) }
                            CookingStepButtons(state, onEvent, Modifier.weight(1f))
                        }
                    } else {
                        if (pageVoiceActions != null) {
                            if (state.pending == null) Box(Modifier.widthIn(max = 760.dp).fillMaxWidth()) { pageVoiceActions(false) }
                        } else if (!chatVisible && onStopVoice != null) TextButton(onStopVoice, Modifier.testTag("voice-stop")) { Text("Stop voice") }
                        CookingStepButtons(state, onEvent, Modifier.widthIn(max = 760.dp).fillMaxWidth())
                    }
                }
            }
            if (state.completed && onStopVoice != null) TextButton(onStopVoice,
                Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("voice-stop")) { Text("Stop voice") }
        }
    }
    if (chatVisible) CookingChatSheet(state, aiState, onEvent, onCancelAi, onRetryAi, chatVoiceActions, chatVoiceControls) {
        onChatVisible(false)
        onDismissChat()
    }
    state.pending?.let { action ->
        val startingTimer = action == PendingCookingAction.START_TIMER
        if (startingTimer || voiceActions == null) ConfirmationDialog(state.confirmationTitle, state.confirmationDescription,
            if (startingTimer) "Start timer" else "Confirm", { onEvent(CookingEvent.Confirm) }, { onEvent(CookingEvent.Dismiss) })
        else AlertDialog(onDismissRequest = { onEvent(CookingEvent.Dismiss) },
            modifier = Modifier.safeDrawingPadding().imePadding().testTag("step-confirmation-dialog"),
            properties = androidx.compose.ui.window.DialogProperties(decorFitsSystemWindows = false),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(state.confirmationTitle, style = MaterialTheme.typography.headlineSmall)
                    Text(state.confirmationDescription)
                    voiceActions(true)
                    Text("Say yes or confirm to continue, or no or cancel to stay.", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { TextButton({ onEvent(CookingEvent.Confirm) }) { Text("Confirm") } },
            dismissButton = { TextButton({ onEvent(CookingEvent.Dismiss) }) { Text("Cancel") } })
    }
}

@Composable
private fun CookingStepButtons(state: CookingUiState, onEvent: (CookingEvent) -> Unit, modifier: Modifier) {
    val focus = LocalFocusManager.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (state.stepIndex > 0) OutlinedIconButton({ focus.clearFocus(); onEvent(CookingEvent.Previous) },
            Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Previous step") }
        PrimaryAction(if (state.isLastStep) "Finish cooking" else "Complete step",
            { focus.clearFocus(); onEvent(CookingEvent.Next) }, Modifier.weight(1f).testTag("complete-step"), minHeight = 56.dp)
    }
}

private fun LazyListScope.cookingContent(state: CookingUiState, onEvent: (CookingEvent) -> Unit,
     showSource: Boolean, toggleSource: () -> Unit, chatVisible: Boolean, voiceControls: (@Composable () -> Unit)?,
    favoriteControls: (@Composable () -> Unit)? = null, visualPanel: LazyListScope.() -> Unit = {}) {
    val recipe = state.recipe
    val step = state.step
    if (recipe == null || step == null) item { EmptyState("Choose a recipe first", "Open a recipe and check it before starting.") }
    else if (state.completed) {
        item { PageHeading("Nicely done", "Your cooking session is complete.", recipe.title) }
        item { Notice("Your timer has stopped. This session is kept in memory only.") }
        if (favoriteControls != null) item { favoriteControls() }
        item { PrimaryAction("Start again", { onEvent(CookingEvent.Restart) }) }
    } else {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(recipe.title, style = MaterialTheme.typography.titleLarge)
                Text("Step ${state.stepIndex + 1} of ${recipe.steps.size}", Modifier.testTag("step-counter"), style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator(progress = { (state.stepIndex + 1f) / recipe.steps.size }, modifier = Modifier.fillMaxWidth())
            }
        }
        item { StepCard(step.instruction, "${state.previewId}|${step.id}") }
        if (step.timerSeconds != null) item {
            TimerStatusCard(state.timer?.remainingSeconds ?: step.timerSeconds, when (state.timer?.status) {
                null -> "Waiting for your confirmation"
                TimerStatus.RUNNING -> "Counting down"
                TimerStatus.CANCELLED -> "Cancelled · restart uses the full duration"
                TimerStatus.FINISHED -> "Reminder reached · check and confirm; step unchanged"
            }, finished = state.timer?.status == TimerStatus.FINISHED) {
                when (state.timer?.status) {
                    null -> PrimaryAction("Confirm timer condition", { onEvent(CookingEvent.StartTimer) }, minHeight = 56.dp)
                    TimerStatus.RUNNING -> SecondaryAction("Cancel timer", { onEvent(CookingEvent.CancelTimer) })
                    TimerStatus.CANCELLED -> PrimaryAction("Restart timer", { onEvent(CookingEvent.StartTimer) })
                    TimerStatus.FINISHED -> {
                        Text("The reminder is not proof that cooking is complete. Check the food and confirm when ready.")
                        SecondaryAction("Restart timer", { onEvent(CookingEvent.StartTimer) })
                    }
                }
            }
        }
        state.preview?.stepSources?.get(step.id)?.let { source -> item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(toggleSource, Modifier.testTag("cooking-source-toggle").semantics {
                    stateDescription = if (showSource) "Expanded" else "Collapsed"
                }, shape = MaterialTheme.shapes.medium) {
                    Text("Step source")
                    Icon(if (showSource) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
                }
                if (showSource) {
                    Text(state.preview.source, style = MaterialTheme.typography.bodySmall)
                    Text("${source.instructionOrigin.label} · ${source.original?.sourceLocation ?: "User added, no original sentence"}", Modifier.testTag("cooking-source"), style = MaterialTheme.typography.bodyMedium)
                    source.original?.durationRange?.let { Text("Original range: $it. Your reminder is a separate choice.") }
                    if (step.timerSeconds != null) Text("Reminder: ${source.reminderOrigin.label}; original ${source.original?.reminderEvidence?.label ?: "not provided"}.")
                }
            }
        } }
        if (!chatVisible) {
            if (voiceControls != null) item(key = "cooking-voice-details") { voiceControls() }
            state.notice?.let { item { Notice(it) } }
        }
        visualPanel()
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
                    Icon(Icons.Default.Close, "Close cooking AI")
                }
            }
            Column(Modifier.fillMaxSize()) {
                if (!tight) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Cooking AI · Step ${state.stepIndex + 1}", Modifier.weight(1f).semantics { heading() },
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
                        ChatBubble(message.text, message.fromUser, message.label)
                    }
                    item(key = "chat-controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistChip({ onEvent(CookingEvent.Explain) }, label = { Text("Explain step") }, enabled = !aiState.running)
                                AssistChip({ onEvent(CookingEvent.Repeat) }, label = { Text("Repeat instruction") })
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
                                label = { Text(if (tight) "Ask about step ${state.stepIndex + 1}" else "Ask about this step") },
                                minLines = 1, maxLines = if (compact) 1 else 4, shape = MaterialTheme.shapes.medium,
                                trailingIcon = {
                                    IconButton(send, Modifier.size(48.dp).testTag("cooking-ai-send"), enabled = canSend) {
                                        Icon(Icons.AutoMirrored.Filled.Send, "Send")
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
