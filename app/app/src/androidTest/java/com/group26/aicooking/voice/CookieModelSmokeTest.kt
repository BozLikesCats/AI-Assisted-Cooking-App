package com.group26.aicooking.voice

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CookieModelSmokeTest {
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
