package com.group26.aicooking.camera

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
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
        TextButton({
            if (expanded) { round++; pending = null; camera.close(); permissionNotice = null; showDetails = false }
            expanded = !expanded
        }, Modifier.testTag("camera-toggle").semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
            shape = MaterialTheme.shapes.medium) {
            Text(stringResource(R.string.ui_camera_preview))
            Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
        }
        if (expanded) {
            Text(stringResource(R.string.ui_optional_preview_only_captures_stay_in_this_session), style = MaterialTheme.typography.bodySmall)
            if (state.open && view != null) AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth().height(200.dp))
            Text(permissionNotice ?: state.status, Modifier.testTag("camera-status"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({
                    round++; permissionNotice = null
                    val identity = round to currentContext
                    if (!dependencies.realDevices || ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open(identity)
                    else { pending = identity; permission.launch(Manifest.permission.CAMERA) }
                }, Modifier.testTag("camera-open"), enabled = !state.open, shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.ui_open_camera)) }
                OutlinedButton(camera::capture, Modifier.testTag("camera-capture"), enabled = state.open && !state.capturing,
                    shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.ui_capture_one_frame)) }
                TextButton({ round++; pending = null; camera.pause() }, Modifier.testTag("camera-pause"), shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.ui_pause_camera)) }
                TextButton({ round++; pending = null; camera.close() }, Modifier.testTag("camera-close"), shape = MaterialTheme.shapes.medium) { Text(stringResource(R.string.ui_close_camera)) }
            }
            state.frame?.let { frame ->
                frame.bitmap?.takeUnless { it.isRecycled }?.let { Image(it.asImageBitmap(), "Temporary captured frame for checking orientation and colour", Modifier.fillMaxWidth().height(200.dp)) }
                Text(stringResource(R.string.ui_captured_preview, frame.width, frame.height), Modifier.testTag("camera-frame"), style = MaterialTheme.typography.bodySmall)
                TextButton({ showDetails = !showDetails }, Modifier.testTag("camera-details-toggle").semantics {
                    stateDescription = if (showDetails) "Expanded" else "Collapsed"
                }, shape = MaterialTheme.shapes.medium) { Text(stringResource(if (showDetails) R.string.ui_hide_capture_details else R.string.ui_capture_details)) }
                if (showDetails) Text(stringResource(R.string.ui_rotation_applied_nsensor_ns_nreceived_elapsed_ns_nwa, frame.rotationDegrees, frame.sensorTimestampNs, frame.receivedElapsedNs, frame.wallClockMs), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
