package com.group26.aicooking.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.group26.aicooking.data.local.entity.UserPreferencesEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserPreferencesDao {
    @Query("SELECT * FROM user_preferences WHERE id = 1")
    fun observe(): Flow<UserPreferencesEntity?>

    @Query("SELECT * FROM user_preferences WHERE id = 1")
    suspend fun get(): UserPreferencesEntity?

    @Upsert
    suspend fun upsert(preferences: UserPreferencesEntity)

    @Query("DELETE FROM user_preferences WHERE id = 1")
    suspend fun clear()
}
