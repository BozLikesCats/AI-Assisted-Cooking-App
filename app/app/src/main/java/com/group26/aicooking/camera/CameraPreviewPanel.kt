package com.group26.aicooking.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.ui.components.*

@Composable
fun CameraPreviewPanel(dependencies: AppDependencies, contextIdentity: String) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val camera = remember(dependencies, owner) { dependencies.createCamera(context.applicationContext) }
    val state by camera.state.collectAsStateWithLifecycle()
    val view = remember(dependencies, owner) { if (dependencies.realDevices) PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } else null }
    var round by remember { mutableLongStateOf(0) }
    var pending by remember { mutableStateOf<Pair<Long, String>?>(null) }
    val currentContext by rememberUpdatedState(contextIdentity)
    var permissionNotice by remember { mutableStateOf<String?>(null) }
    fun open(identity: Pair<Long, String>) {
        if (identity.first == round && identity.second == currentContext && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) camera.open(owner, view)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val identity = pending; pending = null
        if (identity != null && identity.first == round && identity.second == currentContext) {
            if (granted) open(identity) else permissionNotice = "Camera denied. Continue manually; enable it in Android app settings if needed."
        }
    }
    DisposableEffect(contextIdentity) { round++; pending = null; camera.close(); onDispose {} }
    PageOperations({}, { round++; pending = null; camera.pause() })
    DisposableEffect(camera) { onDispose { round++; pending = null; camera.release() } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Camera · preview and one frame only")
        Notice("Foreground only. Manual capture stays in memory, is not uploaded or saved, and produces no cooking judgement.")
        if (state.open && view != null) AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth().height(200.dp))
        Text(permissionNotice ?: state.status, Modifier.testTag("camera-status"))
        SecondaryAction("Open camera", {
            round++; permissionNotice = null
            val identity = round to currentContext
            if (!dependencies.realDevices || ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open(identity)
            else { pending = identity; permission.launch(Manifest.permission.CAMERA) }
        }, Modifier.testTag("camera-open"), enabled = !state.open)
        SecondaryAction("Capture one frame", camera::capture, Modifier.testTag("camera-capture"), enabled = state.open && !state.capturing)
        SecondaryAction("Pause camera", { round++; pending = null; camera.pause() }, Modifier.testTag("camera-pause"))
        SecondaryAction("Close camera", { round++; pending = null; camera.close() }, Modifier.testTag("camera-close"))
        state.frame?.let { frame ->
            frame.bitmap?.takeUnless { it.isRecycled }?.let { Image(it.asImageBitmap(), "Temporary captured frame for checking orientation and colour", Modifier.fillMaxWidth().height(200.dp)) }
            Text("${frame.width} × ${frame.height}, rotation applied ${frame.rotationDegrees}°\nSensor ns: ${frame.sensorTimestampNs}\nReceived elapsed ns: ${frame.receivedElapsedNs}\nWall clock ms: ${frame.wallClockMs}", Modifier.testTag("camera-frame"))
        }
    }
}
