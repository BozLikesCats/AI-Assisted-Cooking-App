package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.IngredientExclusionResult
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.RecipeSearchResult
import com.group26.aicooking.domain.model.SpecialRequirement
import com.group26.aicooking.domain.repository.RecipeDataSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class ExcludeIngredientsFromRecipes(private val source: RecipeDataSource) {
    suspend fun filter(
        candidates: List<RecipePreview>,
        excludedIngredients: List<String>,
    ): IngredientExclusionResult {
        val names = excludedIngredients.map(::normalizeIngredientName)
        require(names.none(String::isBlank)) { "Excluded ingredient names must not be blank." }
        val result = filterByDetails(candidates, names.toSet())
        return IngredientExclusionResult(result.matches, result.unverified)
    }

    internal suspend fun filterByDetails(
        candidates: List<RecipePreview>,
        excludedIngredients: Set<String>,
        specialRequirements: Set<SpecialRequirement> = emptySet(),
    ): RecipeSearchResult {
        val distinctCandidates = candidates.distinctBy(RecipePreview::id)
        if ((excludedIngredients.isEmpty() && specialRequirements.isEmpty()) || distinctCandidates.isEmpty()) {
            return RecipeSearchResult(distinctCandidates, emptyList())
        }

        val permits = Semaphore(4)
        val checked = coroutineScope {
            distinctCandidates.map { candidate ->
                async {
                    permits.withPermit {
                        val recipe = source.getRecipe(candidate.id)
                        candidate to checkRecipeDetails(
                            recipe, excludedIngredients,
                            requireIngredients = excludedIngredients.isNotEmpty(),
                            specialRequirements = specialRequirements,
                        )
                    }
                }
            }.awaitAll()
        }
        return RecipeSearchResult(
            matches = checked.filter { it.second == RecipeDetailStatus.MATCH }.map { it.first },
            unverified = checked.filter { it.second == RecipeDetailStatus.UNVERIFIED }.map { it.first },
        )
    }
}
