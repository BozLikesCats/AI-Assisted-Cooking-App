package com.group26.aicooking

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.junit.Assert.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.group26.aicooking.domain.model.ShoppingChange
import com.group26.aicooking.domain.model.ShoppingEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.ui.preferences.PreferencesViewModel
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.recipe.RecipeViewModel
import com.group26.aicooking.ui.recipe.recipeInstructionParagraphs
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ai.DEFAULT_MODEL_BASE_URL
import com.group26.aicooking.ai.DEFAULT_MODEL_NAME
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class PrototypeUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            previous = AppDependencyProvider.current()
            AppDependencyProvider.installForTests(AppDependencies.fixed(previous.recipes))
        }
        override fun after() { AppDependencyProvider.installForTests(previous) }
    }).around(compose)

    private fun waitForRecipes() {
        compose.waitUntil(30_000) {
            compose.onAllNodesWithTag("loading-state").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().none {
                    it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.StateDescription) == "Loading recipes"
                }
        }
        compose.waitForIdle()
    }

    private fun scrollTo(screen: String, matcher: SemanticsMatcher) {
        if (screen == "recipes-screen") waitForRecipes()
        compose.scrollToNode(screen, matcher)
        compose.waitForIdle()
    }

    private fun openCategoryFilter() {
        scrollTo("recipes-screen", hasTestTag("recipe-category-filter"))
        compose.onNodeWithTag("recipe-category-filter").performClick()
        compose.onNodeWithTag("recipe-category-dialog").assertIsDisplayed()
    }

    private fun selectCategory(category: String) {
        openCategoryFilter()
        compose.onNodeWithTag("recipe-category-$category").performScrollTo().performClick()
        compose.onNodeWithTag("recipe-category-dialog").assertDoesNotExist()
        waitForRecipes()
        compose.onNodeWithTag("recipe-category-filter").assertTextEquals(if (category == "All") "All categories" else category)
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.waitForIdle(300, 3_000)
        val runId = InstrumentationRegistry.getArguments().getString("runId")
            ?: error("Pass a unique runId to isolate this run's evidence.")
        require(runId.matches(Regex("[A-Za-z0-9_-]+")))
        val file = File(instrumentation.targetContext.filesDir, "screenshots/$runId/$name.png")
        file.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val configuration = compose.activity.resources.configuration
        val frame = when {
            compose.onAllNodesWithTag("component-states").fetchSemanticsNodes().isNotEmpty() -> "component-only"
            compose.onAllNodesWithTag("isolated-scenario").fetchSemanticsNodes().isNotEmpty() -> "shared-page-frame"
            else -> "real-route"
        }
        val metadata = JSONObject().put("runId", runId).put("frame", frame)
            .put("screenWidthDp", configuration.screenWidthDp).put("screenHeightDp", configuration.screenHeightDp)
            .put("fontScale", configuration.fontScale).put("densityDpi", configuration.densityDpi)
        compose.onAllNodesWithTag("cooking-layout").fetchSemanticsNodes().singleOrNull()?.config?.let { layout ->
            metadata.put("layoutMode", layout[CookingLayoutMode]).put("rootWidthDp", layout[CookingRootWidth])
                .put("rootHeightDp", layout[CookingRootHeight]).put("layoutFontScale", layout[CookingFontScale])
        }
        compose.runOnUiThread {
            metadata.put("imeVisible", ViewCompat.getRootWindowInsets(compose.activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) ?: false)
        }
        File(file.parentFile, "$name.json").writeText(metadata.toString(2))
    }

    private fun confirmReview() {
        if (compose.onAllNodesWithTag("confirm-review").fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithTag("confirm-review").assertIsDisplayed().performClick()
        else if (compose.onAllNodesWithTag("start-cooking").fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithTag("start-cooking").performClick()
        compose.startFromPreparationIfPresent()
    }

    private fun editReviewStep(id: String) {
        scrollTo("review-screen", hasTestTag("edit-$id"))
        val toggle = compose.onNodeWithTag("edit-$id")
        if (toggle.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription] == "Collapsed") toggle.performClick()
    }

    private fun openStepTimer(id: String) {
        scrollTo("review-screen", hasTestTag("timer-module-$id"))
        val toggle = compose.onNodeWithTag("timer-module-$id")
        if (toggle.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription] == "Collapsed")
            toggle.performClick()
    }

    @Test fun shoppingListEditsAndPurchasesKeepSourcesAndActionsReachable() {
        val arguments = InstrumentationRegistry.getArguments()
        val previousLocales = AppCompatDelegate.getApplicationLocales()
        fun snapshot(name: String) {
            compose.waitForIdle()
            // Let the Android window commit its frame before the native screenshot.
            android.os.SystemClock.sleep(250)
            capture(name)
        }
        try {
            arguments.getString("shoppingLanguage")?.let { language -> compose.runOnIdle {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language))
            } }
            if (arguments.getString("orientation") == "landscape") {
                compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                compose.waitUntil(5_000) { compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE }
            }
            waitForRecipes()
            compose.onNodeWithTag("nav-shopping").performClick()
            compose.onNodeWithTag("empty-state").assertExists()
            compose.onNodeWithTag("shopping-add").assertIsDisplayed().assertIsEnabled()
            snapshot("shopping-empty")
            val illustration = compose.onNodeWithTag("empty-state-illustration").getUnclippedBoundsInRoot()
            val addButton = compose.onNodeWithTag("shopping-add").getUnclippedBoundsInRoot()
            listOf("saved" to "saved-add-recipe", "personal" to "personal-add-recipe").forEach { (page, action) ->
                compose.onNodeWithTag("nav-$page").performClick()
                assertEquals(illustration, compose.onNodeWithTag("empty-state-illustration").getUnclippedBoundsInRoot())
                assertEquals(addButton, compose.onNodeWithTag(action).getUnclippedBoundsInRoot())
            }
            compose.onNodeWithTag("nav-shopping").performClick()
            val largeFontLayout = arguments.getString("shoppingLayout") == "large-font"
            if (largeFontLayout) {
                val browse = compose.onNodeWithTag("shopping-browse").assertIsDisplayed().getUnclippedBoundsInRoot()
                val list = compose.onNodeWithTag("shopping-screen").getUnclippedBoundsInRoot()
                assertTrue("Browse recipes fits above the footer without scrolling", browse.bottom <= list.bottom)
            }

            val repository = AppDependencyProvider.current().createShoppingRepository(compose.activity)
            fun rows() = runBlocking { repository.observe().first() }
            val chinese = compose.activity.resources.configuration.locales[0].language == "zh"
            val longName = if (chinese) "慢烤时令混合蔬菜与新鲜香草" else "Slow-roasted seasonal vegetables with fresh garden herbs"
            val entries = listOf(
                ShoppingEntry("onion-a", "Red onions", "200g", "roast", "Roasted Vegetables with Lemon and Garden Herbs"),
                ShoppingEntry("onion-b", "Red onions", "300g", "soup", "Sunday Soup"),
                ShoppingEntry("vegetables", longName, "400g", "roast", "Roasted Vegetables with Lemon and Garden Herbs"),
                ShoppingEntry("beans", "Kidney Beans", "1 can", "roast", "Roasted Vegetables with Lemon and Garden Herbs"),
                ShoppingEntry("manual-spice", if (chinese) "现磨香菜籽粉" else "Freshly ground coriander seeds", "1 tbsp + 2 tsp"),
            )
            runBlocking {
                repository.change(ShoppingChange.Add(entries))
                repository.change(ShoppingChange.Purchased(entries[3].key, true))
            }
            compose.waitUntil(5_000) { rows().size == 4 }
            scrollTo("shopping-screen", hasTestTag("shopping-progress"))
            compose.onNodeWithTag("shopping-progress").assertTextEquals(compose.activity.getString(R.string.shopping_progress, 1, 4))
            snapshot("shopping-overview")
            scrollTo("shopping-screen", hasTestTag("shopping-section-false-shared"))
            compose.onNodeWithTag("shopping-section-false-shared").performClick()
            compose.onNodeWithTag("shopping-check-${entries[0].key}").assertDoesNotExist()
            compose.onNodeWithTag("shopping-section-false-shared").performClick()
            scrollTo("shopping-screen", hasTestTag("shopping-expand-${entries[0].key}"))
            compose.onNodeWithTag("shopping-expand-${entries[0].key}").performClick()
            scrollTo("shopping-screen", hasTestTag("shopping-edit-onion-a"))
            snapshot("shopping-requirements")
            compose.onNodeWithTag("shopping-edit-onion-a").performClick()
            compose.onNodeWithTag("shopping-amount").performTextReplacement("250g")
            compose.onNodeWithTag("shopping-amount").performImeAction()
            snapshot("shopping-edit-source")
            compose.onNodeWithTag("shopping-save").assertIsDisplayed().performClick()
            compose.waitUntil(5_000) { rows().flatMap { it.entries }.first { it.id == "onion-a" }.amount == "250g" }
            val shared = rows().first { it.key == entries[0].key }
            assertEquals(setOf("onion-a", "onion-b"), shared.entries.map { it.id }.toSet())
            assertEquals(setOf("roast", "soup"), shared.entries.map { it.recipeId }.toSet())
            assertEquals("300g", shared.entries.first { it.id == "onion-b" }.amount)
            assertEquals("200g", shared.entries.first { it.id == "onion-a" }.originalAmount)

            // Keep the saved requirement and amount intact while moving between purchase sections.
            scrollTo("shopping-screen", hasTestTag("shopping-check-${shared.key}"))
            compose.onNodeWithTag("shopping-check-${shared.key}").assertIsOff().performClick()
            compose.waitUntil(5_000) { rows().first { it.key == shared.key }.purchased }
            scrollTo("shopping-screen", hasTestTag("shopping-check-${shared.key}"))
            compose.onNodeWithTag("shopping-check-${shared.key}").assertIsOn()
            snapshot("shopping-purchased")
            compose.onNodeWithTag("shopping-check-${shared.key}").performClick()
            compose.waitUntil(5_000) { !rows().first { it.key == shared.key }.purchased }
            assertEquals(shared.entries, rows().first { it.key == shared.key }.entries)

            scrollTo("shopping-screen", hasTestTag("shopping-check-${entries[2].key}"))
            val nameBounds = compose.onNode(hasText(longName) and hasAnyAncestor(hasTestTag("shopping-check-${entries[2].key}")),
                useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val amountBounds = compose.onNodeWithTag("shopping-total-${entries[2].key}", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            if (largeFontLayout) {
                assertTrue("The amount wraps below the ingredient name", amountBounds.top >= nameBounds.bottom)
            } else {
                assertTrue("The ingredient name and amount stay separate",
                    amountBounds.left >= nameBounds.right || amountBounds.top >= nameBounds.bottom)
            }
            snapshot("shopping-long-name")
            scrollTo("shopping-screen", hasTestTag("shopping-clear-all"))
            compose.onNodeWithTag("shopping-add").assertIsDisplayed()
            compose.onNodeWithTag("shopping-share").assertIsDisplayed().assertIsEnabled()
            if (largeFontLayout) {
                val add = compose.onNodeWithTag("shopping-add").getUnclippedBoundsInRoot()
                val share = compose.onNodeWithTag("shopping-share").getUnclippedBoundsInRoot()
                assertTrue("The footer buttons share a compact row: add=$add, share=$share",
                    add.right <= share.left && abs((add.top - share.top).value) <= 2f &&
                        abs((add.bottom - share.bottom).value) <= 2f &&
                        add.bottom - add.top <= 64.dp && share.bottom - share.top <= 64.dp)
            }
            snapshot("shopping-list-bottom")
            compose.onNodeWithTag("shopping-clear-purchased").performClick()
            compose.onNodeWithTag("shopping-delete-dialog").assertIsDisplayed()
            snapshot("shopping-remove-confirmation")
            compose.onNodeWithText(compose.activity.getString(R.string.personal_cancel)).performClick()
            assertEquals(4, rows().size)

            compose.onNodeWithTag("shopping-add").performClick()
            compose.onNodeWithTag("shopping-save").assertIsDisplayed().performClick()
            compose.onNodeWithTag("shopping-editor-error").assertIsDisplayed()
            snapshot("shopping-editor-validation")
            compose.onNodeWithTag("shopping-name").performTextReplacement(if (chinese) "新鲜罗勒" else "Fresh basil")
            compose.onNodeWithTag("shopping-amount").performClick()
            compose.onNodeWithTag("shopping-amount").performTextReplacement("2 tbsp")
            snapshot("shopping-editor-keyboard")
            compose.onNodeWithTag("shopping-save").assertIsDisplayed().performClick()
            compose.waitUntil(5_000) { rows().size == 5 }
            assertTrue(rows().flatMap { it.entries }.any { it.recipeId == null && it.amount == "2 tbsp" })
            compose.onNodeWithTag("shopping-share").assertIsEnabled().performClick()
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val activities = android.os.ParcelFileDescriptor.AutoCloseInputStream(
                automation.executeShellCommand("dumpsys activity activities")
            ).use { it.bufferedReader().readText() }
            assertTrue("The Android share chooser is open", activities.contains("android.intent.action.CHOOSER"))
            val bitmap = checkNotNull(automation.takeScreenshot())
            File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
                "screenshots/${arguments.getString("runId")}/shopping-share-panel.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input keyevent KEYCODE_BACK")
            ).use { it.readBytes() }
            compose.onNodeWithTag("shopping-add").assertIsDisplayed()
            runBlocking { rows().forEach { repository.change(ShoppingChange.Purchased(it.key, true)) } }
            scrollTo("shopping-screen", hasText(compose.activity.getString(R.string.shopping_all_purchased)))
            compose.onNodeWithTag("shopping-share").assertIsNotEnabled()
            snapshot("shopping-all-purchased")
            scrollTo("shopping-screen", hasTestTag("shopping-clear-all"))
            compose.onNodeWithTag("shopping-clear-all").performClick()
            compose.onNodeWithTag("shopping-delete-confirm").performClick()
            compose.waitUntil(5_000) { rows().isEmpty() }
            compose.onNodeWithTag("empty-state").assertExists()
            compose.onNodeWithTag("shopping-add").assertIsDisplayed().assertIsEnabled()
        } finally {
            compose.runOnIdle { AppCompatDelegate.setApplicationLocales(previousLocales) }
        }
    }

    @Test fun reviewSummaryKeepsStartVisibleAndPreservesCollapsedEdits() {
        openScenario("review-normal")
        compose.onNodeWithTag("confirm-review").assertIsDisplayed()
        compose.onNodeWithText("Session only · Timers start separately.").assertDoesNotExist()
        compose.onNodeWithTag("review-original").assertDoesNotExist()
        compose.onNodeWithTag("instruction-soup-1").assertDoesNotExist()
        capture("review-summary")
        for (index in 1..3) {
            val id = "soup-$index"
            scrollTo("review-screen", hasTestTag("edit-$id"))
            compose.onNodeWithTag("review-step-number-$id").assertContentDescriptionEquals("Step $index")
            compose.onNodeWithText("Step $index").assertDoesNotExist()
            val action = compose.onNodeWithTag("edit-$id").getUnclippedBoundsInRoot()
            val card = compose.onNodeWithTag("review-step-$id").getUnclippedBoundsInRoot()
            val summary = compose.onNodeWithTag("step-summary-$id").getUnclippedBoundsInRoot()
            assertTrue("Every step keeps Edit below the instruction and on the right",
                action.top >= summary.bottom && action.left > (card.left + card.right) / 2)
        }
        scrollTo("review-screen", hasTestTag("edit-soup-1"))
        compose.onNodeWithText("Step 1").assertDoesNotExist()
        compose.onNodeWithTag("review-step-number-soup-1").assertContentDescriptionEquals("Step 1")
        compose.onNodeWithTag("edit-soup-1").assertTextEquals("Edit").assertIsDisplayed()
        val instructionBounds = compose.onNodeWithTag("step-summary-soup-1").getUnclippedBoundsInRoot()
        val editBounds = compose.onNodeWithTag("edit-soup-1").getUnclippedBoundsInRoot()
        val cardBounds = compose.onNodeWithTag("review-step-soup-1").getUnclippedBoundsInRoot()
        assertTrue("Edit belongs below the instruction", editBounds.top >= instructionBounds.bottom)
        assertTrue("Edit belongs on the right", editBounds.left > (cardBounds.left + cardBounds.right) / 2)
        compose.onNodeWithTag("review-step-timer-soup-1").assertDoesNotExist()
        capture("review-compact-steps")
        editReviewStep("soup-1")
        scrollTo("review-screen", hasTestTag("instruction-soup-1"))
        compose.onNodeWithTag("instruction-soup-1").performTextReplacement("Stir slowly and check the onions.")
        compose.onNodeWithTag("confirm-review").assertIsDisplayed()
        compose.hideKeyboard()
        compose.onNodeWithTag("reminder-soup-1").assertDoesNotExist()
        openStepTimer("soup-1")
        scrollTo("review-screen", hasTestTag("reminder-soup-1"))
        compose.onNodeWithText("Optional · Leave blank for no timer.").assertExists()
        compose.onNodeWithText("Optional · 300 seconds = 5 min. Leave blank for no timer.").assertDoesNotExist()
        scrollTo("review-screen", hasTestTag("edit-soup-1"))
        compose.onNodeWithTag("edit-soup-1").assertTextEquals("Done").assertIsDisplayed()
        val doneBounds = compose.onNodeWithTag("edit-soup-1").getUnclippedBoundsInRoot()
        val deleteBounds = compose.onNodeWithTag("delete-soup-1").getUnclippedBoundsInRoot()
        assertTrue("Done remains at the bottom right while editing",
            doneBounds.bottom >= deleteBounds.bottom && doneBounds.left > deleteBounds.left)
        capture("review-editor-footer")
        compose.onNodeWithTag("edit-soup-1").performClick()
        compose.onNodeWithTag("instruction-soup-1").assertDoesNotExist()
        scrollTo("review-screen", hasTestTag("step-summary-soup-1"))
        compose.onNodeWithTag("step-summary-soup-1").assertTextEquals("Stir slowly and check the onions.")
        compose.activityRule.scenario.recreate()
        scrollTo("review-screen", hasTestTag("step-summary-soup-1"))
        compose.onNodeWithTag("step-summary-soup-1").assertTextEquals("Stir slowly and check the onions.")
        editReviewStep("soup-1")
        compose.onNodeWithText("Source & changes").assertDoesNotExist()
        scrollTo("review-screen", hasTestTag("instruction-soup-1"))
        compose.onNodeWithTag("instruction-soup-1").assertTextContains("Stir slowly and check the onions.")
        capture("review-editor")
        compose.onNodeWithTag("confirm-review").assertIsDisplayed()
        confirmReview()
        scrollTo("cooking-screen", hasTestTag("step-instruction"))
        compose.onNodeWithTag("step-instruction").assertTextEquals("Stir slowly and check the onions.")
    }

    @Test fun reviewValidationOpensCollapsedStepAndFocusesTheError() {
        openScenario("review-normal")
        editReviewStep("soup-1")
        scrollTo("review-screen", hasTestTag("instruction-soup-1"))
        compose.onNodeWithTag("instruction-soup-1").performTextClearance()
        compose.hideKeyboard()
        scrollTo("review-screen", hasTestTag("edit-soup-1"))
        compose.onNodeWithTag("edit-soup-1").performClick()
        compose.onNodeWithTag("instruction-soup-1").assertDoesNotExist()
        confirmReview()
        compose.onNodeWithTag("instruction-soup-1").assertIsDisplayed().assertIsFocused()
        compose.onNodeWithTag("instruction-soup-1").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("confirm-review").assertIsDisplayed()
        capture("review-validation")
    }

    @Test fun detailKeepsPreparationVisibleAndAiOptional() {
        waitForRecipes()
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.onNodeWithTag("recipe-card-demo-tomato-soup").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("recipe-preview-sheet").assertIsDisplayed()
        compose.onNodeWithTag("recipe-preview-open").assertIsDisplayed()
        capture("home-recipe-preview")
        compose.onNode(hasTestTag("recipe-image-button-demo-tomato-soup") and
            hasAnyAncestor(hasTestTag("recipe-preview-sheet"))).performClick()
        compose.onNodeWithTag("recipe-image-viewer-demo-tomato-soup").assertIsDisplayed()
        compose.onNodeWithTag("recipe-image-zoom-in").performClick()
        compose.onNodeWithTag("recipe-image-close").performClick()
        compose.onNodeWithTag("recipe-preview-content").performScrollToNode(hasTestTag("recipe-preview-expand"))
        compose.onNodeWithTag("recipe-preview-expand").performClick()
        compose.onNodeWithTag("recipe-preview-content").performScrollToNode(hasTestTag("recipe-information"))
        compose.onNodeWithTag("recipe-information").assertExists()
        compose.onNodeWithTag("recipe-preview-open").assertIsDisplayed()
        compose.onNodeWithTag("recipe-preview-close").performClick()
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("start-cooking").fetchSemanticsNodes().isNotEmpty() }
        val recipes = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        val input = checkNotNull(recipes.detail.value.source)
        val source = input.reviewSource()
        compose.onNodeWithTag("start-cooking").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("detail-source").assertDoesNotExist()
        compose.onNodeWithText("Organize steps with AI").assertDoesNotExist()
        assertTrue(review.attempts.value.isEmpty())
        capture("detail-overview")

        compose.onNodeWithTag("detail-source-toggle").assertDoesNotExist()
        compose.openRecipeSource()
        compose.onNodeWithTag("detail-source").assert(
            hasText(source.source, substring = true) or hasAnyDescendant(hasText(source.source, substring = true)))
        compose.onNodeWithTag("detail-source").assert(
            hasText(source.version, substring = true) or hasAnyDescendant(hasText(source.version, substring = true)))
        capture("detail-source")
        compose.onNodeWithTag("detail-original-toggle").assertDoesNotExist()
        compose.onNodeWithTag("recipe-source-close").performClick()
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()

        compose.onNodeWithTag("detail-preparation-toggle").assertDoesNotExist()
        compose.onNodeWithTag("detail-organize-ai-open").assertIsDisplayed().performClick()
        compose.onNodeWithTag("organize-recipe-steps").assertIsDisplayed()
        assertTrue(review.attempts.value.isEmpty())
        compose.onNodeWithTag("organize-recipe-steps").performClick()
        compose.waitUntil(5_000) { review.state.value.preparedCandidate != null }
        val prepared = checkNotNull(review.state.value.preparedCandidate)
        assertEquals(input.rawText, prepared.rawText)
        assertEquals(input.key, prepared.sourceKey)
        assertEquals(1, review.attempts.value.count { it.operation == "prepareRecipe" && it.outcome == "ACCEPTED" })
        compose.onNodeWithTag("recipe-organize-close").performClick()
        compose.onNodeWithTag("recipe-organize-sheet").assertDoesNotExist()
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        compose.onNodeWithTag("detail-organize-ai-open").performClick()
        compose.onNodeWithTag("organized-recipe-preview").assertIsDisplayed()
        scrollTo("organized-recipe-preview", hasTestTag("organized-step-number-${prepared.recipe.steps.first().id}"))
        compose.onNodeWithTag("organized-step-number-${prepared.recipe.steps.first().id}")
            .assertContentDescriptionEquals("Step 1")
        capture("organized-compact-steps")
        assertEquals(1, review.attempts.value.count { it.operation == "prepareRecipe" })
        capture("detail-organized-ready")
        compose.onNodeWithTag("use-organized-recipe").assertIsEnabled()
        val organizedStep = prepared.recipe.steps.first().id
        val sourceToggle = "organized-source-$organizedStep"
        val quote = "organized-quote-$organizedStep"
        scrollTo("organized-recipe-preview", hasTestTag(sourceToggle))
        compose.onNodeWithTag(quote).assertDoesNotExist()
        compose.onNodeWithTag(sourceToggle).performClick()
        scrollTo("organized-recipe-preview", hasTestTag(quote))
        compose.onNodeWithTag(quote).assertTextEquals(checkNotNull(prepared.originals.getValue(organizedStep).originalQuote))
        scrollTo("organized-recipe-preview", hasTestTag(sourceToggle))
        compose.onNodeWithTag(sourceToggle).performClick()
        compose.onNodeWithTag(quote).assertDoesNotExist()
        scrollTo("organized-recipe-preview", hasTestTag("organized-edit-step-$organizedStep"))
        compose.onNodeWithTag("organized-edit-step-$organizedStep")
            .assertTextContains(compose.activity.getString(R.string.action_edit)).performClick()
        compose.onNodeWithTag("instruction-$organizedStep").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("recipe-organize-sheet").assertIsDisplayed()
        scrollTo("organized-recipe-preview", hasTestTag("organized-edit-step-$organizedStep"))
        compose.onNodeWithTag("organized-edit-step-$organizedStep").performClick()
        val editedInstruction = "Wash the tomatoes before chopping them."
        compose.onNodeWithTag("instruction-$organizedStep").performTextReplacement(editedInstruction)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("recipe-organize-sheet").assertIsDisplayed()
        scrollTo("organized-recipe-preview", hasText(editedInstruction))
        compose.onNodeWithText(editedInstruction).assertIsDisplayed()
        assertEquals(1, review.attempts.value.count { it.operation == "prepareRecipe" })
        compose.onNodeWithTag("use-organized-recipe").performClick()
        compose.onNodeWithTag("review-screen").assertDoesNotExist()
        compose.onNodeWithTag("preparation-screen").assertExists()
        assertEquals(prepared.preparationId, review.state.value.source?.preparationId)
        assertEquals(input.rawText, review.state.value.source?.rawText)
        val pending = checkNotNull(review.state.value.pending)
        assertEquals(prepared.recipe.steps.map { it.id }, pending.recipe.steps.map { it.id })
        assertEquals(editedInstruction, pending.recipe.steps.first().instruction)
        compose.onNodeWithTag("preparation-start").assertIsDisplayed()
    }

    @Test fun numberedFlanInstructionsStayReadableAndPreserveTheSource() {
        waitForRecipes()
        val caramel = "For the caramel place 100 grams of sugar in a frying pan without any fat and melt on medium heat. " +
            "Try not to stir with a spoon, but swirl the pan itself. Let melt until you have an amber color and sugar is fully melted. " +
            "Fill the bottom of four flan containers with it. Caramel will harden immediately, so you need to be fast. " +
            "My containers yield about 120 milliliters each."
        val oven = "Preheat oven to 150 degrees Celsius and look for a casserole or container all your four flan containers fit into."
        val milk = "Heat milk with 45 grams of sugar and the cut and scraped out vanilla pod. Remove the pod after 5 minutes."
        val instructions = listOf(caramel, oven, milk)
        val rawText = "$caramel\r\n\r\n2\r\n$oven\r\n\r\n3\r\n$milk"
        val input = RecipeSourceInput.fromRecipe(Recipe(
            id = "test-flan-source", title = "Flan", category = "Dessert", rawInstructions = rawText))
        val recipes = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        compose.runOnIdle { recipes.registerSource(input) }
        scrollTo("recipes-screen", hasTestTag("recipe-card-test-flan-source"))
        compose.openRecipeDetails("recipe-card-test-flan-source")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed().assertIsEnabled()

        scrollTo("recipe-detail-screen", hasText("Preparation steps"))
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-1"))
        compose.onNodeWithTag("detail-step-1").assertTextEquals(caramel)
        compose.onNodeWithTag("detail-step-number-1").assertContentDescriptionEquals("Step 1")
        compose.onNodeWithText("Step 1").assertDoesNotExist()
        val numberBounds = compose.onNodeWithTag("detail-step-number-1").getUnclippedBoundsInRoot()
        val instructionBounds = compose.onNodeWithTag("detail-step-1").getUnclippedBoundsInRoot()
        assertTrue("The instruction starts below the step header", instructionBounds.top >= numberBounds.bottom)
        assertEquals("The instruction uses the full card width", numberBounds.left.value, instructionBounds.left.value, .5f)
        val collapsedLayout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithTag("detail-step-1").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(collapsedLayout) }
        assertEquals(3, collapsedLayout.single().lineCount)
        assertTrue(collapsedLayout.single().isLineEllipsized(2))
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-toggle-1"))
        val toggleBounds = compose.onNodeWithTag("detail-step-toggle-1").getUnclippedBoundsInRoot()
        val collapsedBounds = compose.onNodeWithTag("detail-step-1").getUnclippedBoundsInRoot()
        assertTrue("The detail action belongs below the instruction and on the right",
            toggleBounds.top >= collapsedBounds.bottom && toggleBounds.right >= collapsedBounds.right)
        compose.onNodeWithTag("detail-step-toggle-1").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Collapsed")).performClick()
        scrollTo("recipe-detail-screen", hasContentDescription("Step 1"))
        capture("detail-flan-expanded")
        val expandedLayout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithTag("detail-step-1").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(expandedLayout) }
        assertTrue(expandedLayout.single().lineCount > 3)
        assertFalse(expandedLayout.single().isLineEllipsized(expandedLayout.single().lineCount - 1))
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-toggle-1"))
        compose.onNodeWithTag("detail-step-toggle-1").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Expanded")).performClick()
        instructions.forEachIndexed { index, instruction ->
            scrollTo("recipe-detail-screen", hasTestTag("detail-step-${index + 1}"))
            compose.onNodeWithTag("detail-step-${index + 1}").assertTextEquals(instruction)
        }
        compose.onNodeWithTag("detail-step-4").assertDoesNotExist()
        scrollTo("recipe-detail-screen", hasContentDescription("Step 1"))
        capture("detail-flan-steps")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed().performClick()
        compose.onNodeWithTag("preparation-screen").assertExists()
        compose.onNodeWithTag("review-screen").assertDoesNotExist()
        assertEquals(instructions, review.state.value.steps.map { it.instruction })
        assertTrue(review.state.value.steps.all { !it.timer.configured && it.condition.isBlank() })
        assertEquals(rawText, review.state.value.source?.rawText)
        assertTrue(review.attempts.value.isEmpty())
        confirmReview()
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        compose.onNodeWithText("YOUR CURRENT STEP").assertDoesNotExist()
        capture("cooking-compact-step")
        compose.onNodeWithTag("timer-status").assertDoesNotExist()
    }

    @Test fun labelledMultilineInstructionsShareTheSameStepsAcrossScreens() {
        waitForRecipes()
        val instructions = listOf(
            "Wash the vegetables and cut them into even pieces.\nKeep the prepared pieces together in a bowl.",
            "Warm the pan over medium heat and add the vegetables.\nStir gently so the pieces cook evenly.",
            "Transfer the vegetables to a serving dish.\nAdd the fresh herbs just before serving.",
        )
        // Some sources repeat their own step numbers; display order still follows the original text.
        val rawText = "STEP 1\r\n${instructions[0].replace("\n", "\r\n")}\r\n\r\n" +
            "STEP 2\r\n${instructions[1].replace("\n", "\r\n")}\r\n\r\n" +
            "STEP 2\r\n${instructions[2].replace("\n", "\r\n")}"
        val input = RecipeSourceInput.fromRecipe(Recipe(
            id = "test-labelled-instructions", title = "Vegetable preparation", category = "Vegetarian", rawInstructions = rawText))
        val recipes = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        val cooking = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
        compose.runOnIdle { recipes.registerSource(input) }
        scrollTo("recipes-screen", hasTestTag("recipe-card-test-labelled-instructions"))
        compose.openRecipeDetails("recipe-card-test-labelled-instructions")
        instructions.forEachIndexed { index, instruction ->
            scrollTo("recipe-detail-screen", hasTestTag("detail-step-${index + 1}"))
            compose.onNodeWithTag("detail-step-${index + 1}").assertTextEquals(instruction)
        }
        compose.onNodeWithTag("detail-step-4").assertDoesNotExist()
        compose.onNodeWithText("STEP 1").assertDoesNotExist()
        compose.onNodeWithText("STEP 2").assertDoesNotExist()
        scrollTo("recipe-detail-screen", hasContentDescription("Step 1"))
        capture("detail-general-steps")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed().performClick()
        compose.onNodeWithTag("preparation-screen").assertExists()
        compose.onNodeWithTag("review-screen").assertDoesNotExist()
        assertEquals(instructions, review.state.value.steps.map { it.instruction })
        assertEquals(rawText, review.state.value.source?.rawText)
        assertTrue(review.state.value.steps.all { !it.timer.configured && it.condition.isBlank() })
        assertTrue(review.attempts.value.isEmpty())
        confirmReview()
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        scrollTo("cooking-screen", hasTestTag("step-instruction"))
        compose.onNodeWithTag("step-instruction").assertTextEquals(instructions.first())
        assertEquals(instructions, cooking.state.value.recipe?.steps?.map { it.instruction })
        assertNull(cooking.state.value.timer)
        assertTrue(cooking.attempts.value.isEmpty())
    }

    @Test fun longUnnumberedInstructionsKeepIndependentCardsAndExactSource() {
        waitForRecipes()
        val rawText = (listOf(
            "Measure 1.5 litres of water into a jug and keep it beside the bowl while you prepare the remaining ingredients.",
            "Heat the oven to 180°C and arrange the prepared tray on the middle shelf with enough space around its edges.",
            "Allow 15–20 minutes for this stage and keep the remaining ingredients together so they are easy to find.",
        ) + (1..9).map { index ->
            "For batch $index, fold the mixture gently from the bottom of the bowl and check the sides before transferring it to the prepared dish."
        }).joinToString(" ")
        assertTrue(rawText.length > 1_000)
        val paragraphs = recipeInstructionParagraphs(rawText)
        val instructions = paragraphs.map { it.text }
        assertTrue(instructions.size > 2)
        assertEquals(1, paragraphs.map { it.id }.distinct().size)
        assertEquals(paragraphs.size, paragraphs.map { it.start }.distinct().size)
        val input = RecipeSourceInput.fromRecipe(Recipe(
            id = "test-long-instructions", title = "Long preparation source", category = "Vegetarian", rawInstructions = rawText))
        val recipes = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        val cooking = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
        compose.runOnIdle { recipes.registerSource(input) }
        scrollTo("recipes-screen", hasTestTag("recipe-card-test-long-instructions"))
        compose.openRecipeDetails("recipe-card-test-long-instructions")
        // Scroll through every item: segments from one source line must have separate lazy keys.
        instructions.forEachIndexed { index, instruction ->
            scrollTo("recipe-detail-screen", hasTestTag("detail-step-${index + 1}"))
            compose.onNodeWithTag("detail-step-${index + 1}").assertTextEquals(instruction)
        }
        val collapsed = SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Collapsed")
        val expanded = SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Expanded")
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-toggle-1"))
        compose.onNodeWithTag("detail-step-toggle-1").assert(collapsed).performClick().assert(expanded)
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-toggle-2"))
        compose.onNodeWithTag("detail-step-toggle-2").assert(collapsed)
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-${instructions.size}"))
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-toggle-1"))
        compose.onNodeWithTag("detail-step-toggle-1").assert(expanded).performClick()
        // At large font sizes the collapsed item can move above the current lazy viewport.
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-toggle-1"))
        compose.onNodeWithTag("detail-step-toggle-1").assert(collapsed)
        scrollTo("recipe-detail-screen", hasContentDescription("Step 1"))
        capture("detail-long-steps")
        assertTrue(review.attempts.value.isEmpty())
        compose.onNodeWithTag("start-cooking").assertIsDisplayed().performClick()
        compose.onNodeWithTag("preparation-screen").assertExists()
        compose.onNodeWithTag("review-screen").assertDoesNotExist()
        assertEquals(instructions, review.state.value.steps.map { it.instruction })
        assertEquals(rawText, review.state.value.source?.rawText)
        assertEquals(instructions, review.state.value.steps.map { it.original?.originalQuote })
        assertTrue(review.state.value.steps.all { !it.timer.configured && it.condition.isBlank() })
        confirmReview()
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of ${instructions.size}")
        scrollTo("cooking-screen", hasTestTag("step-instruction"))
        compose.onNodeWithTag("step-instruction").assertTextEquals(instructions.first())
        assertEquals(instructions, cooking.state.value.recipe?.steps?.map { it.instruction })
        assertNull(cooking.state.value.timer)
        assertTrue(review.attempts.value.isEmpty())
        assertTrue(cooking.attempts.value.isEmpty())
    }

    @Test fun homeMenuFiltersSearchAndRecipeNavigation() {
        waitForRecipes()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("nav-recipes").fetchSemanticsNodes().isNotEmpty() }
        listOf("nav-recipes" to R.string.nav_browse, "nav-whatcanicook" to R.string.nav_ingredients_short,
            "nav-saved" to R.string.nav_saved, "nav-personal" to R.string.personal_title,
            "nav-shopping" to R.string.nav_shopping, "nav-preferences" to R.string.nav_preferences,
            "nav-settings" to R.string.nav_settings).forEach { (tag, label) ->
            compose.onNodeWithTag(tag).assertIsDisplayed().assertHasClickAction()
                .assertContentDescriptionEquals(compose.activity.getString(label))
        }
        capture("home-top")
        scrollTo("recipes-screen", hasTestTag("home-ingredients"))
        compose.onNodeWithTag("home-ingredients").assertIsDisplayed().performClick()
        compose.onNodeWithTag("ingredients-screen").assertExists()
        compose.onNodeWithTag("nav-recipes").performClick()

        openCategoryFilter()
        compose.onNodeWithTag("recipe-category-All").assertIsSelected()
        capture("home-category-dialog")
        compose.onNodeWithTag("close-category-dialog").performClick()
        selectCategory("Chicken")
        openCategoryFilter()
        compose.onNodeWithTag("recipe-category-Chicken").assertIsSelected()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("recipe-category-dialog").assertIsDisplayed()
        compose.onNodeWithTag("recipe-category-Chicken").assertIsSelected()
        compose.onNodeWithTag("close-category-dialog").performClick()
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-lemon-chicken"))
        compose.onNodeWithTag("recipe-card-demo-lemon-chicken").assertIsDisplayed()
        compose.onNodeWithTag("recipe-card-demo-tomato-soup").assertDoesNotExist()
        compose.onNodeWithTag("recipe-card-demo-mushroom-pasta").assertDoesNotExist()
        compose.onNodeWithTag("recipe-card-demo-egg-toast").assertDoesNotExist()
        capture("home-category")
        scrollTo("recipes-screen", hasTestTag("clear-recipe-filters"))
        compose.onNodeWithTag("clear-recipe-filters").performClick()
        scrollTo("recipes-screen", hasTestTag("recipe-category-filter"))
        compose.onNodeWithTag("recipe-category-filter").assertTextEquals("All categories")

        scrollTo("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithTag("recipe-search").performTextInput("pasta")
        compose.hideKeyboard()
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-mushroom-pasta"))
        compose.onNodeWithTag("recipe-card-demo-mushroom-pasta").assertIsDisplayed()
        compose.onNodeWithTag("recipe-card-demo-lemon-chicken").assertDoesNotExist()
        capture("home-search")
        scrollTo("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithTag("recipe-search").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.EditableText,
            androidx.compose.ui.text.AnnotatedString(""),
        ))
        compose.hideKeyboard()
        scrollTo("recipes-screen", hasTestTag("recipe-category-filter"))
        compose.onNodeWithTag("recipe-category-filter").assertTextEquals("All categories")
        compose.onNodeWithTag("clear-recipe-filters").assertDoesNotExist()

        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.onNodeWithTag("recipe-detail-screen").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        listOf("demo-tomato-soup", "demo-lemon-chicken", "demo-mushroom-pasta", "demo-egg-toast").forEach { id ->
            scrollTo("recipes-screen", hasTestTag("recipe-card-$id"))
            compose.onNodeWithTag("recipe-card-$id").assertIsDisplayed()
        }
        capture("home-list")
    }

    /** Explicit opt-in: only recipe/image HTTP is real; AI, camera and voice stay substituted. */
    @Test fun onlineRecipesSearchCategoryDetailsAndCooking() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("onlineRecipes") == "true")
        fun waitForOnlineRecipes() {
            compose.waitUntil(45_000) {
                compose.onAllNodesWithTag("loading-state").fetchSemanticsNodes().isEmpty() &&
                    compose.onAllNodes(hasTestTagPrefix("recipe-card-themealdb-")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodes(hasTestTagPrefix("recipe-card-demo-")).assertCountEquals(0)
        }
        fun openFirstRecipe() {
            val tag = compose.onAllNodes(hasTestTagPrefix("recipe-card-themealdb-")).fetchSemanticsNodes().first()
                .config[androidx.compose.ui.semantics.SemanticsProperties.TestTag]
            scrollTo("recipes-screen", hasTestTag(tag)); compose.openRecipeDetails(tag)
            compose.waitUntil(45_000) { compose.onAllNodesWithTag("loading-state").fetchSemanticsNodes().isEmpty() }
            scrollTo("recipe-detail-screen", hasTestTag("detail-step-1"))
            compose.onNodeWithTag("detail-step-1").assertIsDisplayed()
        }
        waitForOnlineRecipes()
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasTestTagPrefix("recipe-image-") and SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Image loaded"),
                useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        capture("online-home")
        scrollTo("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithTag("recipe-search").performTextInput("Arrabiata")
        compose.hideKeyboard(); waitForOnlineRecipes(); capture("online-search")
        openFirstRecipe(); capture("online-instructions")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        compose.onNodeWithTag("start-cooking").performClick()
        confirmReview()
        scrollTo("cooking-screen", hasTestTag("step-instruction"))
        compose.onNodeWithTag("step-instruction").assertIsDisplayed(); capture("online-cooking")
        repeat(3) { compose.onNodeWithContentDescription("Back").performClick() }
        scrollTo("recipes-screen", hasTestTag("clear-recipe-filters"))
        compose.onNodeWithTag("clear-recipe-filters").performClick(); waitForOnlineRecipes()
        selectCategory("Seafood"); waitForOnlineRecipes()
        capture("online-category")
        openFirstRecipe(); capture("online-lookup")
    }

    @Test fun stepConfirmationStaysAtTheBottomAndBackCancelsIt() {
        openSoupPreparation()
        confirmReview()
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("step-confirmation-footer").assertDoesNotExist()
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 2 of 3")
        compose.onNodeWithTag("previous-step").assertTextEquals("Previous step").performClick()
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        compose.onNodeWithTag("step-confirmation-footer").assertDoesNotExist()
        compose.onNodeWithTag("complete-step").performClick()
        capture("cooking-step-two-footer")
        scrollTo("cooking-screen", hasText("Confirm timer condition"))
        compose.onNodeWithText("Confirm timer condition").performClick()
        compose.onNodeWithText("Start timer").performClick()
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("step-confirmation-footer").assertIsDisplayed()
        compose.onNodeWithText("Continuing will cancel the active timer.").assertExists()
        compose.onNodeWithTag("step-confirmation-dialog").assertDoesNotExist()
        compose.onAllNodes(isDialog()).assertCountEquals(0)
        scrollTo("cooking-screen", hasTestTag("step-instruction"))
        compose.onNodeWithTag("step-instruction").assertIsDisplayed()
        val contentBounds = compose.onNodeWithTag("cooking-screen").fetchSemanticsNode().boundsInRoot
        val footerBounds = compose.onNodeWithTag("step-confirmation-footer").fetchSemanticsNode().boundsInRoot
        val rootBounds = compose.onNodeWithTag("cooking-layout").fetchSemanticsNode().boundsInRoot
        assertTrue(contentBounds.bottom <= footerBounds.top + 1f)
        assertEquals(rootBounds.bottom, footerBounds.bottom, 1f)
        compose.onNodeWithTag("cooking-confirm-preview-toggle").performClick()
            .assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Expanded"))
        compose.onNodeWithTag("cooking-confirm-preview-toggle").performClick()
        capture("cooking-bottom-confirmation")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("step-confirmation-footer").assertDoesNotExist()
        scrollTo("cooking-screen", hasText("Pause timer"))
        compose.onNodeWithText("Pause timer").performClick()
        compose.onNodeWithTag("previous-step").performClick()
        compose.onNodeWithTag("cooking-confirm-action").assertTextEquals("Return to step 1").assertIsDisplayed()
        compose.onNodeWithText("Continuing will cancel the paused timer.").assertExists()
        capture("cooking-bottom-previous")
        compose.onNodeWithTag("cooking-confirm-cancel").performClick()
        compose.onNodeWithTag("timer-status").assertTextEquals("Paused · resume with the remaining time")
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("cooking-confirm-action").performClick()
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 3 of 3")
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("step-confirmation-footer").assertIsDisplayed()
        compose.onNodeWithTag("cooking-confirm-action").assertTextEquals("Finish cooking").assertIsDisplayed()
        capture("cooking-bottom-finish")
        compose.onNodeWithTag("cooking-confirm-action").performClick()
        compose.runOnIdle {
            assertTrue(ViewModelProvider(compose.activity)[CookingViewModel::class.java].state.value.completed)
        }
    }

    @Test fun navigationSearchCookingAndTimerConfirmation() {
        if (InstrumentationRegistry.getArguments().getString("orientation") == "landscape") {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            compose.waitUntil(5_000) { compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE }
        }
        waitForRecipes()
        capture("01-browse")
        compose.onNodeWithTag("nav-recipes").performClick()
        compose.onNodeWithTag("recipe-search").performTextInput("tomato")
        compose.hideKeyboard()
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        capture("02-recipes")
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        capture("03-recipe-detail")
        compose.onNodeWithTag("start-cooking").performClick()
        capture("03a-review")
        confirmReview()
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        capture("04-cooking")
        compose.openCookingSource()
        compose.onNodeWithTag("cooking-source").assertIsDisplayed()
        capture("cooking-source-expanded")
        compose.onNodeWithTag("cooking-source-close").performClick()
        compose.openCookingChat()
        if (!compose.onNodeWithText("Explain step").isDisplayed())
            scrollTo("cooking-chat-list", hasText("Explain step"))
        compose.onNodeWithText("Explain step").performClick()
        compose.closeCookingChat()
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        compose.onNodeWithTag("complete-step").assertIsDisplayed()
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("step-confirmation-footer").assertDoesNotExist()
        compose.onNodeWithTag("previous-step").assertContentDescriptionEquals("Previous step").assertIsDisplayed()
        scrollTo("cooking-screen", hasTestTag("timer-status"))
        compose.onNodeWithTag("timer-status").assertTextEquals("Waiting for your confirmation")
        scrollTo("cooking-screen", hasText("Confirm timer condition"))
        compose.onNodeWithText("Confirm timer condition").performClick()
        capture("05-timer-confirmation")
        compose.onNodeWithText("Start timer").performClick()
        scrollTo("cooking-screen", hasText("Pause timer"))
        compose.onNodeWithText("Pause timer").performClick()
        compose.onNodeWithTag("timer-status").assertTextEquals("Paused · resume with the remaining time")
        capture("cooking-timer-paused")
        scrollTo("cooking-screen", hasText("Resume timer"))
        compose.onNodeWithText("Resume timer").performClick()
        compose.onNodeWithTag("timer-status").assertTextEquals("Counting down")
        capture("cooking-timer-running")
        scrollTo("cooking-screen", hasText("Cancel timer"))
        compose.onNodeWithText("Cancel timer").performClick()
        compose.onNodeWithText("Cancel this timer?").assertIsDisplayed()
        compose.onNodeWithTag("timer-status").assertTextEquals("Counting down")
        compose.onNodeWithTag("cooking-confirm-action").assertTextEquals("Cancel timer").performClick()
        compose.onNodeWithTag("timer-status").assertTextEquals("Cancelled · restart uses the full duration")
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 2 of 3")

        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("recipe-detail-screen").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        scrollTo("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithContentDescription("Clear search").performClick()
        scrollTo("recipes-screen", hasTestTag("browse-resume-open"))
        compose.onNodeWithTag("browse-resume-open").assertTextContains("Garden tomato soup")
        scrollTo("recipes-screen", hasTestTag("browse-recommend-another"))
        compose.onNodeWithTag("browse-recommend-another").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("browse-recommendation-sheet-open").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("browse-recommendation-sheet-close").performClick()
        scrollTo("recipes-screen", hasTestTag("startup-recommendation-open"))
        val coverFavorite = hasAnyAncestor(hasTestTag("startup-recommendation")) and hasTestTagPrefix("favorite-")
        compose.onNode(coverFavorite).assertHasClickAction()
        compose.onNodeWithTag("startup-recommendation-close").assertHasClickAction()
        capture("browse-resume")
        compose.onNodeWithTag("startup-recommendation-open").performClick()
        compose.onNodeWithTag("recipe-detail-screen").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        scrollTo("recipes-screen", hasTestTag("startup-recommendation-close"))
        compose.onNodeWithTag("startup-recommendation-close").performClick()
        compose.onNodeWithTag("startup-recommendation").assertDoesNotExist()
        scrollTo("recipes-screen", hasTestTag("browse-resume-open"))
        compose.onNodeWithTag("browse-resume-open").performClick()
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 2 of 3")
    }

    @Test fun preferencesAllGroupsSaveAndClearBeforeReturningToBrowse() {
        waitForRecipes()
        val baseline = compose.runOnIdle {
            ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value.recipes
        }
        compose.onNodeWithTag("nav-preferences").performClick()
        compose.onNodeWithText("Cooking time").assertIsDisplayed()
        compose.onNodeWithTag("preferences-save").assertDoesNotExist()
        capture("preferences-compact")
        compose.onNodeWithText("10–30 min").performClick()
        compose.onNodeWithText("Cooking time").assertIsDisplayed()
        compose.onNodeWithTag("preferences-save").assertIsDisplayed().assertIsEnabled()
        capture("preferences-save-bar")
        for (label in listOf("Sweet", "Spicy", "Vegetarian", "Halal-friendly",
            "High protein", "Low calorie", "Indian", "Mediterranean")) {
            scrollTo("preferences-screen", hasText(label))
            compose.onNodeWithText(label).performClick()
        }
        compose.onNodeWithText("You have unsaved changes.").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(UserPreferences(), ViewModelProvider(compose.activity)[PreferencesViewModel::class.java].state.value.saved)
        }
        compose.onNodeWithTag("preferences-save").assertIsDisplayed().performClick()
        val expected = UserPreferences(time = "10–30 min", flavors = setOf("Sweet", "Spicy"),
            diets = setOf("Vegetarian", "Halal-friendly", "High protein", "Low calorie"),
            cuisines = setOf("Indian", "Mediterranean"))
        compose.runOnIdle {
            assertEquals(expected, ViewModelProvider(compose.activity)[PreferencesViewModel::class.java].state.value.saved)
        }
        compose.onNodeWithTag("preferences-save").assertDoesNotExist()
        compose.onNodeWithText("Preferences saved.").assertIsDisplayed()
        capture("preferences-stage1-saved")
        scrollTo("preferences-screen", hasText("Clear selections"))
        compose.onNodeWithText("Clear selections").performClick()
        compose.onNodeWithText("Selections cleared. Tap Save preferences to apply.").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(expected, ViewModelProvider(compose.activity)[PreferencesViewModel::class.java].state.value.saved)
        }
        scrollTo("preferences-screen", hasText("Any time"))
        compose.onNodeWithText("Any time").assertIsSelected()
        for (label in listOf("Sweet", "Spicy", "Vegetarian", "Halal-friendly", "High protein",
            "Low calorie", "Indian", "Mediterranean")) {
            scrollTo("preferences-screen", hasText(label))
            compose.onNodeWithText(label).assertIsOff()
        }
        compose.onNodeWithTag("preferences-save").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(UserPreferences(), ViewModelProvider(compose.activity)[PreferencesViewModel::class.java].state.value.saved)
            assertEquals(baseline, ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value.recipes)
        }
        compose.onNodeWithContentDescription("Back").performClick()
        waitForRecipes()
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.onNodeWithTag("recipe-card-demo-tomato-soup").assertIsDisplayed()
    }

    @Test fun preferenceDraftAndSavedValuesSurviveExitPromptAndActivityRecreation() {
        waitForRecipes()
        compose.onNodeWithTag("nav-preferences").performClick()
        scrollTo("preferences-screen", hasText("Spicy"))
        compose.onNodeWithText("Spicy").performClick()
        compose.onNodeWithTag("preferences-save").assertIsDisplayed().performClick()
        scrollTo("preferences-screen", hasText("Sour"))
        compose.onNodeWithText("Sour").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("preferences-exit-dialog").assertIsDisplayed()
        compose.onNodeWithTag("preferences-keep-editing").performClick()
        compose.activityRule.scenario.recreate()
        scrollTo("preferences-screen", hasText("Sour"))
        compose.onNodeWithText("Sour").assertIsOn()
        compose.onNodeWithText("Spicy").assertIsOn()
        compose.onNodeWithTag("preferences-save").assertIsDisplayed()
        compose.onNodeWithText("You have unsaved changes.").assertIsDisplayed()
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[PreferencesViewModel::class.java].state.value
            assertEquals(setOf("Spicy"), state.saved.flavors)
            assertEquals(setOf("Spicy", "Sour"), state.draft.flavors)
        }
    }

    @Test fun savedCuisinesFilterBrowseAndOpenExistingCookingFlow() {
        waitForRecipes()
        compose.onNodeWithTag("nav-preferences").performClick()
        scrollTo("preferences-screen", hasText("10–30 min"))
        compose.onNodeWithText("10–30 min").performClick()
        val showAll = compose.activity.getString(R.string.preferences_show_all_cuisines, PreferenceOptions.cuisines.size)
        scrollTo("preferences-screen", hasText(showAll))
        compose.onNodeWithText(showAll).performClick()
        compose.onNodeWithTag("preferences-save").assertIsDisplayed()
        for (label in listOf("Italian", "British")) {
            scrollTo("preferences-screen", hasText(label))
            compose.onNodeWithText(label).performClick()
        }
        compose.onNodeWithTag("preferences-save").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        waitForRecipes()
        scrollTo("recipes-screen", hasTestTag("applied-cuisines"))
        compose.onNodeWithTag("applied-cuisines").assertTextEquals("Applied cuisines: British, Italian")
        scrollTo("recipes-screen", hasTestTag("checked-preferences"))
        compose.onNodeWithTag("checked-preferences").assertTextContains("Time: 10–30 min", substring = true)
        capture("preferences-stage2-cuisine-results")
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value
            assertEquals(setOf("demo-tomato-soup", "demo-mushroom-pasta", "demo-egg-toast"), state.visibleRecipes.map { it.id }.toSet())
        }
        selectCategory("Vegetarian")
        scrollTo("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithTag("recipe-search").performTextInput("Garden")
        compose.hideKeyboard(); waitForRecipes()
        compose.runOnIdle {
            assertEquals(listOf("demo-tomato-soup"), ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value.visibleRecipes.map { it.id })
        }
        scrollTo("recipes-screen", hasTestTag("clear-recipe-filters"))
        compose.onNodeWithText("Clear search").performClick()
        waitForRecipes()
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value
            assertEquals(3, state.visibleRecipes.size)
            assertEquals(setOf("Italian", "British"), state.savedPreferences.cuisines)
        }
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.onNodeWithText("Garden tomato soup").assertExists()
        compose.onNodeWithTag("start-cooking").performClick()
        confirmReview()
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        capture("preferences-stage2-cooking")
    }

    @Test fun unsupportedCuisinesAndClearingRestoreBasicBrowse() {
        waitForRecipes()
        compose.onNodeWithTag("nav-preferences").performClick()
        scrollTo("preferences-screen", hasText("Indian"))
        compose.onNodeWithText("Indian").performClick()
        compose.onNodeWithTag("preferences-save").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        waitForRecipes()
        scrollTo("recipes-screen", hasText("No supported cuisines"))
        compose.onNodeWithText("No supported cuisines").assertIsDisplayed()
        capture("preferences-stage2-unsupported")
        scrollTo("recipes-screen", hasTestTag("edit-recipe-preferences"))
        compose.onNodeWithTag("edit-recipe-preferences").performClick()
        scrollTo("preferences-screen", hasText("Italian"))
        compose.onNodeWithText("Italian").performClick()
        compose.onNodeWithTag("preferences-save").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        waitForRecipes()
        scrollTo("recipes-screen", hasText("Not supported: Indian. Cuisine coverage is incomplete."))
        compose.onNodeWithText("Not supported: Indian. Cuisine coverage is incomplete.").assertIsDisplayed()
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value
            assertEquals(2, state.visibleRecipes.size)
            assertTrue(state.visibleRecipes.all { it.cuisine == "Italian" })
        }
        capture("preferences-stage2-partial")
        scrollTo("recipes-screen", hasTestTag("edit-recipe-preferences"))
        compose.onNodeWithTag("edit-recipe-preferences").performClick()
        scrollTo("preferences-screen", hasText("Clear selections"))
        compose.onNodeWithText("Clear selections").performClick()
        compose.onNodeWithTag("preferences-save").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        waitForRecipes()
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[RecipeViewModel::class.java].state.value
            assertEquals(4, state.visibleRecipes.size)
            assertFalse(state.hasCuisineSelection)
        }
    }

    @Test fun ingredientSearchRevealsResultsAndDistinguishesMissingIngredients() {
        waitForRecipes()
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.toggleIngredientSuggestion("tomato")
        scrollTo("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        compose.onNodeWithTag("ingredient-results-summary").assertIsDisplayed()
        compose.onNodeWithTag("ingredient-passed-results").assertTextEquals("Matching recipes (1)").assertIsDisplayed()
        capture("ingredient-results-matched")

        scrollTo("ingredients-screen", hasTestTag("missing-ingredients-demo-tomato-soup"))
        compose.onNodeWithTag("missing-ingredients-demo-tomato-soup").assertTextEquals("3 missing").performClick()
        scrollTo("ingredients-screen", hasTestTag("missing-list-demo-tomato-soup"))
        compose.onNodeWithTag("missing-list-demo-tomato-soup").assertTextContains("onion")
        capture("ingredient-results-missing")
        for (ingredient in listOf("onion", "garlic")) compose.toggleIngredientSuggestion(ingredient)
        compose.runOnIdle {
            ViewModelProvider(compose.activity)[com.group26.aicooking.ui.whatcanicook.IngredientsViewModel::class.java]
                .onEvent(com.group26.aicooking.ui.whatcanicook.IngredientsEvent.AddSuggestion("vegetable stock"))
        }
        scrollTo("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        compose.onNodeWithTag("ingredient-results-summary").assertIsDisplayed()
        scrollTo("ingredients-screen", hasTestTag("missing-ingredients-demo-tomato-soup"))
        compose.onNodeWithTag("missing-ingredients-demo-tomato-soup").assertTextEquals("All ingredients available").performClick()
        compose.onNodeWithTag("missing-list-demo-tomato-soup").assertDoesNotExist()
        capture("ingredient-results-complete")

        for (ingredient in listOf("tomato", "onion", "garlic", "vegetable stock")) {
            scrollTo("ingredients-screen", hasTestTag("ingredient-$ingredient"))
            compose.onNodeWithTag("ingredient-$ingredient").performClick()
        }
        compose.toggleIngredientSuggestion("zucchini")
        scrollTo("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        compose.onNodeWithTag("ingredient-results-summary").assertIsDisplayed()
        compose.onNodeWithTag("ingredient-passed-results").assertTextEquals("Matching recipes (0)").assertIsDisplayed()
        compose.onNodeWithText("No matching recipes").assertIsDisplayed()
        capture("ingredient-results-empty")
    }

    @Test fun savingPreferencesInvalidatesIngredientResultsWithoutLosingIngredients() {
        waitForRecipes()
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.toggleIngredientSuggestion("tomato")
        scrollTo("ingredients-screen", hasText("Find recipes"))
        compose.onNodeWithText("Find recipes").performClick()
        scrollTo("ingredients-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.onNodeWithTag("recipe-card-demo-tomato-soup").assertIsDisplayed()
        compose.onNodeWithTag("nav-preferences").performClick()
        scrollTo("preferences-screen", hasText("Italian"))
        compose.onNodeWithText("Italian").performClick()
        compose.onNodeWithTag("preferences-save").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("ingredient-input").assertDoesNotExist()
        compose.runOnIdle {
            val state = ViewModelProvider(compose.activity)[com.group26.aicooking.ui.whatcanicook.IngredientsViewModel::class.java].state.value
            assertEquals(listOf("tomato"), state.ingredients)
            assertNull(state.results)
        }
        scrollTo("ingredients-screen", hasText("Preferences changed. Your ingredients are kept. Tap Find recipes to apply."))
        compose.onNodeWithText("Preferences changed. Your ingredients are kept. Tap Find recipes to apply.").assertIsDisplayed()
        scrollTo("ingredients-screen", hasText("Find recipes"))
        compose.onNodeWithText("Find recipes").performClick()
        scrollTo("ingredients-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.onNodeWithTag("recipe-card-demo-tomato-soup").assertIsDisplayed()
    }

    @Test fun preferencesIngredientsAndErrorRecovery() {
        waitForRecipes()
        compose.onNodeWithTag("nav-preferences").performClick()
        capture("06-preferences")
        scrollTo("preferences-screen", hasText("Any time"))
        compose.onNodeWithText("Any time").assertIsSelected()
        scrollTo("preferences-screen", hasText("10–30 min"))
        compose.onNodeWithText("10–30 min").performClick().assertIsSelected()
        scrollTo("preferences-screen", hasText("Any time"))
        compose.onNodeWithText("Any time").assertIsNotSelected()
        capture("06a-preferences-time-selected")
        scrollTo("preferences-screen", hasText("Spicy"))
        compose.onNodeWithText("Spicy").performClick().assertIsOn()
        scrollTo("preferences-screen", hasText("Sweet"))
        compose.onNodeWithText("Sweet").performClick().assertIsOn()
        scrollTo("preferences-screen", hasText("Spicy"))
        compose.onNodeWithText("Spicy").assertIsOn()
        capture("06b-preferences-flavors-selected")
        compose.onNodeWithText("Spicy").performClick().assertIsOff()
        compose.onNodeWithTag("preferences-save").assertIsDisplayed()
        capture("06c-preferences-actions")
        compose.onNodeWithTag("preferences-save").performClick()
        compose.onNodeWithText("Preferences saved.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.onNodeWithText("Find recipes").assertIsNotEnabled()
        capture("ingredients-empty")
        compose.toggleIngredientSuggestion("tomato")
        compose.toggleIngredientSuggestion("garlic")
        scrollTo("ingredients-screen", hasTestTag("ingredient-tomato"))
        compose.onNodeWithTag("ingredient-tomato").performClick()
        compose.onNodeWithTag("ingredient-tomato").assertDoesNotExist()
        compose.toggleIngredientSuggestion("garlic")
        compose.onNodeWithTag("ingredient-garlic").assertDoesNotExist()
        compose.onNodeWithTag("ingredient-input").assertDoesNotExist()
        compose.onNodeWithTag("add-ingredient").assertDoesNotExist()
        compose.toggleIngredientSuggestion("tomato")
        scrollTo("ingredients-screen", hasTestTag("ingredient-tomato"))
        compose.onNodeWithTag("ingredient-tomato").assertExists()
        capture("07-ingredients")
        scrollTo("ingredients-screen", hasText("Find recipes"))
        compose.onNodeWithText("Find recipes").performClick()
        compose.onNodeWithTag("ingredient-results-summary").assertIsDisplayed()
        compose.onNodeWithText("Matches: 0 · To confirm: 1").assertIsDisplayed()
        compose.onNodeWithTag("ingredient-unverified-results").assertTextEquals("To confirm (1)").assertIsDisplayed()
        compose.onNodeWithText("No matching recipes").assertDoesNotExist()
        capture("08-suggestions")
        scrollTo("ingredients-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.onNodeWithText("Garden tomato soup").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("ingredients-screen").fetchSemanticsNodes().isNotEmpty() }
        compose.hideKeyboard()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("recipes-screen").fetchSemanticsNodes().isNotEmpty() }
        scrollTo("recipes-screen", hasTestTag("recipe-search"))
        val search = compose.onNodeWithTag("recipe-search")
        search.performClick().performTextReplacement("zzzz-no-recipe")
        search.assertTextContains("zzzz-no-recipe")
        compose.hideKeyboard()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("empty-state").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("No recipes found").assertIsDisplayed()
        capture("09-empty-state")
        openScenario("browse-failure")
        scrollTo("recipes-screen", hasText("Try again"))
        capture("10-error-state")
        compose.onNodeWithText("Try again").performClick()
        waitForRecipes()
        compose.onAllNodesWithTag("error-state").assertCountEquals(0)
    }

    @Test fun rotationPreservesInputAndLayout() {
        waitForRecipes()
        compose.onNodeWithTag("nav-recipes").performClick()
        compose.onNodeWithTag("recipe-search").performTextInput("pasta")
        capture("11-keyboard")
        compose.hideKeyboard()
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        compose.waitUntil(10_000) {
            compose.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        }
        scrollTo("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithTag("recipe-search").assertTextContains("pasta")
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-mushroom-pasta"))
        compose.onNodeWithTag("recipe-card-demo-mushroom-pasta").assertIsDisplayed()
        capture("12-landscape")
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    @Test fun cookingInputAndSendRemainReachableWithKeyboard() {
        waitForRecipes()
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        compose.onNodeWithTag("start-cooking").performClick()
        confirmReview()
        compose.openCookingChat()
        compose.onNodeWithTag("cooking-question").performClick().performTextInput("What does this mean?")
        compose.onNodeWithTag("cooking-question").assertIsDisplayed()
        compose.onNodeWithTag("cooking-ai-close").assertIsDisplayed()
        capture("13-cooking-keyboard")
        compose.onNodeWithContentDescription("Send").assertIsDisplayed().performClick()
        scrollTo("cooking-chat-list", hasText("What does this mean?"))
        compose.onNodeWithText("What does this mean?").assertIsDisplayed()
        compose.closeCookingChat()
        compose.onNodeWithTag("complete-step").assertIsDisplayed()
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
    }

    @Test fun detailsGoDirectlyToPreparationAndKeepChecksOnReturn() {
        openSoupPreparation()
        compose.onNodeWithTag("review-screen").assertDoesNotExist()
        compose.onNodeWithTag("confirm-review").assertDoesNotExist()
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        val snapshot = checkNotNull(review.state.value.pending)
        val instructions = snapshot.recipe.steps.map { it.instruction }
        assertEquals(snapshot.originalRecipe?.steps?.map { it.instruction }, instructions)
        assertTrue(review.attempts.value.isEmpty())
        val checklist = compose.onNodeWithTag("preparation-screen")
        val scrollRange = checklist.fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)
        if ((scrollRange?.maxValue?.invoke() ?: 0f) > 0f) {
            checklist.performScrollToIndex(5)
            val lastIngredient = compose.onNodeWithTag("preparation-check-ingredient:3")
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val contentBottom = checklist.fetchSemanticsNode().boundsInRoot.bottom
            val assistantStart = compose.onNodeWithTag("preparation-ai-open").fetchSemanticsNode().boundsInRoot.left
            assertTrue(contentBottom - lastIngredient.bottom <= with(compose.density) { 12.dp.toPx() })
            assertTrue(lastIngredient.right <= assistantStart)
            capture("preparation-list-end")
        }
        scrollTo("preparation-screen", hasTestTag("preparation-check-ingredient:0"))
        compose.onNodeWithTag("preparation-check-ingredient:0").assertIsOff().performClick()
        capture("direct-preparation")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("recipe-detail-screen").assertExists()
        compose.onNodeWithTag("start-cooking").assertTextContains("Continue to preparation").performClick()
        assertEquals(snapshot.previewId, review.state.value.pending?.previewId)
        scrollTo("preparation-screen", hasTestTag("preparation-check-ingredient:0"))
        compose.onNodeWithTag("preparation-check-ingredient:0").assertIsOn()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("preparation-screen").assertExists()
        confirmReview()
        val cooking = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
        assertEquals(instructions, cooking.state.value.recipe?.steps?.map { it.instruction })
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("cooking-screen").assertExists()
        compose.onNodeWithTag("preparation-screen").assertDoesNotExist()
        assertEquals(snapshot.previewId, cooking.state.value.previewId)
    }

    private fun openSoupPreparation() {
        waitForRecipes()
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        compose.onNodeWithTag("start-cooking").performClick()
    }

    private fun visualScroll(matcher: SemanticsMatcher) {
        val pane = if (compose.onAllNodesWithTag("visual-screen").fetchSemanticsNodes().isEmpty()) "cooking-screen" else "visual-screen"
        scrollTo(pane, matcher)
    }

    private fun cameraScroll(matcher: SemanticsMatcher) {
        visualScroll(hasTestTag("camera-toggle"))
        val toggle = compose.onNodeWithTag("camera-toggle")
        if (toggle.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription] == "Collapsed") toggle.performClick()
        visualScroll(matcher)
    }

    private fun openAndCheckVisual() {
        visualScroll(hasTestTag("visual-open"))
        compose.onNodeWithTag("visual-open").performClick()
        compose.onNodeWithText("Open sample").performClick()
        visualScroll(hasTestTag("visual-check"))
        compose.onNodeWithTag("visual-check").performClick()
    }

    private fun openAndCaptureCamera() {
        cameraScroll(hasTestTag("camera-open")); compose.onNodeWithTag("camera-open").performClick()
        cameraScroll(hasTestTag("camera-capture")); compose.onNodeWithTag("camera-capture").performClick()
        cameraScroll(hasTestTag("camera-frame")); compose.onNodeWithTag("camera-frame").assertExists()
    }

    @Test fun mainCameraAndVoiceUseOnlyExplicitDeviceSubstitutes() {
        assertFalse(AppDependencyProvider.current().realDevices)
        AppDependencyProvider.current().modelSettings.configure(DEFAULT_MODEL_BASE_URL, DEFAULT_MODEL_NAME,
            "st-fixed-test-value", System.currentTimeMillis() / 1000 + 1200)
        openSoupPreparation(); confirmReview(); openAndCaptureCamera()
        cameraScroll(hasTestTag("camera-status")); compose.onNodeWithTag("camera-status").assertTextContains("Fixed frame", substring = true)
        cameraScroll(hasTestTag("camera-pause")); compose.onNodeWithTag("camera-pause").performClick()
        compose.onAllNodesWithTag("camera-frame").assertCountEquals(0)
        cameraScroll(hasTestTag("camera-open")); compose.onNodeWithTag("camera-open").performClick()
        cameraScroll(hasTestTag("camera-close")); compose.onNodeWithTag("camera-close").performClick()
        compose.openCookingChat()
        compose.onNodeWithTag("voice-listen").performClick()
        scrollTo("cooking-chat-list", hasText("tomato and garlic")); compose.onNodeWithText("tomato and garlic").assertIsDisplayed()
        compose.onNodeWithTag("cooking-question").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        compose.closeCookingChat()
        compose.onNodeWithTag("voice-stop").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick(); confirmReview()
        cameraScroll(hasTestTag("camera-status")); compose.onNodeWithTag("camera-status").assertTextContains("Camera closed", substring = true)
        compose.onAllNodesWithTag("observation-identity").assertCountEquals(0)
        AppDependencyProvider.current().modelSettings.clear()
    }

    @Test fun cookingCameraDisclosureClosesCaptureAndRetainsStepAndQuestion() {
        openSoupPreparation(); confirmReview()
        compose.onNodeWithTag("cooking-progress").assertDoesNotExist()
        compose.onNodeWithTag("voice-listen").assertDoesNotExist()
        compose.onNodeWithTag("voice-stop").assertDoesNotExist()
        compose.onNodeWithTag("voice-summary").assertDoesNotExist()
        val nextBounds = compose.onNodeWithTag("complete-step").assertIsDisplayed().getUnclippedBoundsInRoot()
        val aiBounds = compose.onNodeWithTag("cooking-ai-open").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Next step stays left of AI", nextBounds.right <= aiBounds.left)
        assertTrue("Next step is the main action", nextBounds.right - nextBounds.left > (aiBounds.right - aiBounds.left) * 2)
        assertEquals("Next step and AI share a row", (nextBounds.top.value + nextBounds.bottom.value) / 2,
            (aiBounds.top.value + aiBounds.bottom.value) / 2, .5f)
        capture("cooking-step-ai-footer")
        visualScroll(hasTestTag("camera-toggle"))
        compose.onNodeWithTag("camera-toggle").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Collapsed"))
        compose.onNodeWithTag("camera-open").assertDoesNotExist()
        compose.openCookingChat()
        compose.onNodeWithTag("voice-listen").assertIsDisplayed()
        compose.onNodeWithTag("voice-stop").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithTag("cooking-question").performTextInput("Keep my question while checking the camera.")
        compose.closeCookingChat()
        compose.onNodeWithTag("complete-step").assertIsDisplayed()
        openAndCaptureCamera()
        cameraScroll(hasTestTag("camera-toggle"))
        compose.onNodeWithText("Optional preview only. Captures stay in this session and are not sent to AI.").assertDoesNotExist()
        capture("cooking-camera-tools")
        visualScroll(hasTestTag("camera-toggle")); compose.onNodeWithTag("camera-toggle").performClick()
        compose.onNodeWithTag("camera-frame").assertDoesNotExist()
        compose.onNodeWithTag("camera-open").assertDoesNotExist()
        cameraScroll(hasTestTag("camera-status"))
        compose.onNodeWithTag("camera-status").assertTextContains("Camera closed", substring = true)
        compose.onNodeWithTag("camera-frame").assertDoesNotExist()
        cameraScroll(hasTestTag("camera-capture")); compose.onNodeWithTag("camera-capture").assertIsNotEnabled()
        compose.openCookingChat()
        compose.onNodeWithTag("cooking-question").assertTextContains("Keep my question while checking the camera.")
        capture("cooking-compact-assistant")
        compose.closeCookingChat()
        compose.onNodeWithTag("complete-step").assertIsDisplayed()
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        capture("cooking-focused-step")
        compose.onNodeWithTag("complete-step").performClick()
        compose.openCookingChat()
        compose.onNodeWithTag("cooking-question").performClick().performTextInput("How do I check this step?")
        compose.onNodeWithContentDescription("Send").assertIsDisplayed()
        capture("cooking-next-step-keyboard")
        compose.closeCookingChat()
        compose.onNodeWithTag("previous-step").assertIsDisplayed()
        compose.onNodeWithTag("complete-step").assertIsDisplayed()
        capture("cooking-step-two-ai-footer")
    }

    @Test fun extractedCandidatesAreEditableAndJoinTheExistingMatchFlow() {
        waitForRecipes(); compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.onAllNodesWithTag("ingredient-description").assertCountEquals(0)
        compose.onAllNodesWithTag("voice-stop").assertCountEquals(0)
        scrollTo("ingredients-screen", hasTestTag("ingredient-assistant-toggle"))
        compose.onNodeWithTag("ingredient-assistant-toggle").performClick()
        scrollTo("ingredients-screen", hasTestTag("voice-listen"))
        compose.onAllNodesWithTag("voice-stop").assertCountEquals(0)
        compose.onNodeWithTag("voice-status").assertIsDisplayed()
        compose.onNodeWithTag("voice-listen").performClick()
        scrollTo("ingredients-screen", hasTestTag("ingredient-description"))
        compose.onNodeWithTag("ingredient-description").assertTextContains("tomato and garlic")
        compose.onAllNodesWithTag("ingredient-candidate-0").assertCountEquals(0)
        compose.onNodeWithTag("ingredient-description").performTextReplacement("tomato and garlic")
        compose.hideKeyboard(); scrollTo("ingredients-screen", hasTestTag("extract-ingredients")); compose.onNodeWithTag("extract-ingredients").performClick()
        scrollTo("ingredients-screen", hasTestTag("ingredient-candidate-0")); compose.onNodeWithTag("ingredient-candidate-0").performTextReplacement(" tomato ")
        compose.hideKeyboard(); scrollTo("ingredients-screen", hasTestTag("confirm-candidates"))
        capture("ingredients-review")
        compose.onNodeWithTag("confirm-candidates").performClick()
        scrollTo("ingredients-screen", hasTestTag("ingredient-assistant-toggle"))
        compose.onNodeWithTag("ingredient-assistant-toggle").performClick()
        scrollTo("ingredients-screen", hasTestTag("ingredient-picker-button"))
        capture("ingredients-selected")
        scrollTo("ingredients-screen", hasText("Find recipes"))
        compose.onNodeWithText("Find recipes").performClick()
        scrollTo("ingredients-screen", hasTestTag("recipe-card-demo-tomato-soup")); compose.onNodeWithTag("recipe-card-demo-tomato-soup").assertIsDisplayed()
    }

    @Test fun settingsSaveValidateAndClearWithoutShowingDeveloperForms() {
        AppDependencyProvider.current().modelSettings.clear()
        waitForRecipes()
        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithText("Not set up").assertIsDisplayed()
        compose.onAllNodesWithTag("source-json").assertCountEquals(0)
        compose.onAllNodesWithText("Prototype states").assertCountEquals(0)
        compose.onAllNodesWithText("Week 06 prototype · Sample data").assertCountEquals(0)
        scrollTo("settings-screen", hasText("Save settings"))
        compose.onNodeWithText("Save settings").assertIsNotEnabled()
        capture("settings-clean")
        scrollTo("settings-screen", hasTestTag("ai-api-base-url"))
        compose.onNodeWithTag("ai-api-base-url").performTextReplacement("http://example.invalid")
        compose.onNodeWithTag("ai-temporary-key").performScrollTo().performTextReplacement("st-example-test-key")
        compose.onNodeWithTag("ai-key-expiry").performScrollTo().performTextReplacement((System.currentTimeMillis() / 1000 + 1200).toString())
        compose.hideKeyboard(); scrollTo("settings-screen", hasText("Save settings"))
        compose.onNodeWithText("Save settings").performClick()
        scrollTo("settings-screen", hasText("Check the official Beijing Base URL, model, temporary key and future expiry (up to 30 minutes)."))
        compose.onNodeWithText("Check the official Beijing Base URL, model, temporary key and future expiry (up to 30 minutes).").assertIsDisplayed()
        assertFalse(AppDependencyProvider.current().modelSettings.state.value.configured)
        scrollTo("settings-screen", hasTestTag("ai-api-base-url"))
        compose.onNodeWithTag("ai-api-base-url").performTextReplacement(DEFAULT_MODEL_BASE_URL)
        compose.hideKeyboard(); scrollTo("settings-screen", hasText("Save settings"))
        compose.onNodeWithText("Save settings").performClick()
        scrollTo("settings-screen", hasText("Ready to try"))
        compose.onNodeWithText("Ready to try").assertIsDisplayed()
        capture("settings-configured")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("ai-api-base-url").assertTextContains(DEFAULT_MODEL_BASE_URL)
        scrollTo("settings-screen", hasText("Save settings"))
        compose.onNodeWithText("Save settings").performClick()
        assertEquals("st-example-test-key", AppDependencyProvider.current().modelSettings.state.value.apiKey)
        scrollTo("settings-screen", hasText("Clear settings"))
        compose.onNodeWithText("Clear settings").performClick()
        assertTrue(AppDependencyProvider.current().modelSettings.state.value.apiKey.isEmpty())
        scrollTo("settings-screen", hasText("Not set up"))
        compose.onNodeWithText("Not set up").assertIsDisplayed()
    }

    private fun openDeveloperTools() {
        compose.onNodeWithTag("settings-more").performClick()
        compose.onNodeWithText("Developer tools").performClick()
    }

    @Test fun missingStructuredStepsStayOnDetailsAndOfferEditing() {
        waitForRecipes()
        val parsed = RecipeSourceInput.fromRecipe(Recipe("missing-steps", "Missing steps recipe",
            rawInstructions = "Read the original recipe before cooking."))
        val source = parsed.copy(recipe = parsed.recipe.copy(steps = emptyList()))
        val recipes = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
        compose.runOnIdle { recipes.registerSource(source) }
        scrollTo("recipes-screen", hasTestTag("recipe-card-missing-steps"))
        compose.openRecipeDetails("recipe-card-missing-steps")
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("recipe-detail-screen").assertExists()
        compose.onNodeWithTag("preparation-screen").assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.detail_steps_need_changes)).assertIsDisplayed()
        compose.onNode(hasText(compose.activity.getString(R.string.review_edit_steps)) and
            !hasAnyAncestor(hasTestTag("recipe-detail-screen"))).assertIsDisplayed().performClick()
        compose.onNodeWithTag("review-screen").assertIsDisplayed()
        scrollTo("review-screen", hasTestTag("add-step"))
        compose.onNodeWithTag("add-step").assertIsEnabled()
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        assertNull(review.state.value.pending)
        assertTrue(review.attempts.value.isEmpty())
    }

    @Test fun recipeDetailOpensTheChosenStepAndCarriesEditsIntoCooking() {
        waitForRecipes()
        val original = "Chop the onion.\n\nFry the onion until soft.\n\nServe the onion warm."
        val input = RecipeSourceInput.fromRecipe(Recipe("edit-catalog-steps", "Onion recipe for editing",
            rawInstructions = original))
        val recipes = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        compose.runOnIdle { recipes.registerSource(input) }
        scrollTo("recipes-screen", hasTestTag("recipe-card-edit-catalog-steps"))
        compose.openRecipeDetails("recipe-card-edit-catalog-steps")
        scrollTo("recipe-detail-screen", hasTestTag("detail-edit-step-2"))
        val editButton = compose.onNodeWithTag("detail-edit-step-2").assertTextEquals("Edit")
            .assertContentDescriptionEquals("Edit step 2")
        val editBounds = editButton.getUnclippedBoundsInRoot()
        val numberBounds = compose.onNodeWithTag("detail-step-number-2").getUnclippedBoundsInRoot()
        val instructionBounds = compose.onNodeWithTag("detail-step-2").getUnclippedBoundsInRoot()
        assertTrue("Edit is on the right of the number and above the instruction",
            editBounds.left >= numberBounds.right && editBounds.bottom <= instructionBounds.top)
        capture("catalog-step-edit-entry")
        val stepId = input.recipe.steps[1].id
        val instruction = "Fry the onion over low heat."
        val condition = "When the pan is warm."
        editButton.performClick()
        compose.onNodeWithTag("instruction-$stepId").assertIsDisplayed().performTextReplacement(instruction)
        compose.hideKeyboard()
        openStepTimer(stepId)
        scrollTo("review-screen", hasTestTag("timer-preset-$stepId-180"))
        compose.onNodeWithTag("timer-preset-$stepId-180").performClick()
        assertEquals(180, review.state.value.steps[1].timer.duration)
        scrollTo("review-screen", hasTestTag("timer-minutes-$stepId"))
        compose.onNodeWithTag("timer-minutes-$stepId").performTextReplacement("1")
        compose.hideKeyboard()
        scrollTo("review-screen", hasTestTag("reminder-$stepId"))
        compose.onNodeWithTag("reminder-$stepId").performTextReplacement("30")
        compose.hideKeyboard()
        compose.onNodeWithTag("confirm-review").performClick()
        assertNotNull(review.state.value.errors[stepId]?.condition)
        compose.onNodeWithTag("preparation-screen").assertDoesNotExist()
        scrollTo("review-screen", hasTestTag("condition-$stepId"))
        compose.onNodeWithTag("condition-$stepId").performClick().performTextReplacement(condition)
        compose.hideKeyboard()
        scrollTo("review-screen", hasTestTag("cues-module-$stepId"))
        compose.onNodeWithTag("cues-module-$stepId").performClick()
        scrollTo("review-screen", hasTestTag("heat-$stepId"))
        compose.onNodeWithTag("heat-$stepId").performTextReplacement("Low heat")
        scrollTo("review-screen", hasTestTag("completion-cue-$stepId"))
        compose.onNodeWithTag("completion-cue-$stepId").performTextReplacement("Onions are translucent")
        compose.hideKeyboard()
        capture("catalog-step-editor")
        scrollTo("review-screen", hasTestTag("source-module-$stepId"))
        compose.onNodeWithTag("source-module-$stepId").performClick()
        scrollTo("review-screen", hasTestTag("restore-step-$stepId"))
        compose.onNodeWithTag("step-source-text-$stepId").assertTextEquals(input.recipe.steps[1].instruction)
        compose.onNodeWithTag("restore-step-$stepId").performClick()
        compose.onNode(hasText("Restore original instruction") and hasClickAction() and
            hasAnyAncestor(isDialog())).performClick()
        scrollTo("review-screen", hasTestTag("instruction-$stepId"))
        val restoredField = compose.onNodeWithTag("instruction-$stepId")
            .assertTextContains(input.recipe.steps[1].instruction).performClick()
        restoredField.performTextReplacement(instruction)
        restoredField.assertTextContains(instruction)
        compose.hideKeyboard()
        assertEquals(instruction, review.state.value.steps[1].instruction)
        compose.onNodeWithContentDescription("Back").performClick()
        scrollTo("recipe-detail-screen", hasTestTag("detail-edit-step-2"))
        compose.onNodeWithTag("detail-edit-step-2").performClick()
        compose.onNodeWithTag("instruction-$stepId").assertTextContains(instruction)
        scrollTo("review-screen", hasTestTag("edit-$stepId"))
        compose.onNodeWithTag("edit-$stepId").performClick()
        scrollTo("review-screen", hasTestTag("reorder-$stepId"))
        val from = compose.onNodeWithTag("reorder-$stepId")
        val fromY = from.fetchSemanticsNode().boundsInRoot.center.y
        val toY = compose.onNodeWithTag("reorder-${input.recipe.steps.last().id}").fetchSemanticsNode().boundsInRoot.center.y
        from.performTouchInput { swipe(center, center + Offset(0f, toY - fromY + 18f), 500) }
        compose.waitUntil(5_000) { review.state.value.steps.last().stepId == stepId }
        val reorderedDraft = review.state.value.steps.last()
        assertEquals(90, reorderedDraft.timer.duration)
        assertEquals(condition, reorderedDraft.condition)
        compose.onNodeWithTag("confirm-review").assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue("Review errors: ${review.state.value.errors}", review.state.value.errors.isEmpty()) }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("preparation-start").fetchSemanticsNodes().isNotEmpty() }
        compose.startFromPreparationIfPresent()
        compose.waitUntil(10_000) { compose.onNodeWithTag("cooking-screen").isDisplayed() }
        val preview = checkNotNull(ViewModelProvider(compose.activity)[CookingViewModel::class.java].state.value.preview)
        val savedStep = preview.recipe.steps.last()
        assertEquals(instruction, savedStep.instruction)
        assertEquals(90, savedStep.timerSeconds)
        assertEquals(condition, savedStep.startCondition)
        assertEquals("Low heat", savedStep.heatSetting)
        assertEquals("Onions are translucent", savedStep.completionCue)
        repeat(2) { compose.onNodeWithTag("complete-step").performClick() }
        scrollTo("cooking-screen", hasText("Done when · Onions are translucent"))
        compose.onNodeWithText("Done when · Onions are translucent").assertIsDisplayed()
        scrollTo("cooking-screen", hasText("Heat · Low heat"))
        compose.onNodeWithText("Heat · Low heat").assertIsDisplayed()
        assertEquals(input.recipe.steps, preview.originalRecipe?.steps)
        assertEquals(original, preview.rawText)
        assertTrue(review.attempts.value.isEmpty())
    }

    private fun hasTestTagPrefix(prefix: String) = SemanticsMatcher("test tag prefix $prefix") { node ->
        node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }

    private fun openScenario(id: String) {
        waitForRecipes()
        compose.onNodeWithTag("nav-settings").performClick()
        openDeveloperTools()
        scrollTo("developer-settings-screen", hasText("Prototype states"))
        compose.onNodeWithText("Prototype states").performClick()
        selectScenario(id)
    }

    private fun selectScenario(id: String) {
        scrollTo("prototype-gallery", hasTestTag("scenario-$id"))
        compose.onNodeWithTag("scenario-$id").performClick()
    }

    private fun returnToGallery() {
        repeat(4) {
            if (compose.onAllNodesWithTag("prototype-gallery").fetchSemanticsNodes().isNotEmpty()) return
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
        }
        compose.onNodeWithTag("prototype-gallery").assertExists()
    }

    @Test fun detailSamplesPreserveOriginalAndRecoverToReview() {
        openScenario("detail-preparing")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        compose.onNodeWithTag("start-cooking").assertIsNotEnabled()
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-1"))
        compose.onNodeWithTag("detail-step-1").assertTextContains("Soften the onion", substring = true)
        capture("sample-preparing-steps")
        scrollTo("recipe-detail-screen", hasText("Show prepared sample"))
        compose.onNodeWithText("Show prepared sample").performClick()
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        compose.onNodeWithTag("start-cooking").assertIsEnabled().performClick()
        compose.onNodeWithTag("review-screen").assertExists()
        returnToGallery()

        selectScenario("detail-preparation-failure")
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-1"))
        compose.onNodeWithTag("detail-step-1").assertTextContains("Soften the onion", substring = true)
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        compose.onNodeWithTag("start-cooking").performClick()
        confirmReview()
        scrollTo("review-screen", hasTestTag("review-notice"))
        compose.onNodeWithTag("review-notice").assertTextEquals("Add at least one valid step before starting.")
        scrollTo("review-screen", hasTestTag("add-step")); compose.onNodeWithTag("add-step").performClick()
        scrollTo("review-screen", hasText("Instruction"))
        compose.onNode(hasText("Instruction") and hasSetTextAction()).performTextInput("Read the original and prepare the ingredients.")
        compose.hideKeyboard(); confirmReview()
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 1")
        capture("sample-preparation-recovered")
        returnToGallery()

        selectScenario("detail-image-failure")
        scrollTo("recipe-detail-screen", hasText("Image unavailable · sample"))
        capture("sample-image-failure")
        scrollTo("recipe-detail-screen", hasText("Restore sample illustration"))
        compose.onNodeWithText("Restore sample illustration").performClick()
        scrollTo("recipe-detail-screen", hasContentDescription("Illustration of Garden tomato soup"))
        compose.onNodeWithContentDescription("Illustration of Garden tomato soup").assertIsDisplayed()
        returnToGallery()

        selectScenario("browse-failure")
        scrollTo("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithTag("recipe-search").assertTextContains("tomato")
        scrollTo("recipes-screen", hasText("Try again")); compose.onNodeWithText("Try again").performClick()
        waitForRecipes()
        scrollTo("recipes-screen", hasTestTag("recipe-search"))
        compose.onNodeWithTag("recipe-search").assertTextContains("tomato")
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.onNodeWithTag("recipe-card-demo-tomato-soup").assertIsDisplayed()
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        compose.onNodeWithTag("start-cooking").assertIsEnabled()
        capture("sample-browse-recovered")
    }

    @Test fun visualSamplesRecoverWithoutChangingCooking() {
        openScenario("visual-insufficient"); openAndCheckVisual()
        visualScroll(hasTestTag("visual-status"))
        compose.onNodeWithTag("visual-status").assertTextEquals("Not enough evidence")
        capture("sample-visual-insufficient")
        visualScroll(hasTestTag("visual-check")); compose.onNodeWithTag("visual-check").performClick()
        visualScroll(hasTestTag("visual-status"))
        compose.onNodeWithTag("visual-status").assertTextEquals("Sample observation")
        returnToGallery()
        for ((id, label) in listOf("visual-sampling" to "Sampling · fixed display", "visual-analyzing" to "Analyzing · fixed display")) {
            selectScenario(id)
            visualScroll(hasTestTag("visual-status")); compose.onNodeWithTag("visual-status").assertTextEquals(label)
            capture("sample-$id")
            visualScroll(hasTestTag("visual-pause")); compose.onNodeWithTag("visual-pause").performClick()
            visualScroll(hasTestTag("visual-resume")); compose.onNodeWithTag("visual-resume").performClick()
            compose.onAllNodesWithTag("observation-identity").assertCountEquals(0)
            visualScroll(hasTestTag("visual-check")); compose.onNodeWithTag("visual-check").performClick()
            visualScroll(hasTestTag("visual-status")); compose.onNodeWithTag("visual-status").assertTextEquals("Sample observation")
            scrollTo("cooking-screen", hasTestTag("step-counter"))
            compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
            returnToGallery()
        }
        selectScenario("visual-denied")
        visualScroll(hasTestTag("visual-status"))
        compose.onNodeWithTag("visual-status").assertTextEquals("Camera permission denied · sample")
        capture("sample-visual-denied")
        visualScroll(hasTestTag("visual-close")); compose.onNodeWithTag("visual-close").performClick()
        compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 2 of 3")
    }

    @Test fun recommendationFallbacksKeepTheSameCandidateSelectable() {
        openScenario("explanation-normal")
        for (id in listOf("normal", "missing", "wrong-id", "old-version", "fact-conflict", "unknown-certain")) {
            if (id != "normal") selectScenario("explanation-$id")
            val explanation = if (id == "normal") hasText("Fixed explanation sample:", substring = true) else hasTestTag("explanation-fallback")
            scrollTo("ingredients-screen", explanation)
            compose.onNode(explanation).assertIsDisplayed()
            capture("sample-explanation-$id")
            scrollTo("ingredients-screen", hasTestTag("recipe-card-demo-tomato-soup"))
            compose.openRecipeDetails("recipe-card-demo-tomato-soup")
            scrollTo("recipe-detail-screen", hasText("Garden tomato soup"))
            compose.onNodeWithText("Garden tomato soup").assertIsDisplayed()
            compose.onNodeWithTag("start-cooking").assertIsDisplayed(); compose.onNodeWithTag("start-cooking").performClick()
            confirmReview()
            compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
            returnToGallery()
        }
    }

    @Test fun editedTimerAndDeletedStepRemainEditable() {
        openScenario("review-estimated")
        editReviewStep("soup-2")
        openStepTimer("soup-2")
        scrollTo("review-screen", hasTestTag("timer-preset-soup-2-180"))
        compose.onNodeWithTag("timer-preset-soup-2-180").performClick()
        compose.hideKeyboard()
        scrollTo("review-screen", hasText("Your timer · 3 min 0 sec"))
        compose.onNodeWithText("Your timer · 3 min 0 sec").assertIsDisplayed()
        compose.onNodeWithText("Source & changes").assertDoesNotExist()
        capture("sample-edited-estimate")
        editReviewStep("soup-2")
        scrollTo("review-screen", hasTestTag("delete-soup-2"))
        compose.onNodeWithTag("delete-soup-2").performClick()
        editReviewStep("soup-3")
        scrollTo("review-screen", hasTestTag("delete-soup-3"))
        compose.onNodeWithTag("delete-soup-3").assertTextContains("Delete step 2")
        scrollTo("review-screen", hasTestTag("add-step")); compose.onNodeWithTag("add-step").performClick()
        scrollTo("review-screen", hasText("User added · no original sentence"))
        compose.onNodeWithText("User added · no original sentence").assertIsDisplayed()
        capture("sample-stable-step-source")
    }

    @Test fun componentStatesExposeRecoveryAndPermissionDistinctions() {
        fun action(label: String) {
            scrollTo("component-states", hasText(label)); compose.onNodeWithText(label).performClick()
        }
        fun choose(label: String) {
            scrollTo("component-states", hasTestTag("sample-state-$label"))
            compose.onNodeWithTag("sample-state-$label").performClick()
            scrollTo("component-states", hasTestTag("component-status"))
            compose.onNodeWithTag("component-status").assertTextEquals("Sample state: $label")
        }
        openScenario("component-basics")
        choose("Disabled"); scrollTo("component-states", hasText("Unavailable action"))
        compose.onNodeWithText("Unavailable action").assertIsNotEnabled()
        for ((state, recovery) in listOf("Loading" to "Show sample result", "Empty" to "Choose an available sample", "Error" to "Try again")) {
            choose(state); capture("component-${state.lowercase()}"); action(recovery)
            scrollTo("component-states", hasText("Sample action")); compose.onNodeWithText("Sample action").assertIsEnabled()
        }
        choose("Long text")
        scrollTo("component-states", hasText("A long explanation", substring = true)); capture("component-long-text")
        returnToGallery(); selectScenario("component-timers")
        choose("Waiting"); action("Preview condition confirmed"); action("Preview pause"); action("Preview resume")
        action("Preview cancel"); action("Preview condition confirmed"); action("Preview expiry")
        scrollTo("component-states", hasTestTag("component-status"))
        compose.onNodeWithTag("component-status").assertTextEquals("Sample state: Expired")
        capture("component-timer-expired")
        choose("Recovery unavailable"); action("Return to waiting sample")
        scrollTo("component-states", hasTestTag("component-status"))
        compose.onNodeWithTag("component-status").assertTextEquals("Sample state: Waiting")
        returnToGallery(); selectScenario("component-voice")
        action("Preview listening"); action("Preview recognition"); action("Show sample transcript")
        scrollTo("component-states", hasTestTag("sample-transcript"))
        compose.onNodeWithTag("sample-transcript").performTextClearance()
        compose.hideKeyboard(); scrollTo("component-states", hasText("Preview confirmed transcript"))
        compose.onNodeWithText("Preview confirmed transcript").assertIsNotEnabled()
        scrollTo("component-states", hasTestTag("sample-transcript"))
        compose.onNodeWithTag("sample-transcript").performTextInput("Please explain this step.")
        compose.hideKeyboard(); action("Preview confirmed transcript"); action("Show sample spoken answer"); action("Preview interrupt")
        capture("component-voice-interrupted")
        action("Return to text input")
        for (state in listOf("Failed", "Permission denied", "Service missing")) {
            choose(state); action("Use text sample")
            scrollTo("component-states", hasTestTag("sample-transcript"))
            compose.onNodeWithTag("sample-transcript").assertTextContains("Please explain this step.")
            choose(state); action("Preview voice recovery")
        }
        returnToGallery(); selectScenario("component-permissions")
        for (state in listOf("Not requested", "Allowed", "Denied", "Revoked", "Not applicable", "Unknown")) {
            choose(state)
            for (permission in listOf("Camera", "Microphone", "Notifications", "Exact alarms")) {
                scrollTo("component-states", hasText("$permission · $state"))
                compose.onNodeWithText("$permission · $state").assertIsDisplayed()
            }
        }
        capture("component-exact-alarms-unknown")
        action("Preview allowed status")
        scrollTo("component-states", hasText("Exact alarms · Allowed"))
        compose.onNodeWithText("Exact alarms · Allowed").assertIsDisplayed()
    }

    @Test fun isolatedVisualSamplesKeepMainCookingAndCameraSeparate() {
        openSoupPreparation(); confirmReview()
        compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
        scrollTo("cooking-screen", hasText("Confirm timer condition")); compose.onNodeWithText("Confirm timer condition").performClick()
        compose.onNodeWithText("Start timer").performClick()
        compose.openCookingChat()
        compose.onNodeWithTag("cooking-question").performTextInput("Keep main input.")
        compose.closeCookingChat(); openAndCaptureCamera()
        repeat(3) { compose.onNodeWithContentDescription("Back").performClick() }
        openScenario("visual-normal"); openAndCheckVisual()
        visualScroll(hasTestTag("visual-close")); compose.onNodeWithTag("visual-close").performClick()
        returnToGallery(); selectScenario("visual-failure"); openAndCheckVisual()
        returnToGallery()
        repeat(2) { compose.onNodeWithContentDescription("Back").performClick() }
        scrollTo("recipes-screen", hasText("Continue cooking")); compose.onNodeWithText("Continue cooking").performClick()
        cameraScroll(hasTestTag("camera-status")); compose.onNodeWithTag("camera-status").assertTextContains("Camera closed", substring = true)
        compose.onAllNodesWithTag("observation-identity").assertCountEquals(0)
        compose.openCookingChat(); compose.onNodeWithTag("cooking-question").assertTextContains("Keep main input.")
        compose.closeCookingChat()
        scrollTo("cooking-screen", hasTestTag("timer-status")); compose.onNodeWithTag("timer-status").assertTextContains("Counting down", substring = true)
        scrollTo("cooking-screen", hasTestTag("step-counter")); compose.onNodeWithTag("step-counter").assertTextEquals("Step 2 of 3")
        capture("main-after-sample-switch")
    }

    @Test fun visualHistoryAndCorrectionSurvivePageReturnAndRotation() {
        openScenario("visual-normal"); openAndCheckVisual()
        visualScroll(hasTestTag("observation-identity"))
        val identity = compose.onNodeWithTag("observation-identity").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text
        compose.onNodeWithContentDescription("Back").performClick()
        confirmReview()
        visualScroll(hasTestTag("visual-status"))
        compose.onNodeWithTag("visual-status").assertTextEquals("Observation paused")
        visualScroll(hasTestTag("observation-identity"))
        compose.onNodeWithTag("observation-identity").assertTextEquals(identity.replace("Sample", "Historical sample"))
        visualScroll(hasTestTag("visual-correct")); compose.onNodeWithTag("visual-correct").performClick()
        compose.onNodeWithTag("correction-note").performScrollTo().performTextInput("The pan is empty.")
        compose.hideKeyboard()
        compose.activityRule.scenario.recreate()
        // The dialog belongs to the lazy observation item; restore that item before querying it.
        visualScroll(hasTestTag("visual-status"))
        compose.onNodeWithTag("correction-note").performScrollTo().assertTextContains("The pan is empty.")
        compose.onNodeWithTag("correction-submit").performClick()
        visualScroll(hasTestTag("visual-feedback"))
        compose.onNodeWithText("Historical observation #1 feedback").assertExists()
        compose.onNodeWithText("The pan is empty.").assertExists()
        capture("16-historical-feedback")
        visualScroll(hasTestTag("visual-correct")); compose.onNodeWithTag("visual-correct").performClick()
        compose.onNodeWithText("Cancel").performClick()
        visualScroll(hasTestTag("visual-feedback")); compose.onNodeWithText("The pan is empty.").assertExists()
        visualScroll(hasTestTag("visual-resume")); compose.onNodeWithTag("visual-resume").performClick()
        visualScroll(hasTestTag("visual-check")); compose.onNodeWithTag("visual-check").performClick()
        compose.onAllNodesWithTag("visual-feedback").assertCountEquals(0)
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
    }

    @Test fun visualFailureRecoversAndStepChangeClearsOldObservation() {
        openScenario("visual-failure"); openAndCheckVisual()
        visualScroll(hasTestTag("visual-status"))
        compose.onNodeWithTag("visual-status").assertTextEquals("Observation failed")
        visualScroll(hasText("The sample observation failed. Your step, question and reminder are unchanged."))
        capture("17-visual-failure")
        visualScroll(hasTestTag("visual-check")); compose.onNodeWithTag("visual-check").performClick()
        visualScroll(hasTestTag("visual-status")); compose.onNodeWithTag("visual-status").assertTextEquals("Sample observation")
        compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
        visualScroll(hasTestTag("visual-status")); compose.onNodeWithTag("visual-status").assertTextEquals("Observation paused")
        compose.onAllNodesWithTag("observation-identity").assertCountEquals(0)
        compose.onNodeWithTag("previous-step").assertIsDisplayed().performClick()
        visualScroll(hasTestTag("visual-status")); compose.onNodeWithTag("visual-status").assertTextEquals("Observation paused")
        compose.onAllNodesWithTag("observation-identity").assertCountEquals(0)
    }

    @Test fun isolatedHandoffFailureKeepsMainCookingSnapshot() {
        openSoupPreparation()
        confirmReview()
        val cooking = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
        val mainSnapshot = cooking.state.value.preview
        repeat(2) { compose.onNodeWithContentDescription("Back").performClick() }
        openScenario("review-handoff-failure")
        confirmReview()
        scrollTo("review-screen", hasTestTag("review-notice"))
        compose.onNodeWithTag("review-notice").assertTextEquals("Simulated handoff failure. Your draft and submission ID are kept; try again.")
        capture("18-handoff-failure")
        confirmReview()
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        assertEquals(mainSnapshot, cooking.state.value.preview)
    }

    @Test fun rangeAndEmptyStepFixturesAreRecoverable() {
        openScenario("review-range")
        editReviewStep("soup-2")
        openStepTimer("soup-2")
        scrollTo("review-screen", hasTestTag("reminder-soup-2"))
        compose.onNodeWithTag("reminder-soup-2").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.EditableText, androidx.compose.ui.text.AnnotatedString("")))
        capture("19-range-only")
        confirmReview()
        compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
        compose.onAllNodesWithTag("timer-status").assertCountEquals(0)
        repeat(2) { compose.onNodeWithContentDescription("Back").performClick() }
        scrollTo("prototype-gallery", hasTestTag("scenario-review-empty")); compose.onNodeWithTag("scenario-review-empty").performClick()
        confirmReview()
        scrollTo("review-screen", hasTestTag("review-notice")); compose.onNodeWithTag("review-notice").assertTextEquals("Add at least one valid step before starting.")
        scrollTo("review-screen", hasTestTag("add-step")); compose.onNodeWithTag("add-step").performClick()
        scrollTo("review-screen", hasText("Instruction", substring = false))
        compose.onNode(hasText("Instruction") and hasSetTextAction()).performTextInput("My new step")
        compose.hideKeyboard(); confirmReview()
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 1")
    }

    @Test fun preparationReplacementWarnsAboutAPausedTimerAndCancelsItOnConfirmation() {
        openSoupPreparation()
        confirmReview()
        val cooking = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 2 of 3")
        scrollTo("cooking-screen", hasText("Confirm timer condition"))
        compose.onNodeWithText("Confirm timer condition").performClick()
        compose.onNodeWithText("Start timer").performClick()
        scrollTo("cooking-screen", hasText("Pause timer"))
        compose.onNodeWithText("Pause timer").performClick()
        val active = cooking.state.value
        assertEquals(com.group26.aicooking.domain.model.TimerStatus.PAUSED, active.timer?.status)

        repeat(2) { compose.onNodeWithContentDescription("Back").performClick() }
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-mushroom-pasta"))
        compose.openRecipeDetails("recipe-card-demo-mushroom-pasta")
        compose.onNodeWithTag("start-cooking").performClick()
        confirmReview()
        compose.onNodeWithTag("cooking-replacement-dialog").assertIsDisplayed()
        compose.onNodeWithText("Reset current cooking progress").assertIsDisplayed()
        compose.onNodeWithTag("cooking-replacement-timer").assertIsDisplayed()
        compose.onNodeWithText("Cancel returns you to this checklist.").assertIsDisplayed()
        val cancel = compose.onNodeWithTag("cooking-replacement-cancel").assertTextEquals("Cancel")
        val replace = compose.onNodeWithTag("cooking-replacement-confirm").assertTextEquals("Replace & start")
        val cancelBounds = cancel.getUnclippedBoundsInRoot()
        val replaceBounds = replace.getUnclippedBoundsInRoot()
        assertTrue(cancelBounds.right <= replaceBounds.left)
        assertEquals((cancelBounds.right - cancelBounds.left).value, (replaceBounds.right - replaceBounds.left).value, .5f)
        capture("preparation-session-replacement")
        cancel.performClick()
        compose.onNodeWithTag("preparation-screen").assertIsDisplayed()
        compose.onNodeWithTag("cooking-replacement-dialog").assertDoesNotExist()
        assertEquals(active.previewId, cooking.state.value.previewId)
        assertEquals(active.stepIndex, cooking.state.value.stepIndex)
        assertEquals(active.timer, cooking.state.value.timer)

        confirmReview()
        replace.performClick()
        compose.onNodeWithTag("cooking-screen").assertIsDisplayed()
        assertEquals("demo-mushroom-pasta", cooking.state.value.recipe?.id)
        assertEquals(0, cooking.state.value.stepIndex)
        assertNull(cooking.state.value.timer)
    }

    @Test fun reviewErrorsReplacementAndCorrectionRemainReachable() {
        openScenario("review-normal")
        editReviewStep("soup-1")
        scrollTo("review-screen", hasTestTag("instruction-soup-1"))
        compose.onNodeWithTag("instruction-soup-1").performTextClearance()
        editReviewStep("soup-1")
        openStepTimer("soup-1")
        scrollTo("review-screen", hasTestTag("reminder-soup-1"))
        compose.onNodeWithTag("reminder-soup-1").performTextReplacement("-1")
        compose.hideKeyboard(); confirmReview()
        compose.onNodeWithTag("instruction-soup-1").assertIsFocused().assertIsDisplayed()
        capture("m3-instruction-error")
        compose.onNodeWithTag("instruction-soup-1").performTextReplacement("First checked instruction.")
        compose.hideKeyboard(); confirmReview()
        compose.onNodeWithTag("reminder-soup-1").assertIsFocused().assertIsDisplayed()
        compose.onNodeWithTag("reminder-soup-1").performClick()
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(500, 5_000)
        compose.onNodeWithText("Use a positive duration, with seconds from 0 to 59.").performScrollTo().assertIsDisplayed()
        capture("m3-reminder-error")
        editReviewStep("soup-1")
        openStepTimer("soup-1")
        scrollTo("review-screen", hasTestTag("reminder-soup-1"))
        compose.onNodeWithTag("reminder-soup-1").performTextReplacement("30")
        compose.hideKeyboard(); confirmReview()
        compose.onNodeWithTag("condition-soup-1").assertIsFocused().assertIsDisplayed()
        capture("m3-condition-error")
        editReviewStep("soup-1")
        scrollTo("review-screen", hasTestTag("reminder-soup-1"))
        compose.onNodeWithTag("reminder-soup-1").performTextClearance()
        compose.hideKeyboard(); confirmReview()
        compose.onAllNodesWithTag("timer-status").assertCountEquals(0)
        compose.onNodeWithContentDescription("Back").performClick()
        editReviewStep("soup-1")
        scrollTo("review-screen", hasTestTag("instruction-soup-1"))
        compose.onNodeWithTag("instruction-soup-1").performTextReplacement("An edit to cancel.")
        compose.hideKeyboard(); confirmReview()
        compose.onNodeWithText("Replace & start", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("cooking-replacement-timer").assertDoesNotExist()
        compose.onNodeWithText("Cancel returns you to this draft.").assertIsDisplayed()
        capture("m3-replacement-confirmation")
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithTag("review-screen").assertIsDisplayed()
        compose.onNodeWithText("Replace & start").assertDoesNotExist()
        editReviewStep("soup-1")
        scrollTo("review-screen", hasTestTag("instruction-soup-1"))
        val revised = compose.onNodeWithTag("instruction-soup-1").performClick()
        revised.performTextReplacement("New instruction after cancelling.")
        revised.assertTextContains("New instruction after cancelling.")
        compose.hideKeyboard(); confirmReview()
        compose.onNodeWithText("Replace & start").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("New instruction after cancelling.").fetchSemanticsNodes().isNotEmpty() }
        scrollTo("cooking-screen", hasTestTag("step-instruction"))
        compose.onNodeWithTag("step-instruction").assertTextEquals("New instruction after cancelling.")
        returnToGallery()
        selectScenario("visual-normal")
        openAndCheckVisual()
        visualScroll(hasTestTag("visual-correct")); compose.onNodeWithTag("visual-correct").performClick()
        compose.onNodeWithTag("correction-note").performScrollTo().performTextInput("The food is still on the chopping board.")
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(500, 5_000)
        compose.onNodeWithTag("correction-note").performScrollTo()
        compose.onNodeWithTag("correction-submit").assertIsDisplayed()
        capture("m3-correction-keyboard")
        compose.onNodeWithTag("correction-submit").performClick()
        compose.hideKeyboard()
        visualScroll(hasText("The food is still on the chopping board."))
        compose.onNodeWithText("The food is still on the chopping board.").assertIsDisplayed()
        capture("m3-correction-feedback")
        visualScroll(hasText("Demo feedback recorded. The current step has not changed. Use the main controls to confirm any step action."))
        compose.onNodeWithText("Demo feedback recorded. The current step has not changed. Use the main controls to confirm any step action.").assertIsDisplayed()
        capture("m3-correction-receipt")
        scrollTo("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
    }

    @Test fun backgroundCloseFinishAndRestartPreserveTheirBoundaries() {
        openSoupPreparation()
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        val instruction = checkNotNull(review.state.value.pending).recipe.steps.first().instruction
        confirmReview()
        val cooking = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
        compose.runOnIdle { assertEquals(instruction, cooking.state.value.recipe!!.steps.first().instruction) }
        openAndCaptureCamera()
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input keyevent KEYCODE_HOME").use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
        }
        compose.waitUntil(5_000) { compose.activity.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.CREATED }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.startActivity(android.content.Intent(context, MainActivity::class.java).addFlags(
            android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        compose.waitUntil(5_000) { compose.activity.lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED }
        cameraScroll(hasTestTag("camera-status"))
        compose.onNodeWithTag("camera-status").assertTextContains("Camera paused", substring = true)
        compose.onAllNodesWithTag("camera-frame").assertCountEquals(0)
        capture("background-camera-paused")
        cameraScroll(hasTestTag("camera-close")); compose.onNodeWithTag("camera-close").performClick()
        cameraScroll(hasTestTag("camera-status")); compose.onNodeWithTag("camera-status").assertTextContains("Camera closed", substring = true)
        compose.onAllNodesWithTag("observation-identity").assertCountEquals(0)
        openAndCaptureCamera()
        repeat(2) {
            compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
        }
        compose.onNodeWithTag("complete-step").performClick()
        compose.onNodeWithTag("cooking-confirm-action").performClick()
        scrollTo("cooking-screen", hasText("Your cooking session is complete."))
        compose.onNodeWithText("Your cooking session is complete.").assertIsDisplayed()
        capture("cooking-completed")
        scrollTo("cooking-screen", hasText("Start again")); compose.onNodeWithText("Start again").performClick()
        scrollTo("cooking-screen", hasTestTag("step-instruction"))
        compose.onNodeWithTag("step-instruction").assertTextEquals(instruction)
        cameraScroll(hasTestTag("camera-status")); compose.onNodeWithTag("camera-status").assertTextContains("Camera closed", substring = true)
        compose.onAllNodesWithTag("observation-identity").assertCountEquals(0)
        compose.onAllNodesWithTag("visual-feedback").assertCountEquals(0)
    }

    @Test fun layoutScreensAndVisualPanel() {
        waitForRecipes(); capture("layout-browse-top")
        scrollTo("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup")); capture("layout-browse-card")
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed(); capture("layout-detail-action")
        scrollTo("recipe-detail-screen", hasTestTag("detail-step-1"))
        compose.onNodeWithTag("detail-step-1").assertIsDisplayed()
        capture("layout-detail-steps")
        compose.onNodeWithTag("start-cooking").assertIsDisplayed()
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("preparation-screen").assertExists()
        compose.onNodeWithTag("review-screen").assertDoesNotExist()
        capture("layout-preparation")
        confirmReview()
        compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").assertIsDisplayed()
        capture("layout-cooking-action")
        openAndCaptureCamera()
        cameraScroll(hasTestTag("camera-status")); capture("layout-camera-frame")
        val root = compose.onNodeWithTag("cooking-layout").fetchSemanticsNode()
        val mode = root.config[CookingLayoutMode]
        InstrumentationRegistry.getArguments().getString("expectedLayout")?.let { assertEquals(it, mode) }
        if (mode == "side-by-side") {
            val cookingBounds = compose.onNodeWithTag("cooking-screen").fetchSemanticsNode().boundsInRoot
            val visualBounds = compose.onNodeWithTag("visual-screen").fetchSemanticsNode().boundsInRoot
            assertTrue(cookingBounds.right <= visualBounds.left + 1f)
            assertTrue(visualBounds.width > 0 && visualBounds.height > 0)
        } else compose.onAllNodesWithTag("visual-screen").assertCountEquals(0)
        cameraScroll(hasTestTag("camera-pause")); compose.onNodeWithTag("camera-pause").assertIsDisplayed()
        capture("layout-visual-controls")
        compose.onNodeWithTag("complete-step").assertIsDisplayed(); compose.onNodeWithTag("complete-step").performClick()
        scrollTo("cooking-screen", hasText("Confirm timer condition")); compose.onNodeWithText("Confirm timer condition").assertIsDisplayed()
        capture("layout-timer-action")
        compose.onNodeWithText("Confirm timer condition").performClick()
        compose.onNodeWithText("Start timer", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Cancel", useUnmergedTree = true).assertIsDisplayed()
        capture("layout-timer-confirmation")
        compose.onNodeWithText("Cancel").performClick()
    }
}
