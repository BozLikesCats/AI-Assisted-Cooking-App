package com.group26.aicooking.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

interface BrowseHistoryRepository {
    fun observe(): Flow<Map<String, Long>>
    suspend fun record(recipeId: String, visitId: String, viewedAt: Long)
}

class InMemoryBrowseHistoryRepository : BrowseHistoryRepository {
    private val history = MutableStateFlow<Map<String, Long>>(emptyMap())
    override fun observe(): Flow<Map<String, Long>> = history
    override suspend fun record(recipeId: String, visitId: String, viewedAt: Long) {
        require(recipeId.isNotBlank() && visitId.isNotBlank() && viewedAt > 0)
        history.update { it + (recipeId to maxOf(it[recipeId] ?: 0, viewedAt)) }
    }
}
