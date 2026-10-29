package com.group26.aicooking.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.ui.components.PageOperations
import com.group26.aicooking.ui.cooking.*
import kotlinx.coroutines.flow.MutableStateFlow

/** 页面持有音频与权限回调；列表中的按钮只调用这些操作，不管理音频生命周期。 */
class CookingVoiceUi(val state: VoiceState, val notice: String?, val active: Boolean,
    val canListen: Boolean, val canRead: Boolean, val listen: () -> Unit, val read: (String) -> Unit, val stop: () -> Unit)

@Composable
fun rememberCookingVoice(cooking: CookingViewModel, dependencies: AppDependencies,
    hasPermission: (() -> Boolean)? = null): CookingVoiceUi {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var voice by remember(dependencies, lifecycle) { mutableStateOf<VoiceController?>(null) }
    val idle = remember { MutableStateFlow(VoiceState()) }
    val deviceState by (voice?.state ?: idle).collectAsStateWithLifecycle()
    val audio by cooking.voiceState.collectAsStateWithLifecycle()
    val business by cooking.state.collectAsStateWithLifecycle()
    val ai by cooking.aiState.collectAsStateWithLifecycle()
    var pendingPermission by remember { mutableStateOf<CookingVoiceRound?>(null) }
    var startedRound by remember { mutableStateOf<Long?>(null) }
    var handledRevision by remember { mutableLongStateOf(-1) }
    var notice by remember { mutableStateOf<String?>(null) }
    var release by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun resumed() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    fun syncStop() {
        val revision = cooking.voiceState.value.revision
        if (handledRevision != revision) {
            handledRevision = revision
            voice?.stop(); startedRound = null
            // 保留尚未返回的系统权限轮次，避免旧授权结果被误配给新一轮申请。
        }
    }
    fun listen(round: CookingVoiceRound) {
        if (!resumed() || !cooking.isVoiceRoundCurrent(round)) return
        val controller = voice ?: return
        startedRound = round.id
        controller.listen { text ->
            if (resumed() && cooking.isVoiceRoundCurrent(round)) {
                cooking.submitVoiceTranscript(round, text)
                syncStop()
                notice = if (cooking.state.value.notice == null) "Voice question submitted. Your typed draft is kept." else null
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val round = pendingPermission
        pendingPermission = null
        if (round != null && cooking.isVoiceRoundCurrent(round)) {
            if (granted && resumed()) listen(round)
            else {
                cooking.stopVoice(); syncStop()
                notice = if (granted) "Voice stopped. Tap Ask by voice when ready."
                    else "Microphone denied. Use text input; enable it in Android app settings if needed."
            }
        }
    }
    PageOperations({
        release = cooking.enterPage()
        cooking.onCookingVisible()
        voice = dependencies.createVoice(context.applicationContext)
        handledRevision = -1
        syncStop()
    }, {
        release?.invoke(); release = null
        startedRound = null; notice = null
        voice?.close(); voice = null
    })

    LaunchedEffect(audio.revision, audio.speech?.id, ai.running, voice) {
        syncStop()
        if (resumed() && voice != null && !cooking.aiState.value.running) {
            cooking.voiceState.value.speech?.let { pending ->
                cooking.takeSpeech(pending.id)?.let { speech -> notice = null; voice?.speak(speech.text) }
            }
        }
    }
    // 无匹配或引擎启动失败没有最终文本回调，必须释放本轮，同时保留具体错误提示。
    LaunchedEffect(deviceState, audio.round?.id, pendingPermission) {
        val round = cooking.voiceState.value.round
        if (round != null && startedRound == round.id && pendingPermission == null && !deviceState.listening) {
            val error = voice?.state?.value?.takeUnless { it.listening }?.status
            if (error != null) { cooking.stopVoice(); syncStop(); notice = error }
        }
    }
    val stop = { cooking.stopVoice(); syncStop(); notice = null }
    return CookingVoiceUi(deviceState, notice, deviceState.listening || deviceState.speaking ||
        pendingPermission?.let(cooking::isVoiceRoundCurrent) == true,
        voice != null && !ai.running && business.pending == null && !business.completed && audio.round == null && pendingPermission == null,
        voice != null && !ai.running && business.pending == null && !business.completed && pendingPermission == null,
        listen = {
            if (resumed() && pendingPermission == null) cooking.beginVoiceQuestion()?.let { round ->
                notice = null; syncStop()
                val granted = hasPermission?.invoke() ?: (!dependencies.realDevices ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                if (granted) listen(round)
                else { pendingPermission = round; permission.launch(Manifest.permission.RECORD_AUDIO) }
            }
        }, read = { text ->
            if (text.isNotBlank() && resumed() && cooking.prepareManualSpeech()) {
                notice = null; syncStop(); voice?.speak(text)
            }
        }, stop = stop)
}

@Composable
fun CookingVoiceControls(ui: CookingVoiceUi, utterances: List<Pair<String, String>>, rejectedTranscript: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(ui.listen, Modifier.testTag("voice-listen"), enabled = ui.canListen,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) { Text("Ask by voice") }
            VoiceReadMenu(utterances, ui.canRead, ui.read)
        }
        Text(ui.notice ?: ui.state.status, Modifier.testTag("voice-status").semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!rejectedTranscript.isNullOrBlank()) SelectionContainer {
            Text(rejectedTranscript, Modifier.testTag("voice-transcript"), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
