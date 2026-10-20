package com.group26.aicooking.ui.visual

import androidx.lifecycle.ViewModel
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VisualPhase(val label: String) {
    CLOSED("Observation off"), READY("Ready to check"), RESULT("Sample observation"),
    INSUFFICIENT("Not enough evidence"), ERROR("Observation failed"), PAUSED("Observation paused"),
    SAMPLING("Sampling · fixed display"), ANALYZING("Analyzing · fixed display"), DENIED("Camera permission denied · sample")
}
enum class ObservationKind { NORMAL, INSUFFICIENT, FAILURE }
data class VisualContext(val previewId: String, val recipeId: String, val stepId: String, val validStepIds: Set<String>)
data class ObservationTarget(val previewId: String, val stepId: String, val observationId: Long)
data class SampleObservation(val target: ObservationTarget, val time: String, val kind: ObservationKind)
data class CorrectionDraft(val target: ObservationTarget, val actualStepId: String? = null, val note: String = "", val error: String? = null)
data class ObservationFeedback(val target: ObservationTarget, val actualStepId: String?, val note: String, val historicalAtSubmission: Boolean)
data class VisualPreviewState(
    val context: VisualContext? = null,
    val phase: VisualPhase = VisualPhase.CLOSED,
    val observation: SampleObservation? = null,
    val historical: Boolean = false,
    val correction: CorrectionDraft? = null,
    val feedback: ObservationFeedback? = null,
    val disclosure: Boolean = false,
    val notice: String? = null,
    val nextSample: ObservationKind = ObservationKind.NORMAL,
)

sealed interface VisualEvent {
    data object Open : VisualEvent
    data object AcceptDisclosure : VisualEvent
    data object CancelDisclosure : VisualEvent
    data object Check : VisualEvent
    data object Pause : VisualEvent
    data object Resume : VisualEvent
    data object Close : VisualEvent
    data object Correct : VisualEvent
    data class SelectStep(val target: ObservationTarget, val stepId: String?) : VisualEvent
    data class Note(val target: ObservationTarget, val value: String) : VisualEvent
    data class Submit(val target: ObservationTarget) : VisualEvent
    data class CancelCorrection(val target: ObservationTarget) : VisualEvent
}

/** Fixed local demonstration only. It has no reference to CookingViewModel and cannot change progress. */
class VisualPreviewViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(VisualPreviewState())
    val state = mutableState.asStateFlow()
    private var observationNumber = 0L

    fun bind(context: VisualContext?) {
        val previous = state.value
        if (previous.context == context) return
        val stepChanged = context != null && previous.context?.previewId == context.previewId
        mutableState.value = VisualPreviewState(context = context, phase =
            if (stepChanged && previous.phase != VisualPhase.CLOSED) VisualPhase.PAUSED else VisualPhase.CLOSED)
    }

    fun pause() {
        val current = state.value
        mutableState.value = current.copy(disclosure = false, phase =
            if (current.phase == VisualPhase.CLOSED) VisualPhase.CLOSED else VisualPhase.PAUSED,
            historical = current.observation != null)
    }

    fun close() { mutableState.value = VisualPreviewState(context = state.value.context) }

    /** Only isolated gallery instances use this to select an initial result or static process state. */
    fun sample(kind: ObservationKind = ObservationKind.NORMAL, phase: VisualPhase = VisualPhase.CLOSED) {
        mutableState.value = VisualPreviewState(context = state.value.context, phase = phase, nextSample = kind)
    }

    private fun targetIsCurrent(target: ObservationTarget): Boolean = state.value.let {
        it.observation?.target == target && it.context?.previewId == target.previewId && it.context?.stepId == target.stepId
    }

    fun onEvent(event: VisualEvent) {
        val current = state.value
        when (event) {
            VisualEvent.Open -> if (current.context != null && current.phase == VisualPhase.CLOSED)
                mutableState.value = current.copy(disclosure = true)
            VisualEvent.AcceptDisclosure -> if (current.disclosure && current.context != null)
                mutableState.value = current.copy(disclosure = false, phase = VisualPhase.READY)
            VisualEvent.CancelDisclosure -> mutableState.value = current.copy(disclosure = false)
            VisualEvent.Pause -> pause()
            VisualEvent.Close -> close()
            VisualEvent.Resume -> if (current.phase == VisualPhase.PAUSED)
                mutableState.value = current.copy(phase = VisualPhase.READY, notice = null)
            VisualEvent.Check -> {
                val context = current.context ?: return
                if (current.phase !in setOf(VisualPhase.READY, VisualPhase.RESULT, VisualPhase.INSUFFICIENT, VisualPhase.ERROR)) return
                val target = ObservationTarget(context.previewId, context.stepId, ++observationNumber)
                mutableState.value = current.copy(
                    phase = when (current.nextSample) {
                        ObservationKind.NORMAL -> VisualPhase.RESULT
                        ObservationKind.INSUFFICIENT -> VisualPhase.INSUFFICIENT
                        ObservationKind.FAILURE -> VisualPhase.ERROR
                    }, observation = SampleObservation(target, LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")), current.nextSample),
                    historical = false, correction = null, feedback = null, notice = null, nextSample = ObservationKind.NORMAL)
            }
            VisualEvent.Correct -> current.observation?.let {
                mutableState.value = current.copy(correction = CorrectionDraft(it.target), notice = null)
            }
            is VisualEvent.SelectStep -> current.correction?.takeIf { it.target == event.target && targetIsCurrent(event.target) }?.let {
                if (event.stepId == null || event.stepId in current.context!!.validStepIds)
                    mutableState.value = current.copy(correction = it.copy(actualStepId = event.stepId, error = null))
            }
            is VisualEvent.Note -> current.correction?.takeIf { it.target == event.target && targetIsCurrent(event.target) }?.let {
                mutableState.value = current.copy(correction = it.copy(note = event.value, error = null))
            }
            is VisualEvent.CancelCorrection -> if (current.correction?.target == event.target)
                mutableState.value = current.copy(correction = null)
            is VisualEvent.Submit -> {
                val draft = current.correction
                if (draft?.target != event.target || !targetIsCurrent(event.target)) return
                if (draft.note.isBlank() && draft.actualStepId == null) {
                    mutableState.value = current.copy(correction = draft.copy(error = "Choose the actual step or describe what you see."))
                    return
                }
                if (draft.actualStepId != null && draft.actualStepId !in current.context!!.validStepIds) return
                mutableState.value = current.copy(correction = null, feedback = ObservationFeedback(event.target,
                    draft.actualStepId, draft.note.trim(), current.historical || current.phase == VisualPhase.PAUSED),
                    notice = "Demo feedback recorded. The current step has not changed. Use the main controls to confirm any step action.")
            }
        }
    }
}
