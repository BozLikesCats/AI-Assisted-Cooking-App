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
fun VoiceControls(dependencies: AppDependencies, inputIdentity: () -> String, onTranscript: (String) -> Unit,
    utterances: List<Pair<String, VoiceUtterance>> = emptyList(), compact: Boolean = false) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val voice = remember(dependencies, lifecycle) { dependencies.createVoice(context.applicationContext) }
    val voiceLanguage = appVoiceLanguage()
    val currentLanguage by rememberUpdatedState(voiceLanguage)
    val state by voice.state.collectAsStateWithLifecycle()
    // Read business state at callback time: an edit may precede the next Compose recomposition.
    val currentIdentity by rememberUpdatedState(inputIdentity)
    val renderedIdentity = inputIdentity()
    val transcript by rememberUpdatedState(onTranscript)
    var round by remember { mutableLongStateOf(0) }
    var pending by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var permissionNotice by remember { mutableStateOf<String?>(null) }
    var showStatus by remember(renderedIdentity) { mutableStateOf(false) }
    fun listen(identity: Pair<Long, String>) {
        if (identity.first != round || identity.second != currentIdentity() || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        val language = currentLanguage
        voice.listen(language) { text ->
            if (language == currentLanguage && identity.first == round && identity.second == currentIdentity() &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) transcript(text)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val identity = pending; pending = null
        if (identity != null && identity.first == round && identity.second == currentIdentity()) {
            if (granted) listen(identity) else permissionNotice = "Microphone denied. Use text input; enable it in Android app settings if needed."
        }
    }
    DisposableEffect(renderedIdentity, voiceLanguage) { round++; pending = null; voice.stop(); onDispose {} }
    PageOperations({}, { round++; pending = null; showStatus = false; voice.stop() })
    DisposableEffect(voice) { onDispose { round++; pending = null; voice.close() } }
    val active = state.listening || state.speaking || pending != null
    val stop = { round++; pending = null; showStatus = false; voice.stop() }
    val start = {
        permissionNotice = null; showStatus = true; round++
        val identity = round to currentIdentity()
        if (!dependencies.realDevices || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen(identity)
        else { pending = identity; permission.launch(Manifest.permission.RECORD_AUDIO) }
    }
    val voiceButtonLabel = when {
        compact && state.listening -> R.string.voice_cancel_recording
        compact && active -> R.string.voice_stop
        else -> R.string.voice_use
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (compact && state.listening && !state.processing) {
            SecondaryAction(stringResource(R.string.voice_finish_recording), voice::finishListening, Modifier.testTag("voice-finish"))
        }
        if (compact && utterances.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(if (active) stop else start, Modifier.testTag(if (active) "voice-stop" else "voice-listen"),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) {
                    Text(stringResource(voiceButtonLabel))
                }
                VoiceReadMenu(utterances, true) { utterance ->
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        round++; pending = null; permissionNotice = null; showStatus = true; voice.speak(utterance)
                    }
                }
            }
        } else {
            SecondaryAction(stringResource(voiceButtonLabel), {
                if (compact && active) stop() else start()
            }, Modifier.testTag(if (compact && active) "voice-stop" else "voice-listen"))
            utterances.forEach { (label, utterance) -> SecondaryAction(label, {
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) { round++; pending = null; voice.speak(utterance) }
            }, enabled = utterance.text.isNotBlank()) }
            if (!compact) SecondaryAction(stringResource(R.string.voice_stop), stop, Modifier.testTag("voice-stop"))
        }
        if (!compact || permissionNotice != null || showStatus) Text(appLabel(permissionNotice ?: state.status),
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
