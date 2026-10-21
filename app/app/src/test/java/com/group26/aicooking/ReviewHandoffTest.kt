package com.group26.aicooking

import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.prototype.*
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import org.junit.Assert.*
import org.junit.Test

class ReviewHandoffTest {
    @get:org.junit.Rule val mainDispatcher = MainDispatcherRule()
    private fun review(source: PrototypeRecipe = PrototypeFixtures.normal) = RecipeReviewViewModel(com.group26.aicooking.ai.FixedAiGatewayClient()).also { it.open(source) }

    @Test fun editedSnapshotHasIndependentContentAndRepeatUsesEditedInstruction() {
        val review = review()
        review.instruction("soup-1", "Stir the onions slowly.")
        review.reminder("soup-1", "180")
        review.condition("soup-1", "The onions are in the pan.")
        val submission = review.beginSubmission()!!
        val cooking = CookingViewModel(com.group26.aicooking.ai.FixedAiGatewayClient())
        assertEquals(PreviewAcceptance.ACCEPTED, cooking.acceptPreview(submission))
        assertTrue(review.accepted(submission.previewId))
        assertNull(review.state.value.pending)
        review.instruction("soup-1", "A different draft.")
        assertEquals("Stir the onions slowly.", cooking.state.value.step!!.instruction)
        assertEquals(180, cooking.state.value.step!!.timerSeconds)
        assertEquals(TimerPreview.WAITING, cooking.state.value.timer)
        cooking.onEvent(CookingEvent.Repeat)
        assertTrue(cooking.state.value.messages.last().text.contains("Stir the onions slowly."))
        cooking.onEvent(CookingEvent.Explain)
        assertTrue(cooking.state.value.messages.last().text.contains("Fixed sample"))
        assertEquals(0, cooking.state.value.stepIndex)
    }

    @Test fun doubleClickAndFailedHandoffRetryKeepOneSubmissionAndProgress() {
        val review = review()
        val first = review.beginSubmission()!!
        assertSame(first, review.beginSubmission())
        review.handoffFailed(first.previewId, "failed once")
        assertSame(first, review.beginSubmission())
        val cooking = CookingViewModel(com.group26.aicooking.ai.FixedAiGatewayClient())
        cooking.acceptPreview(first)
        cooking.onEvent(CookingEvent.Next); cooking.onEvent(CookingEvent.Confirm)
        assertEquals(PreviewAcceptance.ALREADY_ACCEPTED, cooking.acceptPreview(first))
        assertEquals(1, cooking.state.value.stepIndex)
        assertTrue(review.accepted(first.previewId))
        assertFalse(review.accepted(first.previewId))
        assertNull(review.beginSubmission())
    }

    @Test fun cancelReplaceEditAndRestartRejectStaleCallbacksAndConsumedIds() {
        val review = review()
        val first = review.beginSubmission()!!
        val cooking = CookingViewModel(com.group26.aicooking.ai.FixedAiGatewayClient())
        cooking.acceptPreview(first); review.accepted(first.previewId)
        cooking.onEvent(CookingEvent.Next); cooking.onEvent(CookingEvent.Confirm)
        review.instruction("soup-1", "Edited step")
        val second = review.beginSubmission()!!
        assertNotEquals(first.previewId, second.previewId)
        assertEquals(PreviewAcceptance.REPLACE_REQUIRED, cooking.acceptPreview(second))
        review.requestReplacement(second.previewId, first.previewId)
        review.cancelReplacement()
        assertNull(review.state.value.pending)
        assertEquals(1, cooking.state.value.stepIndex)
        assertEquals("Edited step", review.state.value.steps.first().instruction)
        assertFalse(review.accepted(second.previewId))
        review.instruction("soup-1", "Edited again")
        val third = review.beginSubmission()!!
        assertNotEquals(second.previewId, third.previewId)
        assertEquals(PreviewAcceptance.REPLACE_REQUIRED, cooking.acceptPreview(third, "wrong-active-id"))
        assertEquals(PreviewAcceptance.ACCEPTED, cooking.acceptPreview(third, first.previewId))
        assertEquals(0, cooking.state.value.stepIndex)
        assertEquals(PreviewAcceptance.EXPIRED, cooking.acceptPreview(first, third.previewId))
        cooking.onEvent(CookingEvent.Restart)
        assertEquals(third.previewId, cooking.state.value.previewId)
        assertEquals("Edited again", cooking.state.value.step!!.instruction)
    }

    @Test fun returnToSameSourceKeepsDraftAndDifferentSourceRequiresDiscard() {
        val review = review()
        review.instruction("soup-1", "Keep this draft")
        assertTrue(review.open(PrototypeFixtures.normal))
        assertEquals("Keep this draft", review.state.value.steps.first().instruction)
        assertFalse(review.open(PrototypeFixtures.rangeOnly))
        assertTrue(review.open(PrototypeFixtures.rangeOnly, discardConfirmed = true))
        assertEquals("p06-ui-v1-range", review.state.value.source!!.version)
    }

    @Test fun deletingAndAddingDoesNotShiftOriginalSources() {
        val review = review()
        review.remove("soup-2")
        val third = review.state.value.steps[1]
        assertEquals("soup-3", third.stepId)
        assertEquals("Sample paragraph 3", third.original!!.sourceLocation)
        review.add()
        val added = review.state.value.steps.last()
        assertTrue(added.stepId.startsWith("user-step-"))
        assertNull(added.original)
        review.instruction(added.stepId, "My extra step")
        val preview = review.beginSubmission()!!
        assertNull(preview.stepSources.getValue(added.stepId).original)
        assertFalse(preview.stepSources.containsKey("soup-2"))
    }

    @Test fun rangeIsNotAutoFilledAndClearingReminderRemovesConditionRequirement() {
        val review = review(PrototypeFixtures.rangeOnly)
        assertEquals("", review.state.value.steps[1].reminderInput)
        assertEquals("15–20 minutes", review.state.value.steps[1].original!!.durationRange)
        review.reminder("soup-2", "900")
        assertNull(review.beginSubmission())
        assertNotNull(review.state.value.errors["soup-2"]!!.condition)
        review.condition("soup-2", "The soup is simmering.")
        val preview = review.beginSubmission()!!
        assertEquals(900, preview.recipe.steps[1].timerSeconds)
        assertEquals(ValueOrigin.USER_SET, preview.stepSources.getValue("soup-2").reminderOrigin)
        review.reminder("soup-2", "30") // Out-of-range reminder is still a user's choice.
        assertEquals(30, review.beginSubmission()!!.recipe.steps[1].timerSeconds)
        review.reminder("soup-2", "")
        val noTimer = review.beginSubmission()!!.recipe.steps[1]
        assertNull(noTimer.timerSeconds)
        assertNull(noTimer.startCondition)
        assertEquals("The soup is simmering.", review.state.value.steps[1].condition)
    }

    @Test fun originalEstimateAndCurrentUserValueAreDistinct() {
        val review = review(PrototypeFixtures.estimated)
        review.reminder("soup-2", "180")
        val metadata = review.beginSubmission()!!.stepSources.getValue("soup-2")
        assertEquals(Evidence.ESTIMATED, metadata.original!!.reminderEvidence)
        assertEquals(300, metadata.original.step.timerSeconds)
        assertEquals(ValueOrigin.USER_SET, metadata.reminderOrigin)
        review.reminder("soup-2", "300")
        assertEquals(ValueOrigin.ORIGINAL, review.state.value.steps[1].reminderOrigin)
    }

    @Test fun invalidAndEmptyStepsKeepDraftAndCanRecover() {
        val review = review(PrototypeFixtures.empty)
        assertNull(review.beginSubmission())
        assertNotNull(review.state.value.notice)
        review.add()
        val id = review.state.value.steps.single().stepId
        assertNull(review.beginSubmission())
        review.instruction(id, "Check the pan.")
        for (invalid in listOf("0", "-1", "1.5", "9999999999999999", "abc")) {
            review.reminder(id, invalid)
            assertNull(review.beginSubmission())
            assertNotNull(review.state.value.errors[id]!!.reminder)
        }
        review.reminder(id, "")
        assertNotNull(review.beginSubmission())
    }

    @Test fun freshViewModelsHaveNoRecoverableSnapshot() {
        val cooking = CookingViewModel(com.group26.aicooking.ai.FixedAiGatewayClient())
        assertNull(cooking.state.value.previewId)
        assertNull(cooking.state.value.recipe)
        assertNull(RecipeReviewViewModel(com.group26.aicooking.ai.FixedAiGatewayClient()).state.value.source)
    }
}
