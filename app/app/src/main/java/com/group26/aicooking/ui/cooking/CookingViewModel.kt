package com.group26.aicooking.ui.cooking

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import com.group26.aicooking.data.remote.themealdb.CatalogTranslations
import com.group26.aicooking.voice.CookingVoiceIntent
import com.group26.aicooking.voice.parseCookingVoiceIntent
import com.group26.aicooking.voice.SpeechOutcome
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview
import com.group26.aicooking.domain.model.Timer
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.domain.model.CookingSessionMemory
import com.group26.aicooking.domain.model.RecipeHistoryStage
import com.group26.aicooking.domain.usecase.TimerManager
import com.group26.aicooking.domain.usecase.TimerStartResult
import com.group26.aicooking.domain.usecase.TimerAlarmScheduler
import com.group26.aicooking.domain.usecase.TimerAlarmResult
import com.group26.aicooking.domain.usecase.NoOpTimerAlarmScheduler
import com.group26.aicooking.domain.usecase.CookingControlCommand
import com.group26.aicooking.domain.usecase.parseCookingControlCommand
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.*

data class ChatMessage(val text: String, val fromUser: Boolean = false, val label: String = "LOCAL",
    val id: String = UUID.randomUUID().toString(), val textZh: String? = null, val photoCount: Int = 0)
enum class PendingCookingAction { NEXT, PREVIOUS, GO_TO_STEP, START_TIMER, CANCEL_TIMER, FINISH, END, RESTART }
enum class PreviewAcceptance { ACCEPTED, ALREADY_ACCEPTED, REPLACE_REQUIRED, EXPIRED, INVALID }
enum class CookingVoicePurpose { INPUT, CONFIRMATION }
enum class CookingSpeechPurpose { GUIDANCE, CONFIRMATION, COMPLETION }
enum class VoiceSubmission { COMMAND, QUESTION, CONFIRMATION, REJECTED }

data class CookingVoiceRound(val id: Long, val sessionId: String, val stepId: String,
    val contextGeneration: Long, val inputRevision: Long,
    val purpose: CookingVoicePurpose = CookingVoicePurpose.INPUT, val confirmationId: String? = null)
data class CookingSpeech(val id: String, val text: String, val sessionId: String, val stepId: String,
    val contextGeneration: Long, val purpose: CookingSpeechPurpose = CookingSpeechPurpose.GUIDANCE,
    val confirmationId: String? = null, val textZh: String? = null)
data class CookingVoiceState(val revision: Long = 0, val round: CookingVoiceRound? = null,
    val speech: CookingSpeech? = null, val transcript: String? = null)

data class CookingUiState(
    val preview: ReviewedRecipePreview? = null,
    val sessionId: String? = null,
    val stepIndex: Int = 0,
    val messages: List<ChatMessage> = emptyList(),
    val question: String = "",
    val pending: PendingCookingAction? = null,
    val confirmationId: String? = null,
    val pendingStepIndex: Int? = null,
    val timer: Timer? = null,
    val completed: Boolean = false,
    val notice: String? = null,
    val inputRevision: Long = 0,
    val contextGeneration: Long = 0,
    val pendingPhoto: CookingPhoto? = null,
    val historyPhotos: List<CookingPhoto> = emptyList(),
) {
    val recipe get() = preview?.recipe
    val previewId get() = preview?.previewId
    val step get() = recipe?.steps?.getOrNull(stepIndex)
    val isLastStep get() = recipe?.steps?.lastIndex == stepIndex
    val hasActiveTimer get() = timer?.status == TimerStatus.RUNNING || timer?.status == TimerStatus.PAUSED
    val hasStepConfirmation get() = confirmationId != null && pending != null && pending != PendingCookingAction.START_TIMER
    val confirmationStepIndex get() = pending?.let { destinationIndex(it, pendingStepIndex) }
    fun destinationIndex(action: PendingCookingAction, target: Int?): Int? = when (action) {
        PendingCookingAction.NEXT -> stepIndex + 1
        PendingCookingAction.PREVIOUS -> stepIndex - 1
        PendingCookingAction.GO_TO_STEP -> target
        else -> null
    }
    val confirmationTitle get() = when (pending) {
        PendingCookingAction.NEXT -> "Have you completed this step?"
        PendingCookingAction.PREVIOUS -> "Return to the previous step?"
        PendingCookingAction.GO_TO_STEP -> "Switch to another step?"
        PendingCookingAction.CANCEL_TIMER -> "Cancel this timer?"
        PendingCookingAction.FINISH -> "Have you finished the final step?"
        PendingCookingAction.END -> "End this cooking session?"
        PendingCookingAction.RESTART -> "Restart this recipe?"
        else -> if (step?.startCondition == null) "Start the timer again?" else "Is the starting condition met?"
    }
    val confirmationDescription get() = when {
        pending == PendingCookingAction.START_TIMER -> step?.startCondition.orEmpty() + " The countdown starts after you confirm."
        pending == PendingCookingAction.CANCEL_TIMER -> "The remaining countdown will be cleared."
        timer?.status == TimerStatus.RUNNING -> "Continuing will cancel the active timer."
        timer?.status == TimerStatus.PAUSED -> "Continuing will cancel the paused timer."
        pending == PendingCookingAction.FINISH || pending == PendingCookingAction.END -> "This will end the cooking session."
        pending == PendingCookingAction.RESTART -> "Cooking will restart from the first step."
        else -> "Your step changes only after you confirm."
    }
    val confirmationPrompt get() = "$confirmationTitle $confirmationDescription Say yes or confirm to continue, or no or cancel to stay."
}

sealed interface CookingEvent {
    data class Question(val value: String) : CookingEvent
    data object Send : CookingEvent
    data object Explain : CookingEvent
    data object Repeat : CookingEvent
    data object Next : CookingEvent
    data object Previous : CookingEvent
    data object StartTimer : CookingEvent
    data object PauseTimer : CookingEvent
    data object ResumeTimer : CookingEvent
    data object CancelTimer : CookingEvent
    data object Confirm : CookingEvent
    data object Dismiss : CookingEvent
    data object Voice : CookingEvent
    data object Restart : CookingEvent
}

/** Cooking state and AI actions share the same step and timer controls. */
class CookingViewModel(
    private val ai: AiGatewayClient,
    private val onHistory: (recipeId: String, sessionId: String, stage: RecipeHistoryStage) -> Unit = { _, _, _ -> },
    private val alarmScheduler: TimerAlarmScheduler = NoOpTimerAlarmScheduler,
    nowMillis: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel() {
    private val mutableState = MutableStateFlow(CookingUiState())
    val state = mutableState.asStateFlow()
    private val consumedIds = mutableSetOf<String>()
    private val task = AiTask(viewModelScope, ai)
    private val timers = TimerManager(viewModelScope, nowMillis)
    private val mutableAlarmPermissionRequests = MutableSharedFlow<TimerAlarmResult>(extraBufferCapacity = 1)
    val alarmPermissionRequests = mutableAlarmPermissionRequests.asSharedFlow()
    private val mutableForegroundAlerts = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val foregroundAlerts = mutableForegroundAlerts.asSharedFlow()
    private var appForeground = true
    private var lastDirectAlertId: String? = null
    private var memory: CookingSessionMemory? = null
    private val photoHistory = mutableMapOf<String, List<CookingPhoto>>()
    private val mutableVoice = MutableStateFlow(CookingVoiceState())
    val voiceState = mutableVoice.asStateFlow()
    private var page = 0L
    private var pageActive = false
    private var voiceRound = 0L
    private var stepVisit = 0L
    private var announcedVisit = -1L
    private var activeSpeech: CookingSpeech? = null
    private var speechDeadline: Job? = null
    private var listeningDeadline: Job? = null
    init { viewModelScope.launch { timers.state.collect { it?.let(::publishTimer) } } }
    val aiState = task.state
    val aiLabel get() = ai.label
    val cookingVisionEnabled get() = ai.cookingVisionEnabled

    fun attachPhoto(bytes: ByteArray, capturedAt: Long) {
        val current = state.value
        if (!ai.cookingVisionEnabled || current.completed || aiState.value.running || current.pending != null) return
        val session = current.sessionId ?: return
        val preview = current.previewId ?: return
        val step = current.step ?: return
        if (bytes.isEmpty() || bytes.size > COOKING_IMAGE_LIMIT || capturedAt <= 0) {
            mutableState.update { it.copy(notice = "No image was captured. Please take another photo.") }; return
        }
        stopVoice(); task.invalidateRetry()
        val photo = CookingPhoto(UUID.randomUUID().toString(), session, preview, step.id, capturedAt, bytes)
        mutableState.update { it.copy(pendingPhoto = photo, historyPhotos = photoHistory[step.id].orEmpty(),
            inputRevision = it.inputRevision + 1, notice = null) }
    }

    fun removePhoto() {
        if (aiState.value.running) return
        stopVoice(); task.invalidateRetry()
        mutableState.update { it.copy(pendingPhoto = null, inputRevision = it.inputRevision + 1) }
    }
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
    fun dismissChat() {
        if (task.state.value.running) cancelAi() else stopVoice()
    }
    fun retryAi() { if (aiState.value.canRetry) { stopVoice(); task.retry() } }
    fun onAiConfigurationChanged() { stopVoice(); task.invalidate() }
    fun onCookingVisible() = timers.refresh()

    fun onAppForegroundChanged(foreground: Boolean) {
        if (appForeground == foreground) return
        appForeground = foreground
        val timer = state.value.timer ?: return
        if (foreground) {
            if (timer.status == TimerStatus.RUNNING || timer.status == TimerStatus.FINISHED) {
                alarmScheduler.cancel()
                if (timer.status == TimerStatus.FINISHED) alertInForeground(timer)
                else timers.refresh()
            }
        } else if (timer.status == TimerStatus.RUNNING) scheduleAlarm(timer)
    }

    private fun changeContext(next: CookingUiState) {
        val changedStep = next.sessionId != state.value.sessionId || next.step?.id != state.value.step?.id
        if (next.sessionId != state.value.sessionId || next.completed) photoHistory.clear()
        stopVoice()
        mutableState.value = next.copy(contextGeneration = state.value.contextGeneration + 1,
            pendingPhoto = next.pendingPhoto.takeUnless { changedStep || next.completed },
            historyPhotos = photoHistory[next.step?.id].orEmpty())
        task.invalidate()
        if (changedStep) { stepVisit++; offerStepSpeech() }
    }

    // 轮次先消费再发送，草稿独立保留；配置、页面与业务变化会直接清除当前轮次。
    fun beginVoiceInput(): CookingVoiceRound? = beginVoiceRound(CookingVoicePurpose.INPUT)

    fun beginVoiceConfirmation(confirmationId: String): CookingVoiceRound? =
        if (state.value.confirmationId == confirmationId) beginVoiceRound(CookingVoicePurpose.CONFIRMATION) else null

    private fun beginVoiceRound(purpose: CookingVoicePurpose): CookingVoiceRound? {
        val current = state.value
        if (!canUseVoice(purpose) || voiceState.value.round != null) return null
        stopVoice()
        val round = CookingVoiceRound(++voiceRound, current.sessionId!!, current.step!!.id,
            current.contextGeneration, current.inputRevision, purpose,
            current.confirmationId.takeIf { purpose == CookingVoicePurpose.CONFIRMATION })
        mutableState.update { it.copy(notice = null) }
        mutableVoice.value = voiceState.value.copy(round = round, transcript = null)
        return round
    }

    fun isVoiceRoundCurrent(round: CookingVoiceRound): Boolean = canUseVoice(round.purpose) && voiceState.value.round == round &&
        state.value.sessionId == round.sessionId && state.value.step?.id == round.stepId &&
        state.value.contextGeneration == round.contextGeneration && state.value.inputRevision == round.inputRevision &&
        (round.purpose != CookingVoicePurpose.CONFIRMATION || round.confirmationId == state.value.confirmationId)

    fun onVoiceListening(round: CookingVoiceRound) {
        if (!isVoiceRoundCurrent(round) || round.purpose != CookingVoicePurpose.CONFIRMATION) return
        listeningDeadline?.cancel()
        listeningDeadline = viewModelScope.launch {
            delay(10_000)
            if (isVoiceRoundCurrent(round)) voiceFailed("No confirmation heard. Use the buttons or try voice confirmation again.")
        }
    }

    fun onVoiceProcessing(round: CookingVoiceRound) {
        if (round.purpose != CookingVoicePurpose.CONFIRMATION || !isVoiceRoundCurrent(round)) return
        listeningDeadline?.cancel()
        listeningDeadline = null
    }

    fun submitVoiceTranscript(round: CookingVoiceRound, text: String): VoiceSubmission {
        if (!isVoiceRoundCurrent(round)) return VoiceSubmission.REJECTED
        stopVoice()
        val question = text.trim()
        mutableVoice.value = voiceState.value.copy(transcript = question)
        if (question.isBlank() || question.length > 1000) {
            mutableState.update { it.copy(notice = "Use 1–1000 characters. Nothing was sent or truncated.") }
            return VoiceSubmission.REJECTED
        }
        val intent = parseCookingVoiceIntent(question, round.purpose == CookingVoicePurpose.CONFIRMATION)
        if (intent != null || round.purpose == CookingVoicePurpose.CONFIRMATION) {
            mutableState.update { it.copy(messages = (it.messages + ChatMessage(question, true)).takeLast(20)) }
        }
        if (round.purpose == CookingVoicePurpose.CONFIRMATION) {
            when (intent) {
                CookingVoiceIntent.CONFIRM -> onEvent(CookingEvent.Confirm)
                CookingVoiceIntent.CANCEL -> {
                    onEvent(CookingEvent.Dismiss)
                    offerSpeech(UUID.randomUUID().toString(), "The current step is unchanged.")
                }
                else -> mutableState.update { it.copy(notice = "Say yes or confirm, or no or cancel. You can also use the buttons.") }
            }
            return if (intent == CookingVoiceIntent.CONFIRM || intent == CookingVoiceIntent.CANCEL)
                VoiceSubmission.CONFIRMATION else VoiceSubmission.REJECTED
        }
        when (intent) {
            CookingVoiceIntent.NEXT, CookingVoiceIntent.COMPLETE, CookingVoiceIntent.PREVIOUS -> {
                val current = state.value
                val action = if (intent == CookingVoiceIntent.PREVIOUS) PendingCookingAction.PREVIOUS else
                    if (current.isLastStep) PendingCookingAction.FINISH else PendingCookingAction.NEXT
                if (!requestAction(current, action)) {
                    mutableState.update { it.copy(notice = "You are already at the first step.") }
                    offerSpeech(UUID.randomUUID().toString(), "You are already at the first step.")
                }
            }
            CookingVoiceIntent.REPEAT -> {
                onEvent(CookingEvent.Repeat)
                offerCurrentStepSpeech(UUID.randomUUID().toString())
            }
            else -> {
                if (state.value.pendingPhoto != null && parseCookingControlCommand(question) == null) {
                    onEvent(CookingEvent.Question(question))
                    return VoiceSubmission.QUESTION
                }
                ask(question, clearEditor = false, spokenQuestion = true)
                return VoiceSubmission.QUESTION
            }
        }
        return VoiceSubmission.COMMAND
    }

    fun stopVoice() {
        speechDeadline?.cancel(); speechDeadline = null
        listeningDeadline?.cancel(); listeningDeadline = null
        activeSpeech = null
        mutableVoice.value = voiceState.value.copy(revision = voiceState.value.revision + 1, round = null, speech = null)
    }

    fun voiceFailed(message: String) {
        stopVoice()
        mutableState.update { it.copy(notice = message, messages = (it.messages + ChatMessage(message)).takeLast(20)) }
    }

    fun prepareManualSpeech(): Boolean {
        if (!canUseVoice()) return false
        stopVoice()
        return true
    }

    private fun canUseVoice(purpose: CookingVoicePurpose = CookingVoicePurpose.INPUT) = pageActive &&
        !state.value.completed && state.value.step != null && state.value.sessionId != null && !aiState.value.running &&
        if (purpose == CookingVoicePurpose.CONFIRMATION) state.value.hasStepConfirmation else state.value.pending == null

    private fun offerSpeech(id: String, text: String, purpose: CookingSpeechPurpose = CookingSpeechPurpose.GUIDANCE,
        textZh: String? = null) {
        val current = state.value
        if (current.sessionId == null || current.step == null) return
        val speech = CookingSpeech(id, text, current.sessionId, current.step!!.id, current.contextGeneration,
            purpose, current.confirmationId.takeIf { purpose == CookingSpeechPurpose.CONFIRMATION }, textZh)
        if (speechFitsContext(speech)) mutableVoice.value = voiceState.value.copy(speech = speech)
    }

    private fun offerCurrentStepSpeech(id: String) {
        val current = state.value
        val step = current.step ?: return
        val recipeId = current.preview?.originalRecipe?.id ?: current.recipe?.id.orEmpty()
        val translation = CatalogTranslations.instruction(recipeId, step).takeUnless { it == step.instruction }
        offerSpeech(id, step.instruction, textZh = translation)
    }

    private fun offerStepSpeech() {
        if (!pageActive || state.value.completed || state.value.step == null || announcedVisit == stepVisit) return
        announcedVisit = stepVisit
        offerCurrentStepSpeech("step:$stepVisit")
    }

    // 在调用 TTS 前取走事件：失败、重组、返回页面都不自动补播。
    fun takeSpeech(id: String): CookingSpeech? {
        if (aiState.value.running) return null
        val speech = voiceState.value.speech?.takeIf { it.id == id } ?: return null
        mutableVoice.value = voiceState.value.copy(speech = null)
        if (!speechFitsContext(speech)) return null
        activeSpeech = speech
        if (speech.purpose == CookingSpeechPurpose.CONFIRMATION) speechDeadline = viewModelScope.launch {
            delay(30_000)
            if (isSpeechCurrent(speech)) voiceFailed("Confirmation speech did not finish. Use the buttons or try voice confirmation again.")
        }
        return speech
    }

    private fun speechFitsContext(speech: CookingSpeech): Boolean = pageActive &&
        speech.sessionId == state.value.sessionId && speech.stepId == state.value.step?.id &&
        speech.contextGeneration == state.value.contextGeneration && when (speech.purpose) {
            CookingSpeechPurpose.GUIDANCE -> !state.value.completed && state.value.pending == null
            CookingSpeechPurpose.CONFIRMATION -> !state.value.completed && state.value.hasStepConfirmation &&
                speech.confirmationId == state.value.confirmationId
            CookingSpeechPurpose.COMPLETION -> state.value.completed && state.value.pending == null
        }

    fun isSpeechCurrent(speech: CookingSpeech) = !aiState.value.running && activeSpeech == speech && speechFitsContext(speech)

    fun onSpeechFinished(speech: CookingSpeech, outcome: SpeechOutcome): CookingVoiceRound? {
        if (!isSpeechCurrent(speech)) return null
        activeSpeech = null
        speechDeadline?.cancel(); speechDeadline = null
        if (speech.purpose != CookingSpeechPurpose.CONFIRMATION) return null
        if (outcome != SpeechOutcome.COMPLETED) {
            voiceFailed("Confirmation speech stopped or failed. Use the buttons or try voice confirmation again.")
            return null
        }
        return beginVoiceConfirmation(checkNotNull(speech.confirmationId))
    }

    private fun cancelCurrentTimer() { state.value.timer?.let {
        if (it.status == TimerStatus.RUNNING || it.status == TimerStatus.PAUSED) memory?.action("TIMER_CANCELLED", it.stepId)
        timers.cancel(it.timerId)
        alarmScheduler.cancel()
    } }

    private fun alarmReady() = handleAlarmResult(alarmScheduler.readiness())

    private fun scheduleAlarm(timer: Timer) = handleAlarmResult(alarmScheduler.schedule(timer))

    private fun handleAlarmResult(result: TimerAlarmResult): Boolean {
        if (result == TimerAlarmResult.SCHEDULED) return true
        val notice = when (result) {
            TimerAlarmResult.ALARM_PERMISSION_REQUIRED -> "Allow alarms and reminders, then start the timer again."
            TimerAlarmResult.NOTIFICATION_PERMISSION_REQUIRED -> "Allow cooking timer notifications, then start the timer again."
            TimerAlarmResult.SCHEDULED -> error("Already handled")
        }
        mutableState.update { it.copy(notice = notice) }
        mutableAlarmPermissionRequests.tryEmit(result)
        return false
    }

    private fun alertInForeground(timer: Timer) {
        if (lastDirectAlertId == timer.timerId || alarmScheduler.wasDelivered(timer.timerId)) return
        lastDirectAlertId = timer.timerId
        mutableForegroundAlerts.tryEmit(timer.timerId)
    }

    private fun publishTimer(timer: Timer) {
        val current = state.value
        if (current.completed || timer.sessionId != current.sessionId || timer.recipeId != current.recipe?.id ||
            timer.stepId != current.step?.id || timer.timerId != current.timer?.timerId) return
        val statusChanged = current.timer?.status != timer.status
        if (statusChanged && timer.status == TimerStatus.FINISHED) memory?.action("TIMER_FINISHED", timer.stepId)
        val stateWithCurrentPrompt = if (timer.status == TimerStatus.FINISHED && current.pending == PendingCookingAction.CANCEL_TIMER)
            current.withoutConfirmation() else current
        val next = stateWithCurrentPrompt.copy(timer = timer, messages = if (statusChanged && timer.status == TimerStatus.FINISHED)
            (current.messages + ChatMessage("The reminder has ended. Check the food and confirm when ready; the current step is unchanged.", label = "TIMER")).takeLast(20)
            else current.messages)
        if (statusChanged) changeContext(next) else mutableState.value = next
        if (statusChanged && timer.status == TimerStatus.FINISHED && appForeground) {
            alarmScheduler.cancel()
            alertInForeground(timer)
        }
    }

    private fun ask(question: String, clearEditor: Boolean, spokenQuestion: Boolean = false) {
        if (task.state.value.running) return
        val snapshot = state.value
        val preview = snapshot.preview ?: return
        val step = snapshot.step ?: return
        val sessionMemory = memory?.takeIf { it.sessionId == snapshot.sessionId } ?: return
        if (question.isBlank() || question.length > 1000 || preview.rawText.length > 20_000) {
            mutableState.update { it.copy(notice = "Use a question of 1–1000 characters and a source of at most 20000 characters. Nothing is truncated.") }; return
        }
        val command = parseCookingControlCommand(question)
        if (command != null) {
            val action = when (command) {
                is CookingControlCommand.StartTimer -> ProposedAction("START_TIMER", step.id, question, command.durationSeconds)
                CookingControlCommand.PauseTimer -> ProposedAction("PAUSE_TIMER", step.id, question)
                CookingControlCommand.ResumeTimer -> ProposedAction("RESUME_TIMER", step.id, question)
                CookingControlCommand.CancelTimer -> ProposedAction("CANCEL_TIMER", step.id, question)
                CookingControlCommand.NextStep -> ProposedAction("NEXT_STEP", step.id, question)
            }
            sessionMemory.question(question, step.id)
            mutableState.update { it.copy(question = if (clearEditor) "" else it.question,
                inputRevision = it.inputRevision + if (clearEditor) 1 else 0,
                messages = (it.messages + ChatMessage(question, true)).takeLast(20), notice = null) }
            val done = executeAiAction(action)
            if (done && state.value.pending != null) return
            val message = if (done) when (command) {
                is CookingControlCommand.StartTimer -> "Timer started."
                CookingControlCommand.PauseTimer -> "Timer paused."
                CookingControlCommand.ResumeTimer -> "Timer resumed with the remaining time."
                CookingControlCommand.CancelTimer -> "Timer cancelled."
                CookingControlCommand.NextStep -> "Moved to the next step."
            } else when (command) {
                is CookingControlCommand.StartTimer -> if (state.value.timer?.status == TimerStatus.RUNNING)
                    "A timer is already running." else if (state.value.timer?.status == TimerStatus.PAUSED)
                    "The timer is paused. Ask to resume it or cancel it first."
                    else "No duration is available for this step. Tell me how long to set the timer."
                CookingControlCommand.PauseTimer -> "There is no running timer to pause."
                CookingControlCommand.ResumeTimer -> "There is no paused timer to resume."
                CookingControlCommand.CancelTimer -> "There is no active timer to cancel."
                CookingControlCommand.NextStep -> if (state.value.isLastStep) "This is the final step."
                    else "The next step is unavailable right now."
            }
            sessionMemory.answer(message, step.id)
            mutableState.update { it.copy(messages = (it.messages + ChatMessage(message)).takeLast(20)) }
            if (spokenQuestion) offerSpeech(UUID.randomUUID().toString(), message)
            return
        }
        val photo = snapshot.pendingPhoto?.takeIf { it.sessionId == snapshot.sessionId &&
            it.stepId == step.id && it.previewId == preview.previewId }
        val vision = photo != null
        if (vision && !ai.cookingVisionEnabled) {
            mutableState.update { it.copy(notice = "Photo analysis is unavailable. Your input is kept.") }; return
        }
        val images = if (photo == null) emptyList() else photoHistory[step.id].orEmpty()
            .filter { it.imageId != photo.imageId }.takeLast(2) + photo
        val version = if (vision) COOKING_VISION_PROMPT_VERSION +
            if (ai.cookingPromptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX)) BILINGUAL_PROMPT_SUFFIX else ""
            else ai.cookingPromptVersion
        val withMemory = version.startsWith(COOKING_SESSION_PROMPT_VERSION)
        val withActions = !vision && (withMemory || version == DIRECT_COOKING_PROMPT_VERSION)
        val input = CookingPromptBuilder.build(question, preview.recipe, preview.rawText, snapshot.stepIndex, snapshot.timer,
            sessionMemory, withMemory, withActions).let { text ->
            if (!vision) text else buildJsonObject {
                text.forEach { (key, value) -> put(key, value) }
                putJsonArray("images") { images.forEach { add(it.wire(it.imageId == photo!!.imageId)) } }
            }
        }
        val request = AiRequest(operation = "askCooking", promptVersion = version, context = AiContext(sourceVersion = preview.sourceVersion,
            previewId = preview.previewId, stepId = step.id, contextGeneration = snapshot.contextGeneration),
            input = input)
        if (vision && AiResponseParser.json.encodeToString(AiRequest.serializer(), request).toByteArray().size > COOKING_VISION_REQUEST_LIMIT) {
            mutableState.update { it.copy(notice = "The photo request is too large. Your input is kept.") }; return
        }
        val questionId = sessionMemory.question(question, step.id)
        if (question.length <= 200 && Regex("^(请|麻烦你)?记住|^(?i:remember)(?: (?i:that))?\\b").containsMatchIn(question))
            sessionMemory.remember(questionId, question, step.id, listOf(question), pinned = true)
        mutableState.update { it.copy(question = if (clearEditor && !vision) "" else it.question,
            inputRevision = it.inputRevision + if (clearEditor) 1 else 0,
            messages = (it.messages + ChatMessage(question, true, photoCount = images.size)).takeLast(20), notice = null) }
        if (photo != null) {
            photoHistory[step.id] = (photoHistory[step.id].orEmpty().filter { it.imageId != photo.imageId } + photo).takeLast(2)
        }
        val editorRevision = state.value.inputRevision
        val current = { state.value.previewId == preview.previewId && state.value.step?.id == step.id &&
            state.value.contextGeneration == snapshot.contextGeneration && !state.value.completed }
        task.start(request, current, { current() && state.value.inputRevision == editorRevision }) { reply ->
            val answer = AiResponseParser.answer(reply, step.id, question)
            if (vision && answer.proposedAction != null) throw AiFailure("INVALID_CONTENT", "Photo analysis cannot change cooking controls.")
            if (photo != null && state.value.pendingPhoto?.imageId == photo.imageId && state.value.inputRevision == editorRevision)
                mutableState.update { it.copy(pendingPhoto = null, historyPhotos = photoHistory[step.id].orEmpty(),
                    question = if (clearEditor) "" else it.question) }
            if (withMemory) sessionMemory.remember(questionId, question, step.id, answer.memoryQuotes)
            val action = answer.proposedAction
            if (action != null && (state.value.inputRevision != editorRevision || !executeAiAction(action))) {
                val text = "That action is unavailable for the current step. Nothing changed."
                sessionMemory.answer(text, step.id)
                mutableState.update { it.copy(messages = (it.messages + ChatMessage(text)).takeLast(20)) }
                offerSpeech(reply.requestId, text)
            } else if (action == null || state.value.pending == null) {
                if (action?.type != "RESTART_RECIPE") {
                    sessionMemory.answer(answer.message, step.id)
                    mutableState.update { it.copy(messages = (it.messages + ChatMessage(answer.message,
                        label = ai.label, textZh = answer.messageZh)).takeLast(20)) }
                }
                if (action == null || action.type in setOf("START_TIMER", "PAUSE_TIMER", "RESUME_TIMER", "CANCEL_TIMER"))
                    offerSpeech(reply.requestId, answer.message, textZh = answer.messageZh)
            }
        }
    }

    private fun executeAiAction(action: ProposedAction): Boolean {
        val current = state.value
        if (current.completed || current.pending != null || current.step?.id != action.stepId) return false
        return when (action.type) {
            "NEXT_STEP" -> requestAction(current, PendingCookingAction.NEXT)
            "PREVIOUS_STEP" -> requestAction(current, PendingCookingAction.PREVIOUS)
            "FINISH_COOKING" -> requestAction(current, PendingCookingAction.FINISH)
            "START_TIMER" -> requestAction(current, PendingCookingAction.START_TIMER, durationSeconds = action.durationSeconds)
            "CANCEL_TIMER" -> requestAction(current, PendingCookingAction.CANCEL_TIMER)
            "PAUSE_TIMER" -> current.timer?.takeIf { it.status == TimerStatus.RUNNING }?.let {
                val paused = timers.pause(it.timerId)
                if (paused) { alarmScheduler.cancel(); memory?.action("TIMER_PAUSED", it.stepId); timers.state.value?.let(::publishTimer) }
                paused
            } ?: false
            "RESUME_TIMER" -> current.timer?.takeIf { it.status == TimerStatus.PAUSED }?.let {
                if (!alarmReady() || (!appForeground && !scheduleAlarm(it))) return@let false
                val resumed = timers.resume(it.timerId, ::publishTimer)
                if (!resumed && !appForeground) alarmScheduler.cancel()
                if (resumed) { memory?.action("TIMER_RESUMED", it.stepId); timers.state.value?.let(::publishTimer) }
                resumed
            } ?: false
            "GO_TO_STEP" -> action.targetStepNumber?.let { number ->
                requestAction(current, PendingCookingAction.GO_TO_STEP, target = number - 1)
            } ?: false
            "RESTART_RECIPE" -> requestAction(current, PendingCookingAction.RESTART)
            "END_COOKING" -> requestAction(current, PendingCookingAction.END)
            else -> false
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
            originalRecipe = preview.originalRecipe?.let { original -> original.copy(
                ingredients = original.ingredients.map { it.copy() }, steps = original.steps.map { it.copy() }) },
            stepSources = preview.stepSources.toMap())
        consumedIds += preview.previewId
        cancelCurrentTimer()
        val sessionId = UUID.randomUUID().toString()
        memory = CookingSessionMemory(sessionId)
        changeContext(CookingUiState(preview = independent, sessionId = sessionId))
        onHistory(independent.recipe.id, sessionId, RecipeHistoryStage.STARTED)
        return PreviewAcceptance.ACCEPTED
    }

    fun onEvent(event: CookingEvent) {
        when (event) {
            is CookingEvent.Question -> {
                if (voiceState.value.round != null || activeSpeech?.purpose == CookingSpeechPurpose.CONFIRMATION ||
                    voiceState.value.speech?.purpose == CookingSpeechPurpose.CONFIRMATION) stopVoice()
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
            CookingEvent.Next -> requestAction(current, if (current.isLastStep) PendingCookingAction.FINISH else PendingCookingAction.NEXT)
            CookingEvent.Previous -> requestAction(current, PendingCookingAction.PREVIOUS)
            CookingEvent.StartTimer -> requestAction(current, PendingCookingAction.START_TIMER, confirmStart = true)
            CookingEvent.PauseTimer -> current.timer?.takeIf { it.status == TimerStatus.RUNNING }?.let {
                if (timers.pause(it.timerId)) { alarmScheduler.cancel(); memory?.action("TIMER_PAUSED", it.stepId); timers.state.value?.let(::publishTimer) }
            }
            CookingEvent.ResumeTimer -> current.timer?.takeIf { it.status == TimerStatus.PAUSED }?.let {
                if (alarmReady() && (appForeground || scheduleAlarm(it))) {
                    if (timers.resume(it.timerId, ::publishTimer)) {
                        memory?.action("TIMER_RESUMED", it.stepId); timers.state.value?.let(::publishTimer)
                    } else if (!appForeground) alarmScheduler.cancel()
                }
            }
            CookingEvent.CancelTimer -> requestAction(current, PendingCookingAction.CANCEL_TIMER)
            CookingEvent.Confirm -> current.pending?.let { executeAction(current, it, target = current.pendingStepIndex) }
            CookingEvent.Dismiss -> { stopVoice(); mutableState.value = current.withoutConfirmation().copy(notice = null) }
            CookingEvent.Voice -> mutableState.value = current.copy(notice = "Use the microphone control or continue with text and buttons.")
            CookingEvent.Restart -> requestAction(current, PendingCookingAction.RESTART)
        }
    }

    private fun canStartTimer(current: CookingUiState, durationSeconds: Int? = null) =
        current.sessionId != null && !current.completed && current.timer?.status != TimerStatus.RUNNING &&
            current.timer?.status != TimerStatus.PAUSED &&
            (if (durationSeconds != null) durationSeconds in 1..14_400 else
                (current.step?.timerSeconds ?: current.timer?.durationSeconds ?: 0) > 0 &&
                    (!current.step?.startCondition.isNullOrBlank() || current.timer != null))

    private fun requestAction(current: CookingUiState, action: PendingCookingAction, target: Int? = null,
        durationSeconds: Int? = null, confirmStart: Boolean = false): Boolean {
        if (current.pending != null || !canExecuteAction(current, action, target, durationSeconds)) return false
        if (confirmStart || action == PendingCookingAction.FINISH || action == PendingCookingAction.END ||
            (current.hasActiveTimer && action != PendingCookingAction.START_TIMER)) {
            stopVoice()
            mutableState.value = current.copy(pending = action, confirmationId = UUID.randomUUID().toString(),
                pendingStepIndex = target, notice = null)
            return true
        }
        return executeAction(current, action, target, durationSeconds)
    }

    private fun canExecuteAction(current: CookingUiState, action: PendingCookingAction, target: Int?, durationSeconds: Int?): Boolean {
        val recipe = current.recipe ?: return false
        if (current.step == null || (current.completed && action != PendingCookingAction.RESTART)) return false
        return when (action) {
            PendingCookingAction.START_TIMER -> canStartTimer(current, durationSeconds)
            PendingCookingAction.CANCEL_TIMER -> current.hasActiveTimer
            PendingCookingAction.NEXT, PendingCookingAction.PREVIOUS, PendingCookingAction.GO_TO_STEP ->
                current.destinationIndex(action, target)?.let { it in recipe.steps.indices && it != current.stepIndex } == true
            PendingCookingAction.FINISH -> current.isLastStep
            PendingCookingAction.END, PendingCookingAction.RESTART -> true
        }
    }

    private fun CookingUiState.withoutConfirmation() = copy(pending = null, confirmationId = null, pendingStepIndex = null)

    private fun executeAction(current: CookingUiState, action: PendingCookingAction,
        target: Int? = null, durationSeconds: Int? = null): Boolean {
        if (!canExecuteAction(current, action, target, durationSeconds)) return false
        val ready = current.withoutConfirmation()
        when (action) {
            PendingCookingAction.START_TIMER -> {
                val step = current.step!!
                mutableState.value = ready
                if (!alarmReady()) return false
                when (val result = timers.start(current.sessionId!!, current.recipe!!.id, step.id,
                    durationSeconds ?: step.timerSeconds ?: current.timer!!.durationSeconds, ::publishTimer)) {
                    is TimerStartResult.Started -> {
                        if (!appForeground && !scheduleAlarm(result.timer)) { timers.cancel(result.timer.timerId); return false }
                        memory?.action("TIMER_STARTED", step.id)
                        changeContext(ready.copy(timer = result.timer))
                        return true
                    }
                    is TimerStartResult.AlreadyRunning -> mutableState.value = ready.copy(notice = "A timer is already running.")
                    TimerStartResult.ScopeInactive -> mutableState.value = ready.copy(notice = "This cooking session is no longer active.")
                }
                return false
            }
            PendingCookingAction.CANCEL_TIMER -> {
                mutableState.value = ready
                cancelCurrentTimer()
                timers.state.value?.let(::publishTimer)
            }
            PendingCookingAction.NEXT, PendingCookingAction.PREVIOUS, PendingCookingAction.GO_TO_STEP -> {
                cancelCurrentTimer()
                if (action == PendingCookingAction.NEXT) memory?.action("STEP_CONFIRMED", current.step!!.id)
                if (action == PendingCookingAction.GO_TO_STEP) memory?.action("STEP_CHANGED", current.step!!.id)
                changeContext(ready.copy(stepIndex = checkNotNull(current.destinationIndex(action, target)),
                    timer = null, question = "", notice = null))
            }
            PendingCookingAction.FINISH, PendingCookingAction.END -> {
                cancelCurrentTimer()
                memory = null
                changeContext(ready.copy(completed = true, timer = null))
                if (action == PendingCookingAction.FINISH) {
                    onHistory(current.recipe!!.id, checkNotNull(current.sessionId), RecipeHistoryStage.COMPLETED)
                    offerSpeech(UUID.randomUUID().toString(), "Cooking session complete.", CookingSpeechPurpose.COMPLETION)
                }
            }
            PendingCookingAction.RESTART -> {
                cancelCurrentTimer()
                val sessionId = UUID.randomUUID().toString()
                memory = CookingSessionMemory(sessionId)
                changeContext(CookingUiState(preview = current.preview, sessionId = sessionId))
                onHistory(current.recipe!!.id, sessionId, RecipeHistoryStage.STARTED)
            }
        }
        return true
    }
}
