package com.group26.aicooking.ui.cooking

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import kotlinx.serialization.json.*
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview
import com.group26.aicooking.domain.model.Timer
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.domain.usecase.TimerManager
import com.group26.aicooking.domain.usecase.TimerStartResult
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ChatMessage(val text: String, val fromUser: Boolean = false, val label: String = "LOCAL")
enum class PendingCookingAction { NEXT, PREVIOUS, START_TIMER, FINISH }
enum class PreviewAcceptance { ACCEPTED, ALREADY_ACCEPTED, REPLACE_REQUIRED, EXPIRED, INVALID }

data class CookingVoiceRound(val id: Long, val sessionId: String, val stepId: String,
    val contextGeneration: Long, val inputRevision: Long)
data class CookingSpeech(val id: String, val text: String, val sessionId: String, val stepId: String,
    val contextGeneration: Long)
data class CookingVoiceState(val revision: Long = 0, val round: CookingVoiceRound? = null,
    val speech: CookingSpeech? = null, val transcript: String? = null)

data class CookingUiState(
    val preview: ReviewedRecipePreview? = null,
    val sessionId: String? = null,
    val stepIndex: Int = 0,
    val messages: List<ChatMessage> = emptyList(),
    val question: String = "",
    val pending: PendingCookingAction? = null,
    val timer: Timer? = null,
    val completed: Boolean = false,
    val notice: String? = null,
    val inputRevision: Long = 0,
    val contextGeneration: Long = 0,
) {
    val recipe get() = preview?.recipe
    val previewId get() = preview?.previewId
    val step get() = recipe?.steps?.getOrNull(stepIndex)
    val isLastStep get() = recipe?.steps?.lastIndex == stepIndex
}

sealed interface CookingEvent {
    data class Question(val value: String) : CookingEvent
    data object Send : CookingEvent
    data object Explain : CookingEvent
    data object Repeat : CookingEvent
    data object Next : CookingEvent
    data object Previous : CookingEvent
    data object StartTimer : CookingEvent
    data object CancelTimer : CookingEvent
    data object Confirm : CookingEvent
    data object Dismiss : CookingEvent
    data object Voice : CookingEvent
    data object Restart : CookingEvent
}

/** AI can answer; only the existing user-confirmation flow changes step/timer state. */
class CookingViewModel(
    private val ai: AiGatewayClient,
    nowMillis: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel() {
    private val mutableState = MutableStateFlow(CookingUiState())
    val state = mutableState.asStateFlow()
    private val consumedIds = mutableSetOf<String>()
    private val task = AiTask(viewModelScope, ai)
    private val timers = TimerManager(viewModelScope, nowMillis)
    private val mutableVoice = MutableStateFlow(CookingVoiceState())
    val voiceState = mutableVoice.asStateFlow()
    private var page = 0L
    private var pageActive = false
    private var voiceRound = 0L
    private var stepVisit = 0L
    private var announcedVisit = -1L
    init { viewModelScope.launch { timers.state.collect { it?.let(::publishTimer) } } }
    val aiState = task.state
    val aiLabel get() = ai.label
    fun enterPage(): () -> Unit {
        val owner = ++page
        val release = task.enterPage()
        pageActive = true
        stopVoice()
        offerStepSpeech()
        return {
            if (owner == page) { pageActive = false; stopVoice(); release() }
        }
    }
    val attempts = task.attempts
    fun cancelAi() { stopVoice(); task.invalidate("Question cancelled. Your current input is kept.") }
    fun retryAi() { if (aiState.value.canRetry) { stopVoice(); task.retry() } }
    fun onAiConfigurationChanged() { stopVoice(); task.invalidate() }
    fun onCookingVisible() = timers.refresh()

    private fun changeContext(next: CookingUiState) {
        val changedStep = next.sessionId != state.value.sessionId || next.step?.id != state.value.step?.id
        stopVoice()
        mutableState.value = next.copy(contextGeneration = state.value.contextGeneration + 1)
        task.invalidate()
        if (changedStep) { stepVisit++; offerStepSpeech() }
    }

    // 轮次先消费再发送，草稿独立保留；配置、页面与业务变化会直接清除当前轮次。
    fun beginVoiceQuestion(): CookingVoiceRound? {
        val current = state.value
        if (!canUseVoice() || voiceState.value.round != null) return null
        stopVoice()
        val round = CookingVoiceRound(++voiceRound, current.sessionId!!, current.step!!.id,
            current.contextGeneration, current.inputRevision)
        mutableVoice.value = voiceState.value.copy(round = round, transcript = null)
        return round
    }

    fun isVoiceRoundCurrent(round: CookingVoiceRound): Boolean = canUseVoice() && voiceState.value.round == round &&
        state.value.sessionId == round.sessionId && state.value.step?.id == round.stepId &&
        state.value.contextGeneration == round.contextGeneration && state.value.inputRevision == round.inputRevision

    fun submitVoiceTranscript(round: CookingVoiceRound, text: String) {
        if (!isVoiceRoundCurrent(round)) return
        stopVoice()
        val question = text.trim()
        mutableVoice.value = voiceState.value.copy(transcript = question)
        ask(question, clearEditor = false, spokenQuestion = true)
    }

    fun stopVoice() {
        mutableVoice.value = voiceState.value.copy(revision = voiceState.value.revision + 1, round = null, speech = null)
    }

    fun prepareManualSpeech(): Boolean {
        if (!canUseVoice()) return false
        stopVoice()
        return true
    }

    private fun canUseVoice() = pageActive && !state.value.completed && state.value.step != null &&
        state.value.sessionId != null && state.value.pending == null && !aiState.value.running

    private fun offerSpeech(id: String, text: String) {
        val current = state.value
        if (!pageActive || current.pending != null || current.completed || current.sessionId == null || current.step == null) return
        mutableVoice.value = voiceState.value.copy(speech = CookingSpeech(id, text, current.sessionId,
            current.step!!.id, current.contextGeneration))
    }

    private fun offerStepSpeech() {
        if (!pageActive || state.value.completed || state.value.step == null || announcedVisit == stepVisit) return
        announcedVisit = stepVisit
        offerSpeech("step:$stepVisit", state.value.step!!.instruction)
    }

    // 在调用 TTS 前取走事件：失败、重组、返回页面都不自动补播。
    fun takeSpeech(id: String): CookingSpeech? {
        val speech = voiceState.value.speech?.takeIf { it.id == id } ?: return null
        mutableVoice.value = voiceState.value.copy(speech = null)
        return speech.takeIf { canUseVoice() && it.sessionId == state.value.sessionId && it.stepId == state.value.step?.id &&
            it.contextGeneration == state.value.contextGeneration }
    }

    private fun cancelCurrentTimer() { state.value.timer?.let { timers.cancel(it.timerId) } }

    private fun publishTimer(timer: Timer) {
        val current = state.value
        if (current.completed || timer.sessionId != current.sessionId || timer.recipeId != current.recipe?.id ||
            timer.stepId != current.step?.id || timer.timerId != current.timer?.timerId) return
        val statusChanged = current.timer?.status != timer.status
        val next = current.copy(timer = timer, messages = if (statusChanged && timer.status == TimerStatus.FINISHED)
            (current.messages + ChatMessage("The reminder has ended. Check the food and confirm when ready; the current step is unchanged.", label = "TIMER")).takeLast(20)
            else current.messages)
        if (statusChanged) changeContext(next) else mutableState.value = next
    }

    private fun ask(question: String, clearEditor: Boolean, spokenQuestion: Boolean = false) {
        if (task.state.value.running) return
        val snapshot = state.value
        val preview = snapshot.preview ?: return
        val step = snapshot.step ?: return
        if (question.isBlank() || question.length > 1000 || preview.rawText.length > 20_000) {
            mutableState.update { it.copy(notice = "Use a question of 1–1000 characters and a source of at most 20000 characters. Nothing is truncated.") }; return
        }
        mutableState.update { it.copy(question = if (clearEditor) "" else it.question,
            inputRevision = it.inputRevision + if (clearEditor) 1 else 0,
            messages = (it.messages + ChatMessage(question, true)).takeLast(20), notice = null) }
        val editorRevision = state.value.inputRevision
        val request = AiRequest(operation = "askCooking", promptVersion = ai.cookingPromptVersion, context = AiContext(sourceVersion = preview.sourceVersion,
            previewId = preview.previewId, stepId = step.id, contextGeneration = snapshot.contextGeneration), input = buildJsonObject {
            put("question", question); put("title", preview.recipe.title); put("rawText", preview.rawText)
            put("currentInstruction", step.instruction); put("timerStatus", when (snapshot.timer?.status) {
                null -> "WAITING"; TimerStatus.RUNNING -> "ACTIVE"; TimerStatus.FINISHED -> "FINISHED"; TimerStatus.CANCELLED -> "CANCELLED"
            })
            put("timerIsDemonstration", false)
            put("timerRemainingSeconds", snapshot.timer?.remainingSeconds?.let(::JsonPrimitive) ?: JsonNull)
            put("startCondition", step.startCondition?.let(::JsonPrimitive) ?: JsonNull)
            put("timerSeconds", step.timerSeconds?.let(::JsonPrimitive) ?: JsonNull)
            putJsonArray("ingredients") { preview.recipe.ingredients.forEach { add(buildJsonObject { put("name", it.name); put("amount", it.amount) }) } }
            putJsonArray("steps") { preview.recipe.steps.forEach { add(buildJsonObject { put("id", it.id); put("instruction", it.instruction) }) } }
            putJsonArray("history") { snapshot.messages.takeLast(6).forEach { add(buildJsonObject { put("role", if (it.fromUser) "user" else "assistant"); put("text", it.text) }) } }
        })
        val current = { state.value.previewId == preview.previewId && state.value.step?.id == step.id &&
            state.value.contextGeneration == snapshot.contextGeneration && !state.value.completed }
        task.start(request, current, { current() && state.value.inputRevision == editorRevision }) { reply ->
            val answer = AiResponseParser.answer(reply, step.id)
            val text = answer.message + if (answer.proposedAction != null) "\nUse the existing step or timer buttons to confirm any action." else ""
            mutableState.update { it.copy(messages = (it.messages + ChatMessage(text, label = ai.label)).takeLast(20)) }
            if (spokenQuestion) offerSpeech(reply.requestId, text)
        }
    }

    /** Only the review handoff installs a snapshot; navigating to an ID never reloads a recipe. */
    fun acceptPreview(preview: ReviewedRecipePreview, replacePreviewId: String? = null): PreviewAcceptance {
        val currentId = state.value.previewId
        if (currentId == preview.previewId) return PreviewAcceptance.ALREADY_ACCEPTED
        if (preview.previewId in consumedIds) return PreviewAcceptance.EXPIRED
        if (preview.previewId.isBlank() || preview.recipe.steps.isEmpty() ||
            preview.recipe.steps.map { it.id }.distinct().size != preview.recipe.steps.size ||
            preview.recipe.steps.any { it.instruction.isBlank() || it.id.isBlank() ||
                (it.timerSeconds != null && (it.timerSeconds <= 0 || it.startCondition.isNullOrBlank())) }) return PreviewAcceptance.INVALID
        if (currentId != null && replacePreviewId != currentId) return PreviewAcceptance.REPLACE_REQUIRED
        if (replacePreviewId != null && replacePreviewId != currentId) return PreviewAcceptance.EXPIRED
        val independent = preview.copy(recipe = preview.recipe.copy(
            ingredients = preview.recipe.ingredients.map { it.copy() }, steps = preview.recipe.steps.map { it.copy() }),
            stepSources = preview.stepSources.toMap())
        consumedIds += preview.previewId
        cancelCurrentTimer()
        changeContext(CookingUiState(preview = independent, sessionId = UUID.randomUUID().toString()))
        return PreviewAcceptance.ACCEPTED
    }

    fun onEvent(event: CookingEvent) {
        when (event) {
            is CookingEvent.Question -> {
                if (voiceState.value.round != null) stopVoice()
                task.invalidateRetry(); mutableState.update { it.copy(question = event.value, inputRevision = it.inputRevision + 1) }; return
            }
            CookingEvent.Send -> { stopVoice(); ask(state.value.question.trim(), true); return }
            CookingEvent.Explain -> { stopVoice(); ask("Please explain the current step.", false); return }
            else -> Unit
        }
        val current = state.value
        fun reply(text: String) { mutableState.value = current.copy(messages = (current.messages + ChatMessage(text)).takeLast(20)) }
        when (event) {
            is CookingEvent.Question, CookingEvent.Send, CookingEvent.Explain -> Unit // Handled above.
            CookingEvent.Repeat -> reply("Current instruction: ${current.step?.instruction.orEmpty()}")
            CookingEvent.Next -> if (current.recipe != null && !current.completed) mutableState.value = current.copy(pending =
                if (current.isLastStep) PendingCookingAction.FINISH else PendingCookingAction.NEXT)
            CookingEvent.Previous -> if (current.stepIndex > 0 && !current.completed) mutableState.value = current.copy(pending = PendingCookingAction.PREVIOUS)
            CookingEvent.StartTimer -> if (canStartTimer(current)) mutableState.value = current.copy(pending = PendingCookingAction.START_TIMER)
            CookingEvent.CancelTimer -> if (current.timer?.status == TimerStatus.RUNNING) {
                cancelCurrentTimer()
                timers.state.value?.let(::publishTimer)
                mutableState.update { it.copy(pending = null) }
            }
            CookingEvent.Confirm -> confirm(current)
            CookingEvent.Dismiss -> mutableState.value = current.copy(pending = null)
            CookingEvent.Voice -> mutableState.value = current.copy(notice = "Use the microphone control or continue with text and buttons.")
            CookingEvent.Restart -> if (current.preview != null) {
                cancelCurrentTimer()
                changeContext(CookingUiState(preview = current.preview, sessionId = UUID.randomUUID().toString()))
            }
        }
        if (state.value.pending != null) stopVoice()
    }

    private fun canStartTimer(current: CookingUiState) = current.sessionId != null && !current.completed &&
        (current.step?.timerSeconds ?: 0) > 0 && !current.step?.startCondition.isNullOrBlank() && current.timer?.status != TimerStatus.RUNNING

    private fun confirm(current: CookingUiState) {
        if (current.completed) return
        when (current.pending) {
            PendingCookingAction.START_TIMER -> {
                if (!canStartTimer(current)) return
                val step = current.step!!
                when (val result = timers.start(current.sessionId!!, current.recipe!!.id, step.id,
                    step.timerSeconds!!, ::publishTimer)) {
                    is TimerStartResult.Started -> changeContext(current.copy(pending = null, timer = result.timer))
                    is TimerStartResult.AlreadyRunning -> mutableState.value = current.copy(pending = null, notice = "A timer is already running.")
                    TimerStartResult.ScopeInactive -> mutableState.value = current.copy(pending = null, notice = "This cooking session is no longer active.")
                }
            }
            PendingCookingAction.NEXT, PendingCookingAction.PREVIOUS -> {
                cancelCurrentTimer()
                val index = if (current.pending == PendingCookingAction.NEXT) current.stepIndex + 1 else current.stepIndex - 1
                changeContext(current.copy(stepIndex = index.coerceIn(0, current.recipe!!.steps.lastIndex), pending = null,
                    timer = null, messages = emptyList(), question = "", notice = null))
            }
            PendingCookingAction.FINISH -> {
                cancelCurrentTimer()
                changeContext(current.copy(pending = null, completed = true, timer = null))
            }
            null -> Unit
        }
    }
}
