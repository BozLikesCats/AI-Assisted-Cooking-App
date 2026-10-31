package com.group26.aicooking.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

data class VoiceState(val status: String = "Voice idle", val listening: Boolean = false, val speaking: Boolean = false)
enum class SpeechOutcome { COMPLETED, FAILED, CANCELLED }
interface VoiceController {
    val state: StateFlow<VoiceState>
    fun listen(onText: (String) -> Unit)
    fun speak(text: String, onFinished: (SpeechOutcome) -> Unit = {})
    fun stop()
    fun close()
}

class AndroidVoiceController(context: Context) : VoiceController {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    override val state = MutableStateFlow(VoiceState())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ready = false
    private var generation = 0L
    private var closed = false
    private var pendingSpeech: Pair<Long, String>? = null
    private var speechCompletion: Pair<Long, (SpeechOutcome) -> Unit>? = null

    override fun listen(onText: (String) -> Unit) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed) return
        stop()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            state.value = VoiceState("No speech recognition service. Use text input."); return
        }
        val token = generation
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).also { speech ->
                speech.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { if (valid(token)) state.value = VoiceState("Listening in en-US…", listening = true) }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { if (valid(token)) state.value = VoiceState("Processing speech…", listening = true) }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                    override fun onError(error: Int) {
                        if (!valid(token)) return
                        generation++
                        recognizer?.destroy(); recognizer = null
                        state.value = VoiceState(when (error) {
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied. Use text input."
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech match. Try again or type."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network error. Use text input."
                            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "English recognition is unavailable. Check language data."
                            else -> "Speech engine error ($error). Use text input."
                        })
                    }
                    override fun onResults(results: Bundle?) {
                        if (!valid(token)) return
                        generation++
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        recognizer?.destroy(); recognizer = null
                        state.value = VoiceState(if (text.isNullOrBlank()) "No speech match. Type instead." else "Speech recognized")
                        if (!text.isNullOrBlank()) onText(text)
                    }
                })
                state.value = VoiceState("Starting en-US recognition…", listening = true)
                speech.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                })
            }
        } catch (_: Exception) { recognizer?.destroy(); recognizer = null; state.value = VoiceState("Speech service could not start. Use text input.") }
    }

    override fun speak(text: String, onFinished: (SpeechOutcome) -> Unit) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (closed || text.isBlank()) { onFinished(SpeechOutcome.FAILED); return }
        stop()
        if (text.length > TextToSpeech.getMaxSpeechInputLength()) {
            state.value = VoiceState("Text is too long for one utterance. Read the text on screen.")
            onFinished(SpeechOutcome.FAILED); return
        }
        pendingSpeech = generation to text
        speechCompletion = generation to onFinished
        state.value = VoiceState("Preparing speech…", speaking = true)
        if (ready) speakPending()
        else if (tts == null) {
            state.value = VoiceState("Initializing English TTS…", speaking = true)
            tts = try { TextToSpeech(context) { result -> main.post {
                if (closed) return@post
                val engine = tts ?: return@post
                val language = runCatching {
                    if (result == TextToSpeech.SUCCESS) engine.setLanguage(Locale.US) else TextToSpeech.ERROR
                }.getOrDefault(TextToSpeech.ERROR)
                ready = language >= TextToSpeech.LANG_AVAILABLE
                if (!ready) {
                    engine.shutdown(); tts = null
                    finishSpeech(generation, SpeechOutcome.FAILED, "English TTS data or engine unavailable. Read the visible text.")
                } else {
                    // Keep every reading at a comfortable pace, including automatic step guidance.
                    engine.setSpeechRate(0.8f)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) { main.post {
                            if (utteranceId == generation.toString() && !closed && speechCompletion?.first == generation)
                                state.value = VoiceState("Speaking in English", speaking = true)
                        } }
                        override fun onDone(utteranceId: String?) = complete(utteranceId, SpeechOutcome.COMPLETED, "Speech finished")
                        @Deprecated("Platform callback") override fun onError(utteranceId: String?) =
                            complete(utteranceId, SpeechOutcome.FAILED, "TTS engine failed. Read the visible text.")
                        override fun onError(utteranceId: String?, errorCode: Int) =
                            complete(utteranceId, SpeechOutcome.FAILED, "TTS engine failed. Read the visible text.")
                        override fun onStop(utteranceId: String?, interrupted: Boolean) =
                            complete(utteranceId, SpeechOutcome.CANCELLED, "Voice stopped")
                        private fun complete(id: String?, outcome: SpeechOutcome, status: String) {
                            main.post { id?.toLongOrNull()?.let { finishSpeech(it, outcome, status) } }
                        }
                    })
                    speakPending()
                }
            } } } catch (_: Exception) {
                finishSpeech(generation, SpeechOutcome.FAILED, "TTS could not start. Read the visible text.")
                null
            }
        }
    }

    private fun speakPending() {
        val (token, text) = pendingSpeech ?: return
        pendingSpeech = null
        if (!valid(token)) return
        if (runCatching { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, token.toString()) }.getOrNull() != TextToSpeech.SUCCESS)
            finishSpeech(token, SpeechOutcome.FAILED, "TTS could not speak. Read the visible text.")
    }
    // 先消费回调再通知调用者；同步停止和迟到的系统回调不能重复完成同一次播报。
    private fun finishSpeech(token: Long, outcome: SpeechOutcome, status: String) {
        val callback = speechCompletion?.takeIf { valid(token) && it.first == token }?.second ?: return
        speechCompletion = null; pendingSpeech = null
        state.value = VoiceState(status)
        callback(outcome)
    }
    private fun valid(token: Long) = !closed && generation == token
    override fun stop() {
        check(Looper.myLooper() == Looper.getMainLooper())
        val callback = speechCompletion?.second
        speechCompletion = null
        generation++; pendingSpeech = null
        recognizer?.cancel(); recognizer?.destroy(); recognizer = null
        tts?.stop()
        state.value = VoiceState("Voice stopped")
        callback?.invoke(SpeechOutcome.CANCELLED)
    }
    override fun close() { stop(); closed = true; tts?.shutdown(); tts = null; ready = false }
}

class FixedVoiceController : VoiceController {
    override val state = MutableStateFlow(VoiceState("Voice test double · no audio"))
    override fun listen(onText: (String) -> Unit) { state.value = VoiceState("Fixed transcript · no recording"); onText("tomato and garlic") }
    override fun speak(text: String, onFinished: (SpeechOutcome) -> Unit) {
        state.value = VoiceState("Fixed TTS completed · no playback")
        onFinished(SpeechOutcome.COMPLETED)
    }
    override fun stop() { state.value = VoiceState("Voice test double stopped") }
    override fun close() = stop()
}
