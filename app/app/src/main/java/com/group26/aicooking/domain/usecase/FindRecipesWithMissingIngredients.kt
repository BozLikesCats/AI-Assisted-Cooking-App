package com.group26.aicooking.domain.usecase
import com.group26.aicooking.domain.model.RecommendationSignals

import com.group26.aicooking.domain.model.MissingIngredientMatch
import com.group26.aicooking.domain.model.MissingIngredientSearchResult
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.RecipeQuery
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.model.PreferenceIssue
import com.group26.aicooking.domain.model.PreferenceIssueKind
import com.group26.aicooking.domain.repository.RecipeDataSource
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class FindRecipesWithMissingIngredients(private val source: RecipeDataSource) {
    suspend fun evaluateBatch(
        candidates: List<RecipePreview>,
        availableIngredients: List<String>,
        preferences: UserPreferences,
        knownDetails: Map<String, Recipe?> = emptyMap(),
        lastAllowedMinute: Int? = null,
    ): MissingIngredientSearchResult {
        val available = availableIngredients.map(::normalizeIngredientName).filter(String::isNotEmpty).distinct()
        require(available.isNotEmpty() && available.size <= 12) { "Choose 1–12 ingredients." }
        val checked = EvaluateRecipePreferences(source).evaluate(candidates, preferences, knownDetails,
            requireIngredientDetails = true, lastAllowedMinute = lastAllowedMinute)
        val matches = mutableListOf<MissingIngredientMatch>()
        val unverified = mutableListOf<RecipePreview>()
        val reasons = mutableMapOf<String, List<PreferenceIssue>>()
        val uncertainMatches = mutableMapOf<String, MissingIngredientMatch>()
        var excluded = checked.excludedCount
        for (preview in checked.matches + checked.unverified) {
            val recipe = checked.details[preview.id]
            val match = recipe?.let { ingredientMatch(preview, it, available) }
            val issues = checked.unverifiedReasons[preview.id].orEmpty().toMutableList()
            when {
                match != null && match.matchedIngredientCount == 0 -> { excluded++; continue }
                recipe == null -> issues += PreferenceIssue("Available ingredients", PreferenceIssueKind.MISSING_DETAIL)
                match == null -> issues += PreferenceIssue("Available ingredients", PreferenceIssueKind.MISSING_INGREDIENTS)
            }
            if (issues.isEmpty()) matches += checkNotNull(match)
            else {
                unverified += preview
                reasons[preview.id] = issues.distinct()
                if (match != null) uncertainMatches[preview.id] = match
            }
        }
        return MissingIngredientSearchResult(matches.sortedWith(ingredientMatchOrderFor(preferences.flavors)),
            unverified.sortedWith(unverifiedIngredientOrder(uncertainMatches, preferences.flavors)),
            reasons, uncertainMatches, excluded, checked.details,
            checked.matchedFlavors.filterKeys { id -> matches.any { it.recipe.id == id } || reasons.containsKey(id) })
    }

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
        val permits = Semaphore(4)
        val checked = coroutineScope {
            candidates.map { candidate ->
                async {
                    permits.withPermit {
                        val recipe = source.getRecipe(candidate.id)
                        val detailStatus = checkRecipeDetails(
                            recipe, excluded,
                            requireIngredients = true,
                            specialRequirements = query.specialRequirements.orEmpty(),
                        )
                        when {
                            detailStatus == RecipeDetailStatus.EXCLUDED -> CandidateResult.Excluded
                            recipe == null || recipe.ingredients.none { it.name.isNotBlank() } ->
                                CandidateResult.Unverified(candidate)
                            else -> {
                                val match = checkNotNull(ingredientMatch(candidate, recipe, available))
                                if (match.missingIngredientCount > maxMissingIngredients) {
                                    CandidateResult.Excluded
                                } else if (detailStatus == RecipeDetailStatus.UNVERIFIED) {
                                    CandidateResult.Unverified(candidate)
                                } else {
                                    CandidateResult.Match(match)
                                }
                            }
                        }
                    }
                }
            }.awaitAll()
        }
        val matches = checked.filterIsInstance<CandidateResult.Match>().map { it.value }
            .sortedWith(ingredientMatchOrder)
        val unverified = checked.filterIsInstance<CandidateResult.Unverified>().map { it.preview }
        return MissingIngredientSearchResult(matches, unverified)
    }

    private sealed interface CandidateResult {
        data class Match(val value: MissingIngredientMatch) : CandidateResult
        data class Unverified(val preview: RecipePreview) : CandidateResult
        data object Excluded : CandidateResult
    }
}

val ingredientMatchOrder: Comparator<MissingIngredientMatch> = ingredientMatchOrderFor(emptySet())

fun ingredientMatchPriority(flavors: Set<String>, signals: RecommendationSignals): Comparator<MissingIngredientMatch> = compareBy<MissingIngredientMatch> { it.missingIngredientCount }
    .thenByDescending { it.matchedIngredientCount }
    .thenByDescending { it.recipe.support.matchedFlavors(flavors).isNotEmpty() }
    .thenComparator { left, right -> signals.order.compare(left.recipe.id, right.recipe.id) }

fun ingredientMatchOrderFor(flavors: Set<String>, signals: RecommendationSignals = RecommendationSignals()): Comparator<MissingIngredientMatch> =
    ingredientMatchPriority(flavors, signals).thenBy { it.recipe.title.lowercase(Locale.ROOT) }.thenBy { it.recipe.id }

fun unverifiedIngredientPriority(matches: Map<String, MissingIngredientMatch>, flavors: Set<String>, signals: RecommendationSignals): Comparator<RecipePreview> =
    compareBy<RecipePreview> { matches[it.id]?.missingIngredientCount ?: Int.MAX_VALUE }
        .thenByDescending { matches[it.id]?.matchedIngredientCount ?: 0 }
        .thenByDescending { it.support.matchedFlavors(flavors).isNotEmpty() }
        .thenComparator { left, right -> signals.order.compare(left.id, right.id) }

fun unverifiedIngredientOrder(matches: Map<String, MissingIngredientMatch>, flavors: Set<String>, signals: RecommendationSignals = RecommendationSignals()): Comparator<RecipePreview> =
    unverifiedIngredientPriority(matches, flavors, signals).thenBy { it.title.lowercase(Locale.ROOT) }.thenBy { it.id }

private fun ingredientMatch(preview: RecipePreview, recipe: Recipe, available: List<String>): MissingIngredientMatch? {
    val names = recipe.ingredients.map { it.name.trim().replace(Regex("\\s+"), " ") }
        .filter(String::isNotEmpty).distinctBy(::normalizeIngredientName)
    if (names.isEmpty()) return null
    val missing = names.filter { name -> available.none { IngredientNameMatcher.matches(name, it) } }
    return MissingIngredientMatch(preview, missing, names.size - missing.size, names.size, names - missing.toSet())
}
