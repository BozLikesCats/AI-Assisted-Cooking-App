package com.group26.aicooking.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class CameraFrame(val bitmap: Bitmap?, val width: Int, val height: Int, val rotationDegrees: Int,
    val sensorTimestampNs: Long, val receivedElapsedNs: Long, val wallClockMs: Long)
data class CameraState(val status: String = "Camera closed", val open: Boolean = false,
    val capturing: Boolean = false, val frame: CameraFrame? = null)
interface CameraCaptureController {
    val state: StateFlow<CameraState>
    fun open(owner: LifecycleOwner, preview: PreviewView?)
    fun capture()
    fun pause()
    fun close()
    fun release()
}

class AndroidCameraCaptureController(context: Context) : CameraCaptureController {
    private val context = context.applicationContext
    override val state = MutableStateFlow(CameraState())
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val takeNext = AtomicBoolean(false)
    @Volatile private var generation = 0L
    private var released = false
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var previewUseCase: Preview? = null

    override fun open(owner: LifecycleOwner, preview: PreviewView?) {
        if (released || preview == null) return
        close()
        val token = generation
        state.value = CameraState("Opening rear camera…")
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (released || token != generation) return@addListener
            try {
                val cameras = future.get()
                if (!cameras.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    state.value = CameraState("No rear camera. Continue manually."); return@addListener
                }
                provider = cameras
                val displayRotation = preview.display?.rotation ?: Surface.ROTATION_0
                val livePreview = Preview.Builder().setTargetRotation(displayRotation).build()
                livePreview.surfaceProvider = preview.surfaceProvider
                val frames = ImageAnalysis.Builder().setTargetRotation(displayRotation)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                frames.setAnalyzer(executor) { image ->
                    var frame: CameraFrame? = null
                    var failed = false
                    try {
                        if (token == generation && takeNext.compareAndSet(true, false)) {
                            val elapsed = SystemClock.elapsedRealtimeNanos()
                            val wall = System.currentTimeMillis()
                            val rotation = image.imageInfo.rotationDegrees
                            val bitmap = image.toBitmap()
                            val crop = image.cropRect
                            val rotated = Bitmap.createBitmap(bitmap, crop.left, crop.top, crop.width(), crop.height(),
                                Matrix().apply { postRotate(rotation.toFloat()) }, true)
                            if (rotated !== bitmap) bitmap.recycle()
                            frame = CameraFrame(rotated, rotated.width, rotated.height, rotation,
                                image.imageInfo.timestamp, elapsed, wall)
                        }
                    } catch (_: Exception) { failed = true }
                    finally { image.close() }
                    val captured = frame
                    if (captured != null || failed) main.post {
                        if (released || token != generation) { captured?.bitmap?.recycle(); return@post }
                        state.value = state.value.copy(capturing = false, frame = captured,
                            status = if (captured != null) "Single frame · memory only · no analysis" else "Frame conversion failed. Try again or continue manually.")
                    }
                }
                previewUseCase = livePreview; analysis = frames
                cameras.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, livePreview, frames)
                state.value = CameraState("Live preview · manual frame · no upload or visual judgement", open = true)
            } catch (_: Exception) { close(); state.value = CameraState("Camera unavailable or busy. Continue manually.") }
        }, ContextCompat.getMainExecutor(context))
    }

    override fun capture() {
        if (state.value.open && !state.value.capturing) {
            takeNext.set(true); state.value = state.value.copy(capturing = true, status = "Waiting for the next frame…")
        }
    }
    private fun stop(status: String) {
        generation++; takeNext.set(false)
        analysis?.clearAnalyzer()
        val useCases = listOfNotNull(analysis, previewUseCase).toTypedArray()
        if (useCases.isNotEmpty()) provider?.unbind(*useCases)
        analysis = null; previewUseCase = null
        state.value = CameraState(status)
    }
    override fun pause() = stop("Camera paused · open manually to resume")
    override fun close() = stop("Camera closed")
    override fun release() { close(); released = true; executor.shutdown() }
}

class FixedCameraCaptureController : CameraCaptureController {
    override val state = MutableStateFlow(CameraState("Camera test double closed"))
    private var frame = 0L
    override fun open(owner: LifecycleOwner, preview: PreviewView?) { state.value = CameraState("Camera test double open · no capture", open = true) }
    override fun capture() {
        if (state.value.open) { frame++; state.value = state.value.copy(status = "Fixed frame metadata · no image captured",
            frame = CameraFrame(null, 2, 2, 0, frame, frame, frame)) }
    }
    override fun pause() { state.value = CameraState("Camera paused · test double") }
    override fun close() { state.value = CameraState("Camera closed · test double") }
    override fun release() = close()
}
