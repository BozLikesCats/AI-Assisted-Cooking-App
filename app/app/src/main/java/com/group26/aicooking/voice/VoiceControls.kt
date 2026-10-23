package com.group26.aicooking.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.ui.components.*

@Composable
fun VoiceControls(dependencies: AppDependencies, inputIdentity: () -> String, onTranscript: (String) -> Unit,
    utterances: List<Pair<String, String>> = emptyList(), compact: Boolean = false) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val voice = remember(dependencies, lifecycle) { dependencies.createVoice(context.applicationContext) }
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
        voice.listen { text ->
            if (identity.first == round && identity.second == currentIdentity() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) transcript(text)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val identity = pending; pending = null
        if (identity != null && identity.first == round && identity.second == currentIdentity()) {
            if (granted) listen(identity) else permissionNotice = "Microphone denied. Use text input; enable it in Android app settings if needed."
        }
    }
    DisposableEffect(renderedIdentity) { round++; pending = null; voice.stop(); onDispose {} }
    PageOperations({}, { round++; pending = null; showStatus = false; voice.stop() })
    DisposableEffect(voice) { onDispose { round++; pending = null; voice.close() } }
    val active = state.listening || state.speaking || pending != null
    val stop = { round++; pending = null; showStatus = false; voice.stop() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SecondaryAction(if (compact && active) "Stop voice" else "Use voice", {
            if (compact && active) stop() else {
                permissionNotice = null; showStatus = true; round++
                val identity = round to currentIdentity()
                if (!dependencies.realDevices || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen(identity)
                else { pending = identity; permission.launch(Manifest.permission.RECORD_AUDIO) }
            }
        }, Modifier.testTag(if (compact && active) "voice-stop" else "voice-listen"))
        utterances.forEach { (label, text) -> SecondaryAction(label, {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) { round++; pending = null; voice.speak(text) }
        }, enabled = text.isNotBlank()) }
        if (!compact) SecondaryAction("Stop voice", stop, Modifier.testTag("voice-stop"))
        if (!compact || permissionNotice != null || showStatus) Text(permissionNotice ?: state.status, Modifier.testTag("voice-status"))
    }
}
