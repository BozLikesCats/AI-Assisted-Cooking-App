package com.group26.aicooking.account

import android.os.Bundle
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.AppDependencyProvider
import com.group26.aicooking.MainActivity
import com.group26.aicooking.R
import com.group26.aicooking.closeCookingChat
import com.group26.aicooking.openCookingChat
import com.group26.aicooking.ai.RECIPE_STEPS_TIMEOUT_MS
import com.group26.aicooking.data.local.AppDatabase
import com.group26.aicooking.data.remote.themealdb.CatalogRecipeDataSource
import com.group26.aicooking.openRecipeDetails
import com.group26.aicooking.startFromPreparationIfPresent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import java.util.UUID

@OptIn(ExperimentalTestApi::class)
class Phase5AiSmokeTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val bilingual = InstrumentationRegistry.getArguments().getString("phase5Bilingual") == "true"
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "phase5-smoke-${UUID.randomUUID()}"
    private lateinit var db: AppDatabase
    private lateinit var runtime: AccountRuntime
    private lateinit var dependencies: AppDependencies

    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies

        override fun before() {
            val port = InstrumentationRegistry.getArguments().getString("phase5Port")?.toIntOrNull()
            require(port != null && port in 1..65535) { "Use the isolated Phase 5 runner" }
            previous = AppDependencyProvider.current()
            db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
            runtime = AccountRuntime(context, AccountApi("http://127.0.0.1:$port/"), db, SessionVault(context, name), {})
            dependencies = AppDependencies.fixed(recipes = CatalogRecipeDataSource(), accountRuntime = runtime,
                bilingualAccountAi = bilingual)
            AppDependencyProvider.installForTests(dependencies)
        }

        override fun after() {
            runtime.close()
            runBlocking { db.withTransaction { } }
            db.close()
            context.deleteSharedPreferences(name)
            AppDependencyProvider.installForTests(previous)
        }
    }).around(compose)

    @Test fun askCooking() = withAccount {
        openCasserolePreparation()
        compose.startFromPreparationIfPresent()
        compose.waitUntilAtLeastOneExists(hasTestTag("step-counter"), 10_000)
        val initialStep = compose.onNodeWithTag("step-counter").fetchSemanticsNode().config[SemanticsProperties.Text]
        compose.onNodeWithTag("cooking-question").assertDoesNotExist()
        compose.openCookingChat()
        compose.onNodeWithTag("cooking-question")
            .performTextInput("What oven temperature and pan size does this step specify?")
        compose.onNodeWithContentDescription("Send").performClick()
        val expectedAnswer = SemanticsMatcher("answer gives the source temperature and pan size") { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                Regex("""\b350\s*(?:°\s*)?(?:F\b|degrees?\s+Fahrenheit)""", RegexOption.IGNORE_CASE).containsMatchIn(it.text) &&
                    Regex("""\b9\s*(?:[- ]?inch\s*)?[×x*](?:\s*)13\b|\b9\s*(?:[- ]?inch\s*)?by\s*13\b""",
                        RegexOption.IGNORE_CASE).containsMatchIn(it.text) &&
                    it.text.contains("pan", ignoreCase = true)
            }
        }
        awaitNode("cooking-chat-list", expectedAnswer and hasAnySibling(hasText("Account AI")), useUnmergedTree = true)
        if (bilingual) {
            compose.closeCookingChat()
            switchLanguageAndResumeCooking(chinese = true)
            compose.openCookingChat()
            val chineseAnswer = SemanticsMatcher("the same answer has a Chinese rendering and the source temperature") { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                    it.text.any { character -> character in '\u3400'..'\u9fff' } && it.text.contains("350")
                }
            }
            awaitNode("cooking-chat-list", chineseAnswer and hasAnySibling(hasText("账号 AI")), useUnmergedTree = true)
            compose.closeCookingChat()
            switchLanguageAndResumeCooking(chinese = false)
            compose.openCookingChat()
            awaitNode("cooking-chat-list", expectedAnswer and hasAnySibling(hasText("Account AI")), useUnmergedTree = true)
        }
        compose.closeCookingChat()
        scroll("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals(*initialStep.map { it.text }.toTypedArray())
        compose.onNodeWithTag("timer-remaining").assertDoesNotExist()
    }

    private fun switchLanguageAndResumeCooking(chinese: Boolean) {
        val back = hasContentDescription("Back") or hasContentDescription("返回")
        repeat(4) {
            if (compose.onAllNodesWithTag("nav-settings").fetchSemanticsNodes().isEmpty()) {
                compose.onNode(back).performClick()
            }
        }
        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("app-language").performClick()
        compose.onNodeWithTag(if (chinese) "app-language-zh-CN" else "app-language-en").performClick()
        val selected = hasText(if (chinese) "应用语言：简体中文" else "App language: English")
        compose.waitUntilAtLeastOneExists(selected, 12_000)
        compose.onNode(back).performClick()
        val resume = hasText(if (chinese) "继续做饭" else "Continue cooking")
        awaitNode("recipes-screen", resume)
        compose.onNode(resume).performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("step-counter"), 10_000)
    }

    @Test fun prepareChecklist() {
        var outcome = "app_failure"
        try {
            withAccount {
                openCasserolePreparation()
                compose.onNodeWithTag("preparation-ai-open").performClick()
                val sheet = "preparation-suggestions-list"
                scroll(sheet, hasTestTag("preparation-generate"))
                compose.onNodeWithTag("preparation-generate").performClick()
                val generation = hasTestTag("preparation-generation")
                val empty = hasText("No additional preparation tasks found")
                val ready = hasText(compose.activity.getString(R.string.preparation_suggestions_review_hint))
                val failed = hasText("Try once more") or hasText("You can finish this checklist manually.")
                awaitNode(sheet, generation and hasAnyDescendant(empty or ready or failed))
                if (compose.onAllNodes(generation and hasAnyDescendant(empty)).fetchSemanticsNodes().isNotEmpty()) {
                    outcome = "empty_suggestions"
                    throw AssertionError("Preparation completed with no additional suggestions to verify.")
                }
                compose.onNode(generation and hasAnyDescendant(ready)).assertExists()
                val itemId = verifyPreparationSource(sheet)
                val edit = "preparation-edit-$itemId"
                scroll(sheet, hasTestTag(edit))
                compose.onNodeWithTag(edit).performClick()
                val edited = "Set out the baking pan before cooking."
                compose.onNodeWithTag("preparation-task-text").performTextReplacement(edited)
                compose.onNodeWithTag("preparation-save").performClick()
                awaitNode(sheet, hasText(edited))
                compose.onNodeWithTag("preparation-apply-suggestions").performClick()
                compose.onNodeWithTag(sheet).assertDoesNotExist()
                awaitNode("preparation-screen", hasTestTag("preparation-check-$itemId") and hasText(edited))
            }
            outcome = "suggestions_verified"
        } finally {
            InstrumentationRegistry.getInstrumentation().addResults(Bundle().apply {
                putString("phase5PreparationOutcome", outcome)
            })
        }
    }

    private fun verifyPreparationSource(sheet: String): String {
        val source = tagWithPrefix("preparation-source-")
        awaitNode(sheet, source, first = true)
        val firstTag = compose.onAllNodes(source).onFirst().fetchSemanticsNode().config[SemanticsProperties.TestTag]
        compose.onNodeWithTag(firstTag).performClick()
        awaitNode(sheet, SemanticsMatcher("preparation suggestion quotes a reviewed step") {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> Regex("^Step [1-9]\\d*: .+").containsMatchIn(text.text) }
        }, first = true)
        return firstTag.removePrefix("preparation-source-")
    }

    @Test fun extractIngredients() = withAccount {
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        val sheet = "ingredient-discovery-list"
        compose.onNodeWithTag("ingredient-description")
            .performTextInput("I have garlic and onions. Find an Italian dish I can make within 60 minutes.")
        compose.onNodeWithTag("extract-ingredients").performClick()
        awaitNode(sheet, ingredientCandidate("garlic"))
        awaitNode(sheet, ingredientCandidate("onions"))
        scroll(sheet, hasTestTag("ingredient-draft-time"))
        compose.onNodeWithTag("ingredient-draft-time").assertTextContains("60")
        scroll(sheet, hasTestTag("ingredient-draft-cuisine"))
        compose.onNodeWithTag("ingredient-draft-cuisine").assertTextContains("Italian", ignoreCase = true)
        scroll(sheet, hasTestTag("confirm-candidates"))
        compose.onNodeWithTag("confirm-candidates").performClick()
        awaitNode(sheet, hasTestTag("ingredient-discovery-conditions") and hasText("At most 60 min", substring = true))
        val recipe = "recipe-card-themealdb-52837"
        awaitNode(sheet, hasTestTag(recipe))
        compose.openRecipeDetails(recipe)
    }

    @Test fun prepareRecipe() = withAccount {
        openCatalogueRecipe("Key Lime Pie", "52859")
        compose.onNodeWithTag("detail-organize-ai-open").performClick()
        compose.onNodeWithTag("use-organized-recipe").assertDoesNotExist()
        compose.onNodeWithTag("organize-recipe-steps").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("use-organized-recipe"), RECIPE_STEPS_TIMEOUT_MS + 5_000)
        val draft = "organized-recipe-preview"
        awaitNode(draft, hasText("300", substring = true), first = true)
        awaitNode(draft, hasText("150", substring = true), first = true)
        awaitNode(draft, hasTestTag("ai-step-tip"), first = true)
        awaitNode(draft, hasText("Timer 3:00", substring = true), first = true)
        awaitNode(draft, hasText("Timer 180:00", substring = true), first = true)
        awaitNode(draft, tagWithPrefix("organized-edit-step-") and hasText("Edit"), first = true)
        val source = tagWithPrefix("organized-source-") and hasText("View original")
        awaitNode(draft, source, first = true)
        compose.onAllNodes(source).onFirst().performClick()
        awaitNode(draft, tagWithPrefix("organized-quote-"), first = true)
        compose.onNodeWithTag("use-organized-recipe").performClick()
        compose.onNodeWithTag("recipe-organize-sheet").assertDoesNotExist()
        compose.onNodeWithTag("review-screen").assertDoesNotExist()
        compose.onNodeWithTag("preparation-screen").assertExists()
        compose.onNodeWithTag("timer-remaining").assertDoesNotExist()
        compose.startFromPreparationIfPresent()
        compose.waitUntilAtLeastOneExists(hasTestTag("step-instruction"), 10_000)
    }

    private fun withAccount(test: () -> Unit) {
        try {
            compose.waitUntilAtLeastOneExists(hasTestTag("auth-email"), 10_000)
            compose.onNodeWithTag("auth-email").performTextInput("phase5@example.com")
            compose.onNodeWithTag("auth-password").performTextInput("phase five fixture")
            compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasTestTag("recipe-search"), 20_000)
            assertFalse(dependencies.modelSettings.state.value.configured)
            test()
        } finally {
            compose.runOnIdle {
                if (bilingual) AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
            }
            compose.waitForIdle()
        }
    }

    private fun openCasserolePreparation() {
        openCatalogueRecipe("Teriyaki Chicken Casserole", "52772")
        compose.onNodeWithTag("start-cooking").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("preparation-start"), 10_000)
    }

    private fun openCatalogueRecipe(title: String, id: String) {
        compose.onNodeWithTag("recipe-search").performTextReplacement(title)
        val tag = "recipe-card-themealdb-$id"
        awaitNode("recipes-screen", hasTestTag(tag))
        compose.openRecipeDetails(tag)
    }

    private fun scroll(screen: String, target: SemanticsMatcher) {
        compose.onNodeWithTag(screen).performScrollToNode(target)
    }

    private fun awaitNode(screen: String, target: SemanticsMatcher, useUnmergedTree: Boolean = false, first: Boolean = false,
        timeoutMs: Long = 35_000) {
        compose.waitUntil(timeoutMs) {
            val nodes = compose.onAllNodes(target, useUnmergedTree)
            if (nodes.fetchSemanticsNodes().isNotEmpty() && useUnmergedTree) true
            else runCatching { scroll(screen, target) }.isSuccess
        }
        if (first) compose.onAllNodes(target, useUnmergedTree).onFirst().assertExists()
        else compose.onNode(target, useUnmergedTree).assertExists()
    }

    private fun ingredientCandidate(name: String): SemanticsMatcher {
        val input = SemanticsMatcher("editable text equals $name") { node ->
            node.config.getOrNull(SemanticsProperties.EditableText)?.text.equals(name, ignoreCase = true)
        }
        return tagWithPrefix("ingredient-candidate-") and input
    }

    private fun tagWithPrefix(prefix: String) = SemanticsMatcher("tag starts with $prefix") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }
}
