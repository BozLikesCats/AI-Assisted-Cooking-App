package com.group26.aicooking

import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.AiGatewayClient
import com.group26.aicooking.ai.AiRequest
import com.group26.aicooking.ai.AiResponseParser
import com.group26.aicooking.ai.CookingAnswer
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.cooking.LiveCookingRoute
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview
import com.group26.aicooking.ui.theme.CookingTheme
import com.group26.aicooking.voice.SpeechOutcome
import com.group26.aicooking.voice.VoiceController
import com.group26.aicooking.voice.VoiceLanguage
import com.group26.aicooking.voice.VoiceState
import com.group26.aicooking.voice.VoiceUtterance
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

class BilingualPlaybackUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private class RecordingVoice : VoiceController {
        override val state = MutableStateFlow(VoiceState())
        val spoken = CopyOnWriteArrayList<VoiceUtterance>()
        var transcript: ((String) -> Unit)? = null
        private var playback: ((SpeechOutcome) -> Unit)? = null

        override fun listen(language: VoiceLanguage, onText: (String) -> Unit) {
            transcript = onText
            state.value = VoiceState("Test listening", listening = true)
        }

        override fun finishListening() {
            state.value = VoiceState("Test processing", listening = true, processing = true)
        }

        override fun speak(utterance: VoiceUtterance, onFinished: (SpeechOutcome) -> Unit) {
            spoken += utterance
            playback = onFinished
            state.value = VoiceState("Test playing", speaking = true)
        }

        fun finish(outcome: SpeechOutcome = SpeechOutcome.COMPLETED) {
            val callback = playback
            playback = null
            state.value = VoiceState()
            callback?.invoke(outcome)
        }

        override fun stop() { transcript = null; finish(SpeechOutcome.CANCELLED) }
        override fun close() = stop()
    }

    @Test fun guidanceAnswersAndCompletionSpeakInTheSelectedLanguage() {
        val originalLocales = AppCompatDelegate.getApplicationLocales()
        val voice = RecordingVoice()
        val base = AppDependencies.fixed()
        val answer = CookingAnswer("Simmer for two minutes.", messageZh = "小火煮两分钟。")
        val ai = object : AiGatewayClient by base.ai {
            override suspend fun askCooking(request: AiRequest) = base.ai.askCooking(request).copy(
                content = AiResponseParser.json.encodeToJsonElement(CookingAnswer.serializer(), answer).jsonObject)
        }
        val dependencies = AppDependencies(ai, base.modelSettings, false, { voice }, base.createCamera, base.recipes,
            base.createPreferencesRepository, base.createFavoriteRepository)
        val cooking = CookingViewModel(ai)
        val first = Step("stir", "Stir for two minutes.", instructionZh = "搅拌两分钟。")
        val englishOnly = Step("serve", "Serve the soup.")
        val chineseOnly = Step("finish", "撒上葱花。")
        val recipe = Recipe("tts-fixture", "Tomato soup", steps = listOf(first, englishOnly, chineseOnly))
        var expectedReadings = 0

        fun switchLanguage(locale: Locale) {
            compose.runOnIdle { AppCompatDelegate.setApplicationLocales(LocaleListCompat.create(locale)) }
            compose.waitUntil(10_000) {
                runCatching { compose.activity.resources.configuration.locales[0]?.language == locale.language }.getOrDefault(false)
            }
            compose.waitForIdle()
        }

        fun expectPlayback(text: String, language: VoiceLanguage) {
            expectedReadings++
            compose.waitUntil(5000) { voice.spoken.size >= expectedReadings }
            assertEquals(expectedReadings, voice.spoken.size)
            assertEquals(VoiceUtterance(text, language), voice.spoken.last())
        }

        fun speak(text: String) {
            compose.runOnIdle { voice.finish() }
            compose.openCookingChat()
            compose.onNodeWithTag("voice-listen").performClick()
            compose.runOnIdle { checkNotNull(voice.transcript)(text) }
        }

        fun readFrom(screen: String, label: String) {
            if (screen == "cooking-screen" && compose.onAllNodesWithTag("cooking-ai-sheet").fetchSemanticsNodes().isNotEmpty())
                compose.closeCookingChat()
            if (screen == "cooking-chat-list" && compose.onAllNodesWithTag("cooking-ai-sheet").fetchSemanticsNodes().isEmpty())
                compose.openCookingChat()
            val menu = hasTestTag("voice-read-menu") and hasAnyAncestor(hasTestTag(screen))
            compose.scrollToNode(screen, menu)
            compose.onNode(menu).performClick()
            compose.onNodeWithText(label).performClick()
        }

        try {
            switchLanguage(Locale.SIMPLIFIED_CHINESE)
            compose.runOnUiThread {
                cooking.acceptPreview(ReviewedRecipePreview("tts-preview", recipe, "Fixture", "1", "", emptyMap()))
                compose.activity.setContent { CookingTheme { LiveCookingRoute(cooking, dependencies) } }
            }
            expectPlayback(checkNotNull(first.instructionZh), VoiceLanguage.MANDARIN)
            speak("重复这一步")
            expectPlayback(checkNotNull(first.instructionZh), VoiceLanguage.MANDARIN)
            readFrom("cooking-screen", "朗读当前步骤")
            expectPlayback(checkNotNull(first.instructionZh), VoiceLanguage.MANDARIN)
            speak("这一步要煮多久？")
            expectPlayback(checkNotNull(answer.messageZh), VoiceLanguage.MANDARIN)
            readFrom("cooking-chat-list", "朗读最新回答")
            expectPlayback(checkNotNull(answer.messageZh), VoiceLanguage.MANDARIN)

            switchLanguage(Locale.ENGLISH)
            compose.waitUntil(5000) { !voice.state.value.speaking }
            assertEquals(expectedReadings, voice.spoken.size)
            readFrom("cooking-chat-list", "Read latest answer")
            expectPlayback(answer.message, VoiceLanguage.ENGLISH)
            compose.closeCookingChat()
            speak("next step")
            expectPlayback(englishOnly.instruction, VoiceLanguage.ENGLISH)

            switchLanguage(Locale.SIMPLIFIED_CHINESE)
            readFrom("cooking-screen", "朗读当前步骤")
            expectPlayback(englishOnly.instruction, VoiceLanguage.ENGLISH)
            speak("下一步")
            expectPlayback(chineseOnly.instruction, VoiceLanguage.MANDARIN)
            speak("完成这一步")
            compose.onNodeWithTag("cooking-confirm-action").assertIsDisplayed().performClick()
            expectPlayback("烹饪已完成。", VoiceLanguage.MANDARIN)
        } finally {
            compose.runOnIdle {
                voice.close()
                cooking.viewModelScope.cancel()
                AppCompatDelegate.setApplicationLocales(originalLocales)
            }
        }
    }
}
