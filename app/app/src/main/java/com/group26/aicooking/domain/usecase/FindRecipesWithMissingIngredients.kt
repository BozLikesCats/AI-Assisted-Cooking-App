package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.MissingIngredientMatch
import com.group26.aicooking.domain.model.MissingIngredientSearchResult
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.RecipeQuery
import com.group26.aicooking.domain.repository.RecipeSearchDataSource
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class FindRecipesWithMissingIngredients(private val source: RecipeSearchDataSource) {
    suspend fun search(
        availableIngredients: List<String>,
        maxMissingIngredients: Int,
        query: RecipeQuery = RecipeQuery(),
    ): MissingIngredientSearchResult {
        require(maxMissingIngredients >= 0) { "Maximum missing ingredient count must not be negative." }
        val available = availableIngredients.map(::normalizeIngredientName)
            .filter(String::isNotEmpty).distinct()
        val candidates = SearchRecipes(source).findCandidates(query, available)
        if (candidates.isEmpty()) return MissingIngredientSearchResult(emptyList(), emptyList())

        val excluded = query.excludedIngredients.orEmpty().map(::normalizeIngredientName)
            .filter(String::isNotEmpty).toSet()
        val availableNames = available.toSet()
        val permits = Semaphore(4)
        val checked = coroutineScope {
            candidates.map { candidate ->
                async {
                    permits.withPermit {
                        val recipe = source.getRecipe(candidate.id)
                        val detailStatus = checkRecipeDetails(
                            recipe, excluded, query.minDurationMinutes, query.maxDurationMinutes,
                            requireIngredients = true,
                            specialRequirements = query.specialRequirements.orEmpty(),
                        )
                        when {
                            detailStatus == RecipeDetailStatus.EXCLUDED -> CandidateResult.Excluded
                            recipe == null || recipe.ingredients.none { it.name.isNotBlank() } ->
                                CandidateResult.Unverified(candidate)
                            else -> {
                                val names = recipe.ingredients.map { it.name.trim().replace(Regex("\\s+"), " ") }
                                    .filter(String::isNotEmpty)
                                    .distinctBy(::normalizeIngredientName)
                                val missing = names.filter { normalizeIngredientName(it) !in availableNames }
                                if (missing.size > maxMissingIngredients) {
                                    CandidateResult.Excluded
                                } else if (detailStatus == RecipeDetailStatus.UNVERIFIED) {
                                    CandidateResult.Unverified(candidate)
                                } else {
                                    CandidateResult.Match(MissingIngredientMatch(
                                        recipe = candidate,
                                        missingIngredients = missing,
                                        matchedIngredientCount = names.size - missing.size,
                                        totalIngredientCount = names.size,
                                    ))
                                }
                            }
                        }
                    }
                }
            }.awaitAll()
        }
        val matches = checked.filterIsInstance<CandidateResult.Match>().map { it.value }
            .sortedWith(compareBy<MissingIngredientMatch> { it.missingIngredientCount }
                .thenByDescending { it.matchedIngredientCount }
                .thenBy { it.recipe.title.lowercase(Locale.ROOT) }
                .thenBy { it.recipe.id })
        val unverified = checked.filterIsInstance<CandidateResult.Unverified>().map { it.preview }
        return MissingIngredientSearchResult(matches, unverified)
    }

    private sealed interface CandidateResult {
        data class Match(val value: MissingIngredientMatch) : CandidateResult
        data class Unverified(val preview: RecipePreview) : CandidateResult
        data object Excluded : CandidateResult
    }
}
