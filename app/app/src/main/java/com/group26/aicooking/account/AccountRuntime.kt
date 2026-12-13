package com.group26.aicooking.account

import android.content.Context
import androidx.room.withTransaction
import androidx.work.*
import com.group26.aicooking.ai.AI_USAGE_NOTICE
import com.group26.aicooking.ai.AiFailure
import com.group26.aicooking.ai.AiGatewayClient
import com.group26.aicooking.ai.AiReply
import com.group26.aicooking.ai.AiRequest
import com.group26.aicooking.ai.COOKING_SESSION_PROMPT_VERSION
import com.group26.aicooking.ai.RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION
import com.group26.aicooking.ai.RECIPE_STEPS_PROMPT_VERSION
import com.group26.aicooking.ai.BILINGUAL_PROMPT_SUFFIX
import com.group26.aicooking.ai.PREPARATION_CHECKLIST_PROMPT_VERSION
import com.group26.aicooking.data.local.AppDatabase
import com.group26.aicooking.data.local.RecipeSnapshotCodec
import com.group26.aicooking.data.local.PersonalRecipeCodec
import com.group26.aicooking.domain.model.CookingHistory
import com.group26.aicooking.domain.model.MealSlot
import com.group26.aicooking.domain.model.SavedIngredientSearch
import com.group26.aicooking.domain.model.ShoppingEntry
import com.group26.aicooking.domain.model.UserPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AccountState(val loading: Boolean = true, val session: AccountSession? = null, val epoch: Long = 0,
    val busy: Boolean = false, val error: String? = null, val info: String? = null, val needsPreferenceSetup: Boolean = false)
enum class SyncPhase { IDLE, SYNCING, SYNCED, PENDING, OFFLINE, ERROR }
data class SyncState(val phase: SyncPhase = SyncPhase.IDLE, val pending: Int = 0, val lastSuccess: Long = 0, val error: String? = null)

class AccountRuntime internal constructor(context: Context,
    private val api: AccountApi = AccountApi(),
    val database: AppDatabase = AppDatabase.getInstance(context.applicationContext),
    private val vault: SessionVault = SessionVault(context.applicationContext),
    private val enqueueWork: (() -> Unit)? = null,
) {
    private val context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var contents = VaultContents()
    private val vaultLock = Mutex()
    private val dao = database.accountDao()
    private val mutable = MutableStateFlow(AccountState())
    val state = mutable.asStateFlow()
    private val syncMutable = MutableStateFlow(SyncState())
    val sync = syncMutable.asStateFlow()
    private val syncLock = Mutex()
    @Volatile private var syncGeneration = 0L
    private var lastSyncToken: String? = null
    private var lastSyncResult = true
    private var pendingObserver: Job? = null
    private var foregroundSync: Job? = null

    init {
        scope.launch {
            try {
                contents = withContext(Dispatchers.IO) { vault.read() }
                val restored = contents.session?.takeUnless { it.expired() }
                if (restored == null && contents.session != null) persist { it.copy(session = null) }
                mutable.value = AccountState(loading = false, session = restored,
                    needsPreferenceSetup = restored != null && restored.userId in contents.pendingPreferenceSetup)
                observePending(restored)
                schedule()
                requestSync()
            } catch (_: Exception) { mutable.value = AccountState(loading = false, error = "LOCAL_STORAGE") }
        }
    }
    private suspend fun persist(transform: (VaultContents) -> VaultContents) = vaultLock.withLock {
        val next = transform(contents)
        withContext(Dispatchers.IO) { vault.write(next) }
        contents = next
    }
    private fun observePending(session: AccountSession?) {
        pendingObserver?.cancel()
        syncMutable.value = SyncState()
        if (session == null) return
        pendingObserver = scope.launch {
            val last = dao.sync(session.userId)?.lastSuccess ?: 0
            if (state.value.session?.token != session.token) return@launch
            syncMutable.update { it.copy(lastSuccess = last) }
            dao.pendingCount(session.userId).collect { count ->
                if (state.value.session?.token == session.token) syncMutable.update {
                    it.copy(pending = count, phase = if (count > 0 && it.phase in setOf(SyncPhase.IDLE, SyncPhase.SYNCED)) SyncPhase.PENDING else it.phase)
                }
            }
        }
    }
    private fun operation(block: suspend () -> Unit) {
        if (state.value.busy || state.value.loading) return
        mutable.update { it.copy(busy = true, error = null, info = null) }
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutable.update { it.copy(error = (e as? AccountFailure)?.code ?: if (e is IOException) "NETWORK" else "LOCAL_STORAGE") } }
            finally { mutable.update { it.copy(busy = false) } }
        }
    }
    fun clearMessage() { mutable.update { it.copy(error = null, info = null) } }
    fun requestCode(email: String, purpose: String, receive: (CodeReply) -> Unit) = operation {
        val response = api.post("auth/code", buildJsonObject { put("email", email.trim()); put("purpose", purpose) })
        receive(accountJson.decodeFromJsonElement(response))
    }
    fun authenticate(email: String, password: String, challenge: String? = null, code: String = "", reset: Boolean = false) = operation {
        val path = if (reset) "password-reset" else if (challenge != null) "register" else "login"
        val response = api.post("auth/$path", buildJsonObject {
            put("email", email.trim()); put("password", password)
            if (challenge != null) { put("challengeId", challenge); put("code", code) }
        })
        if (reset) mutable.update { it.copy(info = "PASSWORD_RESET") }
        else {
            val session = accountJson.decodeFromJsonElement<AccountSession>(response)
            require(session.userId.isNotBlank() && session.token.isNotBlank() && !session.expired())
            persist {
                it.copy(session = session, pendingPreferenceSetup = if (challenge != null)
                    it.pendingPreferenceSetup + session.userId else it.pendingPreferenceSetup)
            }
            mutable.update { it.copy(session = session, epoch = it.epoch + 1,
                needsPreferenceSetup = session.userId in contents.pendingPreferenceSetup) }
            observePending(session)
            requestSync()
        }
    }
    internal suspend fun finishPreferenceSetup(session: AccountSession) {
        requireCurrentSession(session)
        persist { it.copy(pendingPreferenceSetup = it.pendingPreferenceSetup - session.userId) }
        mutable.update { if (it.session?.token == session.token) it.copy(needsPreferenceSetup = false) else it }
    }

    fun signOut() = operation {
        val previous = state.value.session ?: return@operation
        foregroundSync?.cancel()
        persist { it.copy(session = null, revocations = (it.revocations + previous.token).distinct()) }
        mutable.update { it.copy(session = null, epoch = it.epoch + 1, needsPreferenceSetup = false) }
        observePending(null)
        schedule()
    }
    private suspend fun expire(session: AccountSession) {
        if (state.value.session?.token != session.token) return
        persist { if (it.session?.token == session.token) it.copy(session = null) else it }
        if (state.value.session?.token != session.token) return
        mutable.update { it.copy(session = null, epoch = it.epoch + 1, error = "SESSION_INVALID", needsPreferenceSetup = false) }
        observePending(null)
    }
    fun repositories(ownerId: String) = AccountRepositories(database, ownerId) { schedule(); requestSync() }

    internal suspend fun aiStatus(session: AccountSession): AccountAiStatus {
        requireCurrentSession(session)
        try {
            return api.aiStatus(session.token).also { requireCurrentSession(session) }
        } catch (error: AccountFailure) {
            requireCurrentSession(session)
            if (error.status == 401 && error.code == "SESSION_INVALID") {
                withContext(Dispatchers.Main.immediate) { expire(session) }
            }
            throw error
        }
    }

    internal fun cookingClient(session: AccountSession, otherFeatures: AiGatewayClient, bilingual: Boolean = false): AiGatewayClient =
        object : AiGatewayClient by otherFeatures {
            override val label = "Account AI"
            private val suffix = if (bilingual) BILINGUAL_PROMPT_SUFFIX else ""
            override val cookingPromptVersion = COOKING_SESSION_PROMPT_VERSION + suffix
            override val cookingVisionEnabled = true
            override val ingredientPromptVersion = RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION + suffix
            override val cookieRecipeSearch = true
            override val recipeStepsPromptVersion = RECIPE_STEPS_PROMPT_VERSION + suffix
            override val checklistPromptVersion = PREPARATION_CHECKLIST_PROMPT_VERSION + suffix
            override fun checkChecklistConfiguration() = Unit
            override suspend fun askCooking(request: AiRequest): AiReply = completeAiAs(session, request)
            override suspend fun prepareChecklist(request: AiRequest): AiReply = completeAiAs(session, request)
            override suspend fun extractIngredients(request: AiRequest): AiReply = completeAiAs(session, request)
            override suspend fun interpretIngredients(request: AiRequest): AiReply = completeAiAs(session, request)
            override suspend fun prepareRecipe(request: AiRequest): AiReply = completeAiAs(session, request)
        }

    private fun requireCurrentSession(session: AccountSession) {
        if (state.value.session?.token != session.token) throw CancellationException("Account changed")
    }

    private suspend fun completeAiAs(session: AccountSession, request: AiRequest): AiReply {
        requireCurrentSession(session)
        if (session.expired()) {
            withContext(Dispatchers.Main.immediate) { expire(session) }
            throw AiFailure("SESSION_INVALID", "Your session expired. Sign in again.")
        }
        try {
            return api.completeAi(session.token, request).also { requireCurrentSession(session) }
        } catch (error: AccountFailure) {
            requireCurrentSession(session)
            if (error.status == 401 && error.code == "SESSION_INVALID") {
                withContext(Dispatchers.Main.immediate) { expire(session) }
                throw AiFailure("SESSION_INVALID", "Your session expired. Sign in again.")
            }
            if (request.operation == "extractIngredients") {
                when {
                    error.status == 404 || error.code == "AI_DISABLED" ->
                        throw AiFailure("AI_UNAVAILABLE", "AI search is unavailable. You can add ingredients and search manually.")
                    error.code == "INVALID_INPUT" || error.code == "REQUEST_TOO_LARGE" ->
                        throw AiFailure(error.code, "Check your description and try again.")
                }
            }
            if (request.operation == "prepareRecipe" && (error.status == 404 || error.code == "AI_DISABLED"))
                throw AiFailure("AI_UNAVAILABLE", "AI step organization is unavailable. Continue reviewing the original steps.")
            throw accountAiFailure(error)
        } catch (error: IOException) {
            requireCurrentSession(session)
            if (error is AiFailure) throw error
            val timedOut = error is java.io.InterruptedIOException
            throw AiFailure(if (timedOut) "AI_TIMEOUT" else "NETWORK",
                (if (timedOut) "The AI request timed out." else "Could not reach the AI service.") + " $AI_USAGE_NOTICE", true)
        }
    }
    fun requestSync() {
        if (foregroundSync?.isActive == true || state.value.loading) return
        if (state.value.session == null && contents.revocations.isEmpty()) return
        foregroundSync = scope.launch { synchronize() }
    }
    private fun schedule() {
        if (enqueueWork != null) { enqueueWork.invoke(); return }
        val request = OneTimeWorkRequestBuilder<AccountSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        // Append so a write racing the end of an existing worker cannot lose its wakeup.
        WorkManager.getInstance(context).enqueueUniqueWork("account-sync", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
    private suspend fun applyRemote(owner: String, record: SyncRecord) {
        require(record.version > 0 && record.recordId.isNotBlank())
        require(record.kind in setOf("favorite", "preferences", "shopping_entry", "shopping_group", "personal_recipe",
            MEAL_PLAN_KIND, BROWSE_HISTORY_KIND, COOKING_HISTORY_KIND, SEARCH_TEMPLATE_KIND, RECIPE_FEEDBACK_KIND))
        if (record.kind in setOf(BROWSE_HISTORY_KIND, COOKING_HISTORY_KIND, RECIPE_FEEDBACK_KIND))
            require(record.payload != null)
        if (record.kind == MEAL_PLAN_KIND) MealSlot.parse(record.recordId)
        // Validate before committing a cursor: malformed remote data must not break local observers.
        record.payload?.let { payload ->
            when (record.kind) {
                SEARCH_TEMPLATE_KIND -> require(accountJson.decodeFromJsonElement<SavedIngredientSearch>(payload).id == record.recordId)
                RECIPE_FEEDBACK_KIND -> accountJson.decodeFromJsonElement<RecipeFeedbackPayload>(payload)
                BROWSE_HISTORY_KIND -> accountJson.decodeFromJsonElement<BrowseHistoryPayload>(payload)
                COOKING_HISTORY_KIND -> accountJson.decodeFromJsonElement<CookingHistory>(payload).also {
                    require(it.lastStartedAt > 0 || it.lastCompletedAt > 0)
                }
                MEAL_PLAN_KIND -> accountJson.decodeFromJsonElement<MealPlanPayload>(payload).recipe()
                "personal_recipe" -> require(PersonalRecipeCodec.decode(payload.toString()).id == record.recordId)
                "favorite" -> {
                    val data = accountJson.decodeFromJsonElement<FavoritePayload>(payload)
                    val recipe = RecipeSnapshotCodec.decodeSaved(data.recipeSnapshotJson, data.savedAtEpochMillis).recipe
                    require(recipe.id == record.recordId && recipe.title.isNotBlank())
                }
                "preferences" -> {
                    require(record.recordId == "settings")
                    accountJson.decodeFromJsonElement<UserPreferences>(payload)
                }
                "shopping_entry" -> {
                    val entry = accountJson.decodeFromJsonElement<ShoppingEntry>(payload)
                    require(entry.id == record.recordId && entry.key.isNotEmpty())
                }
                "shopping_group" -> accountJson.decodeFromJsonElement<GroupPayload>(payload)
            }
        }
        val previous = dao.remote(owner, record.kind, record.recordId)
        if (previous == null || record.version > previous.version)
            dao.put(AccountRecord(owner, record.kind, record.recordId, record.payload?.toString(), record.version))
    }
    /** Waiting callers reuse a completed pass, unless a late write still needs delivery. */
    suspend fun synchronize(pendingOnly: Boolean = false): Boolean {
        val requestedGeneration = syncGeneration
        return syncLock.withLock {
            state.first { !it.loading }
            val session = state.value.session
            val hasPending = contents.revocations.isNotEmpty() ||
                (session != null && dao.pending(session.userId).isNotEmpty())
            if (pendingOnly && !hasPending) return@withLock true
            if (requestedGeneration != syncGeneration && lastSyncToken == session?.token &&
                (!hasPending || !lastSyncResult)) return@withLock lastSyncResult
            synchronizeSession(session).also { result ->
                lastSyncToken = session?.token
                lastSyncResult = result
                syncGeneration++
            }
        }
    }
    /** False means retryable transport failure; invalid records remain queued with a visible error. */
    private suspend fun synchronizeSession(session: AccountSession?): Boolean {
        fun current() = session != null && state.value.session?.token == session.token
        return try {
            for (token in contents.revocations.toList()) {
                api.post("auth/logout", token = token)
                withContext(Dispatchers.Main.immediate) { persist { it.copy(revocations = it.revocations - token) } }
            }
            if (session == null || !current()) return true
            if (session.expired()) { withContext(Dispatchers.Main.immediate) { expire(session) }; return true }
            syncMutable.update { it.copy(phase = SyncPhase.SYNCING, error = null) }
            val serverSyncVersion = if (dao.hasVersionedPending(session.userId)) api.maxSyncVersion(session.token) else 1
            while (current()) {
                val pending = dao.sendable(session.userId, serverSyncVersion)
                if (pending.isEmpty()) break
                var bytes = 0
                val batch = pending.takeWhile { row -> bytes += (row.payload?.toByteArray()?.size ?: 0) + 2048; bytes < 1_800_000 }
                check(batch.isNotEmpty())
                val operations = batch.map { SyncOperation(it.operationId, it.kind, it.recordId,
                    it.payload?.let { text -> accountJson.parseToJsonElement(text).jsonObject }, it.insertOnly) }
                val response = try { api.push(session.token, PushRequest(operations)) }
                catch (failure: AccountFailure) {
                    val rejected = operations.find { it.operationId == failure.operationId && it.recordId == failure.recordId && it.kind == "personal_recipe" }
                    if (failure.status == 409 && rejected != null && failure.code in setOf("PERSONAL_RECIPE_NAME_CONFLICT", "PERSONAL_RECIPE_DELETED", "PERSONAL_RECIPE_SOURCE_CHANGED")) {
                        // The server rejected the whole transaction. Block only this recipe, then deliver the others.
                        database.withTransaction { dao.blockPersonal(session.userId, rejected.recordId, failure.code) }
                        continue
                    }
                    throw failure
                }
                if (!current()) return true
                require(response.acknowledged.size == operations.size && response.acknowledged.map { it.operationId }.toSet() == operations.map { it.operationId }.toSet())
                database.withTransaction {
                    response.acknowledged.forEach { ack ->
                        val sent = operations.single { it.operationId == ack.operationId }
                        require(ack.record.kind == sent.kind && ack.record.recordId == sent.recordId)
                        applyRemote(session.userId, ack.record)
                        dao.acknowledge(session.userId, ack.operationId)
                    }
                }
            }
            while (current()) {
                val stored = dao.sync(session.userId) ?: AccountSync(session.userId)
                val previous = if (stored.syncVersion < ACCOUNT_SYNC_VERSION)
                    stored.copy(cursor = 0, syncVersion = ACCOUNT_SYNC_VERSION) else stored
                val response = api.pull(session.token, previous.cursor)
                if (!current()) return true
                require(response.cursor >= previous.cursor && (!response.hasMore || response.cursor > previous.cursor))
                require(response.changes.all { it.version > previous.cursor && it.version <= response.cursor })
                database.withTransaction {
                    response.changes.forEach { applyRemote(session.userId, it) }
                    dao.setSync(previous.copy(cursor = response.cursor,
                        lastSuccess = if (response.hasMore) previous.lastSuccess else System.currentTimeMillis()))
                }
                if (!response.hasMore) break
            }
            if (current()) {
                val blocked = dao.blocked(session.userId).first()
                syncMutable.update { it.copy(phase = if (blocked.isNotEmpty()) SyncPhase.ERROR else if (it.pending > 0) SyncPhase.PENDING else SyncPhase.SYNCED,
                    lastSuccess = System.currentTimeMillis(), error = blocked.firstOrNull()?.blockedReason) }
            }
            true
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if (current() && e is AccountFailure && e.status == 401) {
                withContext(Dispatchers.Main.immediate) { expire(checkNotNull(session)) }
                return true
            }
            val retry = e is IOException && (e !is AccountFailure || e.status == 429 || e.status >= 500)
            if (current()) syncMutable.update { it.copy(phase = if (retry) SyncPhase.OFFLINE else SyncPhase.ERROR,
                error = (e as? AccountFailure)?.code ?: "NETWORK") }
            !retry
        }
    }
    companion object {
        @Volatile private var instance: AccountRuntime? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: AccountRuntime(context).also { instance = it }
        }
    }
    internal fun close() { scope.cancel() }
}

internal const val AI_PROVIDER_AUTH_REJECTED_MESSAGE = "The model service rejected the server credentials. Contact the app administrator."

private fun accountAiFailure(error: AccountFailure): AiFailure = when (error.code) {
    AI_PROVIDER_AUTH_REJECTED -> AiFailure(error.code, AI_PROVIDER_AUTH_REJECTED_MESSAGE)
    "AI_USER_LIMIT" -> AiFailure(error.code, "Your daily AI limit has been reached.")
    "AI_PROJECT_LIMIT", "AI_PROVIDER_LIMIT" -> AiFailure(error.code, "The shared AI limit has been reached.")
    "AI_DUPLICATE_REQUEST" -> AiFailure(error.code, "This AI request was already submitted.")
    "INVALID_INPUT", "REQUEST_TOO_LARGE" -> AiFailure(error.code, "The AI request could not be submitted. Review the recipe and try again.")
    "AI_DISABLED" -> AiFailure(error.code, "Account AI is currently turned off. You can continue with the manual controls.")
    "AI_INVALID_RESPONSE" -> AiFailure(error.code, "The AI returned an invalid reply. $AI_USAGE_NOTICE")
    "AI_TIMEOUT" -> AiFailure(error.code, "The AI request timed out. $AI_USAGE_NOTICE", true)
    "AI_UPSTREAM_UNAVAILABLE" -> AiFailure(error.code, "The AI service could not answer. $AI_USAGE_NOTICE", true)
    else -> AiFailure("AI_UNAVAILABLE", "Account AI is currently unavailable. You can continue cooking with the manual controls.")
}

class AccountSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result =
        if (AccountRuntime.get(applicationContext).synchronize(pendingOnly = true)) Result.success() else Result.retry()
}
