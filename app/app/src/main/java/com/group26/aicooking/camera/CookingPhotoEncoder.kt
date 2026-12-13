package com.group26.aicooking.camera

import android.graphics.Bitmap
import com.group26.aicooking.ai.*
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Called off the main thread. Camera frames already have their crop and rotation applied. */
fun encodeCookingPhoto(frame: CameraFrame): ByteArray {
    val source = frame.bitmap?.takeUnless { it.isRecycled }
        ?: throw AiFailure("INVALID_PHOTO", "No image was captured. Please take another photo.")
    var edge = minOf(COOKING_IMAGE_MAX_EDGE, max(source.width, source.height))
    val output = ByteArrayOutputStream()
    while (true) {
        val scale = edge.toFloat() / max(source.width, source.height)
        val scaled = Bitmap.createScaledBitmap(source, max(1, (source.width * scale).roundToInt()),
            max(1, (source.height * scale).roundToInt()), true)
        try {
            for (quality in intArrayOf(85, 70, 55)) {
                output.reset()
                if (scaled.compress(Bitmap.CompressFormat.JPEG, quality, output) && output.size() <= COOKING_IMAGE_LIMIT)
                    return output.toByteArray()
            }
        } finally { if (scaled !== source) scaled.recycle() }
        if (edge <= 320) throw AiFailure("PHOTO_TOO_LARGE", "The photo is too large. Please take another photo.")
        edge = max(320, edge * 3 / 4)
    }
}
