package com.group26.aicooking.account

import androidx.compose.ui.test.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.R
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.data.local.AppDatabase
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.theme.CookingTheme
import kotlinx.coroutines.CompletableDeferred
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
    private val catalogPreloads = AtomicInteger()
    private val allowCatalogToFinish = CompletableDeferred<Unit>()
    private val catalogFinished = CompletableDeferred<Unit>()
    private val recipeQueries = AtomicInteger()
    private val showContent = mutableStateOf(true)
    private val launching = mutableStateOf(false)
    @Volatile private var aiStatus = AccountAiStatus(AccountAiConfiguration.CONFIGURED, null)

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            var status = 200
            val body = when (request.url.encodedPath) {
                "/health" -> """{"maxDiscoveryVersion":3,"maxSyncVersion":$ACCOUNT_SYNC_VERSION}"""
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
                "/v1/ai/status" -> {
                    check(request.method == "GET" && request.header("Authorization") == "Bearer fixture-token")
                    accountJson.encodeToJsonElement(AccountAiStatus.serializer(), aiStatus).toString()
                }
                "/v1/ai/extractIngredients" -> {
                    status = 502
                    aiStatus = aiStatus.copy(verification = AccountAiVerification(false, 1_800_000_001, AI_PROVIDER_AUTH_REJECTED))
                    """{"detail":"$AI_PROVIDER_AUTH_REJECTED"}"""
                }
                "/v1/sync/pull" -> "{\"changes\":[],\"cursor\":0,\"hasMore\":false}"
                "/v1/sync/push" -> {
                    val sent = accountJson.decodeFromString<PushRequest>(Buffer().also { request.body!!.writeTo(it) }.readUtf8())
                    accountJson.encodeToJsonElement(PushResponse.serializer(), PushResponse(sent.operations.mapIndexed { index, op ->
                        Acknowledgement(op.operationId, SyncRecord(op.kind, op.recordId, op.payload, index + 1L))
                    })).toString()
                }
                else -> error("Unexpected fixture route: ${request.url.encodedPath}")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        runtime = AccountRuntime(context, AccountApi("https://fixture.invalid/", client), db, SessionVault(context, vaultName), {})
        val demo = DemoRecipeDataSource()
        val recipes = object : RecipeDataSource by demo {
            override suspend fun preloadCatalog() {
                catalogPreloads.incrementAndGet()
                allowCatalogToFinish.await()
                catalogFinished.complete(Unit)
            }

            override suspend fun getRecipes(query: String, category: String) = demo.getRecipes(query, category).also {
                recipeQueries.incrementAndGet()
            }
        }
        val dependencies = AppDependencies.fixed(recipes = recipes)
        compose.setContent { if (showContent.value) CookingTheme { AccountContent(dependencies, runtime, launching.value) } }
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

    @Test fun registrationUsesNewPasswordBoundsWithoutLoginIntroOrCodeSentNotices() {
        compose.onNodeWithText(context.getString(R.string.account_intro)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.account_register)).performScrollTo().performClick()
        compose.onNodeWithTag("auth-email").performTextInput("cook@example.com")
        compose.onNodeWithTag("auth-password").performTextInput("1234567")
        compose.onNodeWithTag("auth-password-confirm").performTextInput("1234567")
        compose.onNodeWithText(context.getString(R.string.account_password_rule)).assertExists()
        compose.onNodeWithText(context.getString(R.string.account_intro)).assertDoesNotExist()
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
        compose.runOnIdle { launching.value = true }
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        compose.waitUntil(10_000) { runtime.state.value.session != null && !runtime.state.value.busy }
        assertEquals(1, registerCalls.get())
        assertEquals(setOf("test-user"), SessionVault(context, vaultName).read().pendingPreferenceSetup)
        compose.onNodeWithTag("preferences-screen").assertDoesNotExist()
        assertEquals(0, recipeQueries.get())
        compose.runOnIdle { launching.value = false }
        compose.onNodeWithTag("preferences-screen").assertIsDisplayed()
        compose.onNodeWithTag("recipes-screen").assertDoesNotExist()
        compose.onNodeWithText("10–30 min").performClick()
        compose.onNodeWithTag("preferences-save").assertIsEnabled().performClick()
        compose.waitUntil(10_000) { !runtime.state.value.needsPreferenceSetup && recipeQueries.get() > 0 }
        assertEquals("10–30 min", runBlocking { runtime.repositories("test-user").preferences.get().time })
        assertEquals(emptySet<String>(), SessionVault(context, vaultName).read().pendingPreferenceSetup)
    }

    @Test fun loginGateValidatesShowsServerErrorAndReturnsAfterLogout() {
        compose.waitUntil(5_000) { catalogPreloads.get() > 0 }
        assertEquals(0, recipeQueries.get())
        compose.onNodeWithTag("recipes-screen").assertDoesNotExist()
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        assertEquals(0, loginCalls.get())
        compose.onNodeWithTag("auth-email").performTextInput("cook@example.com")
        compose.onNodeWithTag("auth-password").performTextInput("wrong password")
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        compose.waitUntil(10_000) { runtime.state.value.error == "INVALID_CREDENTIALS" }
        assertEquals(0, recipeQueries.get())
        compose.onNodeWithTag("recipes-screen").assertDoesNotExist()
        compose.onNodeWithTag("auth-password").performTextReplacement("a valid fixture password")
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        compose.waitUntil(10_000) { runtime.state.value.session != null && !runtime.state.value.busy }
        compose.waitUntil(5_000) { recipeQueries.get() > 0 }
        allowCatalogToFinish.complete(Unit)
        compose.waitUntil(5_000) { catalogFinished.isCompleted }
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
        assertEquals(1, catalogPreloads.get())
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun accountSettingsSeparatesConfigurationFromVerificationAndCanRefresh() {
        compose.onNodeWithTag("auth-email").performTextInput("cook@example.com")
        compose.onNodeWithTag("auth-password").performTextInput("a valid fixture password")
        compose.onNodeWithTag("auth-submit").performScrollTo().performClick()
        compose.waitUntil(10_000) { runtime.state.value.session != null && !runtime.state.value.busy }
        compose.waitUntilAtLeastOneExists(hasTestTag("nav-settings"), 10_000)
        compose.onNodeWithTag("nav-settings").performClick()

        fun awaitVerification(outcome: Int) {
            val message = context.getString(R.string.settings_account_ai_verification, context.getString(outcome))
            compose.waitUntil(10_000) { compose.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty() }
        }
        awaitVerification(R.string.settings_account_ai_unverified)
        val configured = context.getString(R.string.settings_account_ai_configuration,
            context.getString(R.string.settings_account_ai_configured))
        compose.onNodeWithText(configured).assertIsDisplayed()

        aiStatus = aiStatus.copy(verification = AccountAiVerification(true, 1_800_000_000))
        compose.onNodeWithTag("account-ai-status-refresh").performScrollTo().performClick()
        awaitVerification(R.string.settings_account_ai_success)
        compose.onNodeWithTag("ai-temporary-key").assertDoesNotExist()

        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.onNodeWithTag("ingredient-discovery-open").performClick()
        compose.onNodeWithTag("ingredient-description").performTextInput("I have tomatoes.")
        compose.onNodeWithTag("extract-ingredients").performClick()
        val rejected = context.getString(R.string.status_ai_provider_auth_rejected)
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("ai-error").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("ai-error").assertTextEquals(rejected)
        compose.onNodeWithTag("ai-retry").assertDoesNotExist()
        assertNotNull(runtime.state.value.session)

        compose.onNodeWithTag("ingredient-discovery-close").performClick()
        compose.onNodeWithTag("nav-settings").performClick()
        awaitVerification(R.string.settings_account_ai_failed)
        compose.onNodeWithText(rejected).assertIsDisplayed()
    }
}
