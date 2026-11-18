package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.PersonalRecipe
import kotlinx.coroutines.flow.Flow

interface PersonalRecipeRepository {
    fun observeAll(): Flow<List<PersonalRecipe>>
    suspend fun get(id: String): PersonalRecipe?
    suspend fun save(recipe: PersonalRecipe, create: Boolean)
    suspend fun remove(id: String)
}

