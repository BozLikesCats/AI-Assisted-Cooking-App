package com.group26.aicooking.ui.recipe

import com.group26.aicooking.ai.SourceParagraph
import com.group26.aicooking.ai.referenceText
import com.group26.aicooking.ai.sourceParagraphs
import java.text.BreakIterator
import java.util.Locale

private val stepLabel = Regex("^(?i:step)\\s*(\\d{1,3})(?=\\s|[.):\\-]|$)\\s*(?:[.):\\-]\\s*)?(.*)$")
private val instructionNumber = Regex("^(\\d{1,3})[.):](?:\\s+(.*))?$|^(\\d{1,3})$")
// A colon-ended heading distinguishes '1 Prepare the beef: ...' from '1 cup milk'.
private val numberedHeading = Regex("^(\\d{1,3})\\s+(\\p{Lu}[^:]*:.*)$")
private val inlineNumber = Regex("(?<!\\S)(?:(?i:step)\\s*(\\d{1,3})[.):]?|(\\d{1,3})[.):])(?=\\s)")
private val bullet = Regex("^[•*\\-▢□](?:\\s+(.*)|$)")

private fun MatchResult.stepNumber() = groupValues[1].ifEmpty { groupValues[2] }
    .toInt()

private fun Char.isSourceSpace() = isWhitespace() || this == '\u200B' || this == '\uFEFF'

/** Slice the source instead of rebuilding text, so quotes and offsets stay exact. */
private fun SourceParagraph.slice(from: Int, until: Int = text.length): SourceParagraph {
    val part = text.substring(from, until)
    val leading = part.indexOfFirst { !it.isSourceSpace() }.coerceAtLeast(0)
    val sourceLine = id.removePrefix("p").toInt() + text.take(from + leading).count { it == '\n' }
    return copy(id = "p${sourceLine.toString().padStart(4, '0')}", text = part.trim(Char::isSourceSpace),
        start = start + from + leading)
}

private fun splitInlineSteps(paragraph: SourceParagraph): List<SourceParagraph> {
    val markers = inlineNumber.findAll(paragraph.text).toList()
    if (markers.size < 2 || markers.first().range.first != 0 ||
        markers.withIndex().any { (index, marker) -> marker.stepNumber() != index + 1 ||
            paragraph.text.substring(marker.range.last + 1,
                markers.getOrNull(index + 1)?.range?.first ?: paragraph.text.length).isBlank() }) return listOf(paragraph)
    return markers.mapIndexed { index, marker ->
        paragraph.slice(marker.range.first, markers.getOrNull(index + 1)?.range?.first ?: paragraph.text.length)
    }
}

private fun readableParagraphs(paragraph: SourceParagraph): List<SourceParagraph> {
    if (paragraph.text.length <= 600) return listOf(paragraph)
    // ponytail: sentence boundaries improve long prose; semantic rewriting remains an explicit AI action.
    val sentences = BreakIterator.getSentenceInstance(Locale.ENGLISH).apply { setText(paragraph.text) }
    val boundaries = mutableListOf<Int>()
    var boundary = sentences.first()
    while (boundary != BreakIterator.DONE) {
        boundaries += boundary
        boundary = sentences.next()
    }
    val chunks = mutableListOf<SourceParagraph>()
    var start = 0
    var end = 0
    for (next in boundaries.drop(1)) {
        if (next - start > 450 && end > start) {
            chunks += paragraph.slice(start, end)
            start = end
        }
        end = next
    }
    if (end > start) chunks += paragraph.slice(start, end)
    return chunks.ifEmpty { listOf(paragraph) }
}

/** Display/import sections retain the starting source line ID and exact UTF-16 source span. */
fun recipeInstructionParagraphs(raw: String): List<SourceParagraph> {
    val reference = referenceText(raw)
    val paragraphs = sourceParagraphs(raw).map { it.slice(0) }.filter { it.text.isNotEmpty() }
        .flatMap(::splitInlineSteps)
    val markers = paragraphs.mapIndexedNotNull { index, paragraph ->
        (instructionNumber.matchEntire(paragraph.text) ?: numberedHeading.matchEntire(paragraph.text))?.let { index to it }
    }
    fun number(match: MatchResult) = match.groupValues[1].ifEmpty { match.groupValues[3] }.toInt()
    val firstNumber = markers.firstOrNull()?.second?.let(::number)
    // Only remove a complete, credible numbered sequence; ambiguous numeric text remains visible.
    val numbered = markers.size >= 2 && (firstNumber == 0 || firstNumber == 1 || firstNumber == 2 && markers.first().first > 0) &&
        markers.withIndex().all { (ordinal, marker) ->
            val (index, match) = marker
            val bareNumber = match.value.all(Char::isDigit)
            val separated = index == 0 && firstNumber == 1 || index > 0 &&
                paragraphs[index].id.removePrefix("p").toInt() > paragraphs[index - 1].id.removePrefix("p").toInt() + 1
            // Bare numbers inside continuous prose can be quantities split across lines.
            (!bareNumber || separated) && number(match) == firstNumber!! + ordinal &&
                (match.groups[2] != null || paragraphs.getOrNull(index + 1)?.let {
                    instructionNumber.matchEntire(it.text) == null && stepLabel.matchEntire(it.text) == null
                } == true)
        }

    val numberedMarkers = if (numbered) markers.toMap() else emptyMap()
    val starts = mutableMapOf<Int, SourceParagraph?>()
    var explicitSteps = false
    paragraphs.forEachIndexed { index, paragraph ->
        val label = stepLabel.matchEntire(paragraph.text)
        val listItem = bullet.matchEntire(paragraph.text)
        val marker = label ?: numberedMarkers[index] ?: listItem
        if (marker != null) {
            explicitSteps = true
            val body = marker.groups[if (listItem != null && label == null && index !in numberedMarkers) 1 else 2]
                ?.takeIf { it.value.isNotBlank() }
            // Preserve an orphan heading rather than silently dropping the only remaining text.
            starts[index] = body?.let { paragraph.slice(it.range.first) }
                ?: paragraph.takeIf { index == paragraphs.lastIndex }
        } else if (paragraph.text.length <= 100 && paragraph.text.endsWith(':') && index < paragraphs.lastIndex) {
            starts[index] = paragraph
        }
    }
    if (starts.isEmpty()) {
        val joined = mutableListOf<SourceParagraph>()
        paragraphs.forEach { paragraph ->
            val previous = joined.lastOrNull()
            val lastLine = previous?.text?.substringAfterLast('\n').orEmpty().trim()
            val adjacent = previous != null && paragraph.id.removePrefix("p").toInt() ==
                previous.id.removePrefix("p").toInt() + previous.text.count { it == '\n' } + 1
            val wrapped = adjacent && lastLine.lastOrNull() !in listOf('.', '!', '?', ':', ';') &&
                (paragraph.text.first().isLowerCase() || paragraph.text.first().isDigit())
            // Ambiguous quantities stay verbatim with their text, never in a number-only card.
            if (previous != null && (wrapped || lastLine.isNotEmpty() && lastLine.all(Char::isDigit))) {
                joined[joined.lastIndex] = previous.copy(text = reference.substring(previous.start,
                    paragraph.start + paragraph.text.length))
            } else joined += paragraph
        }
        return if (markers.isEmpty()) joined.flatMap(::readableParagraphs) else joined
    }

    val sections = mutableListOf<SourceParagraph>()
    val current = mutableListOf<SourceParagraph>()
    fun finishSection() {
        if (current.isEmpty()) return
        val first = current.first()
        val last = current.last()
        if (!explicitSteps && last.start < paragraphs[starts.keys.first()].start) {
            // A trailing heading such as 'Pro Tips:' must not merge the preceding recipe steps.
            sections += current.flatMap(::readableParagraphs)
        } else sections += first.copy(text = reference.substring(first.start, last.start + last.text.length))
        current.clear()
    }
    paragraphs.forEachIndexed { index, paragraph ->
        if (index in starts) {
            finishSection()
            starts[index]?.let(current::add)
        } else current += paragraph
    }
    finishSection()
    return sections
}
