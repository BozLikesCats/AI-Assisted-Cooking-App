package com.group26.aicooking.domain.model

import kotlinx.serialization.Serializable

const val RECIPE_SUPPLEMENT_VERSION = "2026-10-30.1"

/** Source facts, not inferred flavours or a nutritional certification. */
@Serializable
data class RecipeFactSource(val url: String, val checkedOn: String, val note: String = "", val estimated: Boolean = false) {
    val usable get() = url.startsWith("https://") && runCatching { java.time.LocalDate.parse(checkedOn) }.isSuccess
}

@Serializable
data class RecipeNutrition(
    val kcalPerServing: Double? = null,
    val proteinGramsPerServing: Double? = null,
    val servings: Double? = null,
    val portionDescription: String = "",
    val source: RecipeFactSource? = null,
) {
    fun issueFor(diet: String): PreferenceIssueKind? {
        if (source?.usable != true) return PreferenceIssueKind.MISSING_NUTRITION
        if (servings == null || !servings.isFinite() || servings <= 0 || portionDescription.isBlank())
            return PreferenceIssueKind.MISSING_PORTION
        val value = if (diet == "High protein") proteinGramsPerServing else kcalPerServing
        if (value == null) return PreferenceIssueKind.MISSING_NUTRITION
        if (!value.isFinite() || value < 0 || (diet == "Low calorie" && value == 0.0))
            return PreferenceIssueKind.INVALID_NUTRITION
        return null
    }
}

@Serializable
enum class SupplementStatus { NONE, VERIFIED, STALE }

@Serializable
data class RecipeSupport(
    val timeSource: RecipeFactSource? = null,
    val nutrition: RecipeNutrition? = null,
    val flavors: Map<String, RecipeFactSource> = emptyMap(),
    val version: String? = null,
    val status: SupplementStatus = SupplementStatus.NONE,
    val estimatedTime: String? = null,
    val flavorAssessmentComplete: Boolean = false,
    val dietaryTags: Set<String> = emptySet(),
    val estimatedDifficulty: RecipeDifficulty? = null,
) {
    val stale get() = status == SupplementStatus.STALE ||
        (status == SupplementStatus.VERIFIED && version != RECIPE_SUPPLEMENT_VERSION)

    fun matchedFlavors(selected: Set<String>): Set<String> = if (stale) emptySet()
        else flavors.filterValues { it.usable }.keys.intersect(selected).intersect(PreferenceOptions.flavors.toSet())
}

data class RecipeDataCoverage(val time: Int = 0, val nutrition: Int = 0, val flavor: Int = 0) {
    operator fun plus(other: RecipeDataCoverage) = RecipeDataCoverage(time + other.time, nutrition + other.nutrition, flavor + other.flavor)
    companion object {
        fun from(recipes: Collection<Recipe?>) = RecipeDataCoverage(
            recipes.count { it != null && !it.support.stale && ((it.minutes ?: 0) > 0 ||
                it.support.estimatedTime in PreferenceOptions.times.drop(1)) },
            recipes.count { it != null && !it.support.stale && it.support.nutrition?.let { n ->
                n.issueFor("High protein") == null && n.issueFor("Low calorie") == null } == true },
            recipes.count { it?.support?.matchedFlavors(PreferenceOptions.flavors.toSet())?.isNotEmpty() == true },
        )
    }
}

fun Recipe.timeLabel(): String = when {
    support.stale -> "Total time unknown"
    minutes != null && minutes > 0 -> "$minutes min"
    support.estimatedTime in PreferenceOptions.times.drop(1) -> "Estimated: ${support.estimatedTime}"
    else -> "Total time unknown"
}

fun RecipePreview.withDetailData(recipe: Recipe?) = copy(minutes = recipe?.minutes, support = recipe?.support ?: RecipeSupport())

fun RecipePreview.toDisplayRecipe() = Recipe(id, title, category.orEmpty(), cuisine.orEmpty(),
    minutes = minutes, imageUrl = imageUrl, support = support)
