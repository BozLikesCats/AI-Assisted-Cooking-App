package com.group26.aicooking

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.group26.aicooking.ai.COOKING_IMAGE_LIMIT
import com.group26.aicooking.ai.COOKING_IMAGE_MAX_EDGE
import com.group26.aicooking.camera.CameraFrame
import com.group26.aicooking.camera.encodeCookingPhoto
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CookingPhotoEncoderTest {
    @Test fun realPixelsAreJpegScaledWithinBudgetWithoutRecyclingCameraSource() {
        val bitmap = Bitmap.createBitmap(2600, 1200, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        try {
            val bytes = encodeCookingPhoto(CameraFrame(bitmap, bitmap.width, bitmap.height, 0, 1, 1, 1000))
            assertTrue(bytes.size <= COOKING_IMAGE_LIMIT)
            assertEquals(0xff, bytes[0].toInt() and 0xff)
            assertEquals(0xd8, bytes[1].toInt() and 0xff)
            val decoded = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            try {
                assertTrue(decoded.width <= COOKING_IMAGE_MAX_EDGE && decoded.height <= COOKING_IMAGE_MAX_EDGE)
                assertTrue(decoded.width > decoded.height)
                assertTrue(Color.red(decoded.getPixel(0, 0)) > 240)
                assertFalse(bitmap.isRecycled)
            } finally { decoded.recycle() }
        } finally { bitmap.recycle() }
    }
}
