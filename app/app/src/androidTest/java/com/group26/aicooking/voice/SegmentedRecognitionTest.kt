package com.group26.aicooking.voice

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.Manifest
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.Before
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val SEGMENTS_READY = "com.group26.aicooking.test.SEGMENTS_READY"

@SdkSuppress(minSdkVersion = 33)
class SegmentedRecognitionTest {
    @get:Rule val activity = createAndroidComposeRule<ComponentActivity>()
    @Before fun allowRecognitionServicePermissionChecks() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName,
            Manifest.permission.RECORD_AUDIO)
        activity.waitForIdle()
    }
    private fun runRecording(language: VoiceLanguage, mode: String, legacy: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val segmentsReady = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val transcripts = CopyOnWriteArrayList<String>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { segmentsReady.countDown() }
        }
        context.registerReceiver(receiver, IntentFilter(SEGMENTS_READY), Context.RECEIVER_EXPORTED)
        val service = if (legacy) SegmentedTestRecognitionService.Legacy::class.java else SegmentedTestRecognitionService::class.java
        val component = ComponentName(instrumentation.context, service)
        val voice = AndroidVoiceController(context) { SpeechRecognizer.createSpeechRecognizer(it, component) }
        val states = CopyOnWriteArrayList<VoiceState>()
        val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
        instrumentation.runOnMainSync { scope.launch { voice.state.collect { states += it } } }
        try {
            instrumentation.runOnMainSync {
                voice.listen(language) { transcripts += it; finished.countDown() }
            }
            if (!legacy) {
                assertTrue("No segmented callbacks", segmentsReady.await(5, TimeUnit.SECONDS))
                instrumentation.waitForIdleSync()
                assertTrue(voice.state.value.toString(), voice.state.value.listening)
                assertFalse("A pause must not finish the recording", voice.state.value.processing)
                assertFalse("An intermediate pause entered final processing", states.any { it.processing })
                assertTrue(transcripts.isEmpty())
                if (mode == "finish") instrumentation.runOnMainSync { voice.finishListening() }
                if (mode == "cancel") {
                    instrumentation.runOnMainSync { voice.stop() }
                    assertFalse("Cancelled recording delivered late text", finished.await(4, TimeUnit.SECONDS))
                    assertFalse(voice.state.value.listening)
                    return
                }
            }
            assertTrue("No complete transcript", finished.await(5, TimeUnit.SECONDS))
            val expected = if (legacy) "Keep stirring for two minutes." else
                if (language == VoiceLanguage.MANDARIN) "我有番茄，还有鸡蛋。" else "I have tomatoes and eggs."
            assertEquals(listOf(expected), transcripts.toList())
            assertFalse(voice.state.value.listening)
            assertFalse(voice.state.value.error)
        } finally {
            instrumentation.runOnMainSync { voice.close() }
            scope.cancel()
            context.unregisterReceiver(receiver)
        }
    }

    @Test fun sentencePausesKeepBothEnglishAndChineseSegments() {
        for (language in VoiceLanguage.entries) runRecording(language, "automatic")
    }
    @Test fun finishSubmitsAllSegmentsOnce() = runRecording(VoiceLanguage.MANDARIN, "finish")
    @Test fun cancelDiscardsSegmentsAndLateCallbacks() = runRecording(VoiceLanguage.ENGLISH, "cancel")
    @Test fun enginesWithoutSegmentationStillReturnTheirFinalText() = runRecording(VoiceLanguage.ENGLISH, "automatic", legacy = true)
}
