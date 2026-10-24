package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.RecipeQuery
import com.group26.aicooking.domain.model.RecipeSearchResult
import com.group26.aicooking.domain.repository.RecipeSearchDataSource
import java.util.Locale

class SearchRecipes(private val source: RecipeSearchDataSource) {
    suspend fun search(query: RecipeQuery): RecipeSearchResult {
        val name = query.name?.trim()?.takeIf(String::isNotEmpty)
        val category = query.category?.trim()?.takeIf(String::isNotEmpty)
        val area = query.area?.trim()?.takeIf(String::isNotEmpty)
        val required = query.requiredIngredients.orEmpty().map(::normalize).filter(String::isNotEmpty).distinct()
        val excluded = query.excludedIngredients.orEmpty().map(::normalize).filter(String::isNotEmpty).toSet()

        require(query.minDurationMinutes == null || query.minDurationMinutes >= 0) {
            "Minimum duration must not be negative."
        }
        require(query.maxDurationMinutes == null || query.maxDurationMinutes >= 0) {
            "Maximum duration must not be negative."
        }
        require(query.minDurationMinutes == null || query.maxDurationMinutes == null ||
            query.minDurationMinutes <= query.maxDurationMinutes) {
            "Minimum duration must not exceed maximum duration."
        }
        require(name != null || category != null || area != null || required.isNotEmpty()) {
            "Enter a name, category, area, or required ingredient to establish search candidates."
        }
        if (query.specialRequirements.orEmpty().isNotEmpty()) {
            throw UnsupportedOperationException("Special requirement filtering is not implemented yet.")
        }

        val results = mutableListOf<List<RecipePreview>>()
        if (name != null) {
            val found = source.findByName(name)
            if (found.isEmpty()) return RecipeSearchResult(emptyList(), emptyList())
            results += found
        }
        if (category != null) {
            val found = source.findByCategory(category)
            if (found.isEmpty()) return RecipeSearchResult(emptyList(), emptyList())
            results += found
        }
        if (area != null) {
            val found = source.findByArea(area)
            if (found.isEmpty()) return RecipeSearchResult(emptyList(), emptyList())
            results += found
        }
        if (required.isNotEmpty()) {
            val found = SearchRecipesByIngredients(source).searchByAllIngredients(required)
            if (found.isEmpty()) return RecipeSearchResult(emptyList(), emptyList())
            results += found
        }
        val ordered = results.sortedBy { it.size }
        val otherIds = ordered.drop(1).map { matches -> matches.mapTo(HashSet<String>()) { it.id } }
        val candidates = ordered.first().distinctBy(RecipePreview::id)
            .filter { recipe -> otherIds.all { recipe.id in it } }
        return ExcludeIngredientsFromRecipes(source).filterByDetails(
            candidates,
            excluded,
            query.minDurationMinutes,
            query.maxDurationMinutes,
        )
    }

    private fun normalize(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
}
