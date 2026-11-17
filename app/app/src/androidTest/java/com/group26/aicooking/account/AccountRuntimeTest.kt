package com.group26.aicooking.account

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.local.AppDatabase
import com.group26.aicooking.domain.model.*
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

/** Exercises Retrofit, encrypted sessions, actual Room and synchronization without live accounts. */
class AccountRuntimeTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private class Server : Interceptor {
        @Volatile var online = true
        @Volatile var loseNextPushResponse = false
        private var version = 0L
        val sessions = mutableMapOf<String, String>()
        val events = mutableMapOf<String, MutableList<SyncRecord>>()
        private val operations = mutableSetOf<Pair<String, String>>()
        @Synchronized override fun intercept(chain: Interceptor.Chain): Response {
            if (!online) throw IOException("Offline fixture")
            val request = chain.request()
            val token = request.header("Authorization")?.removePrefix("Bearer ")
            val user = sessions[token]
            val input = request.body?.let { body -> Buffer().also { body.writeTo(it) }.readUtf8() }
                ?.let { accountJson.parseToJsonElement(it).jsonObject } ?: buildJsonObject {}
            var status = 200
            val result: JsonObject = when (request.url.encodedPath) {
                "/v1/auth/login" -> {
                    val email = input.getValue("email").jsonPrimitive.content
                    val newToken = UUID.randomUUID().toString()
                    sessions[newToken] = email
                    accountJson.encodeToJsonElement(AccountSession(email, email, newToken, System.currentTimeMillis() / 1000 + 86400)).jsonObject
                }
                "/v1/auth/logout" -> { sessions.remove(token); buildJsonObject { put("ok", true) } }
                else -> if (user == null) { status = 401; buildJsonObject { put("detail", "SESSION_INVALID") } }
                else when (request.url.encodedPath) {
                    "/v1/auth/me" -> buildJsonObject { put("userId", user) }
                    "/v1/sync/push" -> {
                        val batch = accountJson.decodeFromJsonElement<PushRequest>(input)
                        val history = events.getOrPut(user) { mutableListOf() }
                        val acknowledgements = batch.operations.map { op ->
                            val current = history.lastOrNull { it.kind == op.kind && it.recordId == op.recordId }
                            if (operations.add(user to op.operationId) && !(op.insertOnly && current != null))
                                history += SyncRecord(op.kind, op.recordId, op.payload, ++version)
                            Acknowledgement(op.operationId, history.last { it.kind == op.kind && it.recordId == op.recordId })
                        }
                        if (loseNextPushResponse) { loseNextPushResponse = false; throw IOException("Accepted but response lost") }
                        accountJson.encodeToJsonElement(PushResponse(acknowledgements)).jsonObject
                    }
                    "/v1/sync/pull" -> {
                        val cursor = request.url.queryParameter("cursor")!!.toLong()
                        val changes = events[user].orEmpty().filter { it.version > cursor }
                        accountJson.encodeToJsonElement(PullResponse(changes, changes.lastOrNull()?.version ?: cursor, false)).jsonObject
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
            repo.preferences.save(UserPreferences(time = "Under 10 min"))
            repo.shopping.change(ShoppingChange.Add(listOf(manualShoppingEntry("Onion", "2"))))
            first.synchronize()
            assertTrue(databases[0].accountDao().pending("a@example.com").isNotEmpty())
            server.loseNextPushResponse = true
            server.online = true
            first.synchronize(); first.synchronize(); second.synchronize()
            assertEquals("Under 10 min", second.repositories("a@example.com").preferences.get().time)
            assertEquals(1, second.repositories("a@example.com").shopping.observe().first().size)
            val eventsBefore = server.events["a@example.com"]!!.size
            first.synchronize()
            assertEquals(eventsBefore, server.events["a@example.com"]!!.size)
            repo.shopping.change(ShoppingChange.ClearAll)
            first.synchronize(); second.synchronize()
            assertTrue(second.repositories("a@example.com").shopping.observe().first().isEmpty())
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
}
