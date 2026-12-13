package com.group26.aicooking.ai

import com.group26.aicooking.domain.model.PreferenceOptions
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.*

object AiResponseParser {
    fun voiceIngredients(reply: AiReply, language: String): IngredientVoiceDraft = checked {
        decode<IngredientVoiceDraft>(reply.content).also { validateVoiceIngredients(it.ingredients, language) }
    }

    fun cookieSearch(reply: AiReply, language: String): CookieSearchCriteria = checked {
        require(reply.content.keys == setOf("ingredients", "cuisines", "time", "difficulties", "flavors", "diets"))
        decode<CookieSearchCriteria>(reply.content).also { criteria ->
            criteria.ingredients?.let { validateVoiceIngredients(it, language) }
            criteria.time?.let {
                require(it.minMinutes == null || it.minMinutes in 1..1440)
                require(it.maxMinutes == null || it.maxMinutes in 1..1440)
                require((it.minMinutes ?: 1) <= (it.maxMinutes ?: 1440))
            }
            require(criteria.cuisines.orEmpty().let { choices ->
                choices.size <= 12 && choices.all { it.isNotBlank() && it.length <= 40 }
            })
            require(PreferenceOptions.difficulties.containsAll(criteria.difficulties.orEmpty()))
            require(PreferenceOptions.flavors.containsAll(criteria.flavors.orEmpty()))
            require(PreferenceOptions.diets.containsAll(criteria.diets.orEmpty()))
        }
    }

    private fun validateVoiceIngredients(ingredients: List<VoiceIngredient>, language: String) {
        fun english(value: String) = value.isNotBlank() && value.length <= 80 &&
            value.any { it in 'A'..'Z' || it in 'a'..'z' } && value.none { it in '\u3400'..'\u9fff' }
        require(ingredients.size <= 12 && ingredients.all {
            english(it.name) && it.displayName.isNotBlank() && it.displayName.length <= 80 &&
                if (language == "zh-CN") it.displayName.any { char -> char in '\u3400'..'\u9fff' } &&
                    it.displayName.none { char -> char in 'A'..'Z' || char in 'a'..'z' }
                else english(it.displayName)
        })
        require(ingredients.distinctBy { it.name.trim().lowercase(java.util.Locale.ROOT) }.size == ingredients.size)
    }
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
            validateIngredients(draft.ingredients, description, allowCanonicalNames)
        }
    }

    fun discovery(reply: AiReply, description: String): RecipeDiscoveryDraft = checked {
        val version = reply.promptVersion.removeSuffix(BILINGUAL_PROMPT_SUFFIX)
        if (version == RECIPE_DISCOVERY_PROMPT_VERSION)
            require("flavors" !in reply.content)
        val hasConditions = version == RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION
        if (hasConditions) require(reply.content.keys == setOf("ingredients", "timeLimit", "cuisine", "unapplied",
            "flavors", "priorityIngredients", "excludedIngredients"))
        require(("priorityIngredients" in reply.content) == hasConditions &&
            ("excludedIngredients" in reply.content) == hasConditions)
        decode<RecipeDiscoveryDraft>(reply.content).also { draft ->
            validateIngredients(draft.ingredients, description, allowCanonicalNames = false)
            val bilingual = reply.promptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX)
            require(draft.ingredients.all { hasSourceWord(it.name, it.quote, bilingual) })
            draft.timeLimit?.let { require(it.minutes in 1..1440 && it.quote.isSourceQuote(description)) }
            draft.cuisine?.let { require(isSourceName(it.name, it.quote, description) && hasSourceWord(it.name, it.quote, bilingual)) }
            require(draft.unapplied.all { it.isSourceQuote(description) })
            fun validateConditions(items: List<DiscoveryIngredientCondition>, intent: Regex) {
                require(items.size <= 12 && items.distinctBy { it.name.trim().lowercase(java.util.Locale.ROOT) }.size == items.size)
                require(items.all { it.quote.length <= 200 && isSourceName(it.name, it.quote, description) &&
                    hasSourceWord(it.name, it.quote, bilingual) && intent.containsMatchIn(it.quote) &&
                    !stockAbsence.containsMatchIn(it.quote) })
            }
            validateConditions(draft.priorityIngredients, priorityIntent)
            validateConditions(draft.excludedIngredients, exclusionIntent)
            require(draft.flavors.size <= 4 && draft.flavors.map { it.name }.distinct().size == draft.flavors.size)
            val aliases = mapOf("Sweet" to "sweet|甜", "Salty" to "salty|咸", "Sour" to "sour|酸", "Spicy" to "spicy|辣")
            draft.flavors.forEach { flavor ->
                val words = requireNotNull(aliases[flavor.name])
                require(flavor.quote.length <= 200 && flavor.quote.isSourceQuote(description))
                require(Regex(words, RegexOption.IGNORE_CASE).containsMatchIn(flavor.quote))
                require(!Regex("\\b(no|not|without|avoid|don't|do not)\\b|不|别|免|忌", RegexOption.IGNORE_CASE).containsMatchIn(flavor.quote))
            }
        }
    }

    private val priorityIntent = Regex("优先|先用|先消耗|用掉|\\b(first|use up|prioriti[sz]e)\\b", RegexOption.IGNORE_CASE)
    private val exclusionIntent = Regex("不吃|不用|不要|不加|不放|不含|别加|别放|排除|忌|去掉|\\b(no|avoid|exclude|without|skip|leave out|don['’]t (use|add|eat|want)|do not (use|add|eat|want))\\b", RegexOption.IGNORE_CASE)
    private val stockAbsence = Regex("没有|没买|手头没|\\b(have no|don['’]t have|do not have|out of)\\b", RegexOption.IGNORE_CASE)

    private fun validateIngredients(ingredients: List<ExtractedIngredient>, description: String, allowCanonicalNames: Boolean) {
        require(ingredients.size <= 24)
        ingredients.forEach {
            require(isSourceName(it.name, it.quote, description))
            require(allowCanonicalNames || it.canonicalName == null)
        }
    }

    private fun String.isSourceQuote(description: String) = isNotBlank() && this in description

    private fun isSourceName(name: String, quote: String, description: String) =
        name.isNotBlank() && name.length <= 40 && quote.isSourceQuote(description) && quote.contains(name, ignoreCase = true)

    private fun hasSourceWord(name: String, quote: String, bilingual: Boolean): Boolean {
        if (bilingual && name.any { it in '\u3400'..'\u9fff' }) return name in quote
        val boundary = if (bilingual) "[a-zA-Z0-9_]" else "[\\p{L}\\p{N}_]"
        return Regex("(?<!$boundary)${Regex.escape(name)}(?!$boundary)", RegexOption.IGNORE_CASE).containsMatchIn(quote)
    }

    private fun String?.completeTranslation(limit: Int) =
        !isNullOrBlank() && length <= limit && any { it in '\u3400'..'\u9fff' }

    fun prepared(reply: AiReply, raw: String, ordered: Boolean = false): PreparedRecipeDraft = checked {
        decode<PreparedRecipeDraft>(reply.content).also { draft ->
            val bilingual = reply.promptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX)
            require(draft.steps.isNotEmpty() && draft.steps.size <= 100 && draft.checks.size <= 30)
            if (bilingual) require(draft.checksZh?.let { notes ->
                notes.size == draft.checks.size && notes.all { it.completeTranslation(4000) }
            } == true)
            require(draft.steps.map { it.instruction.trim() }.distinct().size == draft.steps.size)
            var previousQuote = -1
            draft.steps.forEach { step ->
                require(step.instruction.isNotBlank() && step.instruction.length <= 4000)
                require(step.aiTip?.let { it.isNotBlank() && it.length <= 400 } != false)
                if (bilingual) {
                    require(step.instructionZh.completeTranslation(4000))
                    require((step.startCondition == null) == (step.startConditionZh == null))
                    require(step.startConditionZh == null || step.startConditionZh.completeTranslation(4000))
                    require((step.aiTip == null) == (step.aiTipZh == null))
                    require(step.aiTipZh == null || step.aiTipZh.completeTranslation(400))
                }
                val quoteStart = locateQuote(raw, step.quote).first
                require(!ordered || quoteStart >= previousQuote)
                previousQuote = quoteStart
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

    fun answer(reply: AiReply, stepId: String, question: String? = null): CookingAnswer = checked {
        reply.content["proposedAction"]?.takeUnless { it == JsonNull }?.let {
            require(it.jsonObject.keys == setOf("type", "stepId", "quote", "durationSeconds", "targetStepNumber"))
        }
        decode<CookingAnswer>(reply.content).also { answer ->
            require(!reply.promptVersion.startsWith(COOKING_VISION_PROMPT_VERSION) || answer.proposedAction == null)
            require(answer.message.isNotBlank() && answer.message.length <= 8000)
            if (reply.promptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX)) {
                require(answer.messageZh.completeTranslation(8000))
            }
            answer.proposedAction?.let {
                require(reply.promptVersion.startsWith(COOKING_SESSION_PROMPT_VERSION) ||
                    reply.promptVersion == DIRECT_COOKING_PROMPT_VERSION)
                require(it.type in setOf("START_TIMER", "PAUSE_TIMER", "RESUME_TIMER", "CANCEL_TIMER",
                    "NEXT_STEP", "PREVIOUS_STEP", "GO_TO_STEP", "RESTART_RECIPE", "FINISH_COOKING", "END_COOKING"))
                require(it.stepId == stepId && question != null && it.quote.isNotBlank() &&
                    it.quote.length <= 200 && it.quote in question)
                require(if (it.type == "START_TIMER") it.durationSeconds == null || it.durationSeconds in 1..14_400
                    else it.durationSeconds == null)
                require(if (it.type == "GO_TO_STEP") it.targetStepNumber?.let { number -> number in 1..100 } == true
                    else it.targetStepNumber == null)
            }
        }
    }

    fun checklist(reply: AiReply, input: JsonObject): PreparationChecklistDraft = checked {
        decode<PreparationChecklistDraft>(reply.content).also { draft ->
            if (reply.promptVersion.endsWith(BILINGUAL_PROMPT_SUFFIX)) {
                require(draft.tasks.all { it.textZh.completeTranslation(200) })
            }
        }.validated(input)
    }

    // Serialization may coerce quoted numbers or unquoted strings. The wire contract does not.
    private fun strictTypes(value: JsonElement, field: String = "") {
        when (value) {
            is JsonObject -> value.forEach { (key, item) -> strictTypes(item, key) }
            is JsonArray -> value.forEach { strictTypes(it, field) }
            is JsonPrimitive -> if (value != JsonNull) {
                when (field) {
                    "schemaVersion", "inputRevision", "draftRevision", "contextGeneration", "minSeconds", "maxSeconds",
                    "inputTokens", "outputTokens", "minutes", "minMinutes", "maxMinutes", "durationSeconds", "targetStepNumber" -> require(!value.isString && value.longOrNull != null)
                    "inclusive" -> require(!value.isString && value.booleanOrNull != null)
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
