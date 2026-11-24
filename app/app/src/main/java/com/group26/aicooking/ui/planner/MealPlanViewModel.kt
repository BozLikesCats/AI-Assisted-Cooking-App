package com.group26.aicooking.ui.planner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.MealSlot
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.repository.MealPlanRepository
import com.group26.aicooking.ui.recipe.ContentStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class MealPlanState(
    val meals: Map<MealSlot, Recipe> = emptyMap(),
    val status: ContentStatus = ContentStatus.LOADING,
)

internal class MealPlanViewModel(private val repository: MealPlanRepository) : ViewModel() {
    private val mutable = MutableStateFlow(MealPlanState())
    private var observer: Job? = null
    val state = mutable.asStateFlow()

    init { load() }

    fun load() {
        observer?.cancel()
        mutable.value = mutable.value.copy(status = ContentStatus.LOADING)
        observer = viewModelScope.launch {
            try {
                repository.observe().collect { mutable.value = MealPlanState(it, ContentStatus.READY) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutable.value = mutable.value.copy(status = ContentStatus.ERROR)
            }
        }
    }

    suspend fun update(slot: MealSlot, expected: Recipe?, recipe: Recipe?) = repository.update(slot, expected, recipe)
}
