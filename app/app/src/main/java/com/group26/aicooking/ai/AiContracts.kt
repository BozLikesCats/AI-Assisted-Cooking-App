package com.group26.aicooking.ai

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.util.UUID

const val AI_PROMPT_VERSION = "w6-text-v1"
const val COOKING_SESSION_PROMPT_VERSION = "cooking-session-v4"
const val COOKING_VISION_PROMPT_VERSION = "cooking-session-v4-vision-v1"
const val COOKING_VISION_REQUEST_LIMIT = 1_048_576L
const val COOKING_IMAGE_LIMIT = 163_840
const val COOKING_IMAGE_MAX_EDGE = 1280
const val RECIPE_DISCOVERY_PROMPT_VERSION = "recipe-discovery-v1"
const val RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION = "recipe-discovery-v2"
const val RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION = "recipe-discovery-v3"
const val INGREDIENT_VOICE_PROMPT_VERSION = "ingredient-voice-v2"
const val COOKIE_SEARCH_PROMPT_VERSION = "ingredient-voice-v3"
const val RECIPE_STEPS_PROMPT_VERSION = "recipe-steps-v2"
internal const val RECIPE_STEPS_TIMEOUT_MS = 60_000L
internal const val BILINGUAL_PROMPT_SUFFIX = "-bilingual"
const val AI_RESPONSE_LIMIT = 262_144L

@Serializable
data class AiContext(
    val sourceKey: String? = null,
    val sourceVersion: String? = null,
    val inputRevision: Long = 0,
    val draftRevision: Long = 0,
    val previewId: String? = null,
    val stepId: String? = null,
    val contextGeneration: Long = 0,
)

@Serializable
data class AiRequest(
    val schemaVersion: Int = 1,
    val requestId: String = UUID.randomUUID().toString(),
    val retryOfRequestId: String? = null,
    val operation: String,
    val promptVersion: String = AI_PROMPT_VERSION,
    val timeoutMs: Long = if (operation == "prepareRecipe") RECIPE_STEPS_TIMEOUT_MS else 30_000,
    val context: AiContext,
    val input: JsonObject,
)

@Serializable
data class AiReply(
    val schemaVersion: Int,
    val requestId: String,
    val operation: String,
    val promptVersion: String,
    val context: AiContext,
    val model: String,
    val finishReason: String,
    val content: JsonObject,
    val usage: AiUsage? = null,
)
@Serializable data class AiUsage(val inputTokens: Long? = null, val outputTokens: Long? = null)

@Serializable data class ExtractedIngredient(val name: String, val quote: String, val canonicalName: String? = null)
@Serializable data class IngredientExtractionDraft(val ingredients: List<ExtractedIngredient>)
@Serializable data class VoiceIngredient(val name: String, val displayName: String)
@Serializable data class IngredientVoiceDraft(val ingredients: List<VoiceIngredient>)
@Serializable data class CookieTime(val minMinutes: Int? = null, val maxMinutes: Int? = null)
/** Null leaves an attribute unmentioned. Empty choices represent an explicit unrestricted preference. */
@Serializable data class CookieSearchCriteria(
    val ingredients: List<VoiceIngredient>? = null,
    val cuisines: Set<String>? = null,
    val time: CookieTime? = null,
    val difficulties: Set<String>? = null,
    val flavors: Set<String>? = null,
    val diets: Set<String>? = null,
)
@Serializable data class DiscoveryTime(val minutes: Int, val inclusive: Boolean, val quote: String)
@Serializable data class DiscoveryCuisine(val name: String, val quote: String)
@Serializable data class DiscoveryFlavor(val name: String, val quote: String)
@Serializable data class DiscoveryIngredientCondition(val name: String, val quote: String)
@OptIn(ExperimentalSerializationApi::class)
@Serializable data class RecipeDiscoveryDraft(
    val ingredients: List<ExtractedIngredient>,
    val timeLimit: DiscoveryTime?,
    val cuisine: DiscoveryCuisine?,
    val unapplied: List<String>,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val flavors: List<DiscoveryFlavor> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val priorityIngredients: List<DiscoveryIngredientCondition> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val excludedIngredients: List<DiscoveryIngredientCondition> = emptyList(),
)
@Serializable data class SourceQuote(val paragraphId: String, val text: String)
@Serializable enum class ContentEvidence { EXPLICIT, ESTIMATED, UNKNOWN }
@OptIn(ExperimentalSerializationApi::class)
@Serializable data class PreparedStepDraft(
    val instruction: String,
    val quote: SourceQuote,
    val instructionEvidence: ContentEvidence,
    val minSeconds: Int? = null,
    val maxSeconds: Int? = null,
    val durationEvidence: ContentEvidence = ContentEvidence.UNKNOWN,
    val startCondition: String? = null,
    val conditionEvidence: ContentEvidence = ContentEvidence.UNKNOWN,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val instructionZh: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val startConditionZh: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val aiTip: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val aiTipZh: String? = null,
)
@OptIn(ExperimentalSerializationApi::class)
@Serializable data class PreparedRecipeDraft(val steps: List<PreparedStepDraft>, val checks: List<String>,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val checksZh: List<String>? = null)
@Serializable data class ProposedAction(val type: String, val stepId: String, val quote: String,
    val durationSeconds: Int? = null, val targetStepNumber: Int? = null)
@OptIn(ExperimentalSerializationApi::class)
@Serializable data class CookingAnswer(val message: String, val proposedAction: ProposedAction? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val messageZh: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val memoryQuotes: List<String> = emptyList())

class AiFailure(val code: String, override val message: String, val retryable: Boolean = false) : java.io.IOException(message)

interface AiGatewayClient {
    val label: String
    val cookingPromptVersion: String get() = "alpha-ask-v1"
    val cookingVisionEnabled: Boolean get() = false
    val ingredientPromptVersion: String get() = AI_PROMPT_VERSION
    val cookieRecipeSearch: Boolean get() = false
    val recipeStepsPromptVersion: String get() = AI_PROMPT_VERSION
    val checklistPromptVersion: String get() = PREPARATION_CHECKLIST_PROMPT_VERSION
    fun checkChecklistConfiguration() = Unit
    suspend fun extractIngredients(request: AiRequest): AiReply
    suspend fun interpretIngredients(request: AiRequest): AiReply = throw AiFailure("OPERATION_NOT_AVAILABLE",
        "Voice ingredient processing is unavailable.")
    suspend fun prepareRecipe(request: AiRequest): AiReply
    suspend fun askCooking(request: AiRequest): AiReply
    suspend fun prepareChecklist(request: AiRequest): AiReply = throw AiFailure("OPERATION_NOT_AVAILABLE",
        "Preparation suggestions are unavailable. You can add tasks manually.")
}

/** Line IDs belong only to this exact source version. Offsets use Kotlin/UTF-16 [start,end). */
data class SourceParagraph(val id: String, val text: String, val start: Int)
fun referenceText(raw: String) = raw.replace("\r\n", "\n").replace('\r', '\n')
fun sourceParagraphs(raw: String): List<SourceParagraph> {
    var start = 0
    return referenceText(raw).split('\n').mapIndexed { index, line ->
        SourceParagraph("p${(index + 1).toString().padStart(4, '0')}", line, start).also { start += line.length + 1 }
    }
}
fun locateQuote(raw: String, quote: SourceQuote): IntRange {
    val paragraph = sourceParagraphs(raw).singleOrNull { it.id == quote.paragraphId }
        ?: throw AiFailure("INVALID_QUOTE", "The source paragraph is missing.")
    val offset = paragraph.text.indexOf(quote.text)
    if (quote.text.isBlank() || offset < 0 || paragraph.text.indexOf(quote.text, offset + 1) >= 0)
        throw AiFailure("INVALID_QUOTE", "The source quotation is missing or ambiguous.")
    return (paragraph.start + offset) until (paragraph.start + offset + quote.text.length)
}
