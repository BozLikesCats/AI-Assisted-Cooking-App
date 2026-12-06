package com.group26.aicooking.ui.review

import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.ui.prototype.*
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.recipe.recipeInstructionParagraphs
import java.util.UUID

/** Invalid model output is discarded; this draft contains only the captured original wording. */
fun originalRecipeForReview(source: RecipeSourceInput): PrototypeRecipe {
    val preparationId = UUID.randomUUID().toString()
    val steps = recipeInstructionParagraphs(source.rawText).mapIndexed { index, paragraph ->
        Step("$preparationId-original-${index + 1}", paragraph.text)
    }
    return source.copy(recipe = source.recipe.copy(steps = steps), sample = null).reviewSource().copy(
        preparationId = preparationId,
        preparationNotice = "AI could not produce a verified draft. These steps use the original recipe wording. Review them before cooking; no timer has started.",
        preparationChecksZh = listOf("AI 未能生成通过校验的草稿，当前步骤保留菜谱原文。请在烹饪前核对；尚未启动任何计时器。"))
}

fun preparedRecipeForReview(source: RecipeSourceInput, draft: PreparedRecipeDraft, aiLabel: String,
    verifyTiming: Boolean = false): PrototypeRecipe {
    val preparationId = UUID.randomUUID().toString()
    val originals = draft.steps.mapIndexed { index, prepared ->
        val quoteRange = locateQuote(source.rawText, prepared.quote)
        val timing = if (verifyTiming) sourceTiming(prepared.quote.text) else null
        val seconds = if (verifyTiming) timing?.seconds else prepared.minSeconds?.takeIf {
            it == prepared.maxSeconds && prepared.durationEvidence == ContentEvidence.EXPLICIT &&
                prepared.conditionEvidence == ContentEvidence.EXPLICIT && !prepared.startCondition.isNullOrBlank()
        }
        val verifiedCondition = timing?.let { prepared.verifiedStartCondition(it.range) }
        val step = Step("$preparationId-step-${index + 1}", prepared.instruction, "", seconds,
            if (verifyTiming) seconds?.let { verifiedCondition ?: "When you begin this step" } else prepared.startCondition,
            instructionZh = prepared.instructionZh,
            startConditionZh = if (verifyTiming) seconds?.let {
                if (verifiedCondition == null) "开始执行这一步时" else prepared.startConditionZh
            } else prepared.startConditionZh,
            aiTip = prepared.aiTip,
            aiTipZh = prepared.aiTipZh)
        val range = prepared.minSeconds != null && prepared.minSeconds != prepared.maxSeconds
        val original = OriginalStep(step, "${prepared.quote.paragraphId} · UTF-16 [${quoteRange.first},${quoteRange.last + 1})",
            prepared.instructionEvidence.toUiEvidence(),
            if (timing != null) timing.evidence else prepared.durationEvidence.toUiEvidence(),
            if (timing == null) prepared.conditionEvidence.toUiEvidence()
            else if (verifiedCondition != null) Evidence.KNOWN else Evidence.UNKNOWN,
            if (!verifyTiming && range) "${prepared.minSeconds}–${prepared.maxSeconds} seconds" else null,
            originalQuote = prepared.quote.text,
            durationHint = if (verifyTiming && seconds == null) prepared.timingHint() else null,
            durationHintZh = if (verifyTiming && seconds == null) prepared.timingHint(chinese = true) else null)
        step.id to original
    }.toMap()
    return PrototypeRecipe(source.recipe.copy(steps = originals.values.map { it.step }), source.version,
        "${source.label}\n$aiLabel\n${source.sourceUrl.orEmpty()}", source.rawText, originals,
        (listOf("$aiLabel · review all steps against the full source. No timer has started.") + draft.checks).joinToString("\n"),
        source.key, preparationId, aiLabel, preparationChecksZh = draft.checksZh, preparationChecks = draft.checks)
}

private val numberWords = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
    "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
private val wordAmounts = numberWords.withIndex().associate { (index, word) -> word to (index + 1).toDouble() } +
    mapOf("a" to 1.0, "an" to 1.0, "half a" to 0.5, "half an" to 0.5, "twenty" to 20.0, "thirty" to 30.0,
        "forty" to 40.0, "fifty" to 50.0, "sixty" to 60.0, "seventy" to 70.0, "eighty" to 80.0, "ninety" to 90.0)
private val tens = wordAmounts.filterValues { it >= 20 }
private val units = numberWords.take(9).joinToString("|")
private val sourceAmount = "(?:[0-9]+(?:\\.[0-9]+)?|(?:${tens.keys.joinToString("|")})(?:[- ](?:$units))?|${wordAmounts.keys.joinToString("|")})"
private val sourceDuration = Regex(
    """(?<![\w./+−–—-])($sourceAmount)(?:\s*(?:[-–—]|to|and)\s*($sourceAmount))?\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?|days?)\b""",
    RegexOption.IGNORE_CASE)
private val durationQualifier = Regex(
    """\b(?:about|around|roughly|approximately|at least|at most|up to|no more than|no less than|between|nearly|under|over|minimum|maximum|or)\b""",
    RegexOption.IGNORE_CASE)
private val durationJoin = Regex("""\s*,?\s*(?:and\s+)?""", RegexOption.IGNORE_CASE)
private val elapsedTimeReference = Regex("""\bafter\s*$""", RegexOption.IGNORE_CASE)
private val halfUnitSuffix = Regex("""^\s+and a half\b""", RegexOption.IGNORE_CASE)
private val startTrigger = Regex("""^(?:once|when|after|as soon as)\s+\S""", RegexOption.IGNORE_CASE)

private data class SourceTiming(val seconds: Int, val range: IntRange, val evidence: Evidence)

private fun String.durationAmount(): Double {
    toDoubleOrNull()?.let { return it }
    val text = lowercase()
    wordAmounts[text]?.let { return it }
    val (ten, unit) = text.split('-', ' ', limit = 2)
    return tens.getValue(ten) + wordAmounts.getValue(unit)
}

private fun sourceTiming(source: String): SourceTiming? {
    val durations = sourceDuration.findAll(source).toList()
    val first = durations.firstOrNull() ?: return null
    if (elapsedTimeReference.containsMatchIn(source.substring(0, first.range.first))) return null
    var seconds = 0.0
    var previousUnit = Int.MAX_VALUE
    var end = first.range.first
    for (duration in durations) {
        if (duration.range.first < end || !durationJoin.matches(source.substring(end, duration.range.first))) return null
        val (amount, upper, unitName) = duration.destructured
        val unit = when (unitName.first().lowercaseChar()) {
            'd' -> 86400
            'h' -> 3600
            'm' -> 60
            else -> 1
        }
        if (unit >= previousUnit || (upper.isNotEmpty() && durations.size > 1)) return null
        val lower = amount.durationAmount()
        if (upper.isNotEmpty() && lower > upper.durationAmount()) return null
        end = duration.range.last + 1
        val half = halfUnitSuffix.find(source.substring(end))?.value.orEmpty()
        end += half.length
        seconds += (lower + if (half.isNotEmpty()) 0.5 else 0.0) * unit
        previousUnit = unit
    }
    if (seconds < 1 || seconds > Int.MAX_VALUE || seconds % 1.0 != 0.0) return null
    val approximate = first.groupValues[2].isNotEmpty() || durationQualifier.containsMatchIn(source)
    return SourceTiming(seconds.toInt(), first.range.first until end, if (approximate) Evidence.ESTIMATED else Evidence.KNOWN)
}

private fun PreparedStepDraft.verifiedStartCondition(duration: IntRange): String? {
    val source = quote.text
    val condition = startCondition?.trim()?.takeIf { conditionEvidence == ContentEvidence.EXPLICIT } ?: return null
    val conditionStart = source.indexOf(condition)
    if (conditionStart < 0 || !startTrigger.containsMatchIn(condition)) return null
    val conditionEnd = conditionStart + condition.length
    if (duration.last < conditionStart) {
        if (source.substring(duration.last + 1, conditionStart).isNotBlank()) return null
    } else if (duration.first < conditionEnd || source.substring(conditionEnd, duration.first).any { it in ".;!?" }) {
        return null
    }
    return condition
}

private fun PreparedStepDraft.timingHint(chinese: Boolean = false): String? {
    val from = minSeconds ?: return null
    val to = maxSeconds ?: return null
    if (chinese) {
        val label = if (durationEvidence == ContentEvidence.ESTIMATED) "建议时长" else "待核对时长"
        val time = if (from == to) "$from 秒" else "$from–$to 秒"
        return "$label · $time。设置计时前请对照原文。"
    }
    val label = if (durationEvidence == ContentEvidence.ESTIMATED) "Suggested time" else "Time to check"
    val time = if (from == to) "$from seconds" else "$from–$to seconds"
    return "$label · $time. Check the original before adding a timer."
}

private fun ContentEvidence.toUiEvidence() = when (this) {
    ContentEvidence.EXPLICIT -> Evidence.KNOWN
    ContentEvidence.ESTIMATED -> Evidence.ESTIMATED
    ContentEvidence.UNKNOWN -> Evidence.UNKNOWN
}
