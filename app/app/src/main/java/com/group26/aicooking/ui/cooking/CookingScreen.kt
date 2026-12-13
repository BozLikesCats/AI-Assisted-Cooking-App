package com.group26.aicooking.ui.cooking

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.group26.aicooking.voice.appVoiceLanguage
import com.group26.aicooking.voice.rememberCookingVoice
import com.group26.aicooking.voice.utterance
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.domain.usecase.TimerAlarmResult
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
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(cooking) {
        cooking.alarmPermissionRequests.collect { requirement ->
            if (!dependencies.realDevices) return@collect
            when (requirement) {
                TimerAlarmResult.ALARM_PERMISSION_REQUIRED -> context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:${context.packageName}")))
                TimerAlarmResult.NOTIFICATION_PERMISSION_REQUIRED -> {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
                TimerAlarmResult.SCHEDULED -> Unit
            }
        }
    }
    val state by cooking.state.collectAsStateWithLifecycle()
    val ai by cooking.aiState.collectAsStateWithLifecycle()
    var showChat by rememberSaveable(state.sessionId, state.step?.id) { mutableStateOf(false) }
    val voice = rememberCookingVoice(cooking, dependencies, onQuestionSubmitted = { showChat = true })
    val audio by cooking.voiceState.collectAsStateWithLifecycle()
    val language = appVoiceLanguage()
    val identity = "${state.sessionId}|${state.step?.id}"
    CookingScreen(state, VisualPreviewState(), cooking::onEvent, {}, showChat, { showChat = it },
        cooking::dismissChat, aiState = ai,
        favoriteControls = favoriteControls,
        onCancelAi = cooking::cancelAi, onRetryAi = cooking::retryAi,
        onRemovePhoto = cooking::removePhoto,
        onStopVoice = voice.stop.takeIf { voice.active },
        voiceActions = { confirmation -> CookingVoiceActions(voice, confirmation) },
        chatVoiceActions = { CookingVoiceActions(voice, fullStatus = true) },
        devicePanel = { CameraPreviewPanel(dependencies, identity,
            onCaptured = if (cooking.cookingVisionEnabled) { bytes, time ->
                cooking.attachPhoto(bytes, time); showChat = true
            } else null, captureEnabled = !ai.running) },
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
    onRemovePhoto: () -> Unit = {},
    devicePanel: (@Composable () -> Unit)? = null, pageVoiceControls: (@Composable () -> Unit)? = null,
    chatVoiceControls: (@Composable () -> Unit)? = null, chatVoiceActions: (@Composable () -> Unit)? = null,
    onStopVoice: (() -> Unit)? = null, voiceActions: (@Composable (Boolean) -> Unit)? = null,
    favoriteControls: (@Composable () -> Unit)? = null) {
    val listState = rememberLazyListState()
    val canOpenChat = state.step != null && !state.completed && state.pending == null
    val chatVisible = canOpenChat && showChat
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
        val confirmationMaxHeight = (maxHeight * .6f).coerceAtMost(360.dp)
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
                            cookingContent(state, onEvent, chatVisible,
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
                } else Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (compactFooter) 8.dp else 14.dp),
                    contentAlignment = Alignment.Center) {
                    Row(Modifier.widthIn(max = 760.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        CookingStepButtons(state, onEvent, Modifier.weight(1f))
                        if (canOpenChat) AiAssistantButton(stringResource(R.string.cooking_ask_assistant), { onChatVisible(true) },
                            Modifier.testTag("cooking-ai-open"))
                    }
                }
            }
            if (state.completed && onStopVoice != null) TonalToolButton(stringResource(R.string.voice_stop), onStopVoice,
                { Icon(painterResource(R.drawable.ic_voice_muted), null, Modifier.size(20.dp)) },
                Modifier.fillMaxWidth().testTag("voice-stop"))
        }
    }
    if (chatVisible) CookingChatSheet(state, aiState, onEvent, onCancelAi, onRetryAi, onRemovePhoto, chatVoiceActions, chatVoiceControls) {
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
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (state.stepIndex > 0) FilledTonalIconButton({ focus.clearFocus(); onEvent(CookingEvent.Previous) },
            Modifier.size(60.dp).testTag("previous-step"), shape = RoundedCornerShape(18.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .45f),
                contentColor = MaterialTheme.colorScheme.primary)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cooking_previous_step), Modifier.size(20.dp))
        }
        RecipePrimaryAction(stringResource(if (state.isLastStep) R.string.cooking_finish else R.string.cooking_step_to_next),
            { focus.clearFocus(); onEvent(CookingEvent.Next) }, Modifier.weight(1f).heightIn(min = 60.dp).testTag("complete-step"))
    }
}

private fun LazyListScope.cookingContent(state: CookingUiState, onEvent: (CookingEvent) -> Unit,
    chatVisible: Boolean, voiceControls: (@Composable () -> Unit)?,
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
        if (!step.heatSetting.isNullOrBlank() || !step.completionCue.isNullOrBlank())
            item(key = "cooking-step-cues") { StepCues(step.heatSetting, step.completionCue) }
        if (!step.aiTip.isNullOrBlank()) item(key = "cooking-ai-tip") { AiStepTip(step) }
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
    onCancelAi: () -> Unit, onRetryAi: () -> Unit, onRemovePhoto: () -> Unit, voiceActions: (@Composable () -> Unit)?,
    voiceControls: (@Composable () -> Unit)?, dismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val newest = state.messages.lastOrNull()
    var previousNewest by remember { mutableStateOf(newest?.id) }
    LaunchedEffect(newest?.id) {
        if (newest?.fromUser == true || listState.firstVisibleItemIndex == 0 ||
            listState.layoutInfo.visibleItemsInfo.any { it.key == previousNewest }) listState.scrollToItem(0)
        previousNewest = newest?.id
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), dragHandle = null,
        modifier = Modifier.testTag("cooking-ai-sheet"), containerColor = colors.background) {
        BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight(0.92f), contentAlignment = Alignment.TopCenter) {
            val compact = maxHeight < 400.dp
            val tight = maxHeight < 156.dp
            val closeButton: @Composable () -> Unit = {
                FilledTonalIconButton(dismiss, Modifier.size(48.dp).testTag("cooking-ai-close"),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = colors.primaryContainer.copy(alpha = .55f), contentColor = colors.primary)) {
                    Icon(Icons.Default.Close, stringResource(R.string.ui_close_cooking_ai), Modifier.size(20.dp))
                }
            }
            Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
                if (!tight) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!compact) Image(painterResource(R.drawable.ic_cooking), null, Modifier.size(40.dp).clip(CircleShape))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.cooking_chat_title), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge)
                        state.recipe?.let { recipe ->
                            val step = stringResource(R.string.ui_step_of_2, state.stepIndex + 1, recipe.steps.size)
                            Text(if (compact) step else "${recipeTitle(recipe)} · $step",
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                    closeButton()
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("cooking-chat-list"), state = listState,
                    reverseLayout = true, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.pendingPhoto != null) item(key = "chat-photos") {
                        CookingPhotoAttachments(state, onRemovePhoto, !aiState.running)
                    }
                    if (aiState.running || aiState.error != null || state.notice != null) item(key = "chat-status") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (aiState.running || aiState.error != null) CookingChatRequestPanel(aiState, onCancelAi, onRetryAi)
                            state.notice?.let { Notice(it) }
                        }
                    }
                    items(state.messages.asReversed(), key = ChatMessage::id) { message ->
                        val content = if (chineseUi()) message.textZh ?: message.text else message.text
                        val shown = if (message.photoCount > 0) content + "\n" +
                            stringResource(R.string.cooking_photo_sent_count, message.photoCount) else content
                        ChatBubble(if (message.fromUser) shown else appLabel(shown), message.fromUser, message.label)
                    }
                    if (state.messages.isEmpty()) item(key = "chat-empty") {
                        Surface(Modifier.fillMaxWidth().testTag("cooking-chat-empty"), shape = RoundedCornerShape(20.dp),
                            color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .7f))) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Image(painterResource(R.drawable.ic_cooking), null, Modifier.size(48.dp).clip(CircleShape))
                                Text(stringResource(R.string.cooking_chat_empty), Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                    item(key = "chat-controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (compact) {
                                CookingChatTools(aiState.running, onEvent)
                                voiceActions?.invoke()
                            }
                            voiceControls?.invoke()
                        }
                    }
                }
                val focus = LocalFocusManager.current
                val canSend = state.question.isNotBlank() && !aiState.running
                val send = { if (canSend) { focus.clearFocus(); onEvent(CookingEvent.Send) } }
                Surface(Modifier.fillMaxWidth(), shadowElevation = 6.dp) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!compact) {
                            CookingChatTools(aiState.running, onEvent)
                            voiceActions?.invoke()
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(state.question, { onEvent(CookingEvent.Question(it)) },
                                Modifier.weight(1f).testTag("cooking-question"),
                                label = { Text(stringResource(R.string.cooking_ask_step_label)) },
                                minLines = 1, maxLines = if (compact) 1 else 4, shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface,
                                    unfocusedBorderColor = colors.outlineVariant),
                                trailingIcon = {
                                    FilledTonalIconButton(send, Modifier.size(48.dp).testTag("cooking-ai-send"), enabled = canSend,
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)) {
                                        Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.cooking_send), Modifier.size(20.dp))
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

@Composable
private fun CookingPhotoAttachments(state: CookingUiState, onRemove: () -> Unit, enabled: Boolean) {
    val current = state.pendingPhoto ?: return
    val photos = state.historyPhotos.filter { it.imageId != current.imageId }.takeLast(2) + current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.cooking_photo_send_hint), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            photos.forEach { photo ->
                val bitmap = remember(photo.imageId) {
                    BitmapFactory.decodeByteArray(photo.jpeg, 0, photo.jpeg.size,
                        BitmapFactory.Options().apply { inSampleSize = 4 })
                }
                val label = stringResource(if (photo.imageId == current.imageId) R.string.cooking_photo_current else R.string.cooking_photo_history)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    bitmap?.let { Image(it.asImageBitmap(), label, Modifier.size(64.dp).clip(RoundedCornerShape(8.dp))) }
                    Text(label, style = MaterialTheme.typography.labelSmall)
                }
            }
            IconButton(onRemove, enabled = enabled, modifier = Modifier.testTag("cooking-photo-remove")) {
                Icon(Icons.Default.Close, stringResource(R.string.cooking_photo_remove))
            }
        }
    }
}

@Composable
private fun CookingChatTools(running: Boolean, onEvent: (CookingEvent) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TonalToolButton(stringResource(R.string.cooking_explain_step), { onEvent(CookingEvent.Explain) },
            { Icon(Icons.Default.Info, null, Modifier.size(20.dp)) }, Modifier.weight(1f), enabled = !running)
        TonalToolButton(stringResource(R.string.cooking_repeat_instruction), { onEvent(CookingEvent.Repeat) },
            { Icon(painterResource(R.drawable.ic_voice_message), null, Modifier.size(20.dp)) }, Modifier.weight(1f))
    }
}

@Composable
private fun CookingChatRequestPanel(state: AiTaskState, onCancel: () -> Unit, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.running) {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                color = colors.primaryContainer.copy(alpha = .35f), contentColor = colors.primary) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.cooking_chat_waiting), Modifier.testTag("ai-waiting"),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            TonalToolButton(stringResource(R.string.review_ai_cancel), onCancel,
                { Icon(Icons.Default.Close, null, Modifier.size(20.dp)) }, Modifier.fillMaxWidth())
        }
        state.error?.let {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                color = colors.errorContainer, contentColor = colors.onErrorContainer) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Info, null, Modifier.size(20.dp))
                    Text(appLabel(it), Modifier.weight(1f).testTag("ai-error"), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (state.canRetry) TonalToolButton(stringResource(R.string.review_ai_retry_once), onRetry,
            { Icon(Icons.Default.Refresh, null, Modifier.size(20.dp)) }, Modifier.fillMaxWidth().testTag("ai-retry"))
    }
}
