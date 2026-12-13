package com.group26.aicooking

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.camera.view.PreviewView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.*
import com.group26.aicooking.camera.*
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ui.theme.CookingTheme
import java.io.File
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CookingPhotoUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var model: CookingViewModel? = null
    @After fun cleanup() { compose.runOnUiThread { model?.viewModelScope?.cancel() } }

    private class PixelCamera : CameraCaptureController {
        override val state = MutableStateFlow(CameraState())
        private var sequence = 0L
        override fun open(owner: LifecycleOwner, preview: PreviewView?) { state.value = CameraState(open = true) }
        override fun capture() {
            sequence++
            val bitmap = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.rgb((sequence * 70).toInt(), 40, 100))
            state.value = state.value.copy(frame = CameraFrame(bitmap, 80, 60, 0, sequence, sequence,
                System.currentTimeMillis()))
        }
        override fun pause() { state.value = CameraState() }
        override fun close() { state.value = CameraState() }
        override fun release() = close()
    }

    @Test fun capturedPixelsWaitForSendAndTheNextQuestionIncludesHistory() {
        val requests = CopyOnWriteArrayList<AiRequest>()
        val base = AppDependencies.fixed()
        val client = object : AiGatewayClient by base.ai {
            override val cookingVisionEnabled = true
            override val cookingPromptVersion = COOKING_SESSION_PROMPT_VERSION
            override suspend fun askCooking(request: AiRequest): AiReply {
                requests += request
                return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context,
                    "offline-photo-ui", "stop", buildJsonObject {
                        put("message", "Visible changes checked."); put("proposedAction", JsonNull)
                        putJsonArray("memoryQuotes") { }
                    })
            }
        }
        val dependencies = AppDependencies(client, base.modelSettings, false, base.createVoice, { PixelCamera() },
            base.recipes, base.createPreferencesRepository, base.createFavoriteRepository)
        compose.runOnUiThread {
            val vm = CookingViewModel(client)
            model = vm
            val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run {
                open(PrototypeFixtures.normal); checkNotNull(beginSubmission())
            }
            check(vm.acceptPreview(preview) == PreviewAcceptance.ACCEPTED)
            compose.activity.setContent { CookingTheme { LiveCookingRoute(vm, dependencies) } }
        }
        compose.onNodeWithTag("camera-toggle").performScrollTo().performClick()
        compose.onNodeWithTag("camera-open").performScrollTo().performClick()
        compose.onNodeWithTag("camera-capture").performScrollTo().performClick()
        compose.waitUntil(10_000) { model!!.state.value.pendingPhoto != null }
        compose.onNodeWithTag("cooking-photo-remove").assertExists()
        assertTrue(requests.isEmpty())
        compose.onNodeWithTag("cooking-question").performTextInput("Is the colour changing?")
        compose.onNodeWithTag("cooking-ai-send").performClick()
        compose.waitUntil(10_000) { requests.size == 1 && model!!.state.value.pendingPhoto == null }
        val first = requests[0].input.getValue("images").jsonArray.single().jsonObject
        val bytes = Base64.getDecoder().decode(first.getValue("dataBase64").jsonPrimitive.content)
        val pixels = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        assertEquals(80, pixels.width)
        pixels.recycle()

        compose.onNodeWithTag("cooking-ai-close").performClick()
        compose.onNodeWithTag("camera-capture").performScrollTo().performClick()
        compose.waitUntil(10_000) { model!!.state.value.pendingPhoto != null }
        compose.onNodeWithTag("cooking-question").performTextInput("Is it different from before?")
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { screenshot ->
            val target = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
                "cooking-photo-preview.png")
            target.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            screenshot.recycle()
        }
        assertEquals(1, requests.size)
        compose.onNodeWithTag("cooking-ai-send").performClick()
        compose.waitUntil(10_000) { requests.size == 2 && model!!.state.value.pendingPhoto == null }
        val images = requests[1].input.getValue("images").jsonArray.map { it.jsonObject }
        assertEquals(listOf("history", "current"), images.map { it.getValue("role").jsonPrimitive.content })
        assertEquals(first.getValue("imageId"), images[0].getValue("imageId"))
        assertNotEquals(images[0].getValue("dataBase64"), images[1].getValue("dataBase64"))
    }
}
