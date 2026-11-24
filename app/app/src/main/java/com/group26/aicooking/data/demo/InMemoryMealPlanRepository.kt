package com.group26.aicooking.data.demo

import com.group26.aicooking.domain.model.MealSlot
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.canPlanMeal
import com.group26.aicooking.domain.repository.MealPlanRepository
import com.group26.aicooking.domain.repository.MealPlanUpdate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class InMemoryMealPlanRepository : MealPlanRepository {
    private val meals = MutableStateFlow<Map<MealSlot, Recipe>>(emptyMap())
    private val lock = Mutex()

    override fun observe() = meals.asStateFlow()

    override suspend fun update(slot: MealSlot, expected: Recipe?, recipe: Recipe?): MealPlanUpdate = lock.withLock {
        require(recipe == null || recipe.canPlanMeal())
        val current = meals.value[slot]
        when {
            current == recipe -> MealPlanUpdate.UNCHANGED
            current != expected -> MealPlanUpdate.CONFLICT
            else -> {
                meals.value = if (recipe == null) meals.value - slot else meals.value + (slot to recipe)
                MealPlanUpdate.SAVED
            }
        }
    }
}
