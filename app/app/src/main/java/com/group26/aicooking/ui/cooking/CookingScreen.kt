package com.group26.aicooking.ui.cooking

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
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
import com.group26.aicooking.voice.VoiceControls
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

@Composable
fun BindVisualContext(state: CookingUiState, visual: VisualPreviewViewModel) {
    val context = state.visualContext()
    LaunchedEffect(context) { visual.bind(context) }
}

/** Used by both the real route and isolated whole-page fixtures. */
@Composable
fun CookingRoute(cooking: CookingViewModel, visual: VisualPreviewViewModel) {
    val state by cooking.state.collectAsStateWithLifecycle()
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
    }, visual::onEvent, aiState = ai, aiLabel = cooking.aiLabel, onCancelAi = cooking::cancelAi, onRetryAi = cooking::retryAi)
}

@Composable
fun LiveCookingRoute(cooking: CookingViewModel, dependencies: AppDependencies, savedControls: (@Composable () -> Unit)? = null) {
    val state by cooking.state.collectAsStateWithLifecycle()
    val ai by cooking.aiState.collectAsStateWithLifecycle()
    AiPageOperations(cooking::enterPage)
    PageOperations(cooking::onCookingVisible, {})
    val identity = "${state.previewId}|${state.contextGeneration}"
    CookingScreen(state, VisualPreviewState(), cooking::onEvent, {}, aiState = ai, aiLabel = cooking.aiLabel,
        onCancelAi = cooking::cancelAi, onRetryAi = cooking::retryAi,
        devicePanel = { CameraPreviewPanel(dependencies, identity) }, savedControls = savedControls,
        voiceControls = { VoiceControls(dependencies, {
            cooking.state.value.let { "${it.previewId}|${it.contextGeneration}|${it.inputRevision}" }
        },
            { cooking.onEvent(CookingEvent.Question(it)) }, listOf("Read current step" to state.step?.instruction.orEmpty(),
                "Read latest answer" to state.messages.lastOrNull { !it.fromUser && it.label == cooking.aiLabel }?.text.orEmpty()), compact = true) })
}

@Composable
fun CookingScreen(state: CookingUiState, visual: VisualPreviewState, onEvent: (CookingEvent) -> Unit, onVisual: (VisualEvent) -> Unit,
    aiState: AiTaskState = AiTaskState(), aiLabel: String = "Fixed AI sample", onCancelAi: () -> Unit = {}, onRetryAi: () -> Unit = {},
    devicePanel: (@Composable () -> Unit)? = null, voiceControls: (@Composable () -> Unit)? = null,
    savedControls: (@Composable () -> Unit)? = null) {
    var showHistory by rememberSaveable(state.previewId, state.step?.id) { mutableStateOf(false) }
    var showSource by rememberSaveable(state.previewId, state.step?.id) { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val focus = LocalFocusManager.current
    LaunchedEffect(state.previewId, state.step?.id, state.completed) { listState.scrollToItem(0) }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = state.recipe != null && !state.completed && cookingUsesColumns(maxWidth.value, maxHeight.value, fontScale)
        val root = Modifier.fillMaxSize().testTag("cooking-layout").semantics {
            this[CookingLayoutMode] = if (columns) "side-by-side" else "single-column"
            this[CookingRootWidth] = maxWidth.value
            this[CookingRootHeight] = maxHeight.value
            this[CookingFontScale] = fontScale
        }
        Column(root) {
            Row(Modifier.weight(1f)) {
                Box(Modifier.weight(1f)) {
                    ScreenList("cooking-screen", listState) {
                        cookingContent(state, onEvent, showHistory, { showHistory = !showHistory },
                            showSource, { showSource = !showSource }, aiState, aiLabel, onCancelAi, onRetryAi, voiceControls) {
                            if (!columns) item(key = "device-panel") { if (devicePanel != null) devicePanel() else ObservationPanel(visual, state.recipe!!, onVisual) }
                        }
                        if (savedControls != null) item(key = "cooking-saved") { savedControls() }
                    }
                }
                if (columns) Box(Modifier.weight(1f)) {
                    ScreenList("visual-screen") { item { if (devicePanel != null) devicePanel() else ObservationPanel(visual, state.recipe!!, onVisual) } }
                }
            }
            if (state.step != null && !state.completed) Surface(shadowElevation = 6.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val timer = state.timer
                    val timerSummary = when (timer?.status) {
                        TimerStatus.RUNNING -> " · Timer %02d:%02d".format(timer.remainingSeconds / 60, timer.remainingSeconds % 60)
                        TimerStatus.FINISHED -> " · Timer finished — check your food"
                        else -> ""
                    }
                    Text("Step ${state.stepIndex + 1} of ${state.recipe!!.steps.size}$timerSummary",
                        Modifier.testTag("cooking-progress").semantics {
                            if (timer?.status == TimerStatus.FINISHED) liveRegion = LiveRegionMode.Polite
                        }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.widthIn(max = 760.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (state.stepIndex > 0) OutlinedIconButton({ focus.clearFocus(); onEvent(CookingEvent.Previous) },
                            Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Previous step") }
                        PrimaryAction(if (state.isLastStep) "Finish cooking" else "Complete step",
                            { focus.clearFocus(); onEvent(CookingEvent.Next) }, Modifier.weight(1f).testTag("complete-step"), minHeight = 56.dp)
                    }
                }
            }
        }
    }
    state.pending?.let { action ->
        val startingTimer = action == PendingCookingAction.START_TIMER
        val title = when (action) {
            PendingCookingAction.NEXT -> "Have you completed this step?"
            PendingCookingAction.PREVIOUS -> "Return to the previous step?"
            PendingCookingAction.START_TIMER -> "Is the starting condition met?"
            PendingCookingAction.FINISH -> "Have you finished the final step?"
        }
        val description = if (startingTimer) state.step?.startCondition.orEmpty() + " The countdown starts after you confirm."
            else if (state.timer?.status == TimerStatus.RUNNING) "Continuing will cancel the active timer."
            else "Your step changes only after you confirm."
        ConfirmationDialog(title, description, if (startingTimer) "Start timer" else "Confirm",
            { onEvent(CookingEvent.Confirm) }, { onEvent(CookingEvent.Dismiss) })
    }
}

private fun LazyListScope.cookingContent(state: CookingUiState, onEvent: (CookingEvent) -> Unit,
    showHistory: Boolean, toggleHistory: () -> Unit, showSource: Boolean, toggleSource: () -> Unit, aiState: AiTaskState, aiLabel: String,
    onCancelAi: () -> Unit, onRetryAi: () -> Unit, voiceControls: (@Composable () -> Unit)?, visualPanel: LazyListScope.() -> Unit = {}) {
    val recipe = state.recipe
    val step = state.step
    if (recipe == null || step == null) item { EmptyState("Choose a recipe first", "Open a recipe and check it before starting.") }
    else if (state.completed) {
        item { PageHeading("Nicely done", "Your cooking session is complete.", recipe.title) }
        item { Notice("Your timer has stopped. This session is kept in memory only.") }
        item { PrimaryAction("Start again", { onEvent(CookingEvent.Restart) }) }
    } else {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(recipe.title, style = MaterialTheme.typography.titleLarge)
                Text("Step ${state.stepIndex + 1} of ${recipe.steps.size}", Modifier.testTag("step-counter"), style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator(progress = { (state.stepIndex + 1f) / recipe.steps.size }, modifier = Modifier.fillMaxWidth())
            }
        }
        item { StepCard(step.instruction) }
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
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Need a hand?", style = MaterialTheme.typography.titleLarge)
                Text("$aiLabel · Ask about the current step.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip({ onEvent(CookingEvent.Explain) }, label = { Text("Explain step") }, enabled = !aiState.running)
                    AssistChip({ onEvent(CookingEvent.Repeat) }, label = { Text("Repeat instruction") })
                }
            }
        }
        if (aiState.running || aiState.error != null) item { AiRequestPanel(aiState, onCancelAi, onRetryAi) }
        if (state.messages.size > 2) item { SecondaryAction(if (showHistory) "Hide older messages" else "Show older messages (${state.messages.size - 2})", toggleHistory) }
        val visible = if (showHistory) state.messages else state.messages.takeLast(2)
        visible.forEachIndexed { index, message -> item(key = "message-$index") { ChatBubble(message.text, message.fromUser, message.label) } }
        item(key = "question-composer") {
            val focus = LocalFocusManager.current
            val canSend = state.question.isNotBlank() && !aiState.running
            val send = { if (canSend) { focus.clearFocus(); onEvent(CookingEvent.Send) } }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(state.question, { onEvent(CookingEvent.Question(it)) }, Modifier.fillMaxWidth().testTag("cooking-question"),
                    label = { Text("Ask about this step") }, minLines = 1, maxLines = 4, shape = MaterialTheme.shapes.medium,
                    trailingIcon = { IconButton(send, enabled = canSend) { Icon(Icons.AutoMirrored.Filled.Send, "Send") } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }))
                if (voiceControls != null) voiceControls() else SecondaryAction("Use voice", { onEvent(CookingEvent.Voice) })
            }
        }
        state.notice?.let { item { Notice(it) } }
        visualPanel()
    }
}
