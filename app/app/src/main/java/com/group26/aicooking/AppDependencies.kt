package com.group26.aicooking

import android.content.Context
import com.group26.aicooking.ai.*
import com.group26.aicooking.camera.*
import com.group26.aicooking.voice.*

class AppDependencies(
    val ai: AiGatewayClient,
    val gatewaySettings: GatewaySettings,
    val realDevices: Boolean,
    val createVoice: (Context) -> VoiceController,
    val createCamera: (Context) -> CameraCaptureController,
) {
    companion object {
        fun production(): AppDependencies {
            val settings = GatewaySettings()
            return AppDependencies(HttpsAiGatewayClient(settings), settings, true,
                ::AndroidVoiceController, ::AndroidCameraCaptureController)
        }
        fun fixed() = AppDependencies(FixedAiGatewayClient(), GatewaySettings(), false,
            { FixedVoiceController() }, { FixedCameraCaptureController() })
    }
}

object AppDependencyProvider {
    private val production by lazy { AppDependencies.production() }
    private var test: AppDependencies? = null
    private var testRequired = false
    fun installForTests(dependencies: AppDependencies) {
        require(!dependencies.realDevices && dependencies.ai is FixedAiGatewayClient)
        testRequired = true; test = dependencies
    }
    fun clearTests() { test = null /* Fail closed if an instrumented Activity is launched after cleanup. */ }
    fun current(): AppDependencies = if (testRequired) checkNotNull(test) { "Test dependencies were not installed." } else production
}
