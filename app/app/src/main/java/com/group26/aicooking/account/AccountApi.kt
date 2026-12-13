package com.group26.aicooking.account

import com.group26.aicooking.ai.AI_RESPONSE_LIMIT
import com.group26.aicooking.ai.RECIPE_STEPS_TIMEOUT_MS
import com.group26.aicooking.ai.BILINGUAL_PROMPT_SUFFIX
import com.group26.aicooking.ai.COOKING_SESSION_PROMPT_VERSION
import com.group26.aicooking.ai.COOKING_VISION_PROMPT_VERSION
import com.group26.aicooking.ai.COOKING_VISION_REQUEST_LIMIT
import com.group26.aicooking.ai.LEGACY_COOKING_PROMPT_VERSION
import com.group26.aicooking.ai.RECIPE_DISCOVERY_PROMPT_VERSION
import com.group26.aicooking.ai.RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION
import com.group26.aicooking.ai.RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION
import com.group26.aicooking.ai.AiFailure
import com.group26.aicooking.ai.AiReply
import com.group26.aicooking.ai.AiRequest
import com.group26.aicooking.ai.AiResponseParser
import com.group26.aicooking.ai.readAiBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.BufferedSink
import retrofit2.Retrofit
import retrofit2.Response
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.*
import okhttp3.MediaType.Companion.toMediaType
import java.io.IOException
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

const val ACCOUNT_BASE_URL = "https://bind.bestpresentapp.cn/group26-account/"
internal const val AI_PROVIDER_AUTH_REJECTED = "AI_PROVIDER_AUTH_REJECTED"
internal const val ACCOUNT_SYNC_VERSION = 6

@Serializable
class AccountSession(val userId: String, val email: String, val token: String, val expiresAt: Long) {
    override fun toString() = "AccountSession(userId=$userId, token=<redacted>)"
    fun expired() = expiresAt <= System.currentTimeMillis() / 1000
}
@Serializable data class CodeReply(val challengeId: String, val retryAfterSeconds: Int)
@Serializable enum class AccountAiConfiguration { CONFIGURED, EXPIRED, UNAVAILABLE }
@Serializable data class AccountAiVerification(val succeeded: Boolean, val checkedAt: Long, val errorCode: String? = null)
@Serializable data class AccountAiStatus(val configuration: AccountAiConfiguration, val verification: AccountAiVerification?)
class AccountFailure(val code: String, val status: Int = 0, val operationId: String? = null, val recordId: String? = null) : IOException(code)

internal interface AccountWireApi {
    @Streaming @POST("v1/ai/interpretIngredients") suspend fun interpretIngredients(@Header("Authorization") authorization: String,
        @Body body: RequestBody): Response<ResponseBody>
    @Streaming @POST("v1/ai/askCooking") suspend fun askCooking(@Header("Authorization") authorization: String,
        @Body body: RequestBody): Response<ResponseBody>
    @Streaming @POST("v1/ai/prepareChecklist") suspend fun prepareChecklist(@Header("Authorization") authorization: String,
        @Body body: RequestBody): Response<ResponseBody>
    @Streaming @POST("v1/ai/extractIngredients") suspend fun extractIngredients(@Header("Authorization") authorization: String,
        @Body body: RequestBody): Response<ResponseBody>
    @Streaming @POST("v1/ai/prepareRecipe") suspend fun prepareRecipe(@Header("Authorization") authorization: String,
        @Body body: RequestBody): Response<ResponseBody>
    @Streaming @POST("{path}") suspend fun post(@Path(value = "path", encoded = true) path: String,
        @Header("Authorization") authorization: String?, @Body body: JsonObject): Response<ResponseBody>
    @Streaming @GET("{path}") suspend fun get(@Path(value = "path", encoded = true) path: String,
        @Header("Authorization") authorization: String, @Query("cursor") cursor: Long? = null,
        @Query("syncVersion") syncVersion: Int? = null): Response<ResponseBody>
}

class AccountApi(baseUrl: String = ACCOUNT_BASE_URL, client: OkHttpClient = OkHttpClient()) {
    @Volatile private var legacyCookingOnly = false
    @Volatile private var legacyDiscoveryOnly = false
    private val http = client.newBuilder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(30, TimeUnit.SECONDS).build()
    private val retrofit = Retrofit.Builder().baseUrl(baseUrl).client(http)
        .addConverterFactory(accountJson.asConverterFactory("application/json".toMediaType())).build()
    private val wire = retrofit.create(AccountWireApi::class.java)
    private val aiWire by lazy { createAiWire(http.callTimeoutMillis.toLong()) }
    private val recipeStepsWire by lazy { createAiWire(RECIPE_STEPS_TIMEOUT_MS) }

    private fun createAiWire(timeoutMs: Long): AccountWireApi {
        // A one-shot AI request uses a fresh idle connection pool separate from account sync.
        val aiHttp = http.newBuilder().apply {
            connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            interceptors().add(0, Interceptor { chain ->
                val response = chain.proceed(chain.request())
                try {
                    val body = response.body ?: throw AiFailure("INVALID_RESPONSE", "The AI reply was empty.")
                    val type = body.contentType()
                    val bytes = body.use { readAiBody(it.byteStream(), it.contentLength()) }
                    response.newBuilder().body(bytes.toResponseBody(type)).build()
                } catch (error: Exception) {
                    response.close()
                    throw error
                }
            })
        }.build()
        return retrofit.newBuilder().client(aiHttp).build().create(AccountWireApi::class.java)
    }
    private suspend fun decode(response: Response<ResponseBody>): JsonObject = withContext(Dispatchers.IO) {
        if (!response.isSuccessful) {
            val error = response.errorBody()?.use { body ->
                val bytes = body.byteStream().readLimited(4096)
                runCatching { accountJson.parseToJsonElement(bytes.decodeToString()).jsonObject }.getOrNull()
            }
            throw AccountFailure(error?.get("detail")?.jsonPrimitive?.content ?: "HTTP_${response.code()}", response.code(),
                error?.get("operationId")?.jsonPrimitive?.content, error?.get("recordId")?.jsonPrimitive?.content)
        }
        response.body()?.use { body ->
            val bytes = body.byteStream().readLimited(4 * 1024 * 1024 + 1)
            if (bytes.size > 4 * 1024 * 1024) throw AccountFailure("RESPONSE_TOO_LARGE")
            accountJson.parseToJsonElement(bytes.decodeToString()).jsonObject
        } ?: throw AccountFailure("INVALID_RESPONSE")
    }
    suspend fun post(path: String, body: JsonObject = buildJsonObject {}, token: String? = null) =
        decode(wire.post("v1/$path", token?.let { "Bearer $it" }, body))

    internal suspend fun aiStatus(token: String): AccountAiStatus = accountJson.decodeFromJsonElement(
        AccountAiStatus.serializer(), decode(wire.get("v1/ai/status", "Bearer $token")))

    internal suspend fun maxSyncVersion(token: String): Int = try {
        val health = decode(wire.get("health", "Bearer $token"))
        health["maxSyncVersion"]?.jsonPrimitive?.intOrNull ?: 1
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        1
    }

    internal suspend fun completeAi(token: String, request: AiRequest): AiReply {
        val vision = request.operation == "askCooking" &&
            request.promptVersion.removeSuffix(BILINGUAL_PROMPT_SUFFIX) == COOKING_VISION_PROMPT_VERSION
        if (request.operation == "extractIngredients" &&
            request.promptVersion.removeSuffix(BILINGUAL_PROMPT_SUFFIX) == RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION) {
            val health = decode(wire.get("health", "Bearer $token"))
            if ((health["maxDiscoveryVersion"]?.jsonPrimitive?.intOrNull ?: 2) < 3) {
                val version = RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION +
                    if (request.promptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX)) BILINGUAL_PROMPT_SUFFIX else ""
                val compatible = completeAi(token, request.copy(promptVersion = version))
                AiResponseParser.discovery(compatible, request.input.getValue("description").jsonPrimitive.content)
                // The lower version's envelope and fields have already been checked. Adapt for this local request only.
                return compatible.copy(promptVersion = request.promptVersion, content = buildJsonObject {
                    compatible.content.forEach { (key, value) -> put(key, value) }
                    if ("flavors" !in compatible.content) put("flavors", JsonArray(emptyList()))
                    put("priorityIngredients", JsonArray(emptyList()))
                    put("excludedIngredients", JsonArray(emptyList()))
                })
            }
        }
        if (legacyDiscoveryOnly && request.operation == "extractIngredients" &&
            request.promptVersion.startsWith(RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION))
            return completeLegacyDiscovery(token, request)
        if (!vision && legacyCookingOnly && request.operation == "askCooking" &&
            request.promptVersion.startsWith(COOKING_SESSION_PROMPT_VERSION))
            return completeLegacyCooking(token, request)
        val bytes = AiResponseParser.json.encodeToString(AiRequest.serializer(), request).toByteArray()
        val requestLimit = if (vision) COOKING_VISION_REQUEST_LIMIT else AI_RESPONSE_LIMIT
        if (bytes.size > requestLimit) throw AiFailure("REQUEST_TOO_LARGE", "The AI request is too large. Your input is kept.")
        val body = object : RequestBody() {
            override fun contentType() = "application/json".toMediaType()
            override fun contentLength() = bytes.size.toLong()
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
        }
        val response = when (request.operation) {
            "askCooking" -> aiWire.askCooking("Bearer $token", body)
            "prepareChecklist" -> aiWire.prepareChecklist("Bearer $token", body)
            "extractIngredients" -> aiWire.extractIngredients("Bearer $token", body)
            "interpretIngredients" -> aiWire.interpretIngredients("Bearer $token", body)
            "prepareRecipe" -> recipeStepsWire.prepareRecipe("Bearer $token", body)
            else -> throw AiFailure("OPERATION_NOT_AVAILABLE", "This AI feature is unavailable.")
        }
        if (!response.isSuccessful) {
            if (vision && response.code() == 422) {
                response.errorBody()?.close()
                throw AiFailure("VISION_NOT_SUPPORTED", "Photo analysis is unavailable on this server. Your photo and question are kept.")
            }
            if (response.code() == 422 && request.operation == "extractIngredients" &&
                request.promptVersion.startsWith(RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION)) {
                response.errorBody()?.close()
                return completeLegacyDiscovery(token, request).also { legacyDiscoveryOnly = true }
            }
            if (response.code() == 422 && request.operation == "askCooking" &&
                request.promptVersion.startsWith(COOKING_SESSION_PROMPT_VERSION)) {
                response.errorBody()?.close()
                return completeLegacyCooking(token, request).also { legacyCookingOnly = true }
            }
            decode(response)
        }
        return withContext(Dispatchers.IO) {
            val raw = response.body()?.use {
                try { it.bytes().decodeToString(throwOnInvalidSequence = true) }
                catch (_: java.nio.charset.CharacterCodingException) { throw AiFailure("INVALID_RESPONSE", "The AI reply was invalid.") }
            } ?: throw AiFailure("INVALID_RESPONSE", "The AI reply was empty.")
            AiResponseParser.envelope(raw, request).also {
                if (request.operation == "askCooking") {
                    val fields = mutableSetOf("message", "proposedAction")
                    if (request.promptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX)) fields += "messageZh"
                    if (request.promptVersion.startsWith(COOKING_SESSION_PROMPT_VERSION)) fields += "memoryQuotes"
                    if (it.content.keys != fields ||
                        (!request.promptVersion.startsWith(COOKING_SESSION_PROMPT_VERSION) &&
                            it.content["proposedAction"] != JsonNull))
                        throw AiFailure("INVALID_RESPONSE", "The AI reply was invalid.")
                    AiResponseParser.answer(it, request.context.stepId.orEmpty(),
                        request.input.getValue("question").jsonPrimitive.content)
                }
            }
        }
    }

    private suspend fun completeLegacyDiscovery(token: String, request: AiRequest): AiReply {
        val legacy = request.copy(promptVersion = RECIPE_DISCOVERY_PROMPT_VERSION +
            if (request.promptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX)) BILINGUAL_PROMPT_SUFFIX else "")
        val reply = completeAi(token, legacy)
        AiResponseParser.discovery(reply, request.input.getValue("description").jsonPrimitive.content)
        return reply.copy(promptVersion = request.promptVersion)
    }

    private suspend fun completeLegacyCooking(token: String, request: AiRequest): AiReply {
        val legacy = request.copy(promptVersion = LEGACY_COOKING_PROMPT_VERSION +
            if (request.promptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX)) BILINGUAL_PROMPT_SUFFIX else "",
            input = legacyCookingInput(request.input))
        val reply = completeAi(token, legacy)
        return reply.copy(promptVersion = request.promptVersion, content = buildJsonObject {
            reply.content.forEach { (key, value) -> put(key, value) }
            putJsonArray("memoryQuotes") { }
        })
    }
    suspend fun push(token: String, request: PushRequest): PushResponse = accountJson.decodeFromJsonElement(
        post("sync/push", accountJson.encodeToJsonElement(request).jsonObject, token))
    suspend fun pull(token: String, cursor: Long): PullResponse = accountJson.decodeFromJsonElement(
        decode(wire.get("v1/sync/pull", "Bearer $token", cursor, ACCOUNT_SYNC_VERSION)))
}

internal fun legacyCookingInput(input: JsonObject): JsonObject {
    val recent = input.getValue("history").jsonArray
    val recentTexts = recent.map { it.jsonObject.getValue("text").jsonPrimitive.content }.toSet()
    val older = mutableListOf<String>()
    fun add(text: String) {
        if (text.isNotBlank() && recentTexts.none { it.contains(text) } && text !in older && older.size < 3) older += text
    }
    input["userNotes"]?.jsonArray?.asReversed()?.forEach { add(it.jsonObject.getValue("quote").jsonPrimitive.content) }
    input["earlierUserTurns"]?.jsonArray?.asReversed()?.forEach { add(it.jsonObject.getValue("text").jsonPrimitive.content) }
    val originalQuestion = input.getValue("question").jsonPrimitive.content
    val statements = (input["userNotes"]?.jsonArray.orEmpty().asReversed().map {
        it.jsonObject.getValue("quote").jsonPrimitive.content
    } + recent.asReversed().mapNotNull {
        it.jsonObject.takeIf { row -> row.getValue("role") == JsonPrimitive("user") }
            ?.getValue("text")?.jsonPrimitive?.content
    } + input["earlierUserTurns"]?.jsonArray.orEmpty().asReversed().map {
        it.jsonObject.getValue("text").jsonPrimitive.content
    }).distinct().filter { it.isNotBlank() && it != originalQuestion }
    val contextPrefix = "Earlier user statements in this cooking session: "
    val questionPrefix = "\nUse relevant user-stated availability and constraints. Answer directly without reciting them. Current question: "
    val contextBudget = minOf(400, 1000 - originalQuestion.length - contextPrefix.length - questionPrefix.length)
    val selected = mutableListOf<String>()
    for (statement in statements) {
        val candidate = JsonArray((selected + statement).map(::JsonPrimitive)).toString()
        if (candidate.length > contextBudget || selected.size == 3) continue
        selected += statement
    }
    val contextualQuestion = if (selected.isEmpty()) originalQuestion else
        contextPrefix + JsonArray(selected.asReversed().map(::JsonPrimitive)) + questionPrefix + originalQuestion
    return buildJsonObject {
        input.forEach { (key, value) ->
            if (key !in setOf("question", "history", "currentStepNumber", "userNotes", "earlierUserTurns",
                    "recentActions", "currentStepId", "allowedActions")) put(key, value)
        }
        put("question", contextualQuestion)
        putJsonArray("history") {
            older.asReversed().forEach { text -> add(buildJsonObject { put("role", "user"); put("text", text) }) }
            recent.takeLast(6 - older.size).forEach { add(it) }
        }
    }
}

private fun InputStream.readLimited(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (output.size() < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - output.size()))
        if (count < 0) break
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
