package com.group26.aicooking.ai

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.*

object AiResponseParser {
    val json = Json { encodeDefaults = true; ignoreUnknownKeys = false; isLenient = false; coerceInputValues = false }

    fun envelope(text: String, request: AiRequest): AiReply = checked {
        decode<AiReply>(json.parseToJsonElement(text)).also { validateEnvelope(it, request) }
    }

    fun validateEnvelope(reply: AiReply, request: AiRequest) {
        if (reply.schemaVersion != 1 || reply.requestId != request.requestId || reply.operation != request.operation ||
            reply.context != request.context || reply.promptVersion != request.promptVersion || reply.model.isBlank() || reply.finishReason != "stop")
            throw AiFailure("INVALID_RESPONSE", "The response is incomplete or belongs to another request.")
    }

    fun ingredients(reply: AiReply, description: String, allowCanonicalNames: Boolean = false): IngredientExtractionDraft = checked {
        decode<IngredientExtractionDraft>(reply.content).also { draft ->
            require(draft.ingredients.size <= 24)
            draft.ingredients.forEach {
                require(it.name.isNotBlank() && it.name.length <= 40 && it.quote.isNotBlank() && description.contains(it.quote))
                // Without an agreed vocabulary, only an actual source name is accepted.
                require(it.quote.contains(it.name, ignoreCase = true))
                require(allowCanonicalNames || it.canonicalName == null)
            }
        }
    }

    fun prepared(reply: AiReply, raw: String): PreparedRecipeDraft = checked {
        decode<PreparedRecipeDraft>(reply.content).also { draft ->
            require(draft.steps.isNotEmpty() && draft.steps.size <= 100 && draft.checks.size <= 30)
            require(draft.steps.map { it.instruction.trim() }.distinct().size == draft.steps.size)
            draft.steps.forEach { step ->
                require(step.instruction.isNotBlank() && step.instruction.length <= 4000)
                locateQuote(raw, step.quote)
                require((step.minSeconds == null) == (step.maxSeconds == null))
                if (step.minSeconds != null) {
                    require(step.minSeconds > 0 && step.maxSeconds!! >= step.minSeconds)
                    require(step.durationEvidence != ContentEvidence.UNKNOWN)
                } else require(step.durationEvidence == ContentEvidence.UNKNOWN)
                require(step.startCondition == null || step.startCondition.isNotBlank())
                require((step.startCondition == null) == (step.conditionEvidence == ContentEvidence.UNKNOWN))
            }
        }
    }

    fun answer(reply: AiReply, stepId: String): CookingAnswer = checked {
        decode<CookingAnswer>(reply.content).also { answer ->
            require(answer.message.isNotBlank() && answer.message.length <= 8000)
            answer.proposedAction?.let {
                require(it.type in setOf("NONE", "START_TIMER", "NEXT_STEP", "PREVIOUS_STEP", "REPEAT_STEP", "EXPLAIN_STEP"))
                require(it.stepId == stepId && it.requiresConfirmation)
            }
        }
    }

    fun checklist(reply: AiReply, input: JsonObject): PreparationChecklistDraft = checked {
        decode<PreparationChecklistDraft>(reply.content).validated(input)
    }

    // Serialization may coerce quoted numbers or unquoted strings. The wire contract does not.
    private fun strictTypes(value: JsonElement, field: String = "") {
        when (value) {
            is JsonObject -> value.forEach { (key, item) -> strictTypes(item, key) }
            is JsonArray -> value.forEach { strictTypes(it, field) }
            is JsonPrimitive -> if (value != JsonNull) {
                when (field) {
                    "schemaVersion", "inputRevision", "draftRevision", "contextGeneration", "minSeconds", "maxSeconds", "inputTokens", "outputTokens" -> require(!value.isString && value.longOrNull != null)
                    "requiresConfirmation" -> require(!value.isString && value.booleanOrNull != null)
                    else -> require(value.isString)
                }
            }
        }
    }
    private inline fun <reified T> decode(value: JsonElement): T {
        strictTypes(value)
        return json.decodeFromJsonElement(value)
    }

    private inline fun <T> checked(block: () -> T): T = try { block() }
    catch (e: AiFailure) { throw e }
    catch (_: SerializationException) { throw AiFailure("INVALID_JSON", "The service returned invalid JSON. Your input is kept.") }
    catch (_: IllegalArgumentException) { throw AiFailure("INVALID_CONTENT", "The response did not pass content validation. Your input is kept.") }
}
