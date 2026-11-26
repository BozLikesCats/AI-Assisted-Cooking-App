package com.group26.aicooking.domain.model

data class RecommendationSignals(
    val favoriteIds: Set<String> = emptySet(),
    val lastViewed: Map<String, Long> = emptyMap(),
) {
    val order: Comparator<String> = compareByDescending<String> { it in favoriteIds }
        .thenByDescending { lastViewed[it] ?: 0L }
}
