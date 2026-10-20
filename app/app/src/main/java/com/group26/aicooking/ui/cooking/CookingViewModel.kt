package com.group26.aicooking.ui.cooking

import androidx.lifecycle.ViewModel
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ChatMessage(val text: String, val fromUser: Boolean = false)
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

/** UI-only state machine. Never schedules an alarm, runs a countdown or calls an LLM. */
class CookingViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(CookingUiState())
    val state = mutableState.asStateFlow()
    private val consumedIds = mutableSetOf<String>()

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
        mutableState.value = CookingUiState(preview = independent)
        return PreviewAcceptance.ACCEPTED
    }

    fun onEvent(event: CookingEvent) = mutableState.update { state ->
        fun reply(text: String) = state.copy(messages = (state.messages + ChatMessage(text)).takeLast(20))
        when (event) {
            is CookingEvent.Question -> state.copy(question = event.value)
            CookingEvent.Send -> if (state.question.isBlank()) state else state.copy(
                question = "", messages = (state.messages + ChatMessage(state.question.trim(), true) +
                    ChatMessage("Preset response: live AI is not connected yet. Use Explain step or Repeat instruction to preview guidance for this step.")).takeLast(20))
            CookingEvent.Explain -> reply(state.step?.explanation ?: "Select a recipe first.")
            CookingEvent.Repeat -> reply("Preset instruction: ${state.step?.instruction.orEmpty()}")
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
        }
    }
}
