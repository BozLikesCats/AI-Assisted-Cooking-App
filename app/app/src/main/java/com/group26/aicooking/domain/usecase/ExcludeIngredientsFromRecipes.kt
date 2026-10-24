package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.IngredientExclusionResult
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.repository.RecipeSearchDataSource
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class ExcludeIngredientsFromRecipes(private val source: RecipeSearchDataSource) {
    suspend fun filter(
        candidates: List<RecipePreview>,
        excludedIngredients: List<String>,
    ): IngredientExclusionResult {
        val names = excludedIngredients.map(::normalize)
        require(names.none(String::isBlank)) { "Excluded ingredient names must not be blank." }
        val distinctCandidates = candidates.distinctBy(RecipePreview::id)
        if (names.isEmpty() || distinctCandidates.isEmpty()) {
            return IngredientExclusionResult(distinctCandidates, emptyList())
        }

        val excluded = names.toSet()
        val permits = Semaphore(4)
        val checked = coroutineScope {
            distinctCandidates.map { candidate ->
                async {
                    permits.withPermit {
                        val recipe = source.getRecipe(candidate.id)
                        when {
                            recipe == null || recipe.ingredients.isEmpty() -> candidate to Check.UNVERIFIED
                            recipe.ingredients.any { normalize(it.name) in excluded } -> candidate to Check.EXCLUDED
                            else -> candidate to Check.MATCH
                        }
                    }
                }
            }.awaitAll()
        }
        return IngredientExclusionResult(
            matches = checked.filter { it.second == Check.MATCH }.map { it.first },
            unverified = checked.filter { it.second == Check.UNVERIFIED }.map { it.first },
        )
    }

    private fun normalize(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    private enum class Check { MATCH, EXCLUDED, UNVERIFIED }
}
