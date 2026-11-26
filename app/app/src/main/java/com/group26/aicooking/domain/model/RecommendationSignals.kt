package com.group26.aicooking.domain.model

import kotlinx.serialization.Serializable

enum class RecipeHistoryStage { VIEWED, STARTED, COMPLETED }

@Serializable
data class CookingHistory(val lastStartedAt: Long = 0, val lastCompletedAt: Long = 0) {
    init {
        require(lastStartedAt in 0..253402300799999L && lastCompletedAt in 0..253402300799999L)
    }

    fun mergedWith(other: CookingHistory) =
        CookingHistory(maxOf(lastStartedAt, other.lastStartedAt), maxOf(lastCompletedAt, other.lastCompletedAt))

    companion object {
        fun record(stage: RecipeHistoryStage, occurredAt: Long): CookingHistory {
            require(occurredAt > 0)
            return when (stage) {
                RecipeHistoryStage.STARTED -> CookingHistory(lastStartedAt = occurredAt)
                RecipeHistoryStage.COMPLETED -> CookingHistory(lastCompletedAt = occurredAt)
                RecipeHistoryStage.VIEWED -> error("Views use the browse history record.")
            }
        }
    }
}

data class RecommendationSignals(
    val favoriteIds: Set<String> = emptySet(),
    val lastViewed: Map<String, Long> = emptyMap(),
    val cookingHistory: Map<String, CookingHistory> = emptyMap(),
    val lessRecommendedIds: Set<String> = emptySet(),
) {
    val feedbackOrder: Comparator<String> = compareBy { it in lessRecommendedIds }
    fun historyStage(id: String): RecipeHistoryStage? {
        val cooking = cookingHistory[id]
        return when {
            (cooking?.lastCompletedAt ?: 0) > 0 -> RecipeHistoryStage.COMPLETED
            (cooking?.lastStartedAt ?: 0) > 0 -> RecipeHistoryStage.STARTED
            id in lastViewed -> RecipeHistoryStage.VIEWED
            else -> null
        }
    }

    val order: Comparator<String> = compareByDescending<String> { it in favoriteIds }
        .thenByDescending { historyStage(it)?.ordinal ?: -1 }
        .thenByDescending { id -> when (historyStage(id)) {
            RecipeHistoryStage.COMPLETED -> cookingHistory.getValue(id).lastCompletedAt
            RecipeHistoryStage.STARTED -> cookingHistory.getValue(id).lastStartedAt
            RecipeHistoryStage.VIEWED -> lastViewed.getValue(id)
            null -> 0L
        } }
}
