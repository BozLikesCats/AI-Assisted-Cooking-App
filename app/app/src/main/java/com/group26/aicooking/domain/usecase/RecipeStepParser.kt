package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.Step
import java.text.BreakIterator
import java.util.Locale

object RecipeStepParser {
    private val stepLabel = Regex("^(?i:step)\\s*\\d{1,3}(?=\\s|[.):\\-]|$)\\s*(?:[.):\\-]\\s*)?(.*)$")
    private val numberLabel = Regex("^(\\d{1,3})[.):](?:\\s+(.*))?$")
    private val bullet = Regex("^[•*\\-▢□](?:\\s+(.*)|$)")
    private val inlineLabel = Regex("(?<!\\S)(?:(?i:step)\\s*(\\d{1,3})[.):\\-]?|(\\d{1,3})[.):])(?=\\s)")

    fun parse(recipeId: String, rawInstructions: String?): List<Step> {
        if (rawInstructions.isNullOrBlank()) return emptyList()
        val text = rawInstructions.replace("\r\n", "\n").replace('\r', '\n')
        val instructions = splitInline(text) ?: splitLines(text)
        return instructions.flatMap(::splitLongText).filter(String::isNotBlank).mapIndexed { index, instruction ->
            Step("$recipeId-paragraph-${index + 1}", instruction)
        }
    }

    private fun splitInline(text: String): List<String>? {
        if ('\n' in text) return null
        val markers = inlineLabel.findAll(text.trim()).toList()
        if (markers.size < 2 || markers.first().range.first != 0) return null
        val firstNumber = markers.first().number()
        if (firstNumber !in 0..1 || markers.withIndex().any { (index, marker) ->
                marker.number() != firstNumber + index
            }) return null
        val trimmed = text.trim()
        val parts = markers.mapIndexed { index, marker ->
            trimmed.substring(marker.range.last + 1,
                markers.getOrNull(index + 1)?.range?.first ?: trimmed.length).trim()
        }
        return parts.takeIf { it.all(String::isNotBlank) }
    }

    private fun MatchResult.number(): Int = groupValues[1].ifEmpty { groupValues[2] }.toInt()

    private fun splitLines(text: String): List<String> {
        val lines = text.lines().map { it.trim().trim('\u200B', '\uFEFF') }
        val numbered = lines.mapIndexedNotNull { index, line ->
            numberLabel.matchEntire(line)?.let { index to it.groupValues[1].toInt() }
        }
        val numberedSequence = numbered.size >= 2 && numbered.first().second in 0..1 &&
            numbered.withIndex().all { (index, item) -> item.second == numbered.first().second + index }
        val parts = mutableListOf<String>()
        val current = mutableListOf<String>()
        var hasMarker = false
        var pendingLabel: String? = null

        fun finish() {
            if (current.isNotEmpty()) parts += current.joinToString("\n").trim()
            else pendingLabel?.let(parts::add)
            current.clear()
            pendingLabel = null
        }

        lines.forEachIndexed { index, line ->
            if (line.isEmpty()) {
                if (!hasMarker) finish()
                return@forEachIndexed
            }
            val step = stepLabel.matchEntire(line)
            val number = if (numberedSequence) numberLabel.matchEntire(line) else null
            val listItem = bullet.matchEntire(line)
            val marker = step ?: number ?: listItem
            if (marker != null) {
                finish()
                hasMarker = true
                val body = if (step != null) step.groupValues[1]
                    else if (number != null) number.groupValues[2]
                    else listItem!!.groupValues[1]
                if (body.isNotBlank()) current += body else pendingLabel = line
            } else if (hasMarker) {
                current += line
            } else {
                val previous = current.lastOrNull()
                val wrapped = previous != null && previous.lastOrNull() !in listOf('.', '!', '?', ':', ';') &&
                    (line.first().isLowerCase() || line.first().isDigit())
                if (wrapped) current[current.lastIndex] = "$previous\n$line"
                else {
                    finish()
                    current += line
                }
            }
        }
        finish()
        return parts
    }

    private fun splitLongText(text: String): List<String> {
        if (text.length <= 600) return listOf(text)
        val sentences = BreakIterator.getSentenceInstance(Locale.ENGLISH).apply { setText(text) }
        val parts = mutableListOf<String>()
        var start = sentences.first()
        var end = start
        var next = sentences.next()
        while (next != BreakIterator.DONE) {
            if (next - start > 450 && end > start) {
                parts += text.substring(start, end).trim()
                start = end
            }
            end = next
            next = sentences.next()
        }
        if (end > start) parts += text.substring(start, end).trim()
        return parts.ifEmpty { listOf(text) }
    }
}
