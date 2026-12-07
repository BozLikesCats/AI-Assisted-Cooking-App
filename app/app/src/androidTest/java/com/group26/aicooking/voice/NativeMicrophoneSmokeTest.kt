package com.group26.aicooking.voice

import android.Manifest
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Opt-in device check: uses the installed recognition engine and microphone, saves no audio. */
@SdkSuppress(minSdkVersion = 33)
class NativeMicrophoneSmokeTest {
    @get:Rule val activity = createAndroidComposeRule<ComponentActivity>()

    @Test fun installedEngineKeepsRecordingAfterStartup() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("realMicrophone") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
        val voice = AndroidVoiceController(context)
        try {
            instrumentation.runOnMainSync { voice.listen(VoiceLanguage.ENGLISH) {} }
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (SystemClock.uptimeMillis() < deadline && !voice.state.value.error &&
                voice.state.value.status != VoiceLanguage.ENGLISH.listeningStatus) Thread.sleep(20)
            assertTrue(voice.state.value.toString(), voice.state.value.status == VoiceLanguage.ENGLISH.listeningStatus)
            Thread.sleep(1_500)
            assertTrue(voice.state.value.toString(), voice.state.value.listening && !voice.state.value.error)
        } finally {
            instrumentation.runOnMainSync { voice.close() }
        }
    }
}
