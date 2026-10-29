package com.group26.aicooking

import android.content.Context
import com.group26.aicooking.ai.*
import com.group26.aicooking.camera.*
import com.group26.aicooking.voice.*
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository
import com.group26.aicooking.data.local.LocalRepositories
import com.group26.aicooking.data.remote.themealdb.TheMealDbRecipeDataSource
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.repository.UserPreferencesRepository

class AppDependencies(
    val ai: AiGatewayClient,
    val modelSettings: ModelApiSettings,
    val realDevices: Boolean,
    val createVoice: (Context) -> VoiceController,
    val createCamera: (Context) -> CameraCaptureController,
    val recipes: RecipeDataSource,
    val createPreferencesRepository: (Context) -> UserPreferencesRepository,
) {
    companion object {
        fun production(): AppDependencies {
            val settings = ModelApiSettings()
            return AppDependencies(DirectModelAiClient(settings), settings, true,
                ::AndroidVoiceController, ::AndroidCameraCaptureController, TheMealDbRecipeDataSource(),
                { context -> LocalRepositories.create(context.applicationContext).preferences })
        }
        fun fixed(recipes: RecipeDataSource = DemoRecipeDataSource(),
            preferences: UserPreferencesRepository = InMemoryUserPreferencesRepository()) =
            AppDependencies(FixedAiGatewayClient(), ModelApiSettings(), false,
                { FixedVoiceController() }, { FixedCameraCaptureController() }, recipes, { preferences })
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
