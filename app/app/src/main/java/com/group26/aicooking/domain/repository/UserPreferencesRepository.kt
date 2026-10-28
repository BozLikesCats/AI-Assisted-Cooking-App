package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow

interface UserPreferencesRepository {
    fun observe(): Flow<UserPreferences>
    suspend fun get(): UserPreferences
    suspend fun save(preferences: UserPreferences)
    suspend fun clear()
}
