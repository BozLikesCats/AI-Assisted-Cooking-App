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
import com.group26.aicooking.domain.model.PreferenceOptions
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
        excludedIngredients: Set<String> = emptySet(),
        requireVerifiedPreferences: Boolean = false,
        firstAllowedMinute: Int? = null,
        allowEmptyPantry: Boolean = false,
    ): MissingIngredientSearchResult {
        val available = availableIngredients.map(::normalizeIngredientName).filter(String::isNotEmpty).distinct()
        require((allowEmptyPantry || available.isNotEmpty()) && available.size <= 12) { "Choose 1–12 ingredients." }
        val checked = EvaluateRecipePreferences(source).evaluate(candidates, preferences, knownDetails,
            requireIngredientDetails = true, lastAllowedMinute = lastAllowedMinute, firstAllowedMinute = firstAllowedMinute)
        val matches = mutableListOf<MissingIngredientMatch>()
        val unverified = mutableListOf<RecipePreview>()
        val reasons = mutableMapOf<String, List<PreferenceIssue>>()
        val uncertainMatches = mutableMapOf<String, MissingIngredientMatch>()
        var excluded = checked.excludedCount
        for (preview in checked.matches + checked.unverified) {
            val recipe = checked.details[preview.id]
            if (requireVerifiedPreferences && !matchesSavedIngredientPreferences(recipe, preferences)) {
                excluded++
                continue
            }
            val match = recipe?.let { ingredientMatch(preview, it, available) }
            val issues = checked.unverifiedReasons[preview.id].orEmpty().toMutableList()
            if (excludedIngredients.isNotEmpty()) {
                val status = checkRecipeDetails(recipe, excludedIngredients, requireIngredients = true)
                if (status == RecipeDetailStatus.EXCLUDED) { excluded++; continue }
                if (status == RecipeDetailStatus.UNVERIFIED || recipe?.ingredients?.any { it.name.isBlank() } == true)
                    issues += PreferenceIssue("Excluded ingredients", PreferenceIssueKind.MISSING_INGREDIENTS, excludedIngredients.sorted())
            }
            when {
                available.isNotEmpty() && match != null && match.matchedIngredientCount == 0 -> { excluded++; continue }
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

/** Unknown preference evidence cannot enter the AI ingredient results. */
internal fun matchesSavedIngredientPreferences(recipe: Recipe?, preferences: UserPreferences): Boolean {
    if (recipe == null || checkRecipePreferences(recipe, preferences).first != RecipeDetailStatus.MATCH) return false
    if (preferences.flavors.any { it !in PreferenceOptions.flavors }) return false
    if (preferences.cuisines.isNotEmpty() && preferences.cuisines.none(recipe::matchesCuisine)) return false
    if (!preferences.defaultCategory.isNullOrBlank() && !recipe.category.equals(preferences.defaultCategory.trim(), true)) return false
    if (!preferences.defaultArea.isNullOrBlank() && !recipe.matchesCuisine(preferences.defaultArea)) return false
    if (preferences.requiredIngredients.any { name -> recipe.ingredients.none { IngredientNameMatcher.matches(it.name, name) } }) return false
    if (preferences.excludedIngredients.isNotEmpty() && recipe.ingredients.any { it.name.isBlank() }) return false
    return checkRecipeDetails(recipe, preferences.excludedIngredients.toSet(), requireIngredients = true,
        specialRequirements = preferences.specialRequirements) == RecipeDetailStatus.MATCH
}

val ingredientMatchOrder: Comparator<MissingIngredientMatch> = ingredientMatchOrderFor(emptySet())

fun MissingIngredientMatch.priorityMatches(priorities: Set<String>): List<String> =
    priorities.filter { priority -> availableIngredients.any { IngredientNameMatcher.matches(it, priority) } }

fun ingredientMatchPriority(flavors: Set<String>, signals: RecommendationSignals, priorities: Set<String> = emptySet()): Comparator<MissingIngredientMatch> =
    compareBy<MissingIngredientMatch, String>(signals.feedbackOrder) { it.recipe.id }
        .thenByDescending { it.priorityMatches(priorities).size }
        .thenBy(signals.order) { it.recipe.id }
        .thenBy { it.missingIngredientCount }
        .thenByDescending { it.matchedIngredientCount }
        .thenByDescending { it.recipe.support.matchedFlavors(flavors).isNotEmpty() }

fun ingredientMatchOrderFor(flavors: Set<String>, signals: RecommendationSignals = RecommendationSignals(), priorities: Set<String> = emptySet()): Comparator<MissingIngredientMatch> =
    ingredientMatchPriority(flavors, signals, priorities).thenBy { it.recipe.title.lowercase(Locale.ROOT) }.thenBy { it.recipe.id }

fun unverifiedIngredientPriority(matches: Map<String, MissingIngredientMatch>, flavors: Set<String>, signals: RecommendationSignals, priorities: Set<String> = emptySet()): Comparator<RecipePreview> =
    compareBy<RecipePreview, String>(signals.feedbackOrder) { it.id }
        .thenByDescending { matches[it.id]?.priorityMatches(priorities)?.size ?: 0 }
        .thenBy(signals.order) { it.id }
        .thenBy { matches[it.id]?.missingIngredientCount ?: Int.MAX_VALUE }
        .thenByDescending { matches[it.id]?.matchedIngredientCount ?: 0 }
        .thenByDescending { it.support.matchedFlavors(flavors).isNotEmpty() }

fun unverifiedIngredientOrder(matches: Map<String, MissingIngredientMatch>, flavors: Set<String>, signals: RecommendationSignals = RecommendationSignals(), priorities: Set<String> = emptySet()): Comparator<RecipePreview> =
    unverifiedIngredientPriority(matches, flavors, signals, priorities).thenBy { it.title.lowercase(Locale.ROOT) }.thenBy { it.id }

private fun ingredientMatch(preview: RecipePreview, recipe: Recipe, available: List<String>): MissingIngredientMatch? {
    val names = recipe.ingredients.map { it.name.trim().replace(Regex("\\s+"), " ") }
        .filter(String::isNotEmpty).distinctBy(::normalizeIngredientName)
    if (names.isEmpty()) return null
    val missing = names.filter { name -> available.none { IngredientNameMatcher.matches(name, it) } }
    return MissingIngredientMatch(preview, missing, names.size - missing.size, names.size, names - missing.toSet())
}
