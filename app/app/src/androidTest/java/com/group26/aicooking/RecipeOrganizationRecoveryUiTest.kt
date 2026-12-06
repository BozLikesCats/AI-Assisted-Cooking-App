package com.group26.aicooking

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.prototype.PrototypeRecipe
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.review.RecipeOrganizationSheet
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ui.theme.CookingTheme
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class RecipeOrganizationRecoveryUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun draftReviewStartsCollapsedAndShowsCompleteChecksBeforeUse() {
        val raw = "Mix the crushed biscuits with melted butter and add almonds if using."
        val ingredientChecks = listOf(
            "Confirm if 'shredded' digestive biscuits refers to the listed 200g amount.",
            "Verify if 'almonds if using' means they are optional.",
            "Check whether the two butter amounts (100g and 50g) are for different steps.\nCompare both amounts with the original.",
        )
        val timingCheck = "Conflicting timer details were removed. Check durations and starting conditions in the original recipe before setting a timer."
        val ai = object : AiGatewayClient by FixedAiGatewayClient() {
            override val label = "Account AI"
            override val recipeStepsPromptVersion = RECIPE_STEPS_PROMPT_VERSION
            override suspend fun prepareRecipe(request: AiRequest): AiReply {
                val draft = PreparedRecipeDraft(listOf(PreparedStepDraft(raw, SourceQuote("p0001", raw),
                    ContentEvidence.EXPLICIT)), ingredientChecks + timingCheck)
                val content = AiResponseParser.json.encodeToJsonElement(PreparedRecipeDraft.serializer(), draft).jsonObject
                return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context, "mock", "stop", content)
            }
        }
        val source = RecipeSourceInput.fromRecipe(Recipe("themealdb-draft-review", "Almond biscuit base",
            ingredients = listOf(Ingredient("Digestive Biscuits"), Ingredient("Almonds"), Ingredient("Butter")),
            rawInstructions = raw))
        val review = RecipeReviewViewModel(ai)
        var selected: PrototypeRecipe? = null
        compose.setContent { CookingTheme { RecipeOrganizationSheet(source, review, onDismiss = {}, onUse = { selected = it }) } }
        compose.onNodeWithTag("organize-recipe-steps").performClick()
        compose.waitUntil(5_000) { review.state.value.preparedCandidate != null }
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val list = compose.onNodeWithTag("organized-recipe-preview")
        val toggleTag = "draft-review-toggle"
        list.performScrollToNode(hasTestTag(toggleTag))
        val toggle = compose.onNodeWithTag(toggleTag)
        val ingredientCount = resources.getQuantityString(R.plurals.draft_review_ingredient_count, 3, 3)
        val timingCount = resources.getQuantityString(R.plurals.draft_review_timing_count, 1, 1)
        toggle.assertTextContains("$ingredientCount · $timingCount")
        compose.onNodeWithTag("draft-review-content").assertDoesNotExist()
        compose.onNodeWithTag("use-organized-recipe").assertIsEnabled()

        toggle.performClick()
        compose.onNodeWithText(resources.getString(R.string.draft_review_ingredients)).assertExists()
        compose.onNodeWithText(resources.getString(R.string.draft_review_timing)).assertExists()
        compose.onNodeWithText(resources.getString(R.string.draft_review_timer_inactive)).assertExists()
        (ingredientChecks + timingCheck).forEach { compose.onNodeWithText(it).assertExists() }
        list.performScrollToNode(hasTestTag(toggleTag))
        capture("recipe-draft-review.png")
        toggle.performClick()
        compose.onNodeWithTag("draft-review-content").assertDoesNotExist()

        compose.onNodeWithTag("use-organized-recipe").performClick()
        compose.runOnIdle { assertSame(review.state.value.preparedCandidate, selected) }
    }

    @Test fun invalidReplyShowsOriginalStepsWithWorkingEditAndUseActions() {
        val calls = AtomicInteger()
        val ai = object : AiGatewayClient by FixedAiGatewayClient() {
            override val recipeStepsPromptVersion = RECIPE_STEPS_PROMPT_VERSION
            override suspend fun prepareRecipe(request: AiRequest): AiReply {
                calls.incrementAndGet()
                throw AiFailure("AI_INVALID_RESPONSE", "The AI returned an invalid reply.")
            }
        }
        val raw = "Add the condensed milk and whisk for 3 minutes then add the zest and juice and whisk again for 3 minutes.\nCool then chill for at least 3 hours or overnight if you like."
        val source = RecipeSourceInput.fromRecipe(Recipe("themealdb-52859", "Key Lime Pie", rawInstructions = raw))
        val review = RecipeReviewViewModel(ai)
        var edited: PrototypeRecipe? = null
        var selected: PrototypeRecipe? = null
        compose.setContent {
            CookingTheme {
                RecipeOrganizationSheet(source, review, onDismiss = {}, onEditStep = { recipe, _ -> edited = recipe },
                    onUse = { selected = it })
            }
        }
        compose.onNodeWithTag("organize-recipe-steps").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("use-organized-recipe").fetchSemanticsNodes().isNotEmpty() }
        val fallback = checkNotNull(review.state.value.preparedCandidate)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(R.string.review_ai_fallback_original)).assertIsDisplayed()
        compose.onNodeWithText("The AI returned an invalid reply.", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("use-organized-recipe").assertIsEnabled()
            .assertTextContains(context.getString(R.string.review_use_original_steps))

        capture("recipe-organization-recovery.png")

        val editTag = "organized-edit-step-${fallback.recipe.steps.first().id}"
        compose.onNodeWithTag("organized-recipe-preview").performScrollToNode(hasTestTag(editTag))
        compose.onNodeWithTag(editTag).performClick()
        compose.runOnIdle { assertSame(fallback, edited) }
        compose.onNodeWithTag("use-organized-recipe").performClick()
        compose.runOnIdle {
            assertSame(fallback, selected)
            assertEquals(raw, selected!!.rawText)
            assertEquals(source.recipe.steps.map { it.instruction }, selected!!.recipe.steps.map { it.instruction })
            assertTrue(selected!!.recipe.steps.all { it.timerSeconds == null })
            assertEquals(1, calls.get())
        }
    }

    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(instrumentation.targetContext.cacheDir, name).outputStream().use {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        screenshot.recycle()
    }
}
