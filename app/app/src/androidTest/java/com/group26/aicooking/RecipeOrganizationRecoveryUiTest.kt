package com.group26.aicooking

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.prototype.PrototypeRecipe
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.review.RecipeOrganizationSheet
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ui.theme.CookingTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class RecipeOrganizationRecoveryUiTest {
    @get:Rule val compose = createComposeRule()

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

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(context.cacheDir, "recipe-organization-recovery.png").outputStream().use {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        screenshot.recycle()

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
}
