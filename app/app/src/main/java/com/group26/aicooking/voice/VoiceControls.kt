package com.group26.aicooking.voice

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.group26.aicooking.ui.components.*

@Composable
internal fun appVoiceLanguage(): VoiceLanguage =
    if (chineseUi()) VoiceLanguage.MANDARIN else VoiceLanguage.ENGLISH

@Composable
fun rememberVoiceInput(dependencies: AppDependencies, inputIdentity: () -> String, onTranscript: (String) -> Unit,
    introduction: String? = null, onIntroductionStarted: () -> Unit = {}): VoiceInputUi {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val voice = remember(dependencies, lifecycle) { dependencies.createVoice(context.applicationContext) }
    val voiceLanguage = appVoiceLanguage()
    val currentLanguage by rememberUpdatedState(voiceLanguage)
    val state by voice.state.collectAsStateWithLifecycle()
    // Read business state at callback time: an edit may precede the next Compose recomposition.
    val currentIdentity by rememberUpdatedState(inputIdentity)
    val renderedIdentity = inputIdentity()
    val transcript by rememberUpdatedState(onTranscript)
    var round by remember { mutableLongStateOf(0) }
    var inputEventId by rememberSaveable { mutableLongStateOf(0) }
    var pending by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var grantedStart by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var holding by remember { mutableStateOf(false) }
    var heldTranscript by remember { mutableStateOf<Pair<String, String>?>(null) }
    var permissionNotice by remember { mutableStateOf<String?>(null) }
    var showStatus by remember(renderedIdentity) { mutableStateOf(false) }
    fun listen(identity: Pair<Long, String>) {
        if (identity.first != round || identity.second != currentIdentity() || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        val language = currentLanguage
        voice.listen(language) { text ->
            if (language == currentLanguage && identity.first == round && identity.second == currentIdentity() &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                // A recognition service may deliver the final result more than once.
                round++
                if (holding) heldTranscript = identity.second to text else transcript(text)
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val identity = pending; pending = null
        if (identity != null && identity.first == round && identity.second == currentIdentity()) {
            if (granted) grantedStart = identity else permissionNotice = "Microphone denied. Use text input; enable it in Android app settings if needed."
        }
    }
    // Permission results can arrive before the Activity resumes from the system dialog.
    LaunchedEffect(grantedStart, lifecycleState) {
        if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) grantedStart?.let {
            grantedStart = null
            listen(it)
        }
    }
    DisposableEffect(renderedIdentity, voiceLanguage) { round++; pending = null; grantedStart = null; holding = false; heldTranscript = null; voice.stop(); onDispose {} }
    PageOperations({}, { round++; pending = null; grantedStart = null; holding = false; heldTranscript = null; showStatus = false; voice.stop() })
    DisposableEffect(voice) { onDispose { round++; pending = null; voice.close() } }
    LaunchedEffect(voice, introduction) {
        if (!introduction.isNullOrBlank() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            // Consume the opening before the asynchronous TTS callback, including during recreation.
            onIntroductionStarted()
            round++; pending = null; permissionNotice = null; showStatus = true
            voice.speak(VoiceUtterance(introduction, voiceLanguage))
        }
    }
    val active = holding || state.listening || state.speaking || pending != null || grantedStart != null
    val stop = { round++; pending = null; grantedStart = null; holding = false; heldTranscript = null; showStatus = false; voice.stop() }
    val start = {
        permissionNotice = null; showStatus = true; round++; inputEventId++
        val identity = round to currentIdentity()
        if (!dependencies.realDevices || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen(identity)
        else { pending = identity; permission.launch(Manifest.permission.RECORD_AUDIO) }
    }
    return VoiceInputUi(state, permissionNotice, showStatus, active, start, stop, voice::finishListening,
        holding = holding,
        eventId = inputEventId,
        startHeld = { stop(); holding = true; start() },
        releaseHeld = {
            if (holding) {
                holding = false
                val result = heldTranscript
                heldTranscript = null
                if (pending != null || grantedStart != null) stop()
                else if (result != null && result.first == currentIdentity() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) transcript(result.second)
                else if (voice.state.value.listening) voice.finishListening()
            }
        },
        read = { utterance ->
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                round++; pending = null; permissionNotice = null; showStatus = true; voice.speak(utterance)
            }
        })
}

/** The route owns audio so scrolling input controls out of view cannot interrupt a greeting. */
class VoiceInputUi(val state: VoiceState, val permissionNotice: String?, val showStatus: Boolean, val active: Boolean,
    val start: () -> Unit, val stop: () -> Unit, val finishListening: () -> Unit, val holding: Boolean,
    val startHeld: () -> Unit, val releaseHeld: () -> Unit, val read: (VoiceUtterance) -> Unit, val eventId: Long)

@Composable
fun VoiceControls(ui: VoiceInputUi, utterances: List<Pair<String, VoiceUtterance>> = emptyList(), compact: Boolean = false) {
    val state = ui.state
    val voiceButtonLabel = when {
        compact && state.listening -> R.string.voice_cancel_recording
        compact && ui.active -> R.string.voice_stop
        else -> R.string.voice_use
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (compact && state.listening && !state.processing) {
            SecondaryAction(stringResource(R.string.voice_finish_recording), ui.finishListening, Modifier.testTag("voice-finish"))
        }
        if (compact && utterances.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(if (ui.active) ui.stop else ui.start, Modifier.testTag(if (ui.active) "voice-stop" else "voice-listen"),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) {
                    Text(stringResource(voiceButtonLabel))
                }
                VoiceReadMenu(utterances, true, ui.read)
            }
        } else {
            SecondaryAction(stringResource(voiceButtonLabel), {
                if (compact && ui.active) ui.stop() else ui.start()
            }, Modifier.testTag(if (compact && ui.active) "voice-stop" else "voice-listen"))
            utterances.forEach { (label, utterance) -> SecondaryAction(label, { ui.read(utterance) }, enabled = utterance.text.isNotBlank()) }
            if (!compact) SecondaryAction(stringResource(R.string.voice_stop), ui.stop, Modifier.testTag("voice-stop"))
        }
        if (!compact || ui.permissionNotice != null || ui.showStatus) Text(appLabel(ui.permissionNotice ?: state.status),
            Modifier.testTag("voice-status").semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 共享手动朗读菜单；不创建控制器、不持有录音或播放生命周期。 */
@Composable
fun VoiceReadMenu(utterances: List<Pair<String, VoiceUtterance>>, enabled: Boolean, onRead: (VoiceUtterance) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton({ expanded = true }, Modifier.testTag("voice-read-menu"), enabled = enabled,
            shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.voice_read_aloud)) }
        DropdownMenu(expanded && enabled, { expanded = false }) {
            utterances.filter { it.second.text.isNotBlank() }.forEach { (label, utterance) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; onRead(utterance) })
            }
        }
    }
}
