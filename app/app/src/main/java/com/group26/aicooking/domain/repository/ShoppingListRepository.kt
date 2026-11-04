package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.ShoppingChange
import com.group26.aicooking.domain.model.ShoppingItem
import kotlinx.coroutines.flow.Flow

interface ShoppingListRepository {
    fun observe(): Flow<List<ShoppingItem>>
    /** Returns the number of newly inserted source requirements. */
    suspend fun change(change: ShoppingChange): Int
}
