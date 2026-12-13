package com.group26.aicooking.ai

import java.util.Base64
import kotlinx.serialization.json.*

/** Compressed pixels belong to one cooking session and step, independently of the camera. */
class CookingPhoto(val imageId: String, val sessionId: String, val previewId: String,
    val stepId: String, val capturedAt: Long, bytes: ByteArray) {
    val jpeg = bytes.copyOf()

    init {
        require(jpeg.isNotEmpty() && jpeg.size <= COOKING_IMAGE_LIMIT && capturedAt > 0)
    }

    fun wire(current: Boolean) = buildJsonObject {
        put("imageId", imageId); put("sessionId", sessionId); put("previewId", previewId)
        put("stepId", stepId); put("capturedAt", capturedAt)
        put("role", if (current) "current" else "history")
        put("mediaType", "image/jpeg")
        put("dataBase64", Base64.getEncoder().encodeToString(jpeg))
    }
}
