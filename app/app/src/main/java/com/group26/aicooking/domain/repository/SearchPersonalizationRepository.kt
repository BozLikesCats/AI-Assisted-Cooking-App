package com.group26.aicooking.domain.repository

import com.group26.aicooking.domain.model.SavedIngredientSearch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

interface SearchPersonalizationRepository {
    fun observeTemplates(): Flow<List<SavedIngredientSearch>>
    fun observeFeedback(): Flow<Set<String>>
    suspend fun saveTemplate(template: SavedIngredientSearch, create: Boolean)
    suspend fun deleteTemplate(id: String)
    suspend fun setLessRecommended(recipeId: String, value: Boolean)
}

class InMemorySearchPersonalizationRepository : SearchPersonalizationRepository {
    private val templates = MutableStateFlow(emptyMap<String, SavedIngredientSearch>())
    private val feedback = MutableStateFlow(emptySet<String>())

    override fun observeTemplates() = templates.map { rows -> rows.values.sortedBy { it.name } }
    override fun observeFeedback() = feedback
    override suspend fun saveTemplate(template: SavedIngredientSearch, create: Boolean) {
        templates.update {
            check(create == (template.id !in it))
            it + (template.id to template)
        }
    }
    override suspend fun deleteTemplate(id: String) = templates.update { it - id }
    override suspend fun setLessRecommended(recipeId: String, value: Boolean) =
        feedback.update { if (value) it + recipeId else it - recipeId }
}
