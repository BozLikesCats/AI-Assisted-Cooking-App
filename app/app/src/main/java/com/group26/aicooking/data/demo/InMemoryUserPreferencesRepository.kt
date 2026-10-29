package com.group26.aicooking.data.demo

import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Explicit substitute for tests and isolated prototypes; production uses Room. */
class InMemoryUserPreferencesRepository(initial: UserPreferences = UserPreferences()) : UserPreferencesRepository {
    private val preferences = MutableStateFlow(initial)
    override fun observe() = preferences.asStateFlow()
    override suspend fun get() = preferences.value
    override suspend fun save(preferences: UserPreferences) { this.preferences.value = preferences }
    override suspend fun clear() { preferences.value = UserPreferences() }
}
