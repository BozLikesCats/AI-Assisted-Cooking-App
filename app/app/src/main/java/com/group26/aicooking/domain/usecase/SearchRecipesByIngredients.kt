package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.repository.RecipeDataSource
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class IngredientCandidateSearchResult(
    val candidates: List<RecipePreview>,
    val emptyIngredients: List<String>,
)

class SearchRecipesByIngredients(private val source: RecipeDataSource) {
    suspend fun searchByAnyIngredients(ingredients: List<String>): IngredientCandidateSearchResult {
        val names = ingredients.map(::normalizeIngredientName).filter(String::isNotEmpty).distinct().sorted()
        require(names.isNotEmpty() && names.size <= 12) { "Choose 1–12 ingredients." }
        val previews = linkedMapOf<String, RecipePreview>()
        val empty = mutableListOf<String>()
        for (name in names) {
            val found = source.findByIngredient(name)
            currentCoroutineContext().ensureActive()
            if (found.isEmpty()) empty += name
            for (preview in found) {
                val previous = previews[preview.id]
                previews[preview.id] = previous?.copy(
                    imageUrl = previous.imageUrl?.takeIf(String::isNotBlank) ?: preview.imageUrl,
                    category = previous.category?.takeIf(String::isNotBlank) ?: preview.category,
                    cuisine = previous.cuisine?.takeIf(String::isNotBlank) ?: preview.cuisine,
                ) ?: preview
            }
        }
        return IngredientCandidateSearchResult(previews.values.toList(), empty)
    }

    suspend fun searchByAllIngredients(ingredients: List<String>): List<RecipePreview> {
        require(ingredients.isNotEmpty()) { "Enter at least one ingredient." }
        val names = ingredients.map { it.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT) }
        require(names.none(String::isBlank)) { "Ingredient names must not be blank." }

        val results = mutableListOf<List<RecipePreview>>()
        for (name in names.distinct()) {
            val matches = source.findByIngredient(name)
            if (matches.isEmpty()) return emptyList()
            results += matches
        }

        val ordered = results.sortedBy { it.size }
        val otherIds = ordered.drop(1).map { matches -> matches.mapTo(HashSet<String>()) { it.id } }
        return ordered.first().distinctBy(RecipePreview::id)
            .filter { recipe -> otherIds.all { recipe.id in it } }
    }
}
