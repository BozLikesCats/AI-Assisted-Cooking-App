package com.group26.aicooking

import android.content.res.Configuration
import android.graphics.Bitmap
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.*
import com.group26.aicooking.camera.FixedCameraCaptureController
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.CookingApp
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.prototype.PrototypeFixtures
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ui.theme.CookingTheme
import com.group26.aicooking.voice.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Synthetic speech and terminal HTTP only; actual CookingApp/ViewModel/direct client, never live model/audio. */
class CookingVoiceUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val settings = ModelApiSettings()
    private data class Script(val code: Int, val text: String, val gate: CountDownLatch?)
    private val scripts = ConcurrentLinkedQueue<Script>()
    private val gates = mutableListOf<CountDownLatch>()
    private val calls = CopyOnWriteArrayList<Call>()
    private val inputs = CopyOnWriteArrayList<JsonObject>()
    private val spoken = CopyOnWriteArrayList<String>()
    private val speechTags = CopyOnWriteArrayList<String>()
    private val recognitionTags = CopyOnWriteArrayList<String>()
    private val voices = CopyOnWriteArrayList<ControlledVoice>()
    private val wakeDetectors = CopyOnWriteArrayList<ControlledWakeWordDetector>()
    private val listens = AtomicInteger()
    private val unexpected = AtomicInteger()
    private var standaloneModel: CookingViewModel? = null
    private var originalResourceConfiguration: Configuration? = null
    private val transport = OkHttpClient.Builder().dns(object : Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> = throw IOException("Offline voice test forbids DNS")
    }).addInterceptor { chain ->
        val wire = okio.Buffer().also { checkNotNull(chain.request().body).writeTo(it) }.readUtf8()
        val messages = AiResponseParser.json.parseToJsonElement(wire).jsonObject.getValue("messages").jsonArray
        val input = AiResponseParser.json.parseToJsonElement(messages[1].jsonObject.getValue("content").jsonPrimitive.content).jsonObject
        if ("draftRevision" in input && "question" !in input) return@addInterceptor emptyChecklistResponse(chain)
        val script = scripts.poll() ?: run { unexpected.incrementAndGet(); throw IOException("Unscripted synthetic HTTP request") }
        inputs += input
        calls += chain.call()
        if (script.gate != null && !script.gate.await(30, TimeUnit.SECONDS)) throw IOException("Synthetic response gate timeout")
        val body = buildJsonObject {
            put("model", "synthetic-voice-model")
            putJsonArray("choices") { add(buildJsonObject {
                put("finish_reason", "stop"); putJsonObject("message") { put("content", buildJsonObject {
                    put("message", script.text); put("proposedAction", JsonNull)
                }.toString()) }
            }) }
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(script.code)
            .message("Synthetic response").body(body.toString().toResponseBody("application/json".toMediaType())).build()
        // Terminal interceptor: never chain.proceed, never DNS or sockets.
    }.build()
    private val dependencies = AppDependencies(DirectModelAiClient(settings, transport), settings, false,
        { ControlledVoice().also(voices::add) }, { FixedCameraCaptureController() }, DemoRecipeDataSource(),
            { com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository() },
            { com.group26.aicooking.data.demo.InMemoryFavoriteRepository() },
            createWakeWordDetector = { ControlledWakeWordDetector().also(wakeDetectors::add) })
    private val vm get() = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
    private val voice get() = voices.last()
    @Before fun useProductionWindowBehavior() {
        setHardwareKeyboardIme(false)
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }
    private inner class ControlledVoice : VoiceController {
        override val state = MutableStateFlow(VoiceState("Synthetic voice · no audio"))
        var result: ((String) -> Unit)? = null
        var recognitionFinishes = 0
        var stops = 0
        var closed = false
        var failNextSpeech = false
        var completion: ((SpeechOutcome) -> Unit)? = null
        override fun listen(language: VoiceLanguage, onText: (String) -> Unit) {
            recognitionTags += checkNotNull(recognitionIntent(language).getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
            result = onText; listens.incrementAndGet(); state.value = VoiceState("Synthetic listening", listening = true)
        }
        override fun finishListening() {
            recognitionFinishes++
            state.value = VoiceState("Processing speech…", listening = true, processing = true)
        }
        override fun speak(utterance: VoiceUtterance, onFinished: (SpeechOutcome) -> Unit) {
            val text = utterance.text
            spoken += text
            speechTags += utterance.language.tag
            completion = onFinished
            state.value = if (failNextSpeech) {
                failNextSpeech = false; VoiceState("Synthetic TTS playback failed. Read the text on screen.")
            } else if (text.length > android.speech.tts.TextToSpeech.getMaxSpeechInputLength())
                VoiceState("Text is too long for one utterance. Read the text on screen.")
            else VoiceState("Synthetic speaking · no audio", speaking = true)
            if (!state.value.speaking) {
                val callback = completion; completion = null
                callback?.invoke(SpeechOutcome.FAILED)
            }
        }
        override fun stop() {
            stops++; state.value = VoiceState("Synthetic voice stopped")
            val callback = completion; completion = null; callback?.invoke(SpeechOutcome.CANCELLED)
        }
        override fun close() { closed = true; stop() }
        fun finish(outcome: SpeechOutcome = SpeechOutcome.COMPLETED) {
            state.value = VoiceState(if (outcome == SpeechOutcome.FAILED) "Synthetic TTS playback failed. Use the buttons." else "Synthetic speech finished")
            val callback = completion; completion = null; callback?.invoke(outcome)
        }
        fun final(text: String, duplicate: Boolean = false) {
            state.value = VoiceState("Synthetic final result")
            checkNotNull(result)(text); if (duplicate) checkNotNull(result)(text)
        }
    }
    private class ControlledWakeWordDetector : WakeWordDetector {
        var armed = false
        private var detected: (() -> Unit)? = null
        override fun start(onDetected: () -> Unit, onError: () -> Unit) {
            armed = true
            detected = onDetected
        }
        override fun stop(onStopped: () -> Unit) {
            armed = false
            detected = null
            onStopped()
        }
        override fun close() { armed = false; detected = null }
        fun detect() {
            if (armed) {
                armed = false
                detected?.invoke()
            }
        }
    }
    @After fun cleanup() {
        originalResourceConfiguration?.let { configuration -> compose.runOnUiThread {
            val resources = compose.activity.resources
            resources.updateConfiguration(configuration, resources.displayMetrics)
        } }
        setHardwareKeyboardIme(false)
        gates.forEach { it.countDown() }
        compose.runOnUiThread { settings.clear(); standaloneModel?.viewModelScope?.cancel(); voices.forEach { it.close() } }
        transport.dispatcher.executorService.shutdown()
        assertTrue(transport.dispatcher.executorService.awaitTermination(5, TimeUnit.SECONDS))
        transport.connectionPool.evictAll(); assertEquals(0, unexpected.get())
    }
    private fun enqueue(code: Int = 200, text: String = "Synthetic voice answer", delayed: Boolean = false): CountDownLatch? {
        val gate = if (delayed) CountDownLatch(1).also(gates::add) else null
        scripts.add(Script(code, text, gate)); return gate
    }
    private fun configureSyntheticModel() = compose.runOnUiThread {
        settings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, "st-synthetic-voice-only", System.currentTimeMillis() / 1000 + 1200)
    }
    private fun show(configure: Boolean = true) {
        if (configure) configureSyntheticModel()
        compose.setContent { CookingTheme { CookingApp(dependencies) } }
        openSampleCooking()
    }
    private fun openSampleCooking() {
        val previousSpeechCount = spoken.size
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().isNotEmpty() }
        // Voice cases use an in-memory synthetic key.
        assertEquals(0, calls.size)
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup")); compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("start-cooking").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("start-cooking").performClick(); compose.confirmReviewAndStart()
        compose.waitUntil(5000) { spoken.size == previousSpeechCount + 1 }
    }

    @Test fun cookieWakeWordStartsVoiceInputAndRearmsAfterCancellation() {
        show()
        compose.openCookingChat()
        compose.onNodeWithTag("voice-stop").assertIsDisplayed().assertIsEnabled()
        val startBounds = compose.onNodeWithTag("voice-listen").getUnclippedBoundsInRoot()
        val stopBounds = compose.onNodeWithTag("voice-stop").getUnclippedBoundsInRoot()
        assertTrue(startBounds.right <= stopBounds.left)
        assertEquals(startBounds.top.value, stopBounds.top.value, .5f)
        compose.runOnUiThread { voice.finish() }
        compose.onNodeWithTag("voice-stop").assertIsNotEnabled()
        compose.waitUntil(5000) { wakeDetectors.lastOrNull()?.armed == true }
        compose.runOnUiThread { wakeDetectors.last().detect() }
        compose.waitUntil(5000) { voice.state.value.listening && vm.voiceState.value.round != null }
        compose.onNodeWithTag("voice-stop").performClick()
        compose.waitUntil(5000) { wakeDetectors.last().armed }
    }

    @Test fun recognitionUsesTheAppLanguageOnBothPagesAndDiscardsOldLanguageResults() {
        for (language in VoiceLanguage.entries) {
            val intent = recognitionIntent(language)
            assertEquals(language.tag, intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
            assertFalse(intent.getBooleanExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, false))
            assertFalse(intent.hasExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH))
        }
        val locale = mutableStateOf(Locale.SIMPLIFIED_CHINESE)
        configureSyntheticModel()
        setContentWithAppLocale(locale)

        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-assistant-toggle"))
        compose.onNodeWithTag("ingredient-assistant-toggle").performClick()
        compose.runOnIdle { voice.finish() }
        fun recognizeIngredients(text: String) {
            compose.scrollToNode("ingredients-screen", hasTestTag("voice-listen"))
            compose.onNodeWithTag("voice-listen").performClick()
            compose.runOnUiThread { voice.final(text) }
            compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-description"))
            compose.onNodeWithTag("ingredient-description").assertTextContains(text)
        }
        recognizeIngredients("我有番茄和鸡蛋")
        compose.runOnIdle { locale.value = Locale.US }
        recognizeIngredients("I have tomatoes and eggs")

        compose.onNodeWithTag("nav-recipes").performClick()
        compose.runOnIdle { locale.value = Locale.SIMPLIFIED_CHINESE }
        openSampleCooking()
        enqueue(); ask()
        compose.runOnUiThread { voice.final("这一步要煮多久") }
        settled()
        assertEquals("这一步要煮多久", inputs.single().getValue("question").jsonPrimitive.content)
        compose.runOnIdle { voice.finish() }

        val oldMandarinResult = ask()
        compose.runOnIdle { locale.value = Locale.US }
        compose.waitUntil(5000) { vm.voiceState.value.round == null }
        compose.runOnIdle { oldMandarinResult("这是旧录音") }
        assertEquals(1, calls.size)
        enqueue(); ask()
        compose.runOnUiThread { voice.final("How long should this cook?") }
        settled()
        assertEquals("How long should this cook?", inputs.last().getValue("question").jsonPrimitive.content)
        assertEquals(listOf("zh-CN", "en-US", "zh-CN", "zh-CN", "en-US"), recognitionTags.toList())
    }

    @Test fun ingredientGreetingDoesNotReplayAfterReopeningOrRestoration() {
        val client = object : AiGatewayClient by dependencies.ai {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION
        }
        val app = AppDependencies(client, settings, false, dependencies.createVoice, dependencies.createCamera, dependencies.recipes,
            dependencies.createPreferencesRepository, dependencies.createFavoriteRepository)
        val restoration = StateRestorationTester(compose)
        restoration.setContent { CookingTheme { CookingApp(app) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("nav-whatcanicook").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        compose.waitUntil(5000) { spoken.size == 1 }
        val greeting = spoken.single()
        compose.onNodeWithTag("ingredient-cookie-greeting").assertTextEquals(greeting)
        compose.onNodeWithTag("ingredient-discovery-close").performClick()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        compose.runOnIdle { assertEquals(1, spoken.size) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("ingredient-cookie-greeting").assertTextEquals(greeting)
        compose.onNodeWithTag("ingredient-description").performTextInput("tomato")
        compose.onNodeWithTag("ingredient-discovery-close").performClick()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        compose.onNodeWithTag("ingredient-description").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.runOnIdle { assertEquals(1, spoken.size); assertEquals(0, listens.get()) }
    }

    @Test fun emptyIngredientsReuseSavedArtworkAndKeepManualSelectionWithAi() {
        val client = object : AiGatewayClient by dependencies.ai {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION
        }
        val app = AppDependencies(client, settings, false, dependencies.createVoice, dependencies.createCamera, dependencies.recipes,
            dependencies.createPreferencesRepository, dependencies.createFavoriteRepository)
        compose.setContent { CookingTheme { CookingApp(app) } }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("nav-saved").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-saved").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("empty-state-illustration").fetchSemanticsNodes().isNotEmpty() }
        val layoutTags = listOf("collection-heading", "empty-state-illustration", "empty-state-title", "empty-state-message")
        val savedBounds = layoutTags.associateWith { compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        fun textStyle(tag: String): androidx.compose.ui.text.TextStyle {
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNodeWithTag(tag).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) {
                assertTrue(it(layouts))
            }
            return layouts.single().layoutInput.style
        }
        val textTags = layoutTags - "empty-state-illustration"
        val savedStyles = textTags.associateWith(::textStyle)
        for (page in listOf("shopping", "personal", "whatcanicook")) {
            compose.onNodeWithTag("nav-$page").performClick()
            for (tag in layoutTags) {
                val expected = savedBounds.getValue(tag)
                val actual = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertEquals("$page: $tag vertical position", expected.top, actual.top)
                if (tag != "empty-state-message") assertEquals("$page: $tag height", expected.height, actual.height)
                if (tag == "empty-state-illustration") assertEquals(expected, actual)
            }
            textTags.forEach { assertEquals("$page: $it typography", savedStyles.getValue(it), textStyle(it)) }
        }
        compose.onNodeWithTag("find-ingredient-recipes").assertDoesNotExist()
        compose.onNodeWithTag("refresh-ingredient-recipes").assertDoesNotExist()
        compose.onNodeWithTag("ingredient-picker-button").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("ingredient-discovery-open").assertIsDisplayed()
        compose.toggleIngredientSuggestion("tomato")
        compose.onNodeWithTag("empty-state-illustration").assertDoesNotExist()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-tomato"))
        compose.onNodeWithTag("ingredient-tomato").assertIsDisplayed()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        compose.onNodeWithTag("ingredient-discovery-close").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("ingredient-results-summary").fetchSemanticsNodes().isNotEmpty() }
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-tomato"))
        compose.onNodeWithTag("ingredient-tomato").performClick()
        compose.onNodeWithTag("empty-state-illustration").assertIsDisplayed()
        compose.onNodeWithTag("ingredient-picker-button").assertIsEnabled()
        compose.onNodeWithTag("find-ingredient-recipes").assertDoesNotExist()
    }

    @Test fun ingredientChatUsesFullScreenAndSubmitsTextWithReview() {
        val client = object : AiGatewayClient by dependencies.ai {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION
            override suspend fun interpretIngredients(request: AiRequest): AiReply {
                val content = buildJsonObject {
                    putJsonArray("ingredients") { add(buildJsonObject { put("name", "tomato"); put("displayName", "tomato") }) }
                }
                return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context, "fixture", "stop", content)
            }
        }
        val app = AppDependencies(client, settings, false, dependencies.createVoice, dependencies.createCamera, dependencies.recipes,
            dependencies.createPreferencesRepository, dependencies.createFavoriteRepository)
        compose.setContent { CookingTheme { CookingApp(app) } }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("nav-whatcanicook").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.onNodeWithTag("ingredient-input").assertDoesNotExist()
        compose.onNodeWithTag("edit-temporary-flavors").assertDoesNotExist()
        compose.onNodeWithTag("open-search-templates").assertDoesNotExist()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        compose.onNodeWithTag("ingredient-discovery-sheet").assertIsDisplayed()
        val microphone = compose.onNodeWithTag("ingredient-voice").fetchSemanticsNode().boundsInRoot
        val stop = compose.onNodeWithTag("ingredient-voice-stop").fetchSemanticsNode().boundsInRoot
        val textInput = compose.onNodeWithTag("ingredient-description").fetchSemanticsNode().boundsInRoot
        val send = compose.onNodeWithTag("extract-ingredients").fetchSemanticsNode().boundsInRoot
        assertTrue(microphone.right <= stop.left && microphone.bottom <= textInput.top)
        assertEquals(microphone.center.y, stop.center.y, 1f)
        assertTrue(send.left >= textInput.left && send.right <= textInput.right)
        assertEquals(textInput.center.y, send.center.y, 1f)
        compose.onNodeWithText("Cookie").assertIsDisplayed()
        compose.onNodeWithText("Find recipes with AI").assertDoesNotExist()
        compose.runOnIdle { voice.finish() }
        compose.onNodeWithText("Speech finished").assertDoesNotExist()
        compose.onNodeWithTag("ingredient-description").performTextInput("tomato")
        compose.onNodeWithTag("extract-ingredients").assertIsEnabled().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("approve-voice-ingredients").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("ingredient-description").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        compose.onNodeWithTag("extract-ingredients").assertIsNotEnabled()
        compose.onNodeWithTag("ingredient-user-message-0").assertTextEquals("tomato").assertIsDisplayed()
        compose.onNodeWithTag("ingredient-draft-time").assertDoesNotExist()
        compose.onNodeWithTag("ingredient-draft-cuisine").assertDoesNotExist()
        compose.onNodeWithTag("temporary-flavor-Spicy").assertDoesNotExist()
        compose.onNodeWithTag("open-discovery-templates").assertDoesNotExist()
        compose.runOnIdle { voice.finish() }
        compose.onNodeWithTag("approve-voice-ingredients").performClick()
        capture("chat-layout")
        compose.onNodeWithTag("ingredient-discovery-close").performClick()
        compose.onNodeWithTag("ingredient-discovery-sheet").assertDoesNotExist()
    }

    @Test fun ingredientNoMatchShowsThePreferenceMessageWithoutFallbacks() {
        val state = com.group26.aicooking.ui.whatcanicook.IngredientsUiState(
            discoveryEnabled = true, ingredients = listOf("tomato"), results = emptyList(),
            savedPreferences = com.group26.aicooking.domain.model.UserPreferences(flavors = setOf("Spicy")),
            unverified = listOf(com.group26.aicooking.domain.model.RecipePreview("uncertain", "Unverified recipe")))
        compose.setContent { CookingTheme {
            com.group26.aicooking.ui.whatcanicook.WhatCanICookScreen(state, {}) {}
        } }
        compose.scrollToNode("ingredients-screen", hasText("No recipes match your preferences."))
        compose.onNodeWithText("No recipes match your preferences.").assertIsDisplayed()
        compose.onNodeWithText("Unverified recipe").assertDoesNotExist()
        compose.onNodeWithTag("ingredient-unverified-results").assertDoesNotExist()
        compose.onNodeWithTag("edit-temporary-flavors").assertDoesNotExist()
    }

    @Test fun ingredientVoiceUsesChineseAndDoesNotReplayReadReplies() = ingredientVoiceInLanguage(Locale.SIMPLIFIED_CHINESE)

    @Test fun ingredientEmptyResultsShowNoPreferenceMatchesWithoutFallbacks() {
        val state = com.group26.aicooking.ui.whatcanicook.IngredientsUiState(discoveryEnabled = true,
            ingredients = listOf("tomato"), savedPreferences = com.group26.aicooking.domain.model.UserPreferences(flavors = setOf("Spicy")),
            results = emptyList(), unverified = listOf(com.group26.aicooking.domain.model.RecipePreview("unknown", "Unverified recipe")))
        compose.setContent { CookingTheme {
            com.group26.aicooking.ui.whatcanicook.WhatCanICookScreen(state, {}) {}
        } }
        compose.scrollToNode("ingredients-screen", hasText("No recipes match your preferences."))
        compose.onNodeWithText("No recipes match your preferences.").assertIsDisplayed()
        compose.onNodeWithText("Unverified recipe").assertDoesNotExist()
        compose.onNodeWithTag("ingredient-unverified-results").assertDoesNotExist()
        compose.onNodeWithTag("ingredient-input").assertDoesNotExist()
        compose.onNodeWithTag("edit-temporary-flavors").assertDoesNotExist()
    }

    @Test fun ingredientVoiceUsesEnglishAndDoesNotReplayReadReplies() = ingredientVoiceInLanguage(Locale.US)

    @Test fun chineseSpeechFailureStaysInlineAndKeepsDraft() = ingredientSpeechFailure(Locale.SIMPLIFIED_CHINESE)

    @Test fun englishSpeechFailureStaysInlineAndKeepsDraft() = ingredientSpeechFailure(Locale.US)

    private fun ingredientSpeechFailure(locale: Locale) {
        val chinese = locale.language == "zh"
        // The full-screen dialog inherits its resource configuration from the Activity window.
        originalResourceConfiguration = Configuration(compose.activity.resources.configuration)
        compose.runOnUiThread {
            val resources = compose.activity.resources
            resources.updateConfiguration(Configuration(resources.configuration).apply { setLocale(locale) },
                resources.displayMetrics)
        }
        val client = object : AiGatewayClient by dependencies.ai {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION
            override suspend fun interpretIngredients(request: AiRequest) = AiReply(
                1, request.requestId, request.operation, request.promptVersion, request.context, "fixture", "stop",
                buildJsonObject { putJsonArray("ingredients") {} })
        }
        val app = AppDependencies(client, settings, false, dependencies.createVoice, dependencies.createCamera, dependencies.recipes,
            dependencies.createPreferencesRepository, dependencies.createFavoriteRepository)
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply { setLocale(locale) }
            CompositionLocalProvider(LocalConfiguration provides configuration,
                LocalActivityResultRegistryOwner provides compose.activity,
                androidx.compose.ui.platform.LocalContext provides compose.activity.createConfigurationContext(configuration)) {
                CookingTheme { CookingApp(app) }
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("nav-whatcanicook").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        compose.waitUntil(5_000) { spoken.size == 1 }
        compose.runOnIdle { voice.finish() }
        val context = compose.activity.createConfigurationContext(Configuration().apply { setLocale(locale) })
        val failure = context.getString(R.string.voice_no_match)
        compose.onNodeWithTag("ingredient-voice").assertTextEquals(context.getString(R.string.voice_use))
        val text = if (chinese) "我想喝汤" else "I would like soup"
        compose.onNodeWithTag("ingredient-description").performTextInput(text)
        repeat(2) { attempt ->
            compose.onNodeWithTag("ingredient-voice").performClick()
            compose.onNodeWithTag("ingredient-voice-finish").performClick().assertIsNotEnabled()
            compose.runOnIdle { voice.state.value = VoiceState("No speech match. Try again or type.", error = true) }
            val status = compose.onNodeWithTag("ingredient-voice-status").assertTextEquals(failure)
            val voiceBounds = compose.onNodeWithTag("ingredient-voice").fetchSemanticsNode().boundsInRoot
            val statusBounds = status.fetchSemanticsNode().boundsInRoot
            val inputBounds = compose.onNodeWithTag("ingredient-description").fetchSemanticsNode().boundsInRoot
            assertTrue(voiceBounds.bottom <= statusBounds.top && statusBounds.bottom <= inputBounds.top)
            compose.onAllNodesWithText(failure).assertCountEquals(1)
            compose.onNodeWithTag("ingredient-notice-message").assertDoesNotExist()
            compose.onNodeWithTag("ingredient-description").assertTextContains(text)
            assertEquals(1, spoken.size)
            if (!chinese && attempt == 0 && InstrumentationRegistry.getArguments().containsKey("runId"))
                capture("cookie-voice-retry")
        }
        compose.onNodeWithTag("extract-ingredients").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("ingredient-ai-message-0").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(failure).assertDoesNotExist()
        compose.waitUntil(5_000) { spoken.size == 2 }
        compose.runOnIdle { voice.finish() }
        val playbackCount = spoken.size
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(failure).assertDoesNotExist()
        compose.runOnIdle { assertEquals(playbackCount, spoken.size) }
    }

    private fun ingredientVoiceInLanguage(locale: Locale) {
        val chinese = locale.language == "zh"
        val transcript = if (chinese) "请添加番茄" else "Add tomato"
        val languageTag = if (chinese) "zh-CN" else "en-US"
        val displayName = if (chinese) "番茄" else "tomato"
        val interpretations = AtomicInteger()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val client = object : AiGatewayClient by dependencies.ai {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION
            override suspend fun interpretIngredients(request: AiRequest): AiReply {
                interpretations.incrementAndGet()
                assertEquals(transcript, request.input.getValue("transcript").jsonPrimitive.content)
                assertEquals(languageTag, request.input.getValue("language").jsonPrimitive.content)
                gate.await()
                return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context, "fixture", "stop",
                    buildJsonObject { putJsonArray("ingredients") { add(buildJsonObject {
                        put("name", "tomato"); put("displayName", displayName)
                    }) } })
            }
        }
        val app = AppDependencies(client, settings, false, dependencies.createVoice, dependencies.createCamera, dependencies.recipes,
            dependencies.createPreferencesRepository, dependencies.createFavoriteRepository)
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply { setLocale(locale) }
            val context = compose.activity.createConfigurationContext(configuration)
            CompositionLocalProvider(androidx.compose.ui.platform.LocalContext provides context,
                LocalActivityResultRegistryOwner provides compose.activity, LocalConfiguration provides configuration) {
                CookingTheme { CookingApp(app) }
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("nav-whatcanicook").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        compose.waitUntil(5000) { spoken.size == 1 }
        compose.onNodeWithTag("ingredient-voice").performClick()
        assertEquals(0, interpretations.get())
        compose.onNodeWithTag("ingredient-voice-status").assertIsDisplayed()
        compose.onNodeWithTag("ingredient-voice-finish").performClick().assertIsNotEnabled()
        compose.runOnIdle {
            voice.final(transcript, duplicate = true)
        }
        assertEquals(0, interpretations.get())
        compose.onNodeWithTag("ingredient-user-message-0").assertDoesNotExist()
        compose.onNodeWithTag("ingredient-description").assertTextContains(transcript)
        compose.onNodeWithTag("extract-ingredients").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { interpretations.get() == 1 && compose.onAllNodesWithTag("ingredient-user-message-0").fetchSemanticsNodes().isNotEmpty() }
        // Native transcript appears while the AI request is still waiting.
        compose.onNodeWithTag("ingredient-user-message-0").assertTextEquals(transcript)
        compose.runOnIdle { assertEquals(1, spoken.size); gate.complete(Unit) }
        val context = compose.activity.createConfigurationContext(Configuration().apply { setLocale(locale) })
        val reply = context.getString(R.string.cookie_ingredients_added, displayName)
        compose.waitUntil(5_000) { spoken.size == 2 }
        compose.onNodeWithText(reply).assertIsDisplayed()
        assertEquals(reply, spoken.last())
        assertEquals(languageTag, speechTags.last())
        assertEquals(languageTag, recognitionTags.last())
        compose.onNodeWithText("No speech match. Try again or type.").assertDoesNotExist()
        // The next recognized message must keep both sides of the first exchange.
        compose.onNodeWithTag("ingredient-voice").performClick()
        compose.onNodeWithTag("ingredient-voice-finish").performClick()
        compose.runOnIdle { assertEquals(2, voice.recognitionFinishes) }
        compose.runOnIdle { voice.final(transcript, duplicate = true) }
        compose.onNodeWithTag("extract-ingredients").performClick()
        compose.waitUntil(5_000) { spoken.size == 3 }
        assertEquals(2, interpretations.get())
        val duplicateReply = context.getString(R.string.cookie_ingredients_already_added, displayName)
        compose.onNodeWithTag("ingredient-ai-message-1").assertTextEquals(duplicateReply).assertIsDisplayed()
        compose.scrollToNode("ingredient-discovery-list", hasTestTag("ingredient-user-message-0"))
        compose.onNodeWithTag("ingredient-user-message-0").assertTextEquals(transcript)
        compose.scrollToNode("ingredient-discovery-list", hasTestTag("ingredient-ai-message-0"))
        compose.onNodeWithTag("ingredient-ai-message-0").assertTextEquals(reply)
        // Closing during speech consumes the reply; returning must not restart it.
        compose.onNodeWithTag("ingredient-discovery-close").performClick()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        compose.runOnIdle { assertEquals(3, spoken.size) }
        compose.onNodeWithTag("ingredient-user-message-0").assertDoesNotExist()
        compose.onNodeWithText(reply).assertDoesNotExist()
        compose.onNodeWithTag("ingredient-description").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        // Cancelling while processing preserves the draft and rejects late callbacks.
        val draft = if (chinese) "我的草稿" else "My draft"
        compose.onNodeWithTag("ingredient-description").performTextInput(draft)
        compose.onNodeWithTag("ingredient-voice").performClick()
        compose.onNodeWithTag("ingredient-voice-finish").performClick()
        compose.onNodeWithTag("ingredient-voice-stop").performClick().assertIsNotEnabled()
        compose.runOnIdle { voice.final(transcript, duplicate = true) }
        compose.onNodeWithTag("ingredient-description").assertTextContains(draft)
        compose.runOnIdle { assertEquals(2, interpretations.get()) }
        compose.onNodeWithTag("ingredient-voice").performClick()
        compose.runOnIdle { voice.final(transcript) }
        compose.onNodeWithTag("ingredient-description").assertTextContains("$draft\n$transcript")
            .performTextReplacement(transcript)
        compose.onNodeWithTag("extract-ingredients").performClick()
        compose.waitUntil(5_000) { spoken.size == 4 }
        assertEquals(context.getString(R.string.cookie_ingredients_already_added, displayName), spoken.last())
        compose.onNodeWithTag("ingredient-discovery-close").performClick()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        compose.runOnIdle { assertEquals(4, spoken.size) }
    }

    @Test fun finishIngredientRecordingKeepsResultAndCancelDiscardsIt() {
        setContentWithAppLocale(mutableStateOf(Locale.SIMPLIFIED_CHINESE))
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-assistant-toggle"))
        compose.onNodeWithTag("ingredient-assistant-toggle").performClick()
        compose.runOnIdle { voice.finish() }
        compose.scrollToNode("ingredients-screen", hasTestTag("voice-listen"))
        compose.onNodeWithTag("voice-listen").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("voice-finish"))
        compose.onNodeWithTag("voice-finish").performClick()
        compose.onNodeWithTag("voice-finish").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, voice.recognitionFinishes)
            voice.final("我有番茄和鸡蛋")
        }
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-description"))
        compose.onNodeWithTag("ingredient-description").assertTextContains("我有番茄和鸡蛋")

        compose.scrollToNode("ingredients-screen", hasTestTag("voice-listen"))
        compose.onNodeWithTag("voice-listen").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("voice-stop"))
        compose.onNodeWithTag("voice-stop").performClick()
        compose.runOnIdle {
            assertEquals(1, voice.recognitionFinishes)
            voice.final("取消后的旧转写")
        }
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-description"))
        compose.onNodeWithTag("ingredient-description").assertTextContains("我有番茄和鸡蛋")
        assertEquals(0, calls.size)
    }

    @Test fun ingredientPermissionGrantWaitsForResumeAndSendsOneFinalTranscript() {
        var pendingCode = -1
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
                options: ActivityOptionsCompat?) { pendingCode = requestCode }
        }
        val registryOwner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val lifecycleOwner = object : androidx.lifecycle.LifecycleOwner {
            override val lifecycle = androidx.lifecycle.LifecycleRegistry(this)
        }
        val context = object : android.content.ContextWrapper(compose.activity) {
            override fun checkPermission(permission: String, pid: Int, uid: Int) =
                if (permission == android.Manifest.permission.RECORD_AUDIO) android.content.pm.PackageManager.PERMISSION_DENIED
                else super.checkPermission(permission, pid, uid)
        }
        val transcripts = mutableListOf<String>()
        val app = AppDependencies(dependencies.ai, settings, true, dependencies.createVoice,
            dependencies.createCamera, dependencies.recipes, dependencies.createPreferencesRepository,
            dependencies.createFavoriteRepository)
        compose.runOnUiThread { lifecycleOwner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalContext provides context,
                androidx.lifecycle.compose.LocalLifecycleOwner provides lifecycleOwner,
                LocalActivityResultRegistryOwner provides registryOwner) {
                val controls = rememberVoiceInput(app, { "ingredient-permission-test" }, { transcripts += it })
                TextButton(controls.start, Modifier.testTag("ingredient-test-listen")) { Text("Speak") }
            }
        }
        compose.onNodeWithTag("ingredient-test-listen").performClick()
        assertTrue(pendingCode >= 0)
        compose.runOnUiThread {
            lifecycleOwner.lifecycle.currentState = Lifecycle.State.STARTED
            registry.dispatchResult(pendingCode, true)
        }
        compose.waitForIdle()
        assertEquals(0, listens.get())
        compose.runOnUiThread { lifecycleOwner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.waitUntil(5_000) { listens.get() == 1 }
        compose.runOnIdle { voice.final("Add tomato", duplicate = true) }
        assertEquals(listOf("Add tomato"), transcripts)
    }

    private fun setContentWithAppLocale(locale: State<Locale>) {
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply { setLocale(locale.value) }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                CookingTheme { CookingApp(dependencies) }
            }
        }
    }

    @Test fun mandarinCommandsAndConfirmationsUseTheCurrentCookingStep() {
        configureSyntheticModel()
        originalResourceConfiguration = Configuration(compose.activity.resources.configuration)
        compose.runOnUiThread {
            val resources = compose.activity.resources
            resources.updateConfiguration(Configuration(resources.configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) },
                resources.displayMetrics)
        }
        setContentWithAppLocale(mutableStateOf(Locale.SIMPLIFIED_CHINESE))
        openSampleCooking()
        capture("cooking-toolbar-chinese")

        fun speakCommand(text: String) {
            compose.runOnIdle { voice.finish() }
            ask()
            finishRecording()
            compose.runOnUiThread { voice.final(text, duplicate = true) }
        }

        speakCommand("下一步。")
        compose.waitUntil(5000) { vm.state.value.stepIndex == 1 && spoken.size == 2 }
        speakCommand("重复这一步")
        compose.waitUntil(5000) { spoken.size == 3 }
        assertEquals(vm.state.value.step!!.instruction, spoken.last())
        assertEquals(1, vm.state.value.stepIndex)
        speakCommand("上一步")
        compose.waitUntil(5000) { vm.state.value.stepIndex == 0 }
        speakCommand("完成这一步")
        compose.waitUntil(5000) { vm.state.value.stepIndex == 1 }

        fun replyToConfirmation(text: String) {
            compose.onNodeWithTag("voice-confirm-listen").performClick()
            compose.waitUntil(5000) {
                vm.voiceState.value.round?.purpose == CookingVoicePurpose.CONFIRMATION && voice.state.value.listening
            }
            finishRecording()
            compose.runOnUiThread { voice.final(text, duplicate = true) }
        }

        startConfirmationTimer()
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        finishRecording()
        compose.onNodeWithTag("voice-stop").performClick()
        compose.runOnIdle { voice.final("确认") }
        compose.onNodeWithTag("step-confirmation-footer").assertIsDisplayed()
        assertEquals(1, vm.state.value.stepIndex)
        replyToConfirmation("我还没做完")
        compose.onNodeWithTag("step-confirmation-footer").assertIsDisplayed()
        assertEquals(1, vm.state.value.stepIndex)
        replyToConfirmation("取消")
        compose.onNodeWithTag("step-confirmation-footer").assertDoesNotExist()
        assertEquals(1, vm.state.value.stepIndex)
        compose.onNodeWithTag("complete-step").performClick()
        replyToConfirmation("确认。")
        compose.waitUntil(5000) { vm.state.value.stepIndex == 2 }
        assertEquals(0, calls.size)
        assertEquals(List(8) { "zh-CN" }, recognitionTags.toList())

        enqueue()
        speakCommand("可以进入下一步吗？")
        settled()
        assertEquals("可以进入下一步吗？", inputs.single().getValue("question").jsonPrimitive.content)
        assertEquals(2, vm.state.value.stepIndex)
        assertFalse(vm.state.value.completed)
        compose.openCookingChat()
        capture("cooking-chat-chinese")
    }
    private fun draft(text: String) {
        compose.openCookingChat()
        compose.onNodeWithTag("cooking-question").performTextReplacement(text)
        compose.runOnIdle { assertEquals("Draft input must reach the ViewModel", text, vm.state.value.question) }
    }
    private fun ask(): (String) -> Unit {
        compose.openCookingChat()
        if (compose.onAllNodesWithTag("cooking-ai-sheet").fetchSemanticsNodes().isNotEmpty() &&
            !compose.onNodeWithTag("voice-listen").isDisplayed()) {
            compose.scrollToNode("cooking-chat-list", hasTestTag("voice-listen"))
        }
        compose.onNodeWithTag("voice-listen").performClick()
        compose.waitUntil(5000) { vm.voiceState.value.round != null && voice.state.value.listening }
        return checkNotNull(voice.result)
    }
    private fun finishRecording() {
        val previousFinishes = compose.runOnIdle { voice.recognitionFinishes }
        compose.onNodeWithTag("voice-finish").assertIsDisplayed().performClick()
        compose.onNodeWithTag("voice-finish").assertDoesNotExist()
        compose.onNodeWithTag("voice-stop").assertIsDisplayed()
        compose.runOnIdle { assertEquals(previousFinishes + 1, voice.recognitionFinishes) }
    }
    private fun settled() = compose.waitUntil(10_000) { !vm.aiState.value.running && vm.attempts.value.lastOrNull()?.outcome != "STARTED" }
    private fun next() {
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("step-confirmation-footer").assertDoesNotExist()
    }

    private fun startConfirmationTimer() = compose.runOnUiThread {
        val draft = vm.state.value.question
        vm.onEvent(CookingEvent.Question("start a 5 minute timer"))
        vm.onEvent(CookingEvent.Send)
        if (draft.isNotEmpty()) vm.onEvent(CookingEvent.Question(draft))
        assertEquals(TimerStatus.RUNNING, vm.state.value.timer?.status)
    }
    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.waitForIdle(300, 3_000)
        val run = InstrumentationRegistry.getArguments().getString("runId") ?: "stage5-offline"
        require(run.matches(Regex("[A-Za-z0-9_-]+")))
        val file = File(instrumentation.targetContext.filesDir, "screenshots/$run/$name-synthetic.png")
        file.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        File(file.parentFile, "$name-synthetic.json").writeText(buildJsonObject {
            put("runId", run)
            put("synthetic", true); put("realModel", false); put("realAudio", false)
            put("requests", calls.size); put("speechAttempts", spoken.size)
            put("fontScale", compose.activity.resources.configuration.fontScale)
            put("widthDp", compose.activity.resources.configuration.screenWidthDp)
            put("heightDp", compose.activity.resources.configuration.screenHeightDp)
            put("imeVisible", androidx.core.view.ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true)
        }.toString())
    }

    @Test fun speechSubmitsOncePreservesDraftAndReadsVoiceAndTypedAnswers() {
        show(); draft("Keep my typed draft")
        assertEquals(0, calls.size)
        enqueue(); ask()
        finishRecording()
        compose.runOnUiThread { voice.final("Synthetic spoken question", duplicate = true) }
        settled(); compose.waitUntil(5000) { spoken.size == 2 }
        assertEquals(1, calls.size); assertEquals("Keep my typed draft", vm.state.value.question)
        assertEquals("Synthetic voice answer", spoken.last())
        compose.onNodeWithTag("cooking-ai-sheet").assertIsDisplayed()
        compose.onNodeWithTag("cooking-question").assertTextContains("Keep my typed draft")
        compose.runOnUiThread { voice.finish() }; compose.waitForIdle(); assertEquals(1, listens.get())
        enqueue(text = "Synthetic typed answer")
        compose.onNodeWithContentDescription("Send").performClick(); settled()
        compose.waitUntil(5000) { spoken.size == 3 }
        assertEquals("Synthetic typed answer", spoken.last())
        val history = inputs[1].getValue("history").jsonArray.map { it.jsonObject.getValue("text").jsonPrimitive.content }
        assertEquals(listOf("Synthetic spoken question", "Synthetic voice answer"), history)
        enqueue(text = "Synthetic explanation")
        if (!compose.onNodeWithText("Explain step").isDisplayed())
            compose.scrollToNode("cooking-chat-list", hasText("Explain step"))
        compose.onNodeWithText("Explain step").performClick(); settled()
        compose.waitUntil(5000) { spoken.size == 4 }
        assertEquals(3, calls.size); assertEquals("Synthetic explanation", spoken.last())
        compose.scrollToNode("cooking-chat-list", hasText("Synthetic explanation")); capture("voice-and-text")
    }

    @Test fun automaticStepsSurviveScrollingAndDoNotReplayAfterReturnOrRotation() {
        show(false); assertEquals(vm.state.value.step!!.instruction, spoken.single())
        compose.onNodeWithTag("voice-listen").assertDoesNotExist()
        compose.onNodeWithTag("voice-stop").assertDoesNotExist()
        compose.onNodeWithTag("cooking-ai-open").assertIsDisplayed()
        val stops = voice.stops
        compose.scrollToNode("cooking-screen", hasTestTag("step-counter"))
        assertEquals(stops, voice.stops); assertTrue(voice.state.value.speaking)
        next(); compose.waitUntil(5000) { spoken.size == 2 }
        compose.onNodeWithTag("previous-step").performClick()
        compose.waitUntil(5000) { spoken.size == 3 }
        compose.onNodeWithContentDescription("Back").performClick(); compose.confirmReviewAndStart()
        compose.waitForIdle(); assertEquals(3, spoken.size)
        compose.activityRule.scenario.recreate()
        compose.runOnUiThread { compose.activity.setContent { CookingTheme { CookingApp(dependencies) } } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().isNotEmpty() }
        compose.scrollToNode("recipes-screen", hasText("Continue cooking")); compose.onNodeWithText("Continue cooking").performClick()
        compose.waitForIdle(); assertEquals(3, spoken.size); assertEquals(0, calls.size)
    }

    @Test fun editsAndStopRejectOldTranscriptsAndRecognitionFailureReturnsToIdle() {
        show(); draft("Original draft"); val old = ask(); draft("New draft")
        compose.runOnUiThread { old("Obsolete callback") }; compose.waitForIdle(); assertEquals(0, calls.size)
        val stopped = ask(); compose.onNodeWithTag("voice-stop").performClick()
        compose.runOnUiThread { stopped("Stopped callback") }; assertEquals(0, calls.size)
        ask(); compose.runOnUiThread { voice.state.value = VoiceState("Synthetic no speech match. Use text input.", error = true) }
        compose.waitUntil(5000) { vm.voiceState.value.round == null }
        compose.onNodeWithTag("voice-listen").assertIsEnabled()
        compose.onNodeWithTag("voice-status").assertTextContains("no speech match", substring = true)
        assertEquals("Synthetic no speech match. Use text input.", vm.state.value.messages.last().text)
        assertEquals("New draft", vm.state.value.question); assertEquals(3, listens.get())
    }

    @Test fun retryUsesOneExtraRequestAndTtsFailureNeverRetriesTheModel() {
        show(); enqueue(503); enqueue(text = "x".repeat(5000)); ask()
        compose.runOnUiThread { voice.final("Synthetic retry question") }; settled()
        assertEquals("SERVICE", vm.attempts.value.last().outcome)
        assertTrue(vm.aiState.value.toString(), vm.aiState.value.canRetry)
        val interrupted = ask()
        compose.waitForIdle(); compose.onNodeWithTag("cooking-chat-list").performScrollToIndex(0)
        compose.scrollToNode("cooking-chat-list", hasTestTag("ai-retry")); compose.onNodeWithTag("ai-retry").performClick(); settled()
        compose.waitUntil(5000) { spoken.size == 2 }
        compose.runOnUiThread { interrupted("Late transcript after manual retry") }
        assertEquals(2, calls.size); assertFalse(vm.aiState.value.canRetry)
        compose.onNodeWithTag("voice-status").assertTextContains("too long", substring = true)
        assertEquals(5000, vm.state.value.messages.last().text.length)
        compose.waitForIdle(); assertEquals(2, spoken.size); assertEquals(2, listens.get()); capture("tts-fallback")
    }

    @Test fun configurationAndStepChangesDiscardPendingAnswersAndDoNotResumeAudio() {
        show(); val gate = checkNotNull(enqueue(delayed = true)); ask()
        compose.runOnUiThread { voice.final("Old configuration question") }; compose.waitUntil(5000) { calls.size == 1 }
        compose.runOnUiThread { settings.clear() }; compose.waitUntil(5000) { !vm.aiState.value.running }
        gate.countDown(); settled(); assertTrue(calls.single().isCanceled()); assertEquals(1, spoken.size)
        ask(); compose.runOnUiThread { voice.final("Question after clearing") }; settled()
        assertEquals("NOT_CONFIGURED", vm.attempts.value.last().outcome); assertEquals(1, calls.size)
        compose.runOnUiThread { settings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME, "st-synthetic-new", System.currentTimeMillis() / 1000 + 1200) }
        compose.waitForIdle(); val nextGate = checkNotNull(enqueue(delayed = true)); ask()
        compose.runOnUiThread { voice.final("Old step question") }; compose.waitUntil(5000) { calls.size == 2 }
        compose.closeCookingChat(); nextGate.countDown(); settled()
        assertTrue(calls.last().isCanceled())
        assertFalse(vm.state.value.messages.any { it.text == "Synthetic voice answer" })
        next(); compose.waitUntil(5000) { spoken.size == 2 }
        assertEquals(vm.state.value.step!!.instruction, spoken.last())
        assertFalse(vm.state.value.messages.any { it.text == "Synthetic voice answer" })
    }

    @Test fun backgroundAndTimerTransitionsStopAudioButTicksAndAiCancelKeepTimer() {
        show(); next(); compose.waitUntil(5000) { spoken.size == 2 }
        compose.scrollToNode("cooking-screen", hasText("Confirm timer condition")); compose.onNodeWithText("Confirm timer condition").performClick()
        compose.onNodeWithText("Start timer", useUnmergedTree = true).performClick(); compose.waitForIdle()
        val round = ask(); val timer = vm.state.value.timer!!
        compose.mainClock.advanceTimeBy(1200); compose.waitForIdle()
        assertNotNull(vm.voiceState.value.round); assertEquals(2, spoken.size)
        val gate = checkNotNull(enqueue(delayed = true)); compose.runOnUiThread { voice.final("Question before background") }
        compose.waitUntil(5000) { calls.size == 1 }
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { round("Late background transcript") }
        gate.countDown(); compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); settled()
        assertTrue(calls.single().isCanceled()); assertEquals(2, spoken.size)
        assertEquals(timer.timerId, vm.state.value.timer!!.timerId); assertEquals(TimerStatus.RUNNING, vm.state.value.timer!!.status)
        val listening = ask()
        compose.runOnUiThread {
            vm.onEvent(CookingEvent.CancelTimer)
            vm.onEvent(CookingEvent.Confirm)
            listening("Old timer transcript")
        }
        compose.waitForIdle(); assertEquals(1, calls.size); assertEquals(2, spoken.size)
    }

    @Test fun invalidTranscriptsStayVisibleWithoutReplacingTheDraftOrSendingHttp() {
        show(false); draft("Preserved draft"); ask(); compose.runOnUiThread { voice.final(" ") }; settled()
        val text = "x".repeat(1001); ask(); compose.runOnUiThread { voice.final(text) }; settled()
        compose.scrollToNode("cooking-chat-list", hasTestTag("voice-transcript")); compose.onNodeWithTag("voice-transcript").assertTextEquals(text)
        assertEquals("Preserved draft", vm.state.value.question); assertEquals(0, calls.size)
        ask(); compose.runOnUiThread { voice.final("Unconfigured spoken question") }; settled()
        assertEquals("NOT_CONFIGURED", vm.attempts.value.last().outcome); assertEquals(0, calls.size)
    }

    @Test fun permissionResultsAreBoundToTheCurrentVoiceRoundWithoutOpeningTheMicrophone() {
        var pendingCode = -1
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { pendingCode = requestCode }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val model = CookingViewModel(dependencies.ai) { 0L }.also { standaloneModel = it }
        compose.runOnUiThread {
            val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run { open(PrototypeFixtures.normal); checkNotNull(beginSubmission()) }
            model.acceptPreview(preview)
        }
        compose.setContent { CookingTheme {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                val controls = rememberCookingVoice(model, dependencies, hasPermission = { false })
                Column {
                    CookingVoiceActions(controls)
                    CookingVoiceControls(controls, emptyList(), null)
                    TextButton(controls.stop, Modifier.testTag("permission-stop")) { Text("Stop") }
                }
            }
        } }
        compose.onNodeWithTag("voice-listen").performClick(); assertTrue(pendingCode >= 0)
        compose.onNodeWithTag("permission-stop").performClick()
        compose.onNodeWithTag("voice-listen").assertIsNotEnabled()
        compose.runOnUiThread { registry.dispatchResult(pendingCode, true) }; compose.waitForIdle(); assertEquals(0, listens.get())
        compose.onNodeWithTag("voice-listen").performClick()
        compose.runOnUiThread { registry.dispatchResult(pendingCode, false) }; compose.waitForIdle()
        compose.onNodeWithTag("voice-status").assertTextContains("Microphone denied", substring = true)
        compose.onNodeWithTag("voice-listen").performClick()
        compose.runOnUiThread { registry.dispatchResult(pendingCode, true) }; compose.waitForIdle(); assertEquals(1, listens.get())
        compose.onNodeWithTag("permission-stop").performClick(); assertEquals(0, calls.size)
    }

    @Test fun playbackFailureConfirmationAndRecreationNeverReplayOldAnswers() {
        show(); enqueue(); val duplicate = ask()
        assertFalse(voice.state.value.speaking)
        compose.onNodeWithTag("voice-listen").assertDoesNotExist()
        assertEquals(1, listens.get())
        compose.runOnUiThread { voice.failNextSpeech = true; voice.final("Playback failure question") }
        settled(); compose.waitUntil(5000) { spoken.size == 2 }
        compose.onNodeWithTag("voice-status").assertTextContains("playback failed", substring = true)
        compose.runOnUiThread { duplicate("Repeated final callback") }
        assertEquals(1, calls.size); assertEquals("Synthetic voice answer", vm.state.value.messages.last().text)
        startConfirmationTimer()
        val gate = checkNotNull(enqueue(text = "Answer during confirmation", delayed = true)); ask()
        compose.runOnUiThread { voice.final("Confirmation question") }; compose.waitUntil(5000) { calls.size == 2 }
        compose.onNodeWithTag("voice-listen").assertIsNotEnabled()
        compose.scrollToNode("cooking-chat-list", hasText("Read aloud"))
        compose.onNodeWithText("Read aloud").assertIsNotEnabled()
        compose.runOnUiThread { vm.onEvent(CookingEvent.Next) }
        compose.onNodeWithTag("step-confirmation-footer").assertIsDisplayed()
        assertTrue(vm.aiState.value.running)
        gate.countDown(); settled(); assertEquals("Answer during confirmation", vm.state.value.messages.last().text)
        compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
        compose.waitForIdle(); assertEquals(2, spoken.size)
        val rotationGate = checkNotNull(enqueue(delayed = true)); val stale = ask()
        compose.runOnUiThread { voice.final("Question before recreation") }; compose.waitUntil(5000) { calls.size == 3 }
        val previousVoice = voice
        compose.activityRule.scenario.recreate()
        compose.runOnUiThread {
            compose.activity.setContent { CookingTheme { CookingApp(dependencies) } }
            stale("Old Activity result")
        }
        rotationGate.countDown()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().isNotEmpty() }
        compose.scrollToNode("recipes-screen", hasText("Continue cooking")); compose.onNodeWithText("Continue cooking").performClick()
        settled(); assertTrue(previousVoice.closed); assertTrue(calls.last().isCanceled())
        assertEquals(3, calls.size); assertEquals(2, spoken.size)
    }

    @Test fun localCommandsAdvanceOnceWithoutHttpAndOldSpeechCannotReopenMic() {
        show(false); draft("Keep draft")
        compose.onNodeWithTag("voice-listen").assertIsDisplayed()
        ask(); compose.runOnUiThread { voice.final("Next step", duplicate = true) }
        compose.waitUntil(5000) { spoken.size == 2 }
        assertEquals(1, vm.state.value.stepIndex); assertEquals("", vm.state.value.question)
        assertEquals(1, listens.get()); assertEquals(0, calls.size)
        compose.onNodeWithTag("cooking-ai-sheet").assertDoesNotExist()
        compose.onNodeWithTag("step-confirmation-footer").assertDoesNotExist()
        val oldCompletion = checkNotNull(voice.completion)
        compose.runOnUiThread { voice.finish(); oldCompletion(SpeechOutcome.COMPLETED) }
        compose.waitForIdle()
        assertEquals(1, vm.state.value.stepIndex); assertEquals(1, listens.get()); assertEquals(0, calls.size)
        assertEquals(vm.state.value.step!!.instruction, spoken.last())
        capture("command-next-step")
        ask(); compose.runOnUiThread { voice.final("repeat this step") }
        compose.waitUntil(5000) { spoken.size == 3 }; assertEquals(0, calls.size)
        assertEquals(vm.state.value.step!!.instruction, spoken.last())
    }

    @Test fun failedStepSpeechDoesNotUndoACompletedVoiceCommand() {
        show(false); ask(); compose.runOnUiThread { voice.final("done") }
        compose.waitUntil(5000) { spoken.size == 2 }
        compose.runOnUiThread { voice.finish(SpeechOutcome.FAILED) }
        assertEquals(1, vm.state.value.stepIndex)
        compose.onNodeWithTag("step-confirmation-footer").assertDoesNotExist()
        assertEquals(0, calls.size)
    }

    @Test fun manualConfirmationListeningTimesOutWithoutChangingStepAndCanBeCancelledByVoice() {
        show(false); startConfirmationTimer(); compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        compose.waitUntil(5000) { vm.voiceState.value.round != null }
        compose.waitUntil(15_000) { vm.voiceState.value.round == null }
        assertEquals(0, vm.state.value.stepIndex); assertEquals(1, listens.get())
        compose.onNodeWithTag("voice-confirm-status").assertTextContains("No confirmation heard", substring = true)
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        compose.waitUntil(5000) { listens.get() == 2 }
        compose.runOnUiThread { voice.final("no") }
        compose.onNodeWithTag("step-confirmation-footer").assertDoesNotExist()
        assertEquals(0, vm.state.value.stepIndex); assertEquals(0, calls.size)
    }

    @Test fun pauseAndRecreationInvalidateManualConfirmationWithoutResumingListening() {
        show(false); startConfirmationTimer(); compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        compose.waitUntil(5000) { listens.get() == 1 }
        val late = checkNotNull(voice.result)
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.activityRule.scenario.recreate()
        compose.runOnUiThread { compose.activity.setContent { CookingTheme { CookingApp(dependencies) } }; late("yes") }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().isNotEmpty() }
        compose.scrollToNode("recipes-screen", hasText("Continue cooking")); compose.onNodeWithText("Continue cooking").performClick()
        compose.onNodeWithTag("step-confirmation-footer").assertIsDisplayed()
        assertEquals(0, vm.state.value.stepIndex); assertEquals(1, listens.get()); assertEquals(1, spoken.size)
        compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
    }

    @Test fun manualDialogDoesNotAutoListenAndConfigurationChangeRejectsOldVoiceYes() {
        show(false); startConfirmationTimer(); compose.onNodeWithTag("complete-step").performClick()
        assertEquals(0, listens.get()); assertEquals(1, spoken.size)
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        compose.waitUntil(5000) { listens.get() == 1 }
        val old = checkNotNull(voice.result)
        compose.runOnUiThread { settings.clear() }
        compose.waitUntil(5000) { vm.voiceState.value.round == null }
        compose.runOnUiThread { old("yes") }
        assertEquals(0, vm.state.value.stepIndex)
        compose.onNodeWithTag("voice-confirm-listen").performClick()
        compose.waitUntil(5000) { listens.get() == 2 }
        compose.runOnUiThread { voice.final("no") }
        assertNull(vm.state.value.pending); assertEquals(0, calls.size)
    }

    @Test fun chatComposerAndCloseRemainReachableWithKeyboard() {
        show(false)
        setHardwareKeyboardIme(true)
        compose.openCookingChat()
        compose.onNodeWithTag("cooking-question").performClick().performTextInput("Keep typing")
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val serviceInfo = automation.serviceInfo
        val initialFlags = serviceInfo.flags
        serviceInfo.flags = initialFlags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = serviceInfo
        try {
            compose.waitUntil(5000) { automation.windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD } }
        } finally {
            serviceInfo.flags = initialFlags
            automation.serviceInfo = serviceInfo
        }
        automation.waitForIdle(500, 5_000)
        compose.waitForIdle()
        capture("cooking-chat-keyboard")
        listOf("cooking-ai-send", "cooking-ai-close").forEach { tag ->
            val node = compose.onNodeWithTag(tag)
            node.assertIsDisplayed()
            val full = node.getUnclippedBoundsInRoot()
            val visible = node.fetchSemanticsNode().boundsInRoot
            assertTrue("$tag touch target: $full", (full.bottom - full.top).value + 0.01f >= 48f)
            assertEquals("$tag must remain fully visible above the IME", (full.bottom - full.top).value *
                compose.activity.resources.displayMetrics.density, visible.height, 1f)
        }
        compose.closeCookingChat()
        compose.onNodeWithTag("complete-step").assertIsDisplayed()
        assertEquals("Keep typing", vm.state.value.question)
        startConfirmationTimer()
        compose.openCookingChat()
        compose.runOnUiThread { vm.onEvent(CookingEvent.Next) }
        compose.onNodeWithTag("voice-confirm-listen").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("cooking-confirm-action").assertIsDisplayed()
        compose.onNodeWithText("Cancel", useUnmergedTree = true).assertIsDisplayed()
        capture("fixed-entry-dialog")
        compose.onNodeWithText("Cancel", useUnmergedTree = true).performClick()
    }

    @Test fun missingAutomaticPermissionDoesNotRequestPermissionOrListen() {
        var granted = true
        var permissionRequests = 0
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                permissionRequests++
            }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        val model = CookingViewModel(dependencies.ai) { 0L }.also { standaloneModel = it }
        compose.runOnUiThread {
            val preview = RecipeReviewViewModel(FixedAiGatewayClient()).run { open(PrototypeFixtures.normal); checkNotNull(beginSubmission()) }
            model.acceptPreview(preview)
        }
        compose.setContent { CookingTheme {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                val controls = rememberCookingVoice(model, dependencies, hasPermission = { granted })
                Column {
                    CookingVoiceActions(controls)
                    CookingVoiceControls(controls, emptyList(), null)
                }
            }
        } }
        compose.onNodeWithTag("voice-listen").performClick()
        compose.runOnUiThread { voice.final("next step") }
        compose.waitUntil(5000) { spoken.size == 2 }
        compose.runOnUiThread { granted = false; voice.finish() }
        assertEquals(1, listens.get()); assertEquals(0, permissionRequests)
        assertNull(model.state.value.pending); assertNull(model.voiceState.value.round)
        assertEquals(1, model.state.value.stepIndex); assertEquals(0, calls.size)
    }

    @Test fun finalVoiceCommandSpeaksCompletionOnceAndOnlyOffersStop() {
        show(false)
        repeat(vm.state.value.recipe!!.steps.lastIndex) { next() }
        ask(); compose.runOnUiThread { voice.final("done") }
        compose.onNodeWithTag("step-confirmation-footer").assertIsDisplayed()
        assertFalse(vm.state.value.completed)
        compose.onNodeWithTag("cooking-confirm-action").performClick()
        compose.waitUntil(5000) { spoken.lastOrNull() == "Cooking session complete." && voice.state.value.speaking }
        assertTrue(vm.state.value.completed)
        assertEquals(1, spoken.count { it == "Cooking session complete." })
        compose.onNodeWithTag("voice-listen").assertDoesNotExist()
        compose.onNodeWithTag("voice-stop").assertIsDisplayed().performClick()
        compose.onNodeWithTag("voice-stop").assertDoesNotExist()
        assertEquals(0, calls.size)
    }
}
