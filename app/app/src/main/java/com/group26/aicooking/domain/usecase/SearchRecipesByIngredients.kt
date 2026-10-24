package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.repository.RecipeSearchDataSource
import java.util.Locale

class SearchRecipesByIngredients(private val source: RecipeSearchDataSource) {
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
