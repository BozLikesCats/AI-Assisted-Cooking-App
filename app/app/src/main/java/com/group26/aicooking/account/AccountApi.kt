package com.group26.aicooking.account

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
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

@Serializable
class AccountSession(val userId: String, val email: String, val token: String, val expiresAt: Long) {
    override fun toString() = "AccountSession(userId=$userId, token=<redacted>)"
    fun expired() = expiresAt <= System.currentTimeMillis() / 1000
}
@Serializable data class CodeReply(val challengeId: String, val retryAfterSeconds: Int)
class AccountFailure(val code: String, val status: Int = 0, val operationId: String? = null, val recordId: String? = null) : IOException(code)

internal interface AccountWireApi {
    @Streaming @POST("{path}") suspend fun post(@Path(value = "path", encoded = true) path: String,
        @Header("Authorization") authorization: String?, @Body body: JsonObject): Response<ResponseBody>
    @Streaming @GET("{path}") suspend fun get(@Path(value = "path", encoded = true) path: String,
        @Header("Authorization") authorization: String, @Query("cursor") cursor: Long? = null,
        @Query("syncVersion") syncVersion: Int? = null): Response<ResponseBody>
}

class AccountApi(baseUrl: String = ACCOUNT_BASE_URL, client: OkHttpClient = OkHttpClient()) {
    private val wire = Retrofit.Builder().baseUrl(baseUrl).client(client.newBuilder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(30, TimeUnit.SECONDS).build())
        .addConverterFactory(accountJson.asConverterFactory("application/json".toMediaType())).build().create(AccountWireApi::class.java)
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
    suspend fun push(token: String, request: PushRequest): PushResponse = accountJson.decodeFromJsonElement(
        post("sync/push", accountJson.encodeToJsonElement(request).jsonObject, token))
    suspend fun pull(token: String, cursor: Long): PullResponse = accountJson.decodeFromJsonElement(
        decode(wire.get("v1/sync/pull", "Bearer $token", cursor, 2)))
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
