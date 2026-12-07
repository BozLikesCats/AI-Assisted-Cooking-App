package com.group26.aicooking.voice

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.WaveReader
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CookieModelSmokeTest {
    @Test fun detectsSoftAndFastWakeWordsWithoutTriggeringOnSimilarPhrases() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val detector = createHeyCookieSpotter(instrumentation.targetContext)
        try {
            for (file in listOf("hey-cookie", "hey-cookie-fast", "hey-cookie-slow")) {
                val wave = WaveReader.readWave(instrumentation.context.assets, "wake/$file.wav")
                val gains = if (file == "hey-cookie") listOf(1f, .1f) else listOf(1f, .1f, .025f)
                for (gain in gains) {
                    val samples = FloatArray(wave.samples.size) { wave.samples[it] * gain }
                    val detectedAt = detect(detector, samples, wave.sampleRate)
                    assertTrue("Missed $file at gain $gain", detectedAt >= 0)
                    assertTrue("Delayed $file at gain $gain", detectedAt <= samples.size + wave.sampleRate / 2)
                }
            }
            val nearMisses = WaveReader.readWave(instrumentation.context.assets, "wake/near-misses.wav")
            for (gain in listOf(1f, .1f, .025f))
                assertEquals(-1, detect(detector, FloatArray(nearMisses.samples.size) { nearMisses.samples[it] * gain }, nearMisses.sampleRate))
            assertEquals(-1, detect(detector, FloatArray(32000), 16000))
            val random = kotlin.random.Random(26)
            assertEquals(-1, detect(detector, FloatArray(32000) { (random.nextFloat() - .5f) * .04f }, 16000))
        } finally { detector.release() }
    }

    private fun detect(detector: KeywordSpotter, samples: FloatArray, sampleRate: Int): Int {
        val stream = detector.createStream()
        try {
            // A live microphone continues after the phrase; include silence for the model's lookahead.
            val padded = samples.copyOf(samples.size + sampleRate)
            for (offset in padded.indices step 320) {
                val end = minOf(offset + 320, padded.size)
                stream.acceptWaveform(padded.copyOfRange(offset, end), sampleRate)
                while (detector.isReady(stream)) {
                    detector.decode(stream)
                    if (detector.getResult(stream).keyword.isNotBlank()) return end
                }
            }
            return -1
        } finally { stream.release() }
    }

    @Test fun cancelledInitializationCannotDisableNextListeningRound() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val firstPermissionCheck = CountDownLatch(1)
        val releaseFirstCheck = CountDownLatch(1)
        val currentRoundFailed = CountDownLatch(1)
        val permissionChecks = AtomicInteger()
        val context = object : ContextWrapper(instrumentation.targetContext) {
            override fun getApplicationContext(): Context = this
            override fun checkPermission(permission: String, pid: Int, uid: Int): Int {
                if (permissionChecks.getAndIncrement() == 0) {
                    firstPermissionCheck.countDown()
                    check(releaseFirstCheck.await(10, TimeUnit.SECONDS))
                    return PackageManager.PERMISSION_GRANTED
                }
                return PackageManager.PERMISSION_DENIED
            }
        }
        val detector = SherpaWakeWordDetector(context)
        val staleCallbacks = AtomicInteger()
        try {
            instrumentation.runOnMainSync {
                detector.start({ staleCallbacks.incrementAndGet() }, { staleCallbacks.incrementAndGet() })
            }
            assertTrue(firstPermissionCheck.await(5, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                detector.stop()
                detector.start({ staleCallbacks.incrementAndGet() }, { currentRoundFailed.countDown() })
            }
            releaseFirstCheck.countDown()
            assertTrue("A cancelled initializer disabled the new listening round",
                currentRoundFailed.await(5, TimeUnit.SECONDS))
            assertEquals(0, staleCallbacks.get())
        } finally {
            releaseFirstCheck.countDown()
            instrumentation.runOnMainSync { detector.close() }
        }
    }

    @Test fun englishModelAndHeyCookieKeywordLoadOnAndroid() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val spotter = createHeyCookieSpotter(context)
        try {
            val stream = spotter.createStream()
            try {
                assertNotEquals(0L, stream.ptr)
                stream.acceptWaveform(FloatArray(16000), 16000)
                while (spotter.isReady(stream)) spotter.decode(stream)
            } finally {
                stream.release()
            }
        } finally {
            spotter.release()
        }
    }
}
