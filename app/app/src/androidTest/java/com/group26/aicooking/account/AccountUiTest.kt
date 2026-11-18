package com.group26.aicooking.account

import androidx.compose.ui.test.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.R
import com.group26.aicooking.data.local.AppDatabase
import com.group26.aicooking.ui.theme.CookingTheme
import kotlinx.serialization.json.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.*
import org.junit.Assert.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class AccountUiTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: AppDatabase
    private lateinit var runtime: AccountRuntime
    private val vaultName = "account-ui-${UUID.randomUUID()}"
    private val loginCalls = AtomicInteger()
    private val registerCalls = AtomicInteger()
    private val showContent = mutableStateOf(true)

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            var status = 200
            val body = when (request.url.encodedPath) {
                "/v1/auth/code" -> "{\"challengeId\":\"ui-challenge\",\"retryAfterSeconds\":60}"
                "/v1/auth/register" -> {
                    registerCalls.incrementAndGet()
                    accountJson.encodeToJsonElement(AccountSession("test-user", "cook@example.com", "fixture-token",
                        System.currentTimeMillis() / 1000 + 86400)).toString()
                }
                "/v1/auth/login" -> {
                    loginCalls.incrementAndGet()
                    val input = accountJson.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject
                    if (input["password"]!!.jsonPrimitive.content == "wrong password") {
                        status = 401; "{\"detail\":\"INVALID_CREDENTIALS\"}"
                    } else accountJson.encodeToJsonElement(AccountSession("test-user", "cook@example.com", "fixture-token",
                        System.currentTimeMillis() / 1000 + 86400)).toString()
                }
                "/v1/auth/me" -> "{\"userId\":\"test-user\"}"
                "/v1/sync/pull" -> "{\"changes\":[],\"cursor\":0,\"hasMore\":false}"
                else -> error("Unexpected fixture route")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        runtime = AccountRuntime(context, AccountApi("https://fixture.invalid/", client), db, SessionVault(context, vaultName), {})
        val dependencies = AppDependencies.fixed()
        compose.setContent { if (showContent.value) CookingTheme { AccountContent(dependencies, runtime) } }
        compose.waitUntil(10_000) { !runtime.state.value.loading }
    }

    @After fun cleanup() {
        compose.runOnIdle { showContent.value = false }
        compose.waitForIdle()
        runtime.close()
        // Let cancelled UI/sync transactions finish before closing their test database.
        runBlocking { db.withTransaction { } }
        db.close()
        context.deleteSharedPreferences(vaultName)
    }

    @Test fun registrationUsesNewPasswordBoundsWithoutIntroOrCodeSentNotices() {
        compose.onNodeWithText(context.getString(R.string.account_register)).performScrollTo().performClick()
        compose.onNodeWithTag("auth-email").performTextInput("cook@example.com")
        compose.onNodeWithTag("auth-password").performTextInput("1234567")
        compose.onNodeWithTag("auth-password-confirm").performTextInput("1234567")
        compose.onNodeWithText(context.getString(R.string.account_password_rule)).assertExists()
        compose.onNodeWithText("Sign in to use your recipes and personal data. Once signed in, you can continue offline.").assertDoesNotExist()
        compose.onNodeWithTag("auth-send-code").performScrollTo().performClick()
        compose.waitUntil(10_000) { !runtime.state.value.busy }
        compose.onNodeWithText("If this email is eligible, a code has been sent. It expires in 10 minutes.").assertDoesNotExist()
        compose.onNodeWithTag("auth-code").performTextInput("123456")
        for (password in listOf("1234567", "1".repeat(21))) {
            compose.onNodeWithTag("auth-password").performTextReplacement(password)
            compose.onNodeWithTag("auth-password-confirm").performTextReplacement(password)
            compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
            assertEquals(0, registerCalls.get())
        }
        compose.onNodeWithTag("auth-password").performTextReplacement("12345678")
        compose.onNodeWithTag("auth-password-confirm").performTextReplacement("12345678")
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        compose.waitUntil(10_000) { runtime.state.value.session != null && !runtime.state.value.busy }
        assertEquals(1, registerCalls.get())
    }

    @Test fun loginGateValidatesShowsServerErrorAndReturnsAfterLogout() {
        compose.onNodeWithTag("recipes-screen").assertDoesNotExist()
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        assertEquals(0, loginCalls.get())
        compose.onNodeWithTag("auth-email").performTextInput("cook@example.com")
        compose.onNodeWithTag("auth-password").performTextInput("wrong password")
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        compose.waitUntil(10_000) { runtime.state.value.error == "INVALID_CREDENTIALS" }
        compose.onNodeWithTag("recipes-screen").assertDoesNotExist()
        compose.onNodeWithTag("auth-password").performTextReplacement("a valid fixture password")
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        compose.waitUntil(10_000) { runtime.state.value.session != null && !runtime.state.value.busy }
        compose.onNodeWithTag("auth-email").assertDoesNotExist()
        compose.onNodeWithTag("nav-settings").performClick()
        compose.onNodeWithTag("settings-account").performClick()
        compose.onNodeWithTag("account-email").assertTextEquals("cook@example.com")
        compose.onNodeWithTag("account-signout").assertTextEquals(context.getString(R.string.account_logout_or_switch))
        compose.onAllNodesWithText("Switch account").assertCountEquals(0)
        compose.onNodeWithTag("account-signout").performScrollTo().performClick()
        compose.waitUntil(10_000) { runtime.state.value.session == null && !runtime.state.value.busy }
        compose.onNodeWithTag("auth-email").assertExists()
        compose.onNodeWithTag("account-email").assertDoesNotExist()
    }
}
