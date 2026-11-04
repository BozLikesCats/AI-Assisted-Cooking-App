package com.group26.aicooking.data.demo

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.ShoppingListRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class InMemoryShoppingListRepository : ShoppingListRepository {
    private val state = MutableStateFlow<List<ShoppingItem>>(emptyList())
    private val lock = Mutex()
    override fun observe() = state.asStateFlow()
    override suspend fun change(change: ShoppingChange): Int = lock.withLock {
        val oldIds = state.value.flatMap { it.entries }.map { it.id }.toSet()
        state.value = changeShoppingList(state.value, change, System.currentTimeMillis())
        state.value.sumOf { item -> item.entries.count { it.id !in oldIds } }
    }
}
