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
import com.group26.aicooking.domain.usecase.CookingControlCommand
import com.group26.aicooking.domain.usecase.parseCookingControlCommand
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ChatMessage(val text: String, val fromUser: Boolean = false, val label: String = "LOCAL",
    val id: String = UUID.randomUUID().toString(), val textZh: String? = null)
enum class PendingCookingAction { NEXT, PREVIOUS, START_TIMER, FINISH }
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
    val hasStepConfirmation get() = confirmationId != null && pending in
        setOf(PendingCookingAction.NEXT, PendingCookingAction.PREVIOUS, PendingCookingAction.FINISH)
    val confirmationTitle get() = when (pending) {
        PendingCookingAction.NEXT -> "Have you completed this step?"
        PendingCookingAction.PREVIOUS -> "Return to the previous step?"
        PendingCookingAction.FINISH -> "Have you finished the final step?"
        else -> if (step?.startCondition == null) "Start the timer again?" else "Is the starting condition met?"
    }
    val confirmationDescription get() = if (pending == PendingCookingAction.START_TIMER)
        step?.startCondition.orEmpty() + " The countdown starts after you confirm."
        else if (timer?.status == TimerStatus.RUNNING) "Continuing will cancel the active timer."
        else if (timer?.status == TimerStatus.PAUSED) "Continuing will cancel the paused timer."
        else "Your step changes only after you confirm."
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
    nowMillis: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel() {
    private val mutableState = MutableStateFlow(CookingUiState())
    val state = mutableState.asStateFlow()
    private val consumedIds = mutableSetOf<String>()
    private val task = AiTask(viewModelScope, ai)
    private val timers = TimerManager(viewModelScope, nowMillis)
    private var memory: CookingSessionMemory? = null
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

    private fun changeContext(next: CookingUiState) {
        val changedStep = next.sessionId != state.value.sessionId || next.step?.id != state.value.step?.id
        stopVoice()
        mutableState.value = next.copy(contextGeneration = state.value.contextGeneration + 1)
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
                if (!executeAction(current, action)) {
                    mutableState.update { it.copy(notice = "You are already at the first step.") }
                    offerSpeech(UUID.randomUUID().toString(), "You are already at the first step.")
                }
            }
            CookingVoiceIntent.REPEAT -> {
                onEvent(CookingEvent.Repeat)
                offerCurrentStepSpeech(UUID.randomUUID().toString())
            }
            else -> {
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
        mutableState.update { it.copy(notice = message) }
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
    } }

    private fun publishTimer(timer: Timer) {
        val current = state.value
        if (current.completed || timer.sessionId != current.sessionId || timer.recipeId != current.recipe?.id ||
            timer.stepId != current.step?.id || timer.timerId != current.timer?.timerId) return
        val statusChanged = current.timer?.status != timer.status
        if (statusChanged && timer.status == TimerStatus.FINISHED) memory?.action("TIMER_FINISHED", timer.stepId)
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
        val withMemory = ai.cookingPromptVersion.startsWith(COOKING_SESSION_PROMPT_VERSION)
        val withActions = withMemory || ai.cookingPromptVersion == DIRECT_COOKING_PROMPT_VERSION
        val request = AiRequest(operation = "askCooking", promptVersion = ai.cookingPromptVersion, context = AiContext(sourceVersion = preview.sourceVersion,
            previewId = preview.previewId, stepId = step.id, contextGeneration = snapshot.contextGeneration),
            input = CookingPromptBuilder.build(question, preview.recipe, preview.rawText, snapshot.stepIndex, snapshot.timer,
                sessionMemory, withMemory, withActions))
        val questionId = sessionMemory.question(question, step.id)
        if (question.length <= 200 && Regex("^(请|麻烦你)?记住|^(?i:remember)(?: (?i:that))?\\b").containsMatchIn(question))
            sessionMemory.remember(questionId, question, step.id, listOf(question), pinned = true)
        mutableState.update { it.copy(question = if (clearEditor) "" else it.question,
            inputRevision = it.inputRevision + if (clearEditor) 1 else 0,
            messages = (it.messages + ChatMessage(question, true)).takeLast(20), notice = null) }
        val editorRevision = state.value.inputRevision
        val current = { state.value.previewId == preview.previewId && state.value.step?.id == step.id &&
            state.value.contextGeneration == snapshot.contextGeneration && !state.value.completed }
        task.start(request, current, { current() && state.value.inputRevision == editorRevision }) { reply ->
            val answer = AiResponseParser.answer(reply, step.id, question)
            if (withMemory) sessionMemory.remember(questionId, question, step.id, answer.memoryQuotes)
            val action = answer.proposedAction
            if (action != null && (state.value.inputRevision != editorRevision || !executeAiAction(action))) {
                val text = "That action is unavailable for the current step. Nothing changed."
                sessionMemory.answer(text, step.id)
                mutableState.update { it.copy(messages = (it.messages + ChatMessage(text)).takeLast(20)) }
                offerSpeech(reply.requestId, text)
            } else {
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
            "NEXT_STEP" -> if (!current.isLastStep) executeAction(current, PendingCookingAction.NEXT) else false
            "PREVIOUS_STEP" -> executeAction(current, PendingCookingAction.PREVIOUS)
            "FINISH_COOKING" -> if (current.isLastStep) executeAction(current, PendingCookingAction.FINISH) else false
            "START_TIMER" -> executeAction(current, PendingCookingAction.START_TIMER, action.durationSeconds)
            "CANCEL_TIMER" -> if (current.timer?.status == TimerStatus.RUNNING || current.timer?.status == TimerStatus.PAUSED) {
                onEvent(CookingEvent.CancelTimer); true
            } else false
            "PAUSE_TIMER" -> current.timer?.takeIf { it.status == TimerStatus.RUNNING }?.let {
                val paused = timers.pause(it.timerId)
                if (paused) { memory?.action("TIMER_PAUSED", it.stepId); timers.state.value?.let(::publishTimer) }
                paused
            } ?: false
            "RESUME_TIMER" -> current.timer?.takeIf { it.status == TimerStatus.PAUSED }?.let {
                val resumed = timers.resume(it.timerId, ::publishTimer)
                if (resumed) { memory?.action("TIMER_RESUMED", it.stepId); timers.state.value?.let(::publishTimer) }
                resumed
            } ?: false
            "GO_TO_STEP" -> action.targetStepNumber?.let { number ->
                if (number !in 1..(current.recipe?.steps?.size ?: 0) || number - 1 == current.stepIndex) false else {
                    cancelCurrentTimer()
                    memory?.action("STEP_CHANGED", current.step!!.id)
                    changeContext(current.copy(stepIndex = number - 1, timer = null, messages = emptyList(), question = "", notice = null))
                    true
                }
            } ?: false
            "RESTART_RECIPE" -> if (current.preview != null) { onEvent(CookingEvent.Restart); true } else false
            "END_COOKING" -> {
                cancelCurrentTimer()
                memory = null
                changeContext(current.copy(completed = true, timer = null))
                true
            }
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
            CookingEvent.Next -> if (current.recipe != null && !current.completed && current.pending == null)
                mutableState.value = current.copy(pending = if (current.isLastStep) PendingCookingAction.FINISH else PendingCookingAction.NEXT,
                    confirmationId = UUID.randomUUID().toString(), notice = null)
            CookingEvent.Previous -> if (current.stepIndex > 0 && !current.completed && current.pending == null)
                mutableState.value = current.copy(pending = PendingCookingAction.PREVIOUS, confirmationId = UUID.randomUUID().toString(), notice = null)
            CookingEvent.StartTimer -> if (canStartTimer(current) && current.pending == null)
                mutableState.value = current.copy(pending = PendingCookingAction.START_TIMER, confirmationId = UUID.randomUUID().toString())
            CookingEvent.PauseTimer -> current.timer?.takeIf { it.status == TimerStatus.RUNNING }?.let {
                if (timers.pause(it.timerId)) { memory?.action("TIMER_PAUSED", it.stepId); timers.state.value?.let(::publishTimer) }
            }
            CookingEvent.ResumeTimer -> current.timer?.takeIf { it.status == TimerStatus.PAUSED }?.let {
                if (timers.resume(it.timerId, ::publishTimer)) { memory?.action("TIMER_RESUMED", it.stepId); timers.state.value?.let(::publishTimer) }
            }
            CookingEvent.CancelTimer -> if (current.timer?.status == TimerStatus.RUNNING || current.timer?.status == TimerStatus.PAUSED) {
                cancelCurrentTimer()
                timers.state.value?.let(::publishTimer)
                mutableState.update { it.copy(pending = null, confirmationId = null) }
            }
            CookingEvent.Confirm -> confirm(current)
            CookingEvent.Dismiss -> { stopVoice(); mutableState.value = current.copy(pending = null, confirmationId = null, notice = null) }
            CookingEvent.Voice -> mutableState.value = current.copy(notice = "Use the microphone control or continue with text and buttons.")
            CookingEvent.Restart -> if (current.preview != null) {
                cancelCurrentTimer()
                val sessionId = UUID.randomUUID().toString()
                memory = CookingSessionMemory(sessionId)
                changeContext(CookingUiState(preview = current.preview, sessionId = sessionId))
                onHistory(current.preview.recipe.id, sessionId, RecipeHistoryStage.STARTED)
            }
        }
        if (state.value.pending != null) stopVoice()
    }

    private fun canStartTimer(current: CookingUiState, durationSeconds: Int? = null) =
        current.sessionId != null && !current.completed && current.timer?.status != TimerStatus.RUNNING &&
            current.timer?.status != TimerStatus.PAUSED &&
            (if (durationSeconds != null) durationSeconds in 1..14_400 else
                (current.step?.timerSeconds ?: current.timer?.durationSeconds ?: 0) > 0 &&
                    (!current.step?.startCondition.isNullOrBlank() || current.timer != null))

    private fun confirm(current: CookingUiState) { current.pending?.let { executeAction(current, it) } }

    private fun executeAction(current: CookingUiState, action: PendingCookingAction,
        durationSeconds: Int? = null): Boolean {
        if (current.completed || current.recipe == null || current.step == null ||
            (current.pending != null && current.pending != action)) return false
        when (action) {
            PendingCookingAction.START_TIMER -> {
                if (!canStartTimer(current, durationSeconds)) return false
                val step = current.step!!
                when (val result = timers.start(current.sessionId!!, current.recipe!!.id, step.id,
                    durationSeconds ?: step.timerSeconds ?: current.timer!!.durationSeconds, ::publishTimer)) {
                    is TimerStartResult.Started -> {
                        memory?.action("TIMER_STARTED", step.id)
                        changeContext(current.copy(pending = null, confirmationId = null, timer = result.timer))
                        return true
                    }
                    is TimerStartResult.AlreadyRunning -> mutableState.value = current.copy(pending = null, confirmationId = null, notice = "A timer is already running.")
                    TimerStartResult.ScopeInactive -> mutableState.value = current.copy(pending = null, confirmationId = null, notice = "This cooking session is no longer active.")
                }
                return false
            }
            PendingCookingAction.NEXT, PendingCookingAction.PREVIOUS -> {
                if (action == PendingCookingAction.NEXT && current.isLastStep ||
                    action == PendingCookingAction.PREVIOUS && current.stepIndex == 0) return false
                cancelCurrentTimer()
                if (action == PendingCookingAction.NEXT) memory?.action("STEP_CONFIRMED", current.step!!.id)
                val index = if (action == PendingCookingAction.NEXT) current.stepIndex + 1 else current.stepIndex - 1
                changeContext(current.copy(stepIndex = index.coerceIn(0, current.recipe!!.steps.lastIndex), pending = null, confirmationId = null,
                    timer = null, messages = emptyList(), question = "", notice = null))
                return true
            }
            PendingCookingAction.FINISH -> {
                if (!current.isLastStep) return false
                cancelCurrentTimer()
                memory = null
                changeContext(current.copy(pending = null, confirmationId = null, completed = true, timer = null))
                onHistory(current.recipe!!.id, checkNotNull(current.sessionId), RecipeHistoryStage.COMPLETED)
                offerSpeech(UUID.randomUUID().toString(), "Cooking session complete.", CookingSpeechPurpose.COMPLETION)
                return true
            }
        }
    }
}
