package com.group26.aicooking.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ApplicationInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.getFeatureConfig
import java.util.concurrent.Executors

interface WakeWordDetector {
    fun start(onDetected: () -> Unit, onError: () -> Unit)
    fun stop(onStopped: () -> Unit = {})
    fun close()
}

class SherpaWakeWordDetector(context: Context) : WakeWordDetector {
    private val appContext = context.applicationContext
    private val diagnostics = appContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var spotter: KeywordSpotter? = null
    @Volatile private var listening = false
    @Volatile private var closed = false
    @Volatile private var generation = 0L

    override fun start(onDetected: () -> Unit, onError: () -> Unit) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed || listening) return
        listening = true
        val token = ++generation
        worker.execute {
            if (closed || !listening || token != generation) return@execute
            var recorder: AudioRecord? = null
            var stream: com.k2fsa.sherpa.onnx.OnlineStream? = null
            var detected = false
            var failed = false
            try {
                if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                    error("Microphone permission is unavailable")
                val detector = spotter ?: createHeyCookieSpotter(appContext).also { spotter = it }
                if (!listening || token != generation || closed) return@execute
                stream = detector.createStream()
                check(stream.ptr != 0L) { "Could not load Hey Cookie keyword" }
                if (!listening || token != generation || closed) return@execute
                val minimum = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT)
                check(minimum > 0) { "Microphone does not support 16 kHz recording" }
                recorder = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO,
                    // Buffer half a second against decoder/GC stalls; reads remain non-blocking.
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 16000))
                check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone could not start" }
                recorder.startRecording()
                if (diagnostics) Log.i(TAG, "Wake recording started")
                val buffer = ShortArray(1600)
                while (listening && token == generation && !closed && !detected) {
                    val count = recorder.read(buffer, 0, buffer.size, AudioRecord.READ_NON_BLOCKING)
                    if (count < 0) error("Microphone read failed: $count")
                    if (count == 0) { Thread.sleep(20); continue }
                    stream.acceptWaveform(FloatArray(count) { buffer[it] / 32768f }, 16000)
                    while (listening && token == generation && !closed && detector.isReady(stream)) {
                        detector.decode(stream)
                        if (detector.getResult(stream).keyword.isNotBlank()) {
                            detected = true
                            if (diagnostics) Log.i(TAG, "Hey Cookie detected")
                            break
                        }
                    }
                }
            } catch (error: Exception) {
                Log.e(TAG, "Wake recording failed", error)
                failed = true
            } catch (error: LinkageError) {
                Log.e(TAG, "Wake library failed", error)
                failed = true
            } finally {
                runCatching { recorder?.stop() }
                recorder?.release()
                stream?.release()
            }
            main.post {
                if (!closed && token == generation) {
                    // A cancelled worker must never switch off a newer listening round.
                    listening = false
                    if (detected) onDetected()
                    else if (failed) onError()
                }
            }
        }
    }

    override fun stop(onStopped: () -> Unit) {
        check(Looper.myLooper() == Looper.getMainLooper())
        listening = false
        generation++
        if (closed) { main.post(onStopped); return }
        worker.execute { main.post(onStopped) }
    }

    override fun close() {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed) return
        closed = true
        listening = false
        generation++
        worker.execute { spotter?.release(); spotter = null }
        worker.shutdown()
    }

}

internal fun createHeyCookieSpotter(context: Context): KeywordSpotter {
    val model = OnlineModelConfig(
        transducer = OnlineTransducerModelConfig(
            encoder = "kws/encoder.int8.onnx",
            decoder = "kws/decoder.int8.onnx",
            joiner = "kws/joiner.int8.onnx",
        ),
        tokens = "kws/tokens.txt",
        modelType = "zipformer2",
        numThreads = 1,
    )
    return KeywordSpotter(context.assets, KeywordSpotterConfig(
        featConfig = getFeatureConfig(16000, 80),
        modelConfig = model,
        keywordsFile = "kws/hey_cookie.txt",
        // Keep softer/quickly spoken paths alive without lowering acoustic confidence.
        maxActivePaths = 8,
        keywordsScore = 3f,
        keywordsThreshold = .35f,
    ))
}

private const val TAG = "HeyCookieWake"

class FixedWakeWordDetector : WakeWordDetector {
    override fun start(onDetected: () -> Unit, onError: () -> Unit) = Unit
    override fun stop(onStopped: () -> Unit) = onStopped()
    override fun close() = Unit
}
