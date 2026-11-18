package com.group26.aicooking.account

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.data.local.AppDatabase
import com.group26.aicooking.openRecipeDetails
import com.group26.aicooking.ui.theme.CookingTheme
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.util.UUID

@OptIn(ExperimentalTestApi::class)
class AccountAiLoopbackTest {
    @get:Rule val compose = createComposeRule()
    @Volatile private var transportFailure: String? = null

    @Test fun twoLoginsCanAskWithoutModelSettingsAndLimitLeavesManualCookingAvailable() {
        val port = InstrumentationRegistry.getArguments().getString("accountLoopbackPort")?.toIntOrNull()
        assumeTrue("Run backend/offline_ai_smoke.py and set accountLoopbackPort", port != null && port in 1..65535)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val name = "account-ai-loopback-${UUID.randomUUID()}"
        val transport = OkHttpClient.Builder().eventListener(object : EventListener() {
            override fun callFailed(call: Call, ioe: IOException) {
                if (call.request().url.encodedPath.endsWith("/askCooking")) transportFailure = "${ioe.javaClass.simpleName}: ${ioe.message}"
            }
        }).build()
        val runtime = AccountRuntime(context, AccountApi("http://127.0.0.1:$port/", transport), db, SessionVault(context, name), {})
        val dependencies = AppDependencies.fixed()
        val shown = mutableStateOf(true)
        try {
            compose.setContent { if (shown.value) CookingTheme { AccountContent(dependencies, runtime) } }
            login("alice@example.com")
            openCooking()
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
            openCooking()
            compose.onNodeWithText("Offline model:", substring = true).assertDoesNotExist()
            ask("Please explain this step.")
            awaitCookingText("Offline model:")
            assertFalse(dependencies.modelSettings.state.value.configured)
            assertFirstStep()
        } finally {
            compose.runOnIdle { shown.value = false }
            compose.waitForIdle()
            runtime.close()
            runBlocking { db.withTransaction { } }
            db.close()
            context.deleteSharedPreferences(name)
        }
    }

    private fun login(email: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag("auth-email"), 10_000)
        compose.onNodeWithTag("auth-email").performTextInput(email)
        compose.onNodeWithTag("auth-password").performTextInput("phase one fixture")
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("recipe-card-demo-tomato-soup"), 15_000)
    }

    private fun openCooking() {
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.waitUntilAtLeastOneExists(hasTestTag("start-cooking"), 10_000)
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("confirm-review").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("preparation-start"), 10_000)
        compose.onNodeWithTag("preparation-start").performClick()
        compose.onNodeWithTag("preparation-start-anyway").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("step-counter"), 10_000)
    }

    private fun ask(question: String) {
        scroll("cooking-screen", hasTestTag("cooking-question"))
        compose.onNodeWithTag("cooking-question").performTextInput(question)
        compose.onNodeWithContentDescription("Send").performClick()
    }

    private fun awaitCookingText(text: String) {
        val answer = hasText(text, substring = true)
        try {
            compose.waitUntil(12_000) {
                runCatching { scroll("cooking-screen", answer) }.isSuccess
            }
        } catch (error: ComposeTimeoutException) {
            val uiError = compose.onAllNodesWithTag("ai-error").fetchSemanticsNodes().firstOrNull()?.config
            throw AssertionError("Cooking screen did not show $text. Transport: $transportFailure. UI: $uiError", error)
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
