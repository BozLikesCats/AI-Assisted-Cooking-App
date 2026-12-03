package com.group26.aicooking.voice

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.ui.components.PageOperations
import com.group26.aicooking.ui.components.appLabel
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.domain.model.TimerStatus
import kotlinx.coroutines.flow.MutableStateFlow

/** 页面持有音频与权限回调；固定区、列表和弹窗仅展示操作。 */
class CookingVoiceUi(val state: VoiceState, val notice: String?, val active: Boolean,
    val canListen: Boolean, val canRead: Boolean, val canConfirm: Boolean,
    val listen: () -> Unit, val confirm: () -> Unit, val read: (VoiceUtterance) -> Unit,
    val finishListening: () -> Unit, val stop: () -> Unit)

@Composable
fun rememberCookingVoice(cooking: CookingViewModel, dependencies: AppDependencies,
    hasPermission: (() -> Boolean)? = null, onQuestionSubmitted: () -> Unit = {}): CookingVoiceUi {
    val context = LocalContext.current
    val timerAlert = remember(dependencies) {
        if (dependencies.realDevices) AndroidTimerAlertPlayer(context.applicationContext) else FixedTimerAlertPlayer()
    }
    DisposableEffect(timerAlert) { onDispose { timerAlert.close() } }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val voiceLanguage = appVoiceLanguage()
    val currentLanguage by rememberUpdatedState(voiceLanguage)
    var voice by remember(dependencies, lifecycle) { mutableStateOf<VoiceController?>(null) }
    var wake by remember(dependencies, lifecycle) { mutableStateOf<WakeWordDetector?>(null) }
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var microphoneGranted by remember { mutableStateOf(false) }
    var wakePermissionAsked by remember { mutableStateOf(false) }
    var wakeFailed by remember { mutableStateOf(false) }
    var wakeHandoff by remember { mutableStateOf(false) }
    var speechHandoff by remember { mutableStateOf(false) }
    val idle = remember { MutableStateFlow(VoiceState()) }
    val deviceState by (voice?.state ?: idle).collectAsStateWithLifecycle()
    val audio by cooking.voiceState.collectAsStateWithLifecycle()
    val business by cooking.state.collectAsStateWithLifecycle()
    LaunchedEffect(foreground, cooking, timerAlert) {
        if (foreground) cooking.timerAlerts.collect { timerId ->
            val current = cooking.state.value.timer
            if (current?.timerId == timerId && current.status == TimerStatus.FINISHED)
                timerAlert.play()
        }
    }
    LaunchedEffect(foreground, business.timer?.timerId, business.timer?.status) {
        if (!foreground || business.timer?.status != TimerStatus.FINISHED)
            timerAlert.stop()
    }
    val ai by cooking.aiState.collectAsStateWithLifecycle()
    var pendingPermission by remember { mutableStateOf<CookingVoiceRound?>(null) }
    var startedRound by remember { mutableStateOf<Long?>(null) }
    var handledRevision by remember { mutableLongStateOf(-1) }
    var notice by remember { mutableStateOf<String?>(null) }
    var release by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmationSpeech by remember { mutableStateOf(false) }
    val showQuestion by rememberUpdatedState(onQuestionSubmitted)

    fun resumed() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    fun permitted() = hasPermission?.invoke() ?: (!dependencies.realDevices ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    fun syncStop() {
        val revision = cooking.voiceState.value.revision
        if (handledRevision != revision) {
            handledRevision = revision
            confirmationSpeech = false
            voice?.stop(); startedRound = null
            // 保留尚未返回的系统权限轮次，禁止旧授权被另一轮复用。
        }
    }
    fun listen(round: CookingVoiceRound) {
        if (!resumed() || !cooking.isVoiceRoundCurrent(round)) return
        val controller = voice ?: return
        val begin = {
            if (voice === controller && resumed() && cooking.isVoiceRoundCurrent(round)) {
                startedRound = round.id
                cooking.onVoiceListening(round)
                val language = currentLanguage
                controller.listen(language) { text ->
                    if (language == currentLanguage && resumed() && cooking.isVoiceRoundCurrent(round)) {
                        val result = cooking.submitVoiceTranscript(round, text)
                        syncStop()
                        notice = when (result) {
                            VoiceSubmission.QUESTION -> {
                                showQuestion()
                                "Voice question submitted. Your typed draft is kept."
                            }
                            VoiceSubmission.COMMAND -> "Voice command received."
                            VoiceSubmission.CONFIRMATION -> "Voice confirmation received."
                            VoiceSubmission.REJECTED -> null
                        }
                    }
                }
            }
        }
        wake?.stop(begin) ?: begin()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        microphoneGranted = granted && permitted()
        val round = pendingPermission
        pendingPermission = null
        if (round != null && cooking.isVoiceRoundCurrent(round)) {
            if (granted && resumed()) listen(round)
            else {
                cooking.stopVoice(); syncStop()
                notice = if (granted) "Voice stopped. Tap Use voice when ready."
                    else "Microphone denied. Use text input; enable it in Android app settings if needed."
            }
        }
    }
    val wakePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        microphoneGranted = granted && permitted()
    }
    PageOperations({
        release = cooking.enterPage()
        cooking.onCookingVisible()
        voice = dependencies.createVoice(context.applicationContext)
        wake = dependencies.createWakeWordDetector(context.applicationContext)
        microphoneGranted = permitted()
        wakeFailed = false
        handledRevision = -1
        syncStop()
    }, {
        release?.invoke(); release = null
        startedRound = null; notice = null
        voice?.close(); voice = null
        wake?.close(); wake = null
        speechHandoff = false
    })
    DisposableEffect(voiceLanguage) {
        onDispose {
            if (startedRound != null || voice?.state?.value?.speaking == true || cooking.voiceState.value.speech != null) {
                cooking.stopVoice(); syncStop()
            }
        }
    }
    // 自动确认暂停即失效，恢复页面时不补播或续听。
    DisposableEffect(lifecycle, cooking) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                foreground = true
                microphoneGranted = permitted()
            }
            if (event == Lifecycle.Event.ON_PAUSE) {
                foreground = false
                wakeHandoff = false
                speechHandoff = false
            }
            if (event == Lifecycle.Event.ON_PAUSE && (confirmationSpeech ||
                    cooking.voiceState.value.round?.purpose == CookingVoicePurpose.CONFIRMATION && pendingPermission == null)) {
                cooking.stopVoice(); syncStop()
                notice = "Voice confirmation stopped. Use the buttons or try again."
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val pendingPlayback = audio.speech?.let { speech ->
        val chinese = speech.textZh ?: appLabel(speech.text).takeIf { it != speech.text }
        speech.id to voiceLanguage.utterance(speech.text, chinese)
    }
    LaunchedEffect(voice, foreground, audio.speech, deviceState.speaking, pendingPermission, speechHandoff) {
        if (voice != null && foreground && dependencies.realDevices && !microphoneGranted &&
            !wakePermissionAsked && audio.speech == null && !deviceState.speaking &&
            !speechHandoff && pendingPermission == null) {
            delay(300)
            if (foreground && !wakePermissionAsked && !permitted() &&
                cooking.voiceState.value.speech == null && voice?.state?.value?.speaking != true) {
                wakePermissionAsked = true
                wakePermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
    val canWake = foreground && microphoneGranted && !wakeFailed && wake != null && voice != null &&
        !ai.running && business.sessionId != null && business.step != null && !business.completed &&
        business.pending == null && audio.round == null && audio.speech == null &&
        startedRound == null && pendingPermission == null && !wakeHandoff && !speechHandoff && !deviceState.listening &&
        !deviceState.processing && !deviceState.speaking && !confirmationSpeech
    LaunchedEffect(audio.revision, pendingPlayback, ai.running, voice, voiceLanguage) {
        syncStop()
        if (!resumed() || cooking.aiState.value.running) return@LaunchedEffect
        val controller = voice ?: return@LaunchedEffect
        val (id, utterance) = pendingPlayback ?: return@LaunchedEffect
        val speech = cooking.takeSpeech(id) ?: return@LaunchedEffect
        notice = null
        confirmationSpeech = speech.purpose == CookingSpeechPurpose.CONFIRMATION
        val speak = {
            if (voice === controller && resumed() && cooking.isSpeechCurrent(speech)) {
                controller.speak(utterance, finished@{ outcome ->
                    speechHandoff = false
                    if (voiceLanguage != currentLanguage || !resumed() || voice !== controller || !cooking.isSpeechCurrent(speech)) return@finished
                    confirmationSpeech = false
                    if (speech.purpose == CookingSpeechPurpose.CONFIRMATION && outcome == SpeechOutcome.COMPLETED && !permitted()) {
                        cooking.voiceFailed("Microphone permission is unavailable. Use the confirmation buttons.")
                        syncStop()
                    } else cooking.onSpeechFinished(speech, outcome)?.let { round ->
                        syncStop()
                        listen(round)
                    }
                })
            } else speechHandoff = false
        }
        speechHandoff = true
        wake?.stop(speak) ?: speak()
    }
    // 转写开始后由控制器等待结果；无最终文本的错误也要释放当前轮次。
    LaunchedEffect(deviceState, audio.round?.id, pendingPermission) {
        val round = cooking.voiceState.value.round ?: return@LaunchedEffect
        if (startedRound != round.id || pendingPermission != null) return@LaunchedEffect
        val current = voice?.state?.value ?: return@LaunchedEffect
        if (current.processing) {
            cooking.onVoiceProcessing(round)
        } else if (!current.listening) {
            if (current.error) {
                cooking.voiceFailed(current.status)
                showQuestion()
            } else cooking.stopVoice()
            syncStop()
            notice = current.status
        }
    }
    val stop = { cooking.stopVoice(); syncStop(); notice = null }
    fun start(confirmation: Boolean) {
        if (!resumed() || pendingPermission != null) return
        val round = if (confirmation) cooking.state.value.confirmationId?.let(cooking::beginVoiceConfirmation)
            else cooking.beginVoiceInput()
        round?.let {
            notice = null; syncStop()
            if (permitted()) listen(it)
            else { pendingPermission = it; permission.launch(Manifest.permission.RECORD_AUDIO) }
        }
    }
    fun finishListening() {
        val controller = voice ?: return
        val round = cooking.voiceState.value.round ?: return
        if (!resumed() || startedRound != round.id || !cooking.isVoiceRoundCurrent(round) ||
            !controller.state.value.listening) return
        cooking.onVoiceProcessing(round)
        controller.finishListening()
    }
    LaunchedEffect(wake, canWake) {
        val detector = wake ?: return@LaunchedEffect
        if (canWake) detector.start(onDetected = {
            if (wake === detector && foreground && permitted() && !cooking.aiState.value.running) {
                wakeHandoff = true
                scope.launch {
                    val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull()
                    try {
                        runCatching { tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 140) }
                        delay(180)
                        if (wake === detector && foreground) start(false)
                    } finally {
                        tone?.release()
                        wakeHandoff = false
                    }
                }
            }
        }, onError = { if (wake === detector) wakeFailed = true })
        else detector.stop()
    }
    val showWakeNotice = deviceState.status == "Voice idle" || deviceState.status == "Voice stopped" ||
        deviceState.status == "Speech finished"
    val wakeNotice = when {
        !showWakeNotice -> null
        wakeFailed && !business.completed -> stringResource(R.string.voice_cookie_unavailable)
        !microphoneGranted && wakePermissionAsked && !business.completed -> stringResource(R.string.voice_cookie_permission)
        canWake -> stringResource(R.string.voice_cookie_waiting)
        else -> null
    }
    return CookingVoiceUi(deviceState, notice ?: business.notice ?: wakeNotice, deviceState.listening || deviceState.speaking ||
        pendingPermission?.let(cooking::isVoiceRoundCurrent) == true,
        voice != null && !ai.running && business.pending == null && !business.completed && audio.round == null && pendingPermission == null,
        voice != null && !ai.running && business.pending == null && !business.completed && pendingPermission == null,
        voice != null && !ai.running && business.hasStepConfirmation && !business.completed && audio.round == null && pendingPermission == null,
        listen = { start(false) }, confirm = { start(true) }, read = { utterance ->
            if (utterance.text.isNotBlank() && resumed() && cooking.prepareManualSpeech()) {
                notice = null; syncStop()
                val controller = voice
                val speak = {
                    if (voice === controller && resumed()) controller?.speak(utterance) { speechHandoff = false }
                    else speechHandoff = false
                    Unit
                }
                speechHandoff = true
                wake?.stop(speak) ?: speak()
            }
        }, finishListening = ::finishListening, stop = stop)
}

@Composable
fun CookingVoiceControls(ui: CookingVoiceUi, utterances: List<Pair<String, VoiceUtterance>>, rejectedTranscript: String?,
    showStatus: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (utterances.any { it.second.text.isNotBlank() }) VoiceReadMenu(utterances, ui.canRead, ui.read)
        if (showStatus) CookingVoiceStatus(ui, "voice-status")
        if (!rejectedTranscript.isNullOrBlank()) SelectionContainer {
            Text(rejectedTranscript, Modifier.testTag("voice-transcript"), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** 同一页面音频控制器对应固定入口或当前弹窗，不在列表内重建。 */
@Composable
fun CookingVoiceActions(ui: CookingVoiceUi, confirmation: Boolean = false, fullStatus: Boolean = false) {
    val focus = LocalFocusManager.current
    val statusTag = when {
        confirmation -> "voice-confirm-status"
        fullStatus -> "voice-status"
        else -> "voice-summary"
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (ui.state.listening) {
                if (!ui.state.processing) VoiceActionButton(stringResource(R.string.voice_finish_recording), ui.finishListening,
                    Modifier.weight(1f).testTag("voice-finish"))
                else Spacer(Modifier.weight(1f))
            } else {
                VoiceActionButton(stringResource(if (confirmation) R.string.voice_confirm else R.string.voice_use),
                    { focus.clearFocus(); if (confirmation) ui.confirm() else ui.listen() },
                    Modifier.weight(1f).testTag(if (confirmation) "voice-confirm-listen" else "voice-listen"),
                    enabled = if (confirmation) ui.canConfirm else ui.canListen)
            }
            VoiceActionButton(stringResource(R.string.voice_stop), ui.stop,
                Modifier.weight(1f).testTag("voice-stop"), enabled = ui.active, icon = R.drawable.ic_voice_muted)
        }
        CookingVoiceStatus(ui, statusTag)
    }
}

@Composable
internal fun VoiceActionButton(label: String, onClick: () -> Unit, modifier: Modifier,
    enabled: Boolean = true, icon: Int = R.drawable.ic_voice_mic, highlighted: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val buttonColor by animateColorAsState(
        colors.primaryContainer.copy(alpha = if (highlighted) 1f else .55f), label = "voice action")
    FilledTonalButton(onClick, modifier.heightIn(min = 56.dp), enabled = enabled,
        shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = buttonColor, contentColor = colors.primary,
            disabledContainerColor = colors.primaryContainer.copy(alpha = .25f),
            disabledContentColor = colors.primary.copy(alpha = .38f))) {
        Icon(painterResource(icon), null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CookingVoiceStatus(ui: CookingVoiceUi, tag: String) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        color = if (ui.state.error) colors.errorContainer else colors.surfaceVariant.copy(alpha = .35f),
        contentColor = if (ui.state.error) colors.onErrorContainer else colors.onSurfaceVariant) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ui.state.processing) CircularProgressIndicator(Modifier.padding(top = 2.dp).size(16.dp), strokeWidth = 2.dp)
            else Icon(painterResource(when {
                ui.state.error -> R.drawable.ic_voice_muted
                ui.state.speaking -> R.drawable.ic_voice_message
                else -> R.drawable.ic_voice_mic
            }), null, Modifier.padding(top = 1.dp).size(18.dp))
            Text(appLabel(ui.notice ?: ui.state.status), Modifier.weight(1f).testTag(tag)
                .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall)
        }
    }
}
