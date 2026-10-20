package com.group26.aicooking

import com.group26.aicooking.ui.cooking.cookingUsesColumns
import com.group26.aicooking.ui.visual.*
import org.junit.Assert.*
import org.junit.Test

class VisualPreviewStateTest {
    private val context = VisualContext("preview-1", "recipe-1", "step-1", setOf("step-1", "step-2"))
    private fun visual() = VisualPreviewViewModel().also {
        it.bind(context); it.onEvent(VisualEvent.Open); it.onEvent(VisualEvent.AcceptDisclosure)
    }
    private fun checked() = visual().also { it.onEvent(VisualEvent.Check) }

    @Test fun openRequiresDisclosureAndNeverChecksAutomatically() {
        val vm = VisualPreviewViewModel()
        vm.bind(context); vm.onEvent(VisualEvent.Open)
        assertTrue(vm.state.value.disclosure)
        assertEquals(VisualPhase.CLOSED, vm.state.value.phase)
        vm.onEvent(VisualEvent.AcceptDisclosure)
        assertEquals(VisualPhase.READY, vm.state.value.phase)
        assertNull(vm.state.value.observation)
    }

    @Test fun pauseAndResumeKeepHistoryTimeAndDoNotCheck() {
        val vm = checked()
        val original = vm.state.value.observation!!
        vm.pause()
        assertTrue(vm.state.value.historical)
        assertEquals(VisualPhase.PAUSED, vm.state.value.phase)
        vm.onEvent(VisualEvent.Check)
        assertEquals(original, vm.state.value.observation)
        vm.onEvent(VisualEvent.Resume)
        assertEquals(VisualPhase.READY, vm.state.value.phase)
        assertTrue(vm.state.value.historical)
        assertEquals(original, vm.state.value.observation)
        vm.onEvent(VisualEvent.Check)
        assertNotEquals(original.target, vm.state.value.observation!!.target)
        assertFalse(vm.state.value.historical)
    }

    @Test fun correctionAfterPauseBelongsToOriginalObservationAndCancelKeepsPriorFeedback() {
        val vm = checked()
        val target = vm.state.value.observation!!.target
        vm.onEvent(VisualEvent.Correct)
        vm.onEvent(VisualEvent.Note(target, "The pan is empty."))
        vm.pause()
        assertEquals(target, vm.state.value.correction!!.target)
        vm.onEvent(VisualEvent.Submit(target))
        val feedback = vm.state.value.feedback!!
        assertEquals(target, feedback.target)
        assertTrue(feedback.historicalAtSubmission)
        assertEquals("The pan is empty.", feedback.note)
        assertEquals(context, vm.state.value.context)
        vm.onEvent(VisualEvent.Correct)
        vm.onEvent(VisualEvent.Note(target, "Discard this new note"))
        vm.onEvent(VisualEvent.CancelCorrection(target))
        assertEquals(feedback, vm.state.value.feedback)
        assertNull(vm.state.value.correction)
    }

    @Test fun newObservationInvalidatesOldDraftAndCallbacks() {
        val vm = checked()
        val first = vm.state.value.observation!!.target
        vm.onEvent(VisualEvent.Correct); vm.onEvent(VisualEvent.Note(first, "old note"))
        vm.onEvent(VisualEvent.Check)
        val second = vm.state.value.observation!!.target
        assertNotEquals(first, second)
        vm.onEvent(VisualEvent.Submit(first))
        assertNull(vm.state.value.feedback)
        vm.onEvent(VisualEvent.Correct)
        vm.onEvent(VisualEvent.Note(first, "late edit"))
        vm.onEvent(VisualEvent.CancelCorrection(first))
        assertEquals(second, vm.state.value.correction!!.target)
        assertEquals("", vm.state.value.correction!!.note)
    }

    @Test fun switchingStepsNeverRevivesOldObservationAndNewDemoCloses() {
        val vm = checked()
        vm.bind(context.copy(stepId = "step-2"))
        assertEquals(VisualPhase.PAUSED, vm.state.value.phase)
        assertNull(vm.state.value.observation)
        vm.bind(context)
        assertNull(vm.state.value.observation)
        vm.bind(context.copy(previewId = "preview-2"))
        assertEquals(VisualPhase.CLOSED, vm.state.value.phase)
        vm.bind(null)
        assertNull(vm.state.value.context)
    }

    @Test fun emptyFeedbackIsBlockedAndActualStepDoesNotRewriteObservationTarget() {
        val vm = checked()
        val target = vm.state.value.observation!!.target
        vm.onEvent(VisualEvent.Correct); vm.onEvent(VisualEvent.Submit(target))
        assertNotNull(vm.state.value.correction!!.error)
        vm.onEvent(VisualEvent.SelectStep(target, "invalid-step"))
        assertNull(vm.state.value.correction!!.actualStepId)
        vm.onEvent(VisualEvent.SelectStep(target, "step-2")); vm.onEvent(VisualEvent.Submit(target))
        assertEquals("step-2", vm.state.value.feedback!!.actualStepId)
        assertEquals("step-1", vm.state.value.feedback!!.target.stepId)
        assertEquals("step-1", vm.state.value.context!!.stepId)
    }

    @Test fun failureAndInsufficientSamplesRecoverAndCloseClearsEverything() {
        for (kind in listOf(ObservationKind.FAILURE, ObservationKind.INSUFFICIENT)) {
            val vm = visual()
            vm.sample(kind, VisualPhase.READY)
            vm.onEvent(VisualEvent.Check)
            assertEquals(kind, vm.state.value.observation!!.kind)
            vm.onEvent(VisualEvent.Check)
            assertEquals(ObservationKind.NORMAL, vm.state.value.observation!!.kind)
            val target = vm.state.value.observation!!.target
            vm.onEvent(VisualEvent.Correct); vm.onEvent(VisualEvent.Note(target, "a note")); vm.onEvent(VisualEvent.Submit(target))
            vm.close()
            assertEquals(VisualPhase.CLOSED, vm.state.value.phase)
            assertNull(vm.state.value.observation)
            assertNull(vm.state.value.feedback)
            assertNull(vm.state.value.correction)
            vm.onEvent(VisualEvent.Submit(target))
            assertNull(vm.state.value.feedback)
        }
    }

    @Test fun layoutRequiresAllThreeMeasuredConditions() {
        assertTrue(cookingUsesColumns(840f, 480f, 1.3f))
        assertFalse(cookingUsesColumns(839f, 480f, 1f))
        assertFalse(cookingUsesColumns(960f, 479f, 1f))
        assertFalse(cookingUsesColumns(960f, 1000f, 2f))
        assertTrue(cookingUsesColumns(960f, 1000f, 1f))
    }
}
