package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.CookingHistory
import com.group26.aicooking.domain.model.RecipeHistoryStage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

interface BrowseHistoryRepository {
    fun observe(): Flow<Map<String, Long>>
    suspend fun record(recipeId: String, visitId: String, viewedAt: Long)
    fun observeCooking(): Flow<Map<String, CookingHistory>>
    suspend fun recordCooking(recipeId: String, sessionId: String, stage: RecipeHistoryStage, occurredAt: Long)
}

class InMemoryBrowseHistoryRepository : BrowseHistoryRepository {
    private val history = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val cooking = MutableStateFlow<Map<String, CookingHistory>>(emptyMap())
    override fun observe(): Flow<Map<String, Long>> = history
    override suspend fun record(recipeId: String, visitId: String, viewedAt: Long) {
        require(recipeId.isNotBlank() && visitId.isNotBlank() && viewedAt > 0)
        history.update { it + (recipeId to maxOf(it[recipeId] ?: 0, viewedAt)) }
    }
    override fun observeCooking(): Flow<Map<String, CookingHistory>> = cooking
    override suspend fun recordCooking(recipeId: String, sessionId: String, stage: RecipeHistoryStage, occurredAt: Long) {
        require(recipeId.isNotBlank() && sessionId.isNotBlank())
        val event = CookingHistory.record(stage, occurredAt)
        cooking.update { it + (recipeId to (it[recipeId] ?: CookingHistory()).mergedWith(event)) }
    }
}
