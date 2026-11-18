package com.group26.aicooking.account

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.data.local.AppDatabase
import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.model.PersonalRecipe
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.SavedRecipe
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.model.asPersonalContent
import com.group26.aicooking.openRecipeDetails
import com.group26.aicooking.startFromPreparationIfPresent
import com.group26.aicooking.toggleIngredientSuggestion
import com.group26.aicooking.ui.theme.CookingTheme
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalTestApi::class)
class AccountAiLoopbackTest {
    @get:Rule val compose = createComposeRule()
    @Volatile private var transportFailure: String? = null

    @Test fun twoAccountsFindPrepareAndAskWithoutModelSettingsAndSharePerAccountLimits() {
        val port = InstrumentationRegistry.getArguments().getString("accountLoopbackPort")?.toIntOrNull()
        assumeTrue("Run backend/offline_ai_smoke.py and set accountLoopbackPort", port != null && port in 1..65535)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val name = "account-ai-loopback-${UUID.randomUUID()}"
        val prepCalls = AtomicInteger()
        val discoveryCalls = AtomicInteger()
        val transport = OkHttpClient.Builder().eventListener(object : EventListener() {
            override fun callStart(call: Call) {
                if (call.request().url.encodedPath.endsWith("/prepareChecklist")) prepCalls.incrementAndGet()
                if (call.request().url.encodedPath.endsWith("/extractIngredients")) discoveryCalls.incrementAndGet()
            }
            override fun callFailed(call: Call, ioe: IOException) {
                if ("/v1/ai/" in call.request().url.encodedPath) transportFailure = "${ioe.javaClass.simpleName}: ${ioe.message}"
            }
        }).build()
        val runtime = AccountRuntime(context, AccountApi("http://127.0.0.1:$port/", transport), db, SessionVault(context, name), {})
        val dependencies = AppDependencies.fixed()
        val shown = mutableStateOf(true)
        try {
            compose.setContent { if (shown.value) CookingTheme { AccountContent(dependencies, runtime) } }
            login("alice@example.com")
            compose.onNodeWithTag("nav-settings").performClick()
            compose.onNodeWithTag("settings-account").assertExists()
            compose.onNodeWithTag("ai-temporary-key").assertDoesNotExist()
            compose.onNodeWithContentDescription("Back").performClick()
            savePreferences(runtime, UserPreferences(time = "10–30 min", cuisines = setOf("Italian")))
            openDiscovery()
            compose.onNodeWithTag("ingredient-description")
                .performTextInput("I have tomatoes and garlic. Italian, within twenty minutes.")
            assertEquals(0, discoveryCalls.get())
            confirmDiscovery()
            assertEquals(1, discoveryCalls.get())
            awaitText("ingredients-screen", "At most 20 min")
            completeDiscovery("demo-mushroom-pasta", "demo-tomato-soup")
            compose.onNodeWithContentDescription("Back").performClick()
            scroll("ingredients-screen", hasTestTag("ingredient-search-conditions"))
            compose.onNodeWithTag("ingredient-search-conditions").assertIsDisplayed()
            compose.onNodeWithTag("nav-recipes").performClick()
            compose.onNodeWithTag("nav-whatcanicook").performClick()
            compose.onNodeWithTag("ingredient-search-conditions").assertDoesNotExist()
            compose.onNodeWithTag("nav-recipes").performClick()
            compose.openRecipeDetails("recipe-card-demo-tomato-soup")
            openPreparation()
            generatePreparation("Set out a pan for prep", prepCalls, 0)
            startCooking()
            ask("What do I do first?")
            awaitCookingText("Offline model:")
            assertFalse(dependencies.modelSettings.state.value.configured)
            assertFirstStep()

            ask("What should I check?")
            awaitCookingText("Your daily AI limit has been reached.")
            compose.onNodeWithTag("complete-step").performClick()
            compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
            scroll("cooking-screen", hasTestTag("step-counter"))
            compose.onNodeWithTag("step-counter").assertTextEquals("Step 2 of 3")

            repeat(3) { compose.onNodeWithContentDescription("Back").performClick() }
            compose.onNodeWithTag("nav-settings").performClick()
            compose.onNodeWithTag("settings-account").performClick()
            compose.onNodeWithTag("account-signout").performScrollTo().performClick()
            compose.onNode(hasText("Sign out") and hasClickAction()).performClick()

            login("bob@example.com")
            savePreferences(runtime, UserPreferences(time = "30–60 min"))
            compose.onNodeWithTag("nav-whatcanicook").performClick()
            compose.toggleIngredientSuggestion("chicken")
            openDiscovery(enter = false)
            scroll("ingredients-screen", hasTestTag("voice-listen"))
            compose.onNodeWithTag("voice-listen").performClick()
            scroll("ingredients-screen", hasTestTag("ingredient-description"))
            compose.onNodeWithTag("ingredient-description").assertTextContains("tomato and garlic")
            assertEquals(1, discoveryCalls.get())
            confirmDiscovery()
            assertEquals(2, discoveryCalls.get())
            completeDiscovery("demo-lemon-chicken", "demo-mushroom-pasta")
            compose.onNodeWithContentDescription("Back").performClick()
            val personal = personalSoup()
            runBlocking {
                val owner = checkNotNull(runtime.state.value.session).userId
                runtime.repositories(owner).personal.save(personal, true)
                runtime.synchronize()
            }
            compose.onNodeWithTag("nav-personal").performClick()
            compose.waitUntilAtLeastOneExists(hasTestTag("recipe-card-${personal.id}"), 10_000)
            compose.openRecipeDetails("recipe-card-${personal.id}")
            openPreparation()
            generatePreparation("Dice three onions for prep", prepCalls, 1)
            startCooking()
            compose.onNodeWithText("Offline model:", substring = true).assertDoesNotExist()
            ask("Please explain this step.")
            awaitCookingText("Offline model: Dice three onions.")
            assertFalse(dependencies.modelSettings.state.value.configured)
            scroll("cooking-screen", hasTestTag("step-counter"))
            compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 1")
        } finally {
            compose.runOnIdle { shown.value = false }
            compose.waitForIdle()
            runtime.close()
            runBlocking { db.withTransaction { } }
            db.close()
            context.deleteSharedPreferences(name)
        }
    }

    private fun savePreferences(runtime: AccountRuntime, preferences: UserPreferences) {
        runBlocking {
            val owner = checkNotNull(runtime.state.value.session).userId
            runtime.repositories(owner).preferences.save(preferences)
            runtime.synchronize()
        }
    }

    private fun openDiscovery(enter: Boolean = true) {
        if (enter) compose.onNodeWithTag("nav-whatcanicook").performClick()
        scroll("ingredients-screen", hasTestTag("ingredient-assistant-toggle"))
        compose.onNodeWithTag("ingredient-assistant-toggle").performClick()
        scroll("ingredients-screen", hasTestTag("ingredient-description"))
    }

    private fun confirmDiscovery() {
        scroll("ingredients-screen", hasTestTag("extract-ingredients"))
        compose.onNodeWithTag("extract-ingredients").performClick()
        awaitText("ingredients-screen", "Confirm and find recipes")
        compose.onNodeWithTag("confirm-candidates").performClick()
    }

    private fun completeDiscovery(recipeId: String, excludedId: String) {
        val card = "recipe-card-$recipeId"
        compose.waitUntil(15_000) { runCatching { scroll("ingredients-screen", hasTestTag(card)) }.isSuccess }
        scroll("ingredients-screen", hasTestTag("available-ingredients-$recipeId"))
        compose.onNodeWithTag("available-ingredients-$recipeId").assertIsDisplayed()
        scroll("ingredients-screen", hasTestTag("missing-ingredients-$recipeId"))
        compose.onNodeWithTag("missing-ingredients-$recipeId").assertIsDisplayed()
        compose.onNodeWithTag("recipe-card-$excludedId").assertDoesNotExist()
        scroll("ingredients-screen", hasTestTag(card))
        compose.openRecipeDetails(card)
    }

    private fun login(email: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag("auth-email"), 10_000)
        compose.onNodeWithTag("auth-email").performTextInput(email)
        compose.onNodeWithTag("auth-password").performTextInput("phase one fixture")
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("recipe-card-demo-tomato-soup"), 15_000)
    }

    private fun openPreparation() {
        compose.waitUntilAtLeastOneExists(hasTestTag("start-cooking"), 10_000)
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("confirm-review").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("preparation-start"), 10_000)
    }

    private fun generatePreparation(text: String, calls: AtomicInteger, previousCalls: Int) {
        compose.waitForIdle()
        assertEquals(previousCalls, calls.get())
        scroll("preparation-screen", hasTestTag("preparation-generate"))
        compose.onNodeWithTag("preparation-generate").assertIsEnabled().performClick()
        awaitText("preparation-screen", text)
        assertEquals(previousCalls + 1, calls.get())
    }

    private fun startCooking() {
        compose.startFromPreparationIfPresent()
        compose.waitUntilAtLeastOneExists(hasTestTag("step-counter"), 10_000)
    }

    private fun personalSoup(): PersonalRecipe {
        val original = Recipe("soup", "Original soup", ingredients = listOf(Ingredient("Onion", "1")),
            steps = listOf(Step("cut", "Cut one onion.")), rawInstructions = "Cut one onion.")
        val edited = original.copy(id = "personal-phase-two-soup", title = "Phase two personal soup",
            ingredients = listOf(Ingredient("Onion", "3", "onion")), steps = listOf(Step("cut", "Dice three onions.")))
        return PersonalRecipe(edited.asPersonalContent(), SavedRecipe(original, 0))
    }

    private fun ask(question: String) {
        scroll("cooking-screen", hasTestTag("cooking-question"))
        compose.onNodeWithTag("cooking-question").performTextInput(question)
        compose.onNodeWithContentDescription("Send").performClick()
    }

    private fun awaitCookingText(text: String) = awaitText("cooking-screen", text)

    private fun awaitText(screen: String, text: String) {
        val answer = hasText(text, substring = true)
        try {
            compose.waitUntil(12_000) {
                runCatching { scroll(screen, answer) }.isSuccess
            }
        } catch (error: ComposeTimeoutException) {
            val uiError = compose.onAllNodesWithTag("ai-error").fetchSemanticsNodes().firstOrNull()?.config
            throw AssertionError("$screen did not show $text. Transport: $transportFailure. UI: $uiError", error)
        }
        compose.onNode(answer).assertIsDisplayed()
    }

    private fun assertFirstStep() {
        scroll("cooking-screen", hasTestTag("step-counter"))
        compose.onNodeWithTag("step-counter").assertTextEquals("Step 1 of 3")
        compose.onNodeWithTag("timer-remaining").assertDoesNotExist()
    }

    private fun scroll(tag: String, matcher: SemanticsMatcher) {
        compose.onNodeWithTag(tag).performScrollToNode(matcher)
    }
}
