package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.RecipeQuery
import com.group26.aicooking.domain.model.RecipeSearchResult
import com.group26.aicooking.domain.repository.RecipeDataSource
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class SearchRecipes(private val source: RecipeDataSource) {
    suspend fun search(query: RecipeQuery): RecipeSearchResult = filter(query, findCandidates(query))

    suspend fun search(query: RecipeQuery, areas: Set<String>): RecipeSearchResult {
        require(query.area.isNullOrBlank()) { "Use either query.area or multiple areas." }
        require(areas.isNotEmpty() && areas.none(String::isBlank)) { "Choose at least one non-blank area." }
        val normalized = areas.map(String::trim).sorted()
            .distinctBy { it.lowercase(Locale.ROOT) }.toSet()
        return filter(query, findCandidates(query, areas = normalized))
    }

    private suspend fun filter(query: RecipeQuery, candidates: List<RecipePreview>): RecipeSearchResult {
        val excluded = query.excludedIngredients.orEmpty().map(::normalizeIngredientName)
            .filter(String::isNotEmpty).toSet()
        return ExcludeIngredientsFromRecipes(source).filterByDetails(
            candidates,
            excluded,
            query.specialRequirements.orEmpty(),
        )
    }

    internal suspend fun findCandidates(
        query: RecipeQuery,
        fallbackIngredients: List<String> = emptyList(),
        areas: Set<String> = emptySet(),
    ): List<RecipePreview> {
        val name = query.name?.trim()?.takeIf(String::isNotEmpty)
        val category = query.category?.trim()?.takeIf(String::isNotEmpty)
        val area = query.area?.trim()?.takeIf(String::isNotEmpty)
        val selectedAreas = if (areas.isEmpty()) listOfNotNull(area) else areas.sorted()
        val required = query.requiredIngredients.orEmpty().map(::normalizeIngredientName)
            .filter(String::isNotEmpty).distinct()
        val fallback = fallbackIngredients.map(::normalizeIngredientName)
            .filter(String::isNotEmpty).distinct()

        val hasPositiveCondition = name != null || category != null || selectedAreas.isNotEmpty() || required.isNotEmpty()
        require(hasPositiveCondition || fallback.isNotEmpty()) {
            "Enter a name, category, area, or required ingredient to establish search candidates."
        }
        if (!hasPositiveCondition) {
            val candidates = mutableListOf<RecipePreview>()
            for (ingredient in fallback) candidates += source.findByIngredient(ingredient)
            return candidates.distinctBy(RecipePreview::id)
        }

        val results = mutableListOf<List<RecipePreview>>()
        if (name != null) {
            val found = source.findByName(name)
            currentCoroutineContext().ensureActive()
            if (found.isEmpty()) return emptyList()
            results += found
        }
        if (category != null) {
            val found = source.findByCategory(category)
            currentCoroutineContext().ensureActive()
            if (found.isEmpty()) return emptyList()
            results += found
        }
        if (selectedAreas.isNotEmpty()) {
            val found = mutableListOf<RecipePreview>()
            for (selectedArea in selectedAreas) {
                val previews = source.findByArea(selectedArea)
                currentCoroutineContext().ensureActive()
                found += previews.map { preview -> preview.copy(
                    cuisine = preview.cuisine?.takeIf(String::isNotBlank) ?: selectedArea,
                ) }
            }
            if (found.isEmpty()) return emptyList()
            results += found
        }
        if (required.isNotEmpty()) {
            val found = SearchRecipesByIngredients(source).searchByAllIngredients(required)
            if (found.isEmpty()) return emptyList()
            results += found
        }
        val ordered = results.sortedBy { it.size }
        val otherIds = ordered.drop(1).map { matches -> matches.mapTo(HashSet<String>()) { it.id } }
        val metadata = mutableMapOf<String, RecipePreview>()
        for (preview in results.flatten()) {
            val previous = metadata[preview.id]
            metadata[preview.id] = if (previous == null) preview else previous.copy(
                imageUrl = previous.imageUrl?.takeIf(String::isNotBlank) ?: preview.imageUrl,
                category = previous.category?.takeIf(String::isNotBlank) ?: preview.category,
                cuisine = previous.cuisine?.takeIf(String::isNotBlank) ?: preview.cuisine,
            )
        }
        return ordered.first().distinctBy(RecipePreview::id)
            .filter { recipe -> otherIds.all { recipe.id in it } }
            .map { recipe -> metadata.getValue(recipe.id).let { preview ->
                preview.copy(category = preview.category?.takeIf(String::isNotBlank) ?: category)
            } }
    }
}
