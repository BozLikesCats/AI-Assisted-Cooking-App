package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** A bounded batch. Network failures propagate; no partial results or cache writes escape. */
class EvaluateRecipePreferences(private val source: RecipeDataSource) {
    suspend fun evaluate(
        candidates: List<RecipePreview>,
        preferences: UserPreferences,
        knownDetails: Map<String, Recipe?> = emptyMap(),
        requireIngredientDetails: Boolean = false,
        lastAllowedMinute: Int? = null,
        firstAllowedMinute: Int? = null,
    ): RecipeSearchResult {
        val distinct = candidates.distinctBy { it.id }
        require(distinct.size <= 20) { "Evaluate at most 20 candidates per batch." }
        val needsDetail = requireIngredientDetails || lastAllowedMinute != null || firstAllowedMinute != null ||
            preferences.time in PreferenceOptions.times.drop(1) ||
            preferences.diets.any { it in PreferenceOptions.diets } ||
            preferences.flavors.any { it in PreferenceOptions.flavors } || preferences.difficulties.isNotEmpty()
        val permits = Semaphore(4)
        val checked = coroutineScope {
            distinct.map { preview -> async {
                permits.withPermit {
                    currentCoroutineContext().ensureActive()
                    val recipe = if (!needsDetail) null else if (knownDetails.containsKey(preview.id))
                        knownDetails[preview.id] else source.getRecipe(preview.id)
                    currentCoroutineContext().ensureActive()
                    require(recipe == null || recipe.id == preview.id) { "Detail ID does not match candidate." }
                    Triple(preview.withDetailData(recipe), recipe,
                        checkRecipePreferences(recipe, preferences, lastAllowedMinute, firstAllowedMinute))
                }
            } }.awaitAll()
        }
        currentCoroutineContext().ensureActive()
        return RecipeSearchResult(
            matches = checked.filter { it.third.first == RecipeDetailStatus.MATCH }.map { it.first },
            unverified = checked.filter { it.third.first == RecipeDetailStatus.UNVERIFIED }.map { it.first },
            unverifiedReasons = checked.filter { it.third.first == RecipeDetailStatus.UNVERIFIED }
                .associate { it.first.id to it.third.second },
            excludedCount = checked.count { it.third.first == RecipeDetailStatus.EXCLUDED },
            details = if (needsDetail) checked.associate { it.first.id to it.second } else emptyMap(),
            matchedFlavors = checked.filter { it.third.first != RecipeDetailStatus.EXCLUDED }
                .associate { it.first.id to it.first.support.matchedFlavors(preferences.flavors) },
        )
    }

}

internal fun recipesMatchingPreferences(recipes: List<Recipe>, preferences: UserPreferences) =
    recipes.distinctBy { it.id }.filter { recipe ->
        (preferences.cuisines.isEmpty() || preferences.cuisines.any { area ->
            PreferenceOptions.cuisines.any { it.equals(area.trim(), true) } && recipe.matchesCuisine(area)
        }) && checkRecipePreferences(recipe, preferences).first == RecipeDetailStatus.MATCH
    }

internal fun preferenceTimeRange(option: String) = when (option) {
    "Under 10 min" -> 1..9
    "10–30 min" -> 10..29
    "30–60 min" -> 30..60
    "Over 1 hour" -> 61..Int.MAX_VALUE
    else -> null
}

internal fun checkRecipePreferences(recipe: Recipe?, preferences: UserPreferences,
    lastAllowedMinute: Int? = null, firstAllowedMinute: Int? = null): Pair<RecipeDetailStatus, List<PreferenceIssue>> {
        val issues = mutableListOf<PreferenceIssue>()
        var excluded = false
        val time = preferences.time
        if (time != PreferenceOptions.ANY_TIME) {
            when {
                time !in PreferenceOptions.times -> issues += PreferenceIssue(time, PreferenceIssueKind.UNKNOWN_OPTION)
                recipe == null -> issues += PreferenceIssue(time, PreferenceIssueKind.MISSING_DETAIL)
                recipe.support.stale -> issues += PreferenceIssue(time, PreferenceIssueKind.STALE_SUPPLEMENT)
                recipe.minutes == null && recipe.support.estimatedTime in PreferenceOptions.times.drop(1) ->
                    excluded = recipe.support.estimatedTime != time
                recipe.minutes == null -> issues += PreferenceIssue(time, PreferenceIssueKind.UNKNOWN_TIME)
                recipe.minutes <= 0 -> issues += PreferenceIssue(time, PreferenceIssueKind.INVALID_TIME)
                else -> excluded = preferenceTimeRange(time)?.contains(recipe.minutes) != true
            }
        }
        if (lastAllowedMinute != null || firstAllowedMinute != null) {
            val label = "This search's time limit"
            val range = (firstAllowedMinute ?: 1)..(lastAllowedMinute ?: Int.MAX_VALUE)
            val estimated = recipe?.support?.estimatedTime?.let(::preferenceTimeRange)
            when {
                recipe == null -> issues += PreferenceIssue(label, PreferenceIssueKind.MISSING_DETAIL)
                recipe.support.stale -> issues += PreferenceIssue(label, PreferenceIssueKind.STALE_SUPPLEMENT)
                recipe.minutes != null && recipe.minutes <= 0 -> issues += PreferenceIssue(label, PreferenceIssueKind.INVALID_TIME)
                recipe.minutes != null -> excluded = excluded || recipe.minutes !in range
                estimated == null -> issues += PreferenceIssue(label, PreferenceIssueKind.UNKNOWN_TIME)
                estimated.first > range.last || estimated.last < range.first -> excluded = true
                estimated.first !in range || estimated.last !in range -> issues += PreferenceIssue(label, PreferenceIssueKind.TIME_RANGE_OVERLAP)
            }
        }
        for (diet in preferences.diets.sorted()) {
            val requirement = when (diet) {
                "Vegetarian" -> SpecialRequirement.VEGETARIAN
                "Halal-friendly" -> SpecialRequirement.HALAL_FRIENDLY
                "High protein", "Low calorie" -> {
                    val nutrition = recipe?.support?.nutrition
                    val issue = when {
                        recipe == null -> PreferenceIssueKind.MISSING_DETAIL
                        recipe.support.stale -> PreferenceIssueKind.STALE_SUPPLEMENT
                        nutrition == null -> PreferenceIssueKind.MISSING_NUTRITION
                        else -> nutrition.issueFor(diet)
                    }
                    if (issue != null) issues += PreferenceIssue(diet, issue)
                    else if (diet == "High protein" && checkNotNull(nutrition?.proteinGramsPerServing) < 20.0 ||
                        diet == "Low calorie" && checkNotNull(nutrition?.kcalPerServing) > 400.0) excluded = true
                    continue
                }
                else -> {
                    issues += PreferenceIssue(diet, PreferenceIssueKind.UNKNOWN_OPTION)
                    continue
                }
            }
            if (recipe == null) {
                issues += PreferenceIssue(diet, PreferenceIssueKind.MISSING_DETAIL)
                continue
            }
            when (SpecialRequirementEvaluator.evaluate(recipe, setOf(requirement))) {
                RecipeDetailStatus.EXCLUDED -> excluded = true
                RecipeDetailStatus.MATCH -> Unit
                RecipeDetailStatus.UNVERIFIED -> {
                    val names = recipe.ingredients.map { it.name }.filter(String::isNotBlank)
                    if (names.isEmpty()) issues += PreferenceIssue(diet, PreferenceIssueKind.MISSING_INGREDIENTS)
                    else {
                        val unknown = names.filter { !IngredientClassifier.classify(it).recognized }
                        if (unknown.isNotEmpty()) issues += PreferenceIssue(diet, PreferenceIssueKind.UNKNOWN_INGREDIENT, unknown)
                        val ambiguous = names.filter {
                            SpecialRequirementEvaluator.evaluate(recipe.copy(ingredients = listOf(Ingredient(it))), setOf(requirement)) ==
                                RecipeDetailStatus.UNVERIFIED && it !in unknown
                        }
                        if (ambiguous.isNotEmpty()) issues += PreferenceIssue(diet, PreferenceIssueKind.AMBIGUOUS_INGREDIENT, ambiguous)
                    }
                }
            }
        }
        val flavors = preferences.flavors.intersect(PreferenceOptions.flavors.toSet())
        if (flavors.isNotEmpty()) {
            when {
                recipe == null -> issues += PreferenceIssue("Flavor", PreferenceIssueKind.MISSING_DETAIL)
                recipe.support.stale -> issues += PreferenceIssue("Flavor", PreferenceIssueKind.STALE_SUPPLEMENT)
                recipe.support.matchedFlavors(flavors).isNotEmpty() -> Unit
                recipe.support.flavorAssessmentComplete -> excluded = true
                else -> issues += PreferenceIssue("Flavor", PreferenceIssueKind.UNKNOWN_FLAVOR)
            }
        }
        if (preferences.difficulties.isNotEmpty()) {
            val valid = preferences.difficulties.intersect(PreferenceOptions.difficulties.toSet())
            (preferences.difficulties - valid).forEach { issues += PreferenceIssue(it, PreferenceIssueKind.UNKNOWN_OPTION) }
            when {
                recipe == null -> issues += PreferenceIssue("Difficulty", PreferenceIssueKind.MISSING_DETAIL)
                valid.isNotEmpty() && recipe.difficulty().label !in valid -> excluded = true
            }
        }
        val status = when {
            excluded -> RecipeDetailStatus.EXCLUDED
            issues.isNotEmpty() -> RecipeDetailStatus.UNVERIFIED
            else -> RecipeDetailStatus.MATCH
        }
        return status to issues
    }
