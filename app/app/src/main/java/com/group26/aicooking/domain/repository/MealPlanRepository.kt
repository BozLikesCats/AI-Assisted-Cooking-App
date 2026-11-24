package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.MealSlot
import com.group26.aicooking.domain.model.Recipe
import kotlinx.coroutines.flow.Flow

enum class MealPlanUpdate { SAVED, UNCHANGED, CONFLICT }

interface MealPlanRepository {
    fun observe(): Flow<Map<MealSlot, Recipe>>
    suspend fun update(slot: MealSlot, expected: Recipe?, recipe: Recipe?): MealPlanUpdate
}
