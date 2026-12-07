package com.group26.aicooking.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import com.group26.aicooking.domain.usecase.matchesIngredientLanguage

data class VoiceState(
    val status: String = "Voice idle",
    val listening: Boolean = false,
    val speaking: Boolean = false,
    val processing: Boolean = false,
    val error: Boolean = false,
)
enum class SpeechOutcome { COMPLETED, FAILED, CANCELLED }
internal const val SPEECH_PLAYBACK_FAILED = "Speech playback failed. Read the text on screen."
internal const val SPEECH_LANGUAGE_UNAVAILABLE = "Speech data for this language is unavailable. Read the text on screen."
internal const val SPEECH_RESULT_TIMEOUT = "No speech result. Check microphone input or type instead."
private const val MAX_LISTENING_MS = 45_000L
private const val SPEECH_RESULT_TIMEOUT_MS = 10_000L
private const val SPEECH_GAIN_MILLIBELS = 1_602

enum class VoiceLanguage(val tag: String, internal val listeningStatus: String, internal val unavailableStatus: String) {
    ENGLISH("en-US", "Listening in en-US…", "English recognition is unavailable. Check language data."),
    MANDARIN("zh-CN", "Listening in Mandarin Chinese…", "Mandarin Chinese recognition is unavailable. Check language data or type instead."),
}

internal fun VoiceLanguage.recognitionText(results: List<String>?): String? = results?.asSequence()
    ?.map(String::trim)?.firstOrNull { text ->
        text.isNotBlank() && (matchesIngredientLanguage(text, tag) ||
            text.any(Char::isDigit) && text.none(Char::isLetter))
    }

internal val VoiceLanguage.requiredLanguageStatus: String get() =
    if (this == VoiceLanguage.MANDARIN) "Please use Chinese in the Chinese app."
    else "Please use English in the English app."

data class VoiceUtterance(val text: String, val language: VoiceLanguage)

internal fun VoiceLanguage.utterance(original: String, chinese: String?): VoiceUtterance = when {
    this == VoiceLanguage.ENGLISH -> VoiceUtterance(original, this)
    !chinese.isNullOrBlank() -> VoiceUtterance(chinese, this)
    original.any { it in '\u3400'..'\u9fff' } -> VoiceUtterance(original, this)
    else -> VoiceUtterance(original, VoiceLanguage.ENGLISH)
}

internal fun recognitionIntent(language: VoiceLanguage) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
    if (Build.VERSION.SDK_INT >= 34) putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, false)
    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
    // Short pauses between ingredients/sentences must not end the cooking question.
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3_000L)
    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3_000L)
    if (Build.VERSION.SDK_INT >= 33) {
        putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION,
            RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
    }
}

interface VoiceController {
    val state: StateFlow<VoiceState>
    fun listen(language: VoiceLanguage, onText: (String) -> Unit)
    fun finishListening()
    fun speak(utterance: VoiceUtterance, onFinished: (SpeechOutcome) -> Unit = {})
    fun stop()
    fun close()
}

class AndroidVoiceController internal constructor(context: Context,
    private val createRecognizer: (Context) -> SpeechRecognizer) : VoiceController {
    constructor(context: Context) : this(context, { SpeechRecognizer.createSpeechRecognizer(it) })
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    override val state = MutableStateFlow(VoiceState())
    private var recognizer: SpeechRecognizer? = null
    private var recognizerReady = false
    private var finishRequested = false
    private var recognitionTimeout: Runnable? = null
    private var tts: TextToSpeech? = null
    private var speechEnhancer: LoudnessEnhancer? = null
    private var speechOutputParams: Bundle? = null
    private var ready = false
    private var generation = 0L
    private var closed = false
    private data class SpeechRequest(val token: Long, val utterance: VoiceUtterance, val onFinished: (SpeechOutcome) -> Unit)
    private var speechRequest: SpeechRequest? = null

    override fun listen(language: VoiceLanguage, onText: (String) -> Unit) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed) return
        stop()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            state.value = VoiceState("No speech recognition service. Use text input.", error = true); return
        }
        val token = generation
        val listeningDeadline = SystemClock.uptimeMillis() + MAX_LISTENING_MS
        try {
            val speech = createRecognizer(context)
            recognizer = speech
            recognizerReady = false
            finishRequested = false
            speech.setRecognitionListener(object : RecognitionListener {
                private val segments = mutableListOf<String>()
                private var segmented = Build.VERSION.SDK_INT >= 33
                private var wrongLanguage = false
                override fun onReadyForSpeech(params: Bundle?) {
                    if (valid(token) && !state.value.processing) {
                        recognizerReady = true
                        if (finishRequested) { finishListening(); return }
                        state.value = VoiceState(language.listeningStatus, listening = true)
                    }
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    // A segment boundary is not the end of a segmented recording session.
                    if (!segmented || finishRequested) awaitRecognitionResult(token)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onSegmentResults(segmentResults: Bundle) {
                    if (!valid(token)) return
                    segmented = true
                    val alternatives = segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = language.recognitionText(alternatives)
                    if (text != null) segments += text
                    else wrongLanguage = wrongLanguage || alternatives.orEmpty().any { it.any(Char::isLetter) }
                    if (!finishRequested) {
                        // Some engines send onEndOfSpeech before their first finalized segment.
                        state.value = VoiceState(language.listeningStatus, listening = true)
                        scheduleRecognitionTimeout(token,
                            (listeningDeadline - SystemClock.uptimeMillis()).coerceAtLeast(0), ::finishListening)
                    }
                }
                override fun onEndOfSegmentedSession() {
                    if (valid(token)) finishResults(null)
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onError(error: Int) {
                    if (!valid(token)) return
                    completeRecognition(when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone denied. Use text input; enable it in Android app settings if needed."
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech match. Try again or type."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network error. Use text input."
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> language.unavailableStatus
                        else -> "Speech engine error ($error). Use text input."
                    })
                }
                override fun onResults(results: Bundle?) {
                    if (!valid(token)) return
                    // Engines that ignore segmented-session extras still return the normal final result.
                    finishResults(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
                }
                private fun finishResults(alternatives: List<String>?) {
                    val text = language.recognitionText(alternatives) ?: segments.takeIf { it.isNotEmpty() }
                        ?.joinToString(if (language == VoiceLanguage.MANDARIN) "" else " ")
                    completeRecognition(when {
                        text != null -> "Speech recognized"
                        wrongLanguage || alternatives.orEmpty().any { it.any(Char::isLetter) } -> language.requiredLanguageStatus
                        else -> "No speech match. Try again or type."
                    })
                    if (text != null) onText(text)
                }
            })
            state.value = VoiceState("Starting speech recognition…", listening = true)
            scheduleRecognitionTimeout(token, MAX_LISTENING_MS, ::finishListening)
            speech.startListening(recognitionIntent(language))
        } catch (_: Exception) {
            completeRecognition("Speech service could not start. Use text input.", cancel = true)
        }
    }

    override fun finishListening() {
        check(Looper.myLooper() == Looper.getMainLooper())
        val speech = recognizer ?: return
        if (state.value.processing) return
        finishRequested = true
        if (!recognizerReady) {
            scheduleRecognitionTimeout(generation, SPEECH_RESULT_TIMEOUT_MS) { completeRecognition(SPEECH_RESULT_TIMEOUT, cancel = true) }
            return
        }
        awaitRecognitionResult(generation)
        try {
            speech.stopListening()
        } catch (_: Exception) {
            completeRecognition(SPEECH_RESULT_TIMEOUT, cancel = true)
        }
    }

    private fun awaitRecognitionResult(token: Long) {
        if (!valid(token) || state.value.processing) return
        state.value = VoiceState("Processing speech…", listening = true, processing = true)
        scheduleRecognitionTimeout(token, SPEECH_RESULT_TIMEOUT_MS) {
            completeRecognition(SPEECH_RESULT_TIMEOUT, cancel = true)
        }
    }

    private fun scheduleRecognitionTimeout(token: Long, delayMs: Long, action: () -> Unit) {
        recognitionTimeout?.let(main::removeCallbacks)
        val timeout = Runnable { if (valid(token)) action() }
        recognitionTimeout = timeout
        main.postDelayed(timeout, delayMs)
    }

    private fun completeRecognition(status: String, cancel: Boolean = false) {
        generation++
        releaseRecognition(cancel)
        state.value = VoiceState(status, error = status != "Speech recognized")
    }

    private fun releaseRecognition(cancel: Boolean) {
        recognitionTimeout?.let(main::removeCallbacks)
        recognitionTimeout = null
        val speech = recognizer
        recognizer = null
        recognizerReady = false
        finishRequested = false
        if (cancel) speech?.cancel()
        speech?.destroy()
    }

    override fun speak(utterance: VoiceUtterance, onFinished: (SpeechOutcome) -> Unit) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed || utterance.text.isBlank()) { onFinished(SpeechOutcome.FAILED); return }
        stop()
        if (utterance.text.length > TextToSpeech.getMaxSpeechInputLength()) {
            state.value = VoiceState("Text is too long for one utterance. Read the text on screen.")
            onFinished(SpeechOutcome.FAILED); return
        }
        speechRequest = SpeechRequest(generation, utterance, onFinished)
        state.value = VoiceState("Preparing speech…", speaking = true)
        if (ready) speakPending()
        else if (tts == null) {
            tts = try { TextToSpeech(context) { result -> main.post {
                if (closed) return@post
                val engine = tts ?: return@post
                ready = result == TextToSpeech.SUCCESS
                if (!ready) {
                    engine.shutdown(); tts = null
                    finishSpeech(generation, SpeechOutcome.FAILED, SPEECH_PLAYBACK_FAILED)
                } else {
                    // Keep every reading at a comfortable pace, including automatic step guidance.
                    engine.setSpeechRate(0.8f)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) { main.post {
                            if (utteranceId == generation.toString() && !closed && speechRequest?.token == generation)
                                state.value = VoiceState("Speaking…", speaking = true)
                        } }
                        override fun onDone(utteranceId: String?) = complete(utteranceId, SpeechOutcome.COMPLETED, "Speech finished")
                        @Deprecated("Platform callback") override fun onError(utteranceId: String?) =
                            complete(utteranceId, SpeechOutcome.FAILED, SPEECH_PLAYBACK_FAILED)
                        override fun onError(utteranceId: String?, errorCode: Int) {
                            val status = if (errorCode == TextToSpeech.ERROR_NOT_INSTALLED_YET)
                                SPEECH_LANGUAGE_UNAVAILABLE else SPEECH_PLAYBACK_FAILED
                            complete(utteranceId, SpeechOutcome.FAILED, status)
                        }
                        override fun onStop(utteranceId: String?, interrupted: Boolean) =
                            complete(utteranceId, SpeechOutcome.CANCELLED, "Voice stopped")
                        private fun complete(id: String?, outcome: SpeechOutcome, status: String) {
                            main.post { id?.toLongOrNull()?.let { finishSpeech(it, outcome, status) } }
                        }
                    })
                    speakPending()
                }
            } } } catch (_: Exception) {
                finishSpeech(generation, SpeechOutcome.FAILED, SPEECH_PLAYBACK_FAILED)
                null
            }
        }
    }

    private fun speakPending() {
        val (token, utterance) = speechRequest ?: return
        if (!valid(token)) return
        val language = runCatching { tts?.setLanguage(Locale.forLanguageTag(utterance.language.tag)) }
            .getOrNull() ?: TextToSpeech.ERROR
        if (language < TextToSpeech.LANG_AVAILABLE) {
            finishSpeech(token, SpeechOutcome.FAILED, SPEECH_LANGUAGE_UNAVAILABLE)
            return
        }
        val outputParams = speechOutputParams ?: createSpeechOutputParams()?.also { speechOutputParams = it }
        if (runCatching { tts?.speak(utterance.text, TextToSpeech.QUEUE_FLUSH, outputParams, token.toString()) }.getOrNull() != TextToSpeech.SUCCESS)
            finishSpeech(token, SpeechOutcome.FAILED, SPEECH_PLAYBACK_FAILED)
    }

    private fun createSpeechOutputParams(): Bundle? {
        val sessionId = runCatching { context.getSystemService(AudioManager::class.java)?.generateAudioSessionId() }
            .getOrNull()?.takeIf { it > 0 } ?: return null
        val enhancer = runCatching { LoudnessEnhancer(sessionId) }.getOrNull() ?: return null
        val enabled = runCatching {
            enhancer.setTargetGain(SPEECH_GAIN_MILLIBELS)
            enhancer.setEnabled(true) == AudioEffect.SUCCESS
        }.getOrDefault(false)
        if (!enabled) {
            enhancer.release()
            return null
        }
        speechEnhancer = enhancer
        return Bundle().apply { putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, sessionId) }
    }
    // 先消费回调再通知调用者；同步停止和迟到的系统回调不能重复完成同一次播报。
    private fun finishSpeech(token: Long, outcome: SpeechOutcome, status: String) {
        val callback = speechRequest?.takeIf { valid(token) && it.token == token }?.onFinished ?: return
        speechRequest = null
        state.value = VoiceState(status)
        callback(outcome)
    }
    private fun valid(token: Long) = !closed && generation == token
    override fun stop() {
        check(Looper.myLooper() == Looper.getMainLooper())
        val callback = speechRequest?.onFinished
        speechRequest = null
        generation++
        releaseRecognition(cancel = true)
        tts?.stop()
        state.value = VoiceState("Voice stopped")
        callback?.invoke(SpeechOutcome.CANCELLED)
    }
    override fun close() {
        stop()
        closed = true
        tts?.shutdown()
        tts = null
        ready = false
        speechEnhancer?.release()
        speechEnhancer = null
        speechOutputParams = null
    }
}

class FixedVoiceController : VoiceController {
    override val state = MutableStateFlow(VoiceState("Voice test double · no audio"))
    override fun listen(language: VoiceLanguage, onText: (String) -> Unit) {
        state.value = VoiceState("Fixed transcript · no recording")
        onText(if (language == VoiceLanguage.MANDARIN) "番茄和大蒜" else "tomato and garlic")
    }
    override fun finishListening() = Unit
    override fun speak(utterance: VoiceUtterance, onFinished: (SpeechOutcome) -> Unit) {
        state.value = VoiceState("Fixed TTS completed · no playback")
        onFinished(SpeechOutcome.COMPLETED)
    }
    override fun stop() { state.value = VoiceState("Voice test double stopped") }
    override fun close() = stop()
}
