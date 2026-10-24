package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.IngredientExclusionResult
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.RecipeSearchResult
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
        val result = filterByDetails(candidates, names.toSet(), null, null)
        return IngredientExclusionResult(result.matches, result.unverified)
    }

    internal suspend fun filterByDetails(
        candidates: List<RecipePreview>,
        excludedIngredients: Set<String>,
        minMinutes: Int?,
        maxMinutes: Int?,
    ): RecipeSearchResult {
        val distinctCandidates = candidates.distinctBy(RecipePreview::id)
        if ((excludedIngredients.isEmpty() && minMinutes == null && maxMinutes == null) || distinctCandidates.isEmpty()) {
            return RecipeSearchResult(distinctCandidates, emptyList())
        }

        val permits = Semaphore(4)
        val checked = coroutineScope {
            distinctCandidates.map { candidate ->
                async {
                    permits.withPermit {
                        val recipe = source.getRecipe(candidate.id)
                        when {
                            recipe == null -> candidate to Check.UNVERIFIED
                            excludedIngredients.isNotEmpty() && recipe.ingredients.any {
                                normalize(it.name) in excludedIngredients
                            } -> candidate to Check.EXCLUDED
                            minMinutes != null && recipe.minutes != null && recipe.minutes < minMinutes ->
                                candidate to Check.EXCLUDED
                            maxMinutes != null && recipe.minutes != null && recipe.minutes > maxMinutes ->
                                candidate to Check.EXCLUDED
                            excludedIngredients.isNotEmpty() && recipe.ingredients.isEmpty() ->
                                candidate to Check.UNVERIFIED
                            (minMinutes != null || maxMinutes != null) && recipe.minutes == null ->
                                candidate to Check.UNVERIFIED
                            else -> candidate to Check.MATCH
                        }
                    }
                }
            }.awaitAll()
        }
        return RecipeSearchResult(
            matches = checked.filter { it.second == Check.MATCH }.map { it.first },
            unverified = checked.filter { it.second == Check.UNVERIFIED }.map { it.first },
        )
    }

    private fun normalize(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    private enum class Check { MATCH, EXCLUDED, UNVERIFIED }
}
