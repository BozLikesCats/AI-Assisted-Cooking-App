package com.group26.aicooking.data.demo

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.PersonalRecipeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class InMemoryPersonalRecipeRepository : PersonalRecipeRepository {
    private val rows = MutableStateFlow<List<PersonalRecipe>>(emptyList())
    private val lock = Mutex()
    override fun observeAll() = rows.asStateFlow()
    override suspend fun get(id: String) = rows.value.find { it.id == id }
    override suspend fun save(recipe: PersonalRecipe, create: Boolean) = lock.withLock {
        recipe.validate()
        val previous = get(recipe.id)
        check(create || previous != null) { "PERSONAL_RECIPE_DELETED" }
        check(!create || previous == null) { "ALREADY_EXISTS" }
        if (previous != null) require(previous.original.recipe == recipe.original.recipe && previous.original.source == recipe.original.source && previous.createdAt == recipe.createdAt)
        require(rows.value.none { it.id != recipe.id && normalizedPersonalName(it.recipe.title) == normalizedPersonalName(recipe.recipe.title) }) { "PERSONAL_RECIPE_NAME_CONFLICT" }
        rows.value = rows.value.filterNot { it.id == recipe.id } + recipe
    }
    override suspend fun remove(id: String) = lock.withLock { rows.value = rows.value.filterNot { it.id == id } }
}
