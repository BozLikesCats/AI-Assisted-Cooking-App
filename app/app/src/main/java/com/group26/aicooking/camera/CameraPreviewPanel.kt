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
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

@Composable
fun CameraPreviewPanel(dependencies: AppDependencies, contextIdentity: String,
    onCaptured: ((ByteArray, Long) -> Unit)? = null, captureEnabled: Boolean = true) {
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
    val captureCallback by rememberUpdatedState(onCaptured)
    LaunchedEffect(state.frame?.sensorTimestampNs, contextIdentity) {
        val frame = state.frame ?: return@LaunchedEffect
        if (captureCallback == null) return@LaunchedEffect
        val identity = contextIdentity
        try {
            val bytes = withContext(Dispatchers.Default) { encodeCookingPhoto(frame) }
            if (identity == currentContext) captureCallback?.invoke(bytes, frame.wallClockMs)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { permissionNotice = "No image was captured. Please take another photo." }
    }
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
        val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
        TonalToolButton(stringResource(R.string.ui_camera_preview), {
            if (expanded) { round++; pending = null; camera.close(); permissionNotice = null }
            expanded = !expanded
        }, { Icon(painterResource(R.drawable.ic_camera_outline), null, Modifier.size(20.dp)) },
            Modifier.fillMaxWidth().testTag("camera-toggle").semantics { stateDescription = expansion })
        if (expanded) {
            if (state.open && view != null) AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth().height(200.dp))
            val status = permissionNotice?.let { appLabel(it) } ?: when (state.status) {
                "Live preview · manual frame · no upload or visual judgement", "Single frame · memory only · no analysis" ->
                    stringResource(R.string.camera_preview_ready)
                else -> appLabel(state.status)
            }
            Text(status, Modifier.testTag("camera-status"), style = MaterialTheme.typography.bodySmall)
            val openLabel = stringResource(R.string.ui_open_camera)
            val captureLabel = stringResource(R.string.ui_capture_one_frame)
            val pauseLabel = stringResource(R.string.ui_pause_camera)
            val closeLabel = stringResource(R.string.ui_close_camera)
            FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = 2,
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TonalToolButton(stringResource(R.string.camera_open_short), {
                    round++; permissionNotice = null
                    val identity = round to currentContext
                    if (!dependencies.realDevices || ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open(identity)
                    else { pending = identity; permission.launch(Manifest.permission.CAMERA) }
                }, { Icon(painterResource(R.drawable.ic_camera_outline), null, Modifier.size(20.dp)) },
                    Modifier.weight(1f).testTag("camera-open").semantics { contentDescription = openLabel }, enabled = !state.open)
                TonalToolButton(stringResource(R.string.camera_capture_short), camera::capture,
                    { Icon(painterResource(R.drawable.ic_capture_frame), null, Modifier.size(20.dp)) },
                    Modifier.weight(1f).testTag("camera-capture").semantics { contentDescription = captureLabel },
                    enabled = state.open && !state.capturing && captureEnabled)
                TonalToolButton(stringResource(R.string.camera_pause_short), { round++; pending = null; camera.pause() },
                    { Icon(painterResource(R.drawable.ic_control_pause), null, Modifier.size(20.dp)) },
                    Modifier.weight(1f).testTag("camera-pause").semantics { contentDescription = pauseLabel })
                TonalToolButton(stringResource(R.string.camera_close_short), { round++; pending = null; camera.close() },
                    { Icon(Icons.Default.Close, null, Modifier.size(20.dp)) },
                    Modifier.weight(1f).testTag("camera-close").semantics { contentDescription = closeLabel })
            }
            state.frame?.let { frame ->
                frame.bitmap?.takeUnless { it.isRecycled }?.let { Image(it.asImageBitmap(), "Temporary captured frame for checking orientation and colour", Modifier.fillMaxWidth().height(200.dp)) }
                Text(stringResource(R.string.camera_capture_ready), Modifier.testTag("camera-frame"), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
