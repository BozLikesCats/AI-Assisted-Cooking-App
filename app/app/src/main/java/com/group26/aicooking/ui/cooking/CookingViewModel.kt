package com.group26.aicooking.ui.cooking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.*
import kotlinx.serialization.json.*
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ChatMessage(val text: String, val fromUser: Boolean = false, val label: String = "LOCAL / TIMER DEMO")
enum class TimerPreview { WAITING, ACTIVE, FINISHED }
enum class PendingCookingAction { NEXT, PREVIOUS, START_TIMER, FINISH }
enum class PreviewAcceptance { ACCEPTED, ALREADY_ACCEPTED, REPLACE_REQUIRED, EXPIRED, INVALID }

data class CookingUiState(
    val preview: ReviewedRecipePreview? = null,
    val stepIndex: Int = 0,
    val messages: List<ChatMessage> = emptyList(),
    val question: String = "",
    val pending: PendingCookingAction? = null,
    val timer: TimerPreview = TimerPreview.WAITING,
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
    data object PreviewTimerEnd : CookingEvent
    data object Confirm : CookingEvent
    data object Dismiss : CookingEvent
    data object Voice : CookingEvent
    data object Restart : CookingEvent
}

/** AI can answer; only the existing user-confirmation flow changes step/timer state. */
class CookingViewModel(private val ai: AiGatewayClient) : ViewModel() {
    private val mutableState = MutableStateFlow(CookingUiState())
    val state = mutableState.asStateFlow()
    private val consumedIds = mutableSetOf<String>()
    private val task = AiTask(viewModelScope, ai)
    val aiState = task.state
    val aiLabel get() = ai.label
    fun enterPage() = task.enterPage()
    val attempts = task.attempts
    fun cancelAi() = task.invalidate("Question cancelled. Your current input is kept.")
    fun retryAi() = task.retry()

    private fun ask(question: String, clearEditor: Boolean) {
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
        val request = AiRequest(operation = "askCooking", context = AiContext(sourceVersion = preview.sourceVersion,
            previewId = preview.previewId, stepId = step.id, contextGeneration = snapshot.contextGeneration), input = buildJsonObject {
            put("question", question); put("title", preview.recipe.title); put("rawText", preview.rawText)
            put("currentInstruction", step.instruction); put("timerStatus", snapshot.timer.name)
            put("timerIsDemonstration", true); put("startCondition", step.startCondition?.let(::JsonPrimitive) ?: JsonNull)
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
        task.invalidate()
        mutableState.value = CookingUiState(preview = independent, contextGeneration = state.value.contextGeneration + 1)
        return PreviewAcceptance.ACCEPTED
    }

    fun onEvent(event: CookingEvent) {
        when (event) {
            is CookingEvent.Question -> { task.invalidateRetry(); mutableState.update { it.copy(question = event.value, inputRevision = it.inputRevision + 1) }; return }
            CookingEvent.Send -> { ask(state.value.question.trim(), true); return }
            CookingEvent.Explain -> { ask("Please explain the current step.", false); return }
            else -> Unit
        }
        val generation = state.value.contextGeneration
        mutableState.update { state ->
        fun reply(text: String) = state.copy(messages = (state.messages + ChatMessage(text)).takeLast(20))
        when (event) {
            is CookingEvent.Question, CookingEvent.Send, CookingEvent.Explain -> state // Handled above.
            CookingEvent.Repeat -> reply("Current instruction: ${state.step?.instruction.orEmpty()}")
            CookingEvent.Next -> if (state.recipe == null || state.completed) state else state.copy(pending =
                if (state.isLastStep) PendingCookingAction.FINISH else PendingCookingAction.NEXT)
            CookingEvent.Previous -> if (state.stepIndex == 0 || state.completed) state else state.copy(pending = PendingCookingAction.PREVIOUS)
            CookingEvent.StartTimer -> if (state.completed || state.step?.timerSeconds == null || state.timer != TimerPreview.WAITING) state
                else state.copy(pending = PendingCookingAction.START_TIMER)
            CookingEvent.PreviewTimerEnd -> if (state.timer != TimerPreview.ACTIVE) state else state.copy(
                timer = TimerPreview.FINISHED, messages = (state.messages + ChatMessage(
                    "Preset reminder: the demo timer has finished. ${state.recipe?.steps?.getOrNull(state.stepIndex + 1)?.instruction ?: "Check your current step."} Confirm completion before moving on."
                )).takeLast(20))
            CookingEvent.Confirm -> when (state.pending) {
                PendingCookingAction.NEXT -> state.copy(stepIndex = (state.stepIndex + 1).coerceAtMost(state.recipe!!.steps.lastIndex), pending = null, timer = TimerPreview.WAITING, messages = emptyList(), question = "", notice = null)
                PendingCookingAction.PREVIOUS -> state.copy(stepIndex = (state.stepIndex - 1).coerceAtLeast(0), pending = null, timer = TimerPreview.WAITING, messages = emptyList(), question = "", notice = null)
                PendingCookingAction.START_TIMER -> state.copy(pending = null, timer = TimerPreview.ACTIVE)
                PendingCookingAction.FINISH -> state.copy(pending = null, completed = true, timer = TimerPreview.WAITING)
                null -> state // Repeated confirmation is intentionally idempotent.
            }
            CookingEvent.Dismiss -> state.copy(pending = null)
            CookingEvent.Voice -> state.copy(notice = "Voice input is not connected yet. Use text or the step buttons.")
            CookingEvent.Restart -> CookingUiState(preview = state.preview)
        }.let { next ->
            if (state.stepIndex != next.stepIndex || state.timer != next.timer || state.completed != next.completed || event == CookingEvent.Restart)
                next.copy(contextGeneration = state.contextGeneration + 1) else next
        }
        }
        if (state.value.contextGeneration != generation) task.invalidate()
    }
}
