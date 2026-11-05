package com.group26.aicooking.ai

import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.io.InputStream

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

fun httpFailure(code: Int) = when (code) {
    401, 403 -> AiFailure("ACCESS_DENIED", "AI access was denied. The temporary key may be invalid or expired; check Settings. No automatic retry.")
    429 -> AiFailure("LIMIT", "The service limit was reached. Stop requests and check the agreed budget or quota.")
    in 500..599 -> AiFailure("SERVICE", "The AI service is unavailable. Your input is kept.", true)
    else -> AiFailure("HTTP_$code", "The AI service rejected this request (HTTP $code). Your input is kept.")
}

/** Deterministic sample implementation: no network, configuration, recording or camera access. */
class FixedAiGatewayClient(
    private val checklist: suspend (AiRequest) -> PreparationChecklistDraft = { PreparationChecklistDraft(emptyList()) },
) : AiGatewayClient {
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
    override suspend fun prepareChecklist(request: AiRequest) = reply(request,
        AiResponseParser.json.encodeToJsonElement(checklist(request)).jsonObject)
}
