package com.group26.aicooking.account

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.AiContext
import com.group26.aicooking.ai.AiFailure
import com.group26.aicooking.ai.AiReply
import com.group26.aicooking.ai.AiRequest
import com.group26.aicooking.ai.AiResponseParser
import com.group26.aicooking.ai.FixedAiGatewayClient
import com.group26.aicooking.data.local.AppDatabase
import com.group26.aicooking.data.local.PersonalRecipeCodec
import com.group26.aicooking.data.local.RecipeSnapshotCodec
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.MealPlanUpdate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Exercises Retrofit, encrypted sessions, actual Room and synchronization without live accounts. */
class AccountRuntimeTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private class Server : Interceptor {
        @Volatile var online = true
        @Volatile var maxSyncVersion = 6
        @Volatile var loseNextPushResponse = false
        @Volatile var pauseNextPull: (() -> Unit)? = null
        @Volatile var rejectPersonalId: String? = null
        val requests = CopyOnWriteArrayList<String>()
        val pullQueries = CopyOnWriteArrayList<String>()
        var cookingRejectsProvider = false
        private var version = 0L

        fun seed(owner: String, kind: String, id: String, payload: JsonObject) = synchronized(this) {
            events.getOrPut(owner) { mutableListOf() }.add(SyncRecord(kind, id, payload, ++version))
        }
        val sessions = mutableMapOf<String, String>()
        val events = mutableMapOf<String, MutableList<SyncRecord>>()
        private val operations = mutableSetOf<Pair<String, String>>()
        @Synchronized override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            requests += request.url.encodedPath
            if (!online) throw IOException("Offline fixture")
            val token = request.header("Authorization")?.removePrefix("Bearer ")
            val user = sessions[token]
            val input = request.body?.let { body -> Buffer().also { body.writeTo(it) }.readUtf8() }
                ?.let { accountJson.parseToJsonElement(it).jsonObject } ?: buildJsonObject {}
            var status = 200
            val result: JsonObject = when (request.url.encodedPath) {
                "/health" -> buildJsonObject { put("maxSyncVersion", maxSyncVersion) }
                "/v1/auth/login" -> {
                    val email = input.getValue("email").jsonPrimitive.content
                    val newToken = UUID.randomUUID().toString()
                    sessions[newToken] = email
                    accountJson.encodeToJsonElement(AccountSession(email, email, newToken, System.currentTimeMillis() / 1000 + 86400)).jsonObject
                }
                "/v1/auth/logout" -> { sessions.remove(token); buildJsonObject { put("ok", true) } }
                else -> if (user == null) { status = 401; buildJsonObject { put("detail", "SESSION_INVALID") } }
                else when (request.url.encodedPath) {
                    "/v1/ai/askCooking" -> {
                        check(request.body?.isOneShot() == true)
                        if (cookingRejectsProvider) {
                            status = 502
                            buildJsonObject { put("detail", "AI_PROVIDER_REJECTED") }
                        } else {
                            val question = AiResponseParser.json.decodeFromJsonElement<AiRequest>(checkNotNull(input))
                            val answer = buildJsonObject {
                                put("message", "Answer for $user")
                                put("proposedAction", JsonNull)
                                putJsonArray("memoryQuotes") {}
                            }
                            accountJson.encodeToJsonElement(AiReply(1, question.requestId, question.operation,
                                question.promptVersion, question.context, "account-test-model", "stop", answer)).jsonObject
                        }
                    }
                    "/v1/sync/push" -> {
                        val batch = accountJson.decodeFromJsonElement<PushRequest>(input)
                        val rejected = batch.operations.find { it.kind == "personal_recipe" && it.recordId == rejectPersonalId }
                        if (rejected != null) {
                            status = 409
                            buildJsonObject {
                                put("detail", "PERSONAL_RECIPE_NAME_CONFLICT")
                                put("operationId", rejected.operationId); put("recordId", rejected.recordId)
                            }
                        } else {
                        val history = events.getOrPut(user) { mutableListOf() }
                        val acknowledgements = batch.operations.map { op ->
                            val current = history.lastOrNull { it.kind == op.kind && it.recordId == op.recordId }
                            if (operations.add(user to op.operationId) && !(op.insertOnly && current != null)) {
                                val historyFields = when (op.kind) {
                                    BROWSE_HISTORY_KIND -> listOf("lastViewedAtEpochMillis")
                                    COOKING_HISTORY_KIND -> listOf("lastStartedAt", "lastCompletedAt")
                                    else -> emptyList()
                                }
                                val payload = if (historyFields.isEmpty()) op.payload else buildJsonObject {
                                    for (field in historyFields) put(field, maxOf(
                                        op.payload!!.getValue(field).jsonPrimitive.long,
                                        current?.payload?.get(field)?.jsonPrimitive?.long ?: 0))
                                }
                                history += SyncRecord(op.kind, op.recordId, payload, ++version)
                            }
                            Acknowledgement(op.operationId, history.last { it.kind == op.kind && it.recordId == op.recordId })
                        }
                        if (loseNextPushResponse) { loseNextPushResponse = false; throw IOException("Accepted but response lost") }
                        accountJson.encodeToJsonElement(PushResponse(acknowledgements)).jsonObject
                        }
                    }
                    "/v1/sync/pull" -> {
                        pullQueries += request.url.encodedQuery.orEmpty()
                        val cursor = request.url.queryParameter("cursor")!!.toLong()
                        val changes = events[user].orEmpty().filter { it.version > cursor }
                        val response = accountJson.encodeToJsonElement(PullResponse(changes, changes.lastOrNull()?.version ?: cursor, false)).jsonObject
                        pauseNextPull?.also { pauseNextPull = null }?.invoke()
                        response
                    }
                    else -> error("Unexpected fixture route")
                }
            }
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(result.toString().toResponseBody("application/json".toMediaType())).build()
        }
    }
    private suspend fun signIn(runtime: AccountRuntime, email: String) {
        withTimeout(10_000) { runtime.state.first { !it.loading } }
        withContext(Dispatchers.Main) { runtime.authenticate(email, "test password long enough") }
        withTimeout(10_000) { runtime.state.first { it.session?.email == email && !it.busy } }
        runtime.synchronize()
    }

    private fun personal(): PersonalRecipe {
        val original = Recipe("soup", "Soup", ingredients = listOf(Ingredient("Onion", "1")),
            steps = listOf(Step("cut", "Cut the onion.")), rawInstructions = "Cut the onion.")
        return PersonalRecipe(original.copy(id = "personal-1", title = "My soup",
            ingredients = listOf(Ingredient("Onion", "2", "onion"))).asPersonalContent(), SavedRecipe(original, 0))
    }

    private suspend fun withRuntime(check: suspend (Server, AccountRuntime, AppDatabase) -> Unit) {
        val server = Server()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val name = "account-scheduling-test-${UUID.randomUUID()}"
        val runtime = AccountRuntime(context, AccountApi("https://fixture.invalid/", OkHttpClient.Builder().addInterceptor(server).build()), db, SessionVault(context, name), {})
        try { signIn(runtime, "a@example.com"); check(server, runtime, db) }
        finally { runtime.close(); db.close(); context.deleteSharedPreferences(name) }
    }

    @Test fun oldServerKeepsHistoryPendingWithoutBlockingOtherWrites() = runBlocking {
        withRuntime { server, runtime, db ->
            server.maxSyncVersion = 3
            val owner = "a@example.com"
            val repo = runtime.repositories(owner)
            repeat(105) { repo.browseHistory.record("recipe-$it", "visit-$it", 100L + it) }
            repo.browseHistory.recordCooking("recipe-0", "session-1", RecipeHistoryStage.STARTED, 200)
            repo.browseHistory.recordCooking("recipe-0", "session-1", RecipeHistoryStage.COMPLETED, 250)
            repo.preferences.save(UserPreferences(time = "Under 10 min"))
            assertTrue(runtime.synchronize())
            assertEquals(107, db.accountDao().pendingCount(owner).first())
            assertEquals("preferences", server.events.getValue(owner).last().kind)
            server.maxSyncVersion = 4
            assertTrue(runtime.synchronize())
            assertEquals(2, db.accountDao().pendingCount(owner).first())
            assertEquals(105, repo.browseHistory.observe().first().size)
            assertEquals(CookingHistory(200, 250), repo.browseHistory.observeCooking().first()["recipe-0"])
            assertTrue(server.events.getValue(owner).none { it.kind == COOKING_HISTORY_KIND })
            server.maxSyncVersion = 5
            assertTrue(runtime.synchronize())
            assertEquals(0, db.accountDao().pendingCount(owner).first())
            assertEquals(CookingHistory(200, 250), repo.browseHistory.observeCooking().first()["recipe-0"])
        }
    }

    @Test fun cookingUsesTheCapturedAccountAndProviderRejectionDoesNotSignOut() = runBlocking {
        withRuntime { server, runtime, _ ->
            val a = checkNotNull(runtime.state.value.session)
            val aClient = runtime.cookingClient(a, FixedAiGatewayClient())
            fun question(version: String) = AiRequest(operation = "askCooking", promptVersion = version,
                context = AiContext(previewId = "preview", stepId = "first"),
                input = buildJsonObject { put("question", "What should I do next?") })

            val request = question(aClient.cookingPromptVersion)
            assertEquals("Answer for a@example.com", aClient.askCooking(request).content.getValue("message").jsonPrimitive.content)
            server.cookingRejectsProvider = true
            val error = runCatching { aClient.askCooking(request) }.exceptionOrNull() as AiFailure
            assertEquals("AI_UNAVAILABLE", error.code)
            assertEquals(a.token, runtime.state.value.session?.token)
            server.cookingRejectsProvider = false

            withContext(Dispatchers.Main) { runtime.signOut() }
            withTimeout(10_000) { runtime.state.first { it.session == null && !it.busy } }
            signIn(runtime, "b@example.com")
            val calls = server.requests.count { it == "/v1/ai/askCooking" }
            assertTrue(runCatching { aClient.askCooking(request) }.exceptionOrNull() is CancellationException)
            assertEquals(calls, server.requests.count { it == "/v1/ai/askCooking" })
            val b = checkNotNull(runtime.state.value.session)
            val bClient = runtime.cookingClient(b, FixedAiGatewayClient())
            assertEquals("Answer for b@example.com", bClient.askCooking(question(bClient.cookingPromptVersion))
                .content.getValue("message").jsonPrimitive.content)

            synchronized(server) { server.sessions.remove(b.token) }
            val expired = runCatching { bClient.askCooking(question(bClient.cookingPromptVersion)) }.exceptionOrNull() as AiFailure
            assertEquals("SESSION_INVALID", expired.code)
            assertNull(runtime.state.value.session)
        }
    }

    @Test fun syncV6TransfersPendingTemplatesAndFeedbackAfterTheServiceUpgrades() = runBlocking {
        withRuntime { server, runtime, db ->
            val owner = "a@example.com"
            val repo = runtime.repositories(owner).searchPersonalization
            val template = SavedIngredientSearch("weekday", "Weekday dinner", 30, false, "Italian",
                setOf("Spicy"), setOf("cilantro"))
            server.maxSyncVersion = 5
            repo.saveTemplate(template, create = true)
            repo.setLessRecommended("recipe-1", true)
            assertTrue(runtime.synchronize())
            assertEquals(2, db.accountDao().pendingCount(owner).first())
            assertEquals(listOf(template), repo.observeTemplates().first())
            assertEquals(setOf("recipe-1"), repo.observeFeedback().first())
            assertTrue(runtime.repositories("b@example.com").searchPersonalization.observeTemplates().first().isEmpty())
            assertTrue(server.events[owner].orEmpty().isEmpty())

            server.maxSyncVersion = 6
            assertTrue(runtime.synchronize())
            assertEquals(0, db.accountDao().pendingCount(owner).first())
            assertEquals(listOf(SEARCH_TEMPLATE_KIND, RECIPE_FEEDBACK_KIND), server.events.getValue(owner).map { it.kind })
            repo.setLessRecommended("recipe-1", false)
            repo.deleteTemplate(template.id)
            assertTrue(runtime.synchronize())
            assertTrue(repo.observeTemplates().first().isEmpty())
            assertTrue(repo.observeFeedback().first().isEmpty())
            assertEquals(JsonPrimitive(false), server.events.getValue(owner).last { it.kind == RECIPE_FEEDBACK_KIND }
                .payload?.get("lessRecommended"))
        }
    }

    @Test fun concurrentRefreshesShareOnePassAndIdleWorkersMakeNoRequests() = runBlocking {
        withRuntime { server, runtime, db ->
            AccountRepositories(db, "a@example.com").preferences.save(UserPreferences(time = "Under 10 min"))
            server.requests.clear()
            val entered = CountDownLatch(1); val release = CountDownLatch(1)
            server.pauseNextPull = { entered.countDown(); check(release.await(10, TimeUnit.SECONDS)) }
            try {
                val first = async(start = CoroutineStart.UNDISPATCHED) { runtime.synchronize() }
                assertTrue(withContext(Dispatchers.IO) { entered.await(10, TimeUnit.SECONDS) })
                val second = async(start = CoroutineStart.UNDISPATCHED) { runtime.synchronize() }
                val worker = async(start = CoroutineStart.UNDISPATCHED) { runtime.synchronize(pendingOnly = true) }
                release.countDown()
                assertTrue(first.await()); assertTrue(second.await()); assertTrue(worker.await())
                assertEquals(listOf("/v1/sync/push", "/v1/sync/pull"), server.requests.toList())
                runtime.synchronize(pendingOnly = true)
                assertEquals(2, server.requests.size)
                // A later foreground tick or explicit refresh must still fetch other-device changes.
                runtime.synchronize()
                assertEquals(listOf("/v1/sync/push", "/v1/sync/pull", "/v1/sync/pull"), server.requests.toList())
            } finally { release.countDown() }
        }
    }

    @Test fun writeDuringPullIsDeliveredByWaitingWorkerWithoutAnotherForegroundTick() = runBlocking {
        withRuntime { server, runtime, db ->
            server.requests.clear()
            val entered = CountDownLatch(1); val release = CountDownLatch(1)
            server.pauseNextPull = { entered.countDown(); check(release.await(10, TimeUnit.SECONDS)) }
            try {
                // Start this pass explicitly; the login's foreground Job may still be finishing.
                val first = async(start = CoroutineStart.UNDISPATCHED) { runtime.synchronize() }
                assertTrue(withContext(Dispatchers.IO) { entered.await(10, TimeUnit.SECONDS) })
                runtime.repositories("a@example.com").preferences.save(UserPreferences(cuisines = setOf("Chinese")))
                val worker = async(start = CoroutineStart.UNDISPATCHED) { runtime.synchronize(pendingOnly = true) }
                release.countDown()
                assertTrue(first.await())
                assertTrue(worker.await())
                assertTrue(db.accountDao().pending("a@example.com").isEmpty())
                assertEquals(listOf("/v1/sync/pull", "/v1/sync/push", "/v1/sync/pull"), server.requests.toList())
                assertEquals(setOf("Chinese"), accountJson.decodeFromJsonElement<UserPreferences>(server.events["a@example.com"]!!.last().payload!!).cuisines)
            } finally { release.countDown() }
        }
    }

    @Test fun pullStillRejectsRevokedSessionWithoutSeparateIdentityRequest() = runBlocking {
        withRuntime { server, runtime, _ ->
            synchronized(server) { server.sessions.clear() }
            server.requests.clear()
            runtime.synchronize()
            assertNull(runtime.state.value.session)
            assertEquals("SESSION_INVALID", runtime.state.value.error)
            assertEquals(listOf("/v1/sync/pull"), server.requests.toList())
        }
    }

    @Test fun twoDevicesConvergeAfterOfflineWritesLostResponseAndDeletion() = runBlocking {
        val server = Server()
        val api = AccountApi("https://fixture.invalid/", OkHttpClient.Builder().addInterceptor(server).build())
        val databases = List(2) { Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build() }
        val names = List(2) { "account-sync-test-${UUID.randomUUID()}" }
        val runtimes = databases.mapIndexed { i, db -> AccountRuntime(context, api, db, SessionVault(context, names[i]), {}) }
        try {
            val first = runtimes[0]; val second = runtimes[1]
            signIn(first, "a@example.com"); signIn(second, "a@example.com")
            server.online = false
            val repo = first.repositories("a@example.com")
            repo.browseHistory.record("soup", "newer-visit", 200)
            second.repositories("a@example.com").browseHistory.record("soup", "older-offline-visit", 100)
            repo.preferences.save(UserPreferences(time = "Under 10 min"))
            repo.shopping.change(ShoppingChange.Add(listOf(manualShoppingEntry("Onion", "2"))))
            val saved = personal()
            repo.personal.save(saved, true)
            repo.favorites.save(saved.original.recipe)
            first.synchronize()
            assertTrue(databases[0].accountDao().pending("a@example.com").isNotEmpty())
            server.loseNextPushResponse = true
            server.online = true
            first.synchronize(); first.synchronize(); second.synchronize()
            first.synchronize()
            assertEquals(200L, repo.browseHistory.observe().first()["soup"])
            assertEquals(200L, second.repositories("a@example.com").browseHistory.observe().first()["soup"])
            assertEquals("Under 10 min", second.repositories("a@example.com").preferences.get().time)
            assertEquals(1, second.repositories("a@example.com").shopping.observe().first().size)
            assertEquals(saved, second.repositories("a@example.com").personal.get(saved.id))
            val secondRepo = second.repositories("a@example.com")
            secondRepo.personal.save(saved.copy(recipe = saved.recipe.copy(title = "Renamed soup")), false)
            second.synchronize(); first.synchronize()
            assertEquals("Renamed soup", repo.personal.get(saved.id)!!.recipe.title)
            assertEquals("Soup", repo.favorites.getById("soup")!!.recipe.title)
            val eventsBefore = server.events["a@example.com"]!!.size
            first.synchronize()
            assertEquals(eventsBefore, server.events["a@example.com"]!!.size)
            repo.shopping.change(ShoppingChange.ClearAll)
            repo.personal.remove(saved.id)
            first.synchronize(); second.synchronize()
            assertTrue(second.repositories("a@example.com").shopping.observe().first().isEmpty())
            assertNull(secondRepo.personal.get(saved.id))
            assertNotNull(secondRepo.favorites.getById("soup"))
        } finally {
            runtimes.forEach { it.close() }; databases.forEach { it.close() }; names.forEach { context.deleteSharedPreferences(it) }
        }
    }

    @Test fun offlineLogoutKeepsOldQueueAndSwitchingNeverSendsItAsAnotherUser() = runBlocking {
        val server = Server()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val name = "account-switch-test-${UUID.randomUUID()}"
        val vault = SessionVault(context, name)
        val runtime = AccountRuntime(context, AccountApi("https://fixture.invalid/", OkHttpClient.Builder().addInterceptor(server).build()), db, vault, {})
        try {
            signIn(runtime, "a@example.com")
            val token = runtime.state.value.session!!.token
            server.online = false
            runtime.repositories("a@example.com").preferences.save(UserPreferences(cuisines = setOf("Chinese")))
            withContext(Dispatchers.Main) { runtime.signOut() }
            withTimeout(10_000) { runtime.state.first { it.session == null && !it.busy } }
            assertNull(vault.read().session)
            assertTrue(token in vault.read().revocations)
            server.online = true
            runtime.synchronize(pendingOnly = true)
            assertFalse(server.sessions.containsKey(token))
            signIn(runtime, "b@example.com")
            assertTrue(db.accountDao().pending("a@example.com").isNotEmpty())
            assertTrue(server.events["b@example.com"].isNullOrEmpty())
            assertEquals(UserPreferences(), runtime.repositories("b@example.com").preferences.get())
            assertFalse(server.sessions.containsKey(token))
            withContext(Dispatchers.Main) { runtime.signOut() }
            withTimeout(10_000) { runtime.state.first { it.session == null && !it.busy } }
            signIn(runtime, "a@example.com")
            assertTrue(db.accountDao().pending("a@example.com").isEmpty())
            assertEquals(setOf("Chinese"), runtime.repositories("a@example.com").preferences.get().cuisines)
        } finally { runtime.close(); db.close(); context.deleteSharedPreferences(name) }
    }

    @Test fun invalidRemoteRecordDoesNotAdvanceCursorOrPoisonLocalData() = runBlocking {
        val server = Server()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val name = "account-invalid-test-${UUID.randomUUID()}"
        val runtime = AccountRuntime(context, AccountApi("https://fixture.invalid/", OkHttpClient.Builder().addInterceptor(server).build()), db, SessionVault(context, name), {})
        try {
            signIn(runtime, "a@example.com")
            synchronized(server) {
                server.events.getOrPut("a@example.com") { mutableListOf() }.add(SyncRecord("preferences", "settings",
                    buildJsonObject { put("specialRequirements", buildJsonArray { add("NOT_A_SUPPORTED_REQUIREMENT") }) }, 1))
            }
            runtime.synchronize()
            assertEquals(SyncPhase.ERROR, runtime.sync.value.phase)
            assertEquals(0L, db.accountDao().sync("a@example.com")!!.cursor)
            assertEquals(UserPreferences(), runtime.repositories("a@example.com").preferences.get())
        } finally { runtime.close(); db.close(); context.deleteSharedPreferences(name) }
    }

    @Test fun personalConflictRetainsEditsAndDoesNotBlockOtherRecords() = runBlocking {
        withRuntime { server, runtime, db ->
            val repo = AccountRepositories(db, "a@example.com")
            val saved = personal()
            repo.personal.save(saved, true)
            repo.preferences.save(UserPreferences(cuisines = setOf("Chinese")))
            server.rejectPersonalId = saved.id
            assertTrue(runtime.synchronize())
            assertEquals("PERSONAL_RECIPE_NAME_CONFLICT", repo.personal.get(saved.id)!!.syncError)
            assertEquals(saved.recipe, repo.personal.get(saved.id)!!.recipe)
            assertTrue(db.accountDao().pending("a@example.com").isEmpty())
            assertTrue(server.events["a@example.com"]!!.any { it.kind == "preferences" })
            assertFalse(server.events["a@example.com"]!!.any { it.kind == "personal_recipe" })
            assertEquals(SyncPhase.ERROR, runtime.sync.value.phase)
            repo.personal.save(saved.copy(recipe = saved.recipe.copy(title = "Unique soup")), false)
            server.rejectPersonalId = null
            runtime.synchronize()
            assertTrue(db.accountDao().blocked("a@example.com").first().isEmpty())
            assertNull(repo.personal.get(saved.id)!!.syncError)
            assertTrue(server.events["a@example.com"]!!.any { it.kind == "personal_recipe" })
        }
    }

    @Test fun upgradedAccountReplaysEarlierPersonalRecordsExactlyOnce() = runBlocking {
        withRuntime { server, runtime, db ->
            val saved = personal()
            server.seed("a@example.com", "personal_recipe", saved.id,
                accountJson.parseToJsonElement(PersonalRecipeCodec.encode(saved)).jsonObject)
            db.accountDao().setSync(AccountSync("a@example.com", cursor = 90, lastSuccess = 1, syncVersion = 1))
            server.pullQueries.clear()
            runtime.synchronize()
            assertEquals(saved, AccountRepositories(db, "a@example.com").personal.get(saved.id))
            assertEquals(ACCOUNT_SYNC_VERSION, db.accountDao().sync("a@example.com")!!.syncVersion)
            runtime.synchronize()
            assertEquals(listOf("cursor=0&syncVersion=$ACCOUNT_SYNC_VERSION",
                "cursor=1&syncVersion=$ACCOUNT_SYNC_VERSION"), server.pullQueries.toList())
        }
    }

    @Test fun mealPlanReplaysV2CursorAndKeepsPendingEditsAccountScoped() = runBlocking {
        withRuntime { server, runtime, db ->
            val owner = "a@example.com"
            val recipe = personal().recipe
            val slot = MealSlot.parse("2026-11-24:DINNER")
            val meal = MealPlanPayload(RecipeSnapshotCodec.encode(recipe))
            server.seed(owner, MEAL_PLAN_KIND, slot.id,
                accountJson.encodeToJsonElement(MealPlanPayload.serializer(), meal).jsonObject)
            db.accountDao().setSync(AccountSync(owner, cursor = 90, syncVersion = 2))
            server.pullQueries.clear()
            assertTrue(runtime.synchronize())
            assertEquals(listOf("cursor=0&syncVersion=$ACCOUNT_SYNC_VERSION"), server.pullQueries.toList())

            val plan = AccountRepositories(db, owner).mealPlan
            assertEquals(recipe, plan.observe().first()[slot])
            assertTrue(AccountRepositories(db, "b@example.com").mealPlan.observe().first().isEmpty())
            assertEquals(MealPlanUpdate.CONFLICT, plan.update(slot, null, recipe.copy(title = "Stale replacement")))
            assertEquals(MealPlanUpdate.SAVED, plan.update(slot, recipe, null))
            assertEquals(MealPlanUpdate.UNCHANGED, plan.update(slot, recipe, null))
            assertTrue(plan.observe().first().isEmpty())
            assertEquals(1, db.accountDao().pending(owner).count { it.kind == MEAL_PLAN_KIND })
            assertTrue(runtime.synchronize())
            assertNull(server.events.getValue(owner).last().payload)
            assertTrue(plan.observe().first().isEmpty())
        }
    }
}
