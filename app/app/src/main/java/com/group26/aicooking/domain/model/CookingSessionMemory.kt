package com.group26.aicooking.domain.model

import java.util.UUID

data class CookingMemoryTurn(val id: String, val role: String, val text: String, val stepId: String)
data class CookingMemoryNote(val quote: String, val sourceTurnId: String, val stepId: String, val pinned: Boolean)
data class CookingMemoryAction(val type: String, val stepId: String)

/** Conversation data belongs to one cooking session; the recipe and live timer remain authoritative elsewhere. */
class CookingSessionMemory(val sessionId: String) {
    private val turns = mutableListOf<CookingMemoryTurn>()
    private val notes = mutableListOf<CookingMemoryNote>()
    private val actions = mutableListOf<CookingMemoryAction>()

    fun question(text: String, stepId: String): String = UUID.randomUUID().toString().also { id ->
        turns += CookingMemoryTurn(id, "user", text, stepId)
    }

    fun answer(text: String, stepId: String) {
        turns += CookingMemoryTurn(UUID.randomUUID().toString(), "assistant", text, stepId)
    }

    fun remember(questionId: String, question: String, stepId: String, quotes: List<String>, pinned: Boolean = false) {
        quotes.take(5).forEach { quote ->
            if (quote.isBlank() || quote.length > 200 || !question.contains(quote)) return@forEach
            val previous = notes.indexOfFirst { it.quote == quote }
            if (previous >= 0) {
                if (pinned) notes[previous] = notes[previous].copy(pinned = true)
                return@forEach
            }
            notes += CookingMemoryNote(quote, questionId, stepId, pinned)
        }
    }

    fun action(type: String, stepId: String) { actions += CookingMemoryAction(type, stepId) }

    fun recentTurns(maxCharacters: Int = 4000): List<CookingMemoryTurn> {
        val selected = mutableListOf<CookingMemoryTurn>()
        var length = 0
        for (turn in turns.asReversed()) {
            if (selected.size == 6 || length + turn.text.length > maxCharacters) break
            selected += turn
            length += turn.text.length
        }
        return selected.asReversed()
    }

    fun importantNotes(): List<CookingMemoryNote> {
        val pinned = notes.filter { it.pinned }.takeLast(12)
        val ordinary = notes.filterNot { it.pinned }.takeLast(12 - pinned.size)
        return (pinned + ordinary).sortedBy(notes::indexOf)
    }

    fun earlierUserTurns(maxCharacters: Int = 2500): List<CookingMemoryTurn> {
        val recentIds = recentTurns().map { it.id }.toSet()
        val selected = mutableListOf<CookingMemoryTurn>()
        var length = 0
        for (turn in turns.asReversed()) {
            if (selected.size == 20 || length >= maxCharacters) break
            if (turn.role != "user" || turn.id in recentIds || length + turn.text.length > maxCharacters) continue
            selected += turn
            length += turn.text.length
        }
        return selected.asReversed()
    }
    fun recentActions() = actions.takeLast(8)
    fun transcript(): List<CookingMemoryTurn> = turns.toList()
}
