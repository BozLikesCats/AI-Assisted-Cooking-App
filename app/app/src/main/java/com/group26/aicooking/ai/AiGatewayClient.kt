package com.group26.aicooking.ai

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.http.*
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** Process memory only. Never serialize, log, persist or put this credential into BuildConfig. */
class GatewayConfiguration(val baseUrl: String = "", val credential: String = "") {
    override fun toString() = "GatewayConfiguration(configured=${baseUrl.isNotBlank()}, credential=<redacted>)"
}

class GatewaySettings {
    private val mutable = MutableStateFlow(GatewayConfiguration())
    val state = mutable.asStateFlow()
    fun configure(baseUrl: String, credential: String) {
        val url = baseUrl.trim().toHttpUrlOrNull()
        require(url != null && url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
            url.query == null && url.fragment == null) { "Use your own HTTPS gateway URL without credentials, query or fragment." }
        require(!credential.contains('\r') && !credential.contains('\n')) { "Invalid access credential." }
        mutable.value = GatewayConfiguration(url.toString().trimEnd('/') + "/", credential.trim())
    }
    fun clear() { mutable.value = GatewayConfiguration() }
}

internal interface GatewayApi {
    @Streaming @POST("{operation}")
    suspend fun call(@Path("operation") operation: String, @Header("Authorization") auth: String?,
        @Header("X-Timeout-Ms") remainingMs: Long, @Body input: JsonObject): Response<ResponseBody>
}

/** The cap is enforced before Retrofit can buffer even a non-2xx body. */
fun readAiBody(input: InputStream, declaredLength: Long, limit: Long = AI_RESPONSE_LIMIT): ByteArray {
    if (declaredLength > limit) throw AiFailure("RESPONSE_TOO_LARGE", "The service response exceeds the W6 size limit.")
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var count = 0L
    while (true) {
        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), limit - count + 1).toInt())
        if (read < 0) break
        count += read
        if (count > limit) throw AiFailure("RESPONSE_TOO_LARGE", "The service response exceeds the W6 size limit.")
        output.write(buffer, 0, read)
    }
    return output.toByteArray()
}

class HttpsAiGatewayClient(private val settings: GatewaySettings) : AiGatewayClient {
    override val label = "Real AI gateway"
    override suspend fun extractIngredients(request: AiRequest) = call(request, "extractIngredients")
    override suspend fun prepareRecipe(request: AiRequest) = call(request, "prepareRecipe")
    override suspend fun askCooking(request: AiRequest) = call(request, "askCooking")

    private suspend fun call(request: AiRequest, operation: String): AiReply {
        require(request.operation == operation)
        val config = settings.state.value
        if (config.baseUrl.isBlank()) throw AiFailure("NOT_CONFIGURED", "AI service is not configured. Use Settings or continue manually.")
        val started = System.nanoTime()
        try {
            return withTimeout(request.timeoutMs) {
                val client = OkHttpClient.Builder().retryOnConnectionFailure(false)
                    .followRedirects(false).followSslRedirects(false)
                    .callTimeout(request.timeoutMs, TimeUnit.MILLISECONDS)
                    .readTimeout(request.timeoutMs, TimeUnit.MILLISECONDS)
                    .writeTimeout(request.timeoutMs, TimeUnit.MILLISECONDS)
                    .addInterceptor { chain ->
                        val response = chain.proceed(chain.request())
                        try {
                            val body = response.body ?: throw AiFailure("EMPTY_RESPONSE", "The service returned no content.")
                            val type = body.contentType()
                            val bytes = body.use { readAiBody(it.byteStream(), it.contentLength()) }
                            response.newBuilder().body(bytes.toResponseBody(type)).build()
                        } catch (e: Exception) { response.close(); throw e }
                    }.build()
                try {
                    val api = Retrofit.Builder().baseUrl(config.baseUrl + "v1/ai/").client(client)
                        .addConverterFactory(AiResponseParser.json.asConverterFactory("application/json".toMediaType()))
                        .build().create(GatewayApi::class.java)
                    val remaining = (request.timeoutMs - (System.nanoTime() - started) / 1_000_000).coerceAtLeast(1)
                    val response = api.call(operation, config.credential.takeIf { it.isNotBlank() }?.let { "Bearer $it" },
                        remaining, AiResponseParser.json.encodeToJsonElement(request).jsonObject)
                    if (!response.isSuccessful) {
                        response.errorBody()?.close()
                        throw httpFailure(response.code())
                    }
                    val text = withContext(Dispatchers.IO) {
                        response.body()?.use { readAiBody(it.byteStream(), it.contentLength()).decodeToString(throwOnInvalidSequence = true) }
                            ?: throw AiFailure("EMPTY_RESPONSE", "The service returned no content.")
                    }
                    AiResponseParser.envelope(text, request)
                } finally {
                    // Closing a TLS socket can perform I/O; cleanup must also run after cancellation.
                    withContext(NonCancellable + Dispatchers.IO) {
                        client.dispatcher.executorService.shutdown()
                        client.connectionPool.evictAll()
                    }
                }
            }
        } catch (_: TimeoutCancellationException) { throw AiFailure("TIMEOUT", "The request timed out. It may still incur service usage.", true) }
        catch (e: CancellationException) { throw e }
        catch (e: AiFailure) { throw e }
        catch (_: java.net.SocketTimeoutException) { throw AiFailure("TIMEOUT", "The request timed out. It may still incur service usage.", true) }
        catch (_: java.io.IOException) { throw AiFailure("NETWORK", "Cannot reach the AI service. Your input is kept.", true) }
    }
}

fun httpFailure(code: Int) = when (code) {
    401, 403 -> AiFailure("ACCESS_DENIED", "AI access was denied. The temporary key may be invalid or expired; check Settings. No automatic retry.")
    429 -> AiFailure("LIMIT", "The service limit was reached. Stop requests and check the agreed budget or quota.")
    in 500..599 -> AiFailure("SERVICE", "The AI service is unavailable. Your input is kept.", true)
    else -> AiFailure("HTTP_$code", "The AI service rejected this request (HTTP $code). Your input is kept.")
}

/** Deterministic sample implementation: no network, configuration, recording or camera access. */
class FixedAiGatewayClient : AiGatewayClient {
    override val label = "Fixed AI sample"
    private fun reply(request: AiRequest, content: JsonObject) = AiReply(1, request.requestId, request.operation,
        request.promptVersion, request.context, "fixed-offline-fixture", "stop", content)
    override suspend fun extractIngredients(request: AiRequest) = reply(request, buildJsonObject {
        val description = request.input.getValue("description").jsonPrimitive.content
        putJsonArray("ingredients") {
            listOf("tomato", "garlic", "egg", "mushroom").filter { description.contains(it) }.forEach { name ->
                add(buildJsonObject { put("name", name); put("quote", name); put("canonicalName", JsonNull) })
            }
        }
    })
    override suspend fun prepareRecipe(request: AiRequest): AiReply {
        val paragraph = request.input.getValue("paragraphs").jsonArray.first { it.jsonObject.getValue("text").jsonPrimitive.content.isNotBlank() }.jsonObject
        return reply(request, AiResponseParser.json.encodeToJsonElement(PreparedRecipeDraft(listOf(PreparedStepDraft(
            "Check the source instruction before cooking.", SourceQuote(paragraph.getValue("id").jsonPrimitive.content,
                paragraph.getValue("text").jsonPrimitive.content), ContentEvidence.ESTIMATED)), listOf("Fixed sample only; review the full source."))).jsonObject)
    }
    override suspend fun askCooking(request: AiRequest) = reply(request,
        AiResponseParser.json.encodeToJsonElement(CookingAnswer("Fixed sample: check the current instruction. Use the step buttons to confirm actions.")).jsonObject)
}
