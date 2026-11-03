package com.group26.aicooking

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.FixedAiGatewayClient
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Real recipe service and app routes; AI, microphone and camera are explicitly isolated. */
class AlphaRecipeFlowUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Test fun realSearchReviewedSourceQuestionTimerAndManualFinish() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("onlineRecipes") == "true")
        assertTrue(AppDependencyProvider.current().ai is FixedAiGatewayClient)
        assertFalse(AppDependencyProvider.current().realDevices)
        val cardPrefix = SemanticsMatcher("real recipe card") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("recipe-card-themealdb-") == true
        }
        compose.waitUntil(45_000) { compose.onAllNodes(cardPrefix).fetchSemanticsNodes().isNotEmpty() }
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithTag("recipe-search").performTextInput("Arrabiata"); compose.hideKeyboard()
        compose.waitUntil(45_000) { compose.onAllNodes(cardPrefix).fetchSemanticsNodes().isNotEmpty() }
        val card = compose.onAllNodes(cardPrefix).fetchSemanticsNodes().first().config[SemanticsProperties.TestTag]
        compose.scrollToNode("recipes-screen", hasTestTag(card)); compose.onNodeWithTag(card).openRecipeDetails()
        compose.waitUntil(30_000) { compose.onAllNodesWithTag("start-cooking").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("start-cooking").assertIsDisplayed(); compose.onNodeWithTag("start-cooking").performClick()
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        val firstStep = review.state.value.steps.first().stepId
        compose.scrollToNode("review-screen", hasTestTag("edit-$firstStep")); compose.onNodeWithTag("edit-$firstStep").performClick()
        compose.scrollToNode("review-screen", hasTestTag("reminder-$firstStep"))
        compose.onNodeWithTag("reminder-$firstStep").performTextReplacement("12")
        compose.scrollToNode("review-screen", hasTestTag("condition-$firstStep"))
        compose.onNodeWithTag("condition-$firstStep").performTextReplacement("User-defined short timer test, not source cooking advice.")
        compose.hideKeyboard()
        compose.onNodeWithTag("confirm-review").performClick()
        val vm = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
        val preview = vm.state.value.preview!!
        assertTrue(preview.recipe.id.startsWith("themealdb-"))
        compose.scrollToNode("cooking-screen", hasTestTag("cooking-question"))
        compose.onNodeWithTag("cooking-question").performTextInput("Explain this accepted step.")
        compose.hideKeyboard(); compose.scrollToNode("cooking-screen", hasContentDescription("Send")); compose.onNodeWithContentDescription("Send").performClick()
        compose.waitUntil(5000) { vm.attempts.value.any { it.operation == "askCooking" && it.outcome == "ACCEPTED" } }
        assertTrue(vm.state.value.messages.any { it.label == "Fixed AI sample" })
        compose.scrollToNode("cooking-screen", hasText("Confirm timer condition")); compose.onNodeWithText("Confirm timer condition").performClick()
        assertNull(vm.state.value.timer)
        compose.onNodeWithText("Start timer", useUnmergedTree = true).performClick()
        compose.waitUntil(5000) { vm.state.value.timer?.status == TimerStatus.RUNNING }
        compose.waitUntil(30_000) { vm.state.value.timer?.status == TimerStatus.FINISHED }
        assertEquals(0, vm.state.value.stepIndex)
        assertEquals(1, vm.state.value.messages.count { it.label == "TIMER" })
        assertEquals(preview.rawText, vm.state.value.preview!!.rawText)
        repeat(preview.recipe.steps.size) {
            compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
            compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
        }
        assertTrue(vm.state.value.completed)
        assertNull(vm.state.value.timer)
        println("ONLINE_ALPHA_FLOW recipe=${preview.recipe.id} sourceVersion=${preview.sourceVersion} " +
            "source=${preview.source} realRecipe=true realTimer=true ai=fixed-offline voice=fixed-offline shortTestSeconds=12")
    }
}
