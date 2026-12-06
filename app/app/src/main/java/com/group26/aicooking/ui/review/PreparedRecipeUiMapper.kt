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
        val seconds = prepared.minSeconds?.takeIf {
            it == prepared.maxSeconds && prepared.durationEvidence == ContentEvidence.EXPLICIT &&
                prepared.conditionEvidence == ContentEvidence.EXPLICIT && !prepared.startCondition.isNullOrBlank() &&
                (!verifyTiming || prepared.hasVerifiableTiming(it))
        }
        val step = Step("$preparationId-step-${index + 1}", prepared.instruction, "", seconds,
            prepared.startCondition.takeIf { !verifyTiming || seconds != null },
            instructionZh = prepared.instructionZh,
            startConditionZh = prepared.startConditionZh.takeIf { !verifyTiming || seconds != null })
        val range = prepared.minSeconds != null && prepared.minSeconds != prepared.maxSeconds
        val original = OriginalStep(step, "${prepared.quote.paragraphId} · UTF-16 [${quoteRange.first},${quoteRange.last + 1})",
            prepared.instructionEvidence.toUiEvidence(), prepared.durationEvidence.toUiEvidence(), prepared.conditionEvidence.toUiEvidence(),
            if (!verifyTiming && range) "${prepared.minSeconds}–${prepared.maxSeconds} seconds" else null,
            originalQuote = prepared.quote.text,
            durationHint = if (verifyTiming && seconds == null) prepared.timingHint() else null,
            durationHintZh = if (verifyTiming && seconds == null) prepared.timingHint(chinese = true) else null)
        step.id to original
    }.toMap()
    return PrototypeRecipe(source.recipe.copy(steps = originals.values.map { it.step }), source.version,
        "${source.label}\n$aiLabel\n${source.sourceUrl.orEmpty()}", source.rawText, originals,
        (listOf("$aiLabel · review all steps against the full source. No timer has started.") + draft.checks).joinToString("\n"),
        source.key, preparationId, aiLabel, preparationChecksZh = draft.checksZh)
}

private val sourceDuration = Regex(
    """(?<![\w.+−-])([1-9]\d*)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)\b""", RegexOption.IGNORE_CASE)
private val uncertainDuration = Regex(
    """\b(?:about|around|roughly|approximately|at least|at most|up to|no more than|no less than|between|nearly|under|over|minimum|maximum|or)\b|\d\s*(?:[-–—/]|to)\s*\d""",
    RegexOption.IGNORE_CASE)
private val startTrigger = Regex("""^(?:once|when|after|as soon as)\s+\S""", RegexOption.IGNORE_CASE)

private fun PreparedStepDraft.hasVerifiableTiming(seconds: Int): Boolean {
    val source = quote.text
    val condition = startCondition?.trim() ?: return false
    val conditionStart = source.indexOf(condition)
    if (conditionStart < 0 || !startTrigger.containsMatchIn(condition) || uncertainDuration.containsMatchIn(source)) return false
    val duration = sourceDuration.findAll(source).singleOrNull() ?: return false
    val conditionEnd = conditionStart + condition.length
    if (duration.range.last < conditionStart) {
        if (source.substring(duration.range.last + 1, conditionStart).isNotBlank()) return false
    } else {
        if (duration.range.first < conditionEnd || source.substring(conditionEnd, duration.range.first).any { it in ".;!?" })
            return false
    }
    val unit = when (duration.groupValues[2].first().lowercaseChar()) {
        'h' -> 3600
        'm' -> 60
        else -> 1
    }
    return duration.groupValues[1].toIntOrNull()?.toLong()?.times(unit) == seconds.toLong()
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
