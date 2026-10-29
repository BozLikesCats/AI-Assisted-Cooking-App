package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class EvaluateRecipePreferencesTest {
    private class Source : RecipeDataSource {
        var calls = 0
        var active = 0
        var maximum = 0
        var failure = false
        var wrongId = false
        override suspend fun getRecipes(query: String, category: String) = emptyList<Recipe>()
        override suspend fun getRecipe(id: String): Recipe {
            calls++; active++; maximum = maxOf(maximum, active)
            try {
                delay(10)
                if (failure) throw IOException("Detail unavailable")
                return Recipe(if (wrongId) "wrong" else id, "Recipe", minutes = 20, ingredients = listOf(Ingredient("tomato")))
            } finally { active-- }
        }
    }
    private val candidate = RecipePreview("1", "Recipe")
    private fun recipe(minutes: Int? = 20, vararg names: String) = Recipe("1", "Recipe", minutes = minutes,
        ingredients = names.map(::Ingredient), rawInstructions = "Prepare. Serve.")

    @Test fun timeBoundariesAndInvalidValuesNeverBecomeZeroMinuteMatches() = runTest {
        val source = Source()
        val evaluator = EvaluateRecipePreferences(source)
        val buckets = listOf("Under 10 min", "10–30 min", "30–60 min", "Over 1 hour")
        for ((minutes, bucket) in listOf(1 to 0, 9 to 0, 10 to 1, 29 to 1, 30 to 2, 60 to 2, 61 to 3)) {
            buckets.forEachIndexed { index, value ->
                val result = evaluator.evaluate(listOf(candidate), UserPreferences(time = value), mapOf("1" to recipe(minutes)))
                assertEquals("$minutes / $value", if (bucket == index) 1 else 0, result.matches.size)
                assertEquals(if (bucket == index) 0 else 1, result.excludedCount)
            }
        }
        for (minutes in listOf(null, 0, -1)) {
            val result = evaluator.evaluate(listOf(candidate), UserPreferences(time = "Under 10 min"), mapOf("1" to recipe(minutes)))
            assertEquals(listOf(candidate.id), result.unverified.map { it.id })
            assertEquals(if (minutes == null) PreferenceIssueKind.UNKNOWN_TIME else PreferenceIssueKind.INVALID_TIME,
                result.unverifiedReasons.getValue("1").single().kind)
        }
        assertEquals(0, source.calls)
    }

    @Test fun nutritionAndFlavorShareDetailsWithoutApplyingUnknownOrAdvancedOptions() = runTest {
        val source = Source()
        val preferences = UserPreferences(time = "Unknown duration", diets = setOf("High protein", "Low calorie", "Unknown diet"),
            flavors = setOf("Spicy"), requiredIngredients = listOf("beef"), excludedIngredients = listOf("tomato"),
            specialRequirements = setOf(SpecialRequirement.VEGAN))
        val result = EvaluateRecipePreferences(source).evaluate(listOf(candidate), preferences)
        assertEquals(listOf(candidate.id), result.unverified.map { it.id })
        assertEquals(2, result.unverifiedReasons.getValue("1").count { it.kind == PreferenceIssueKind.MISSING_NUTRITION })
        assertEquals(2, result.unverifiedReasons.getValue("1").count { it.kind == PreferenceIssueKind.UNKNOWN_OPTION })
        assertEquals(setOf(SpecialRequirement.VEGAN), preferences.specialRequirements)
        assertEquals(1, source.calls)
        val advancedOnly = EvaluateRecipePreferences(source).evaluate(listOf(candidate), UserPreferences(
            excludedIngredients = listOf("tomato"), specialRequirements = setOf(SpecialRequirement.VEGAN)))
        assertEquals(listOf(candidate), advancedOnly.matches)
        assertEquals(1, source.calls)
    }

    @Test fun allDietRulesMustPassAndExplicitConflictWinsOverUnknowns() = runTest {
        val evaluator = EvaluateRecipePreferences(Source())
        val both = UserPreferences(diets = setOf("Vegetarian", "Halal-friendly"))
        assertEquals(listOf(candidate.id), evaluator.evaluate(listOf(candidate), both, mapOf("1" to recipe(20, "Tomato", "Egg"))).matches.map { it.id })
        val conflict = evaluator.evaluate(listOf(candidate), both.copy(time = "Under 10 min", diets = both.diets + "High protein"),
            mapOf("1" to recipe(null, "Chicken", "Mystery ingredient")))
        assertEquals(1, conflict.excludedCount)
        assertTrue(conflict.unverified.isEmpty())
        assertEquals(listOf(candidate.id), evaluator.evaluate(listOf(candidate), UserPreferences(diets = setOf("Halal-friendly")),
            mapOf("1" to recipe(20, "Chicken"))).matches.map { it.id })
    }

    @Test fun missingAmbiguousAndUnrecognizedIngredientsHaveDistinctReasons() = runTest {
        val evaluator = EvaluateRecipePreferences(Source())
        val preferences = UserPreferences(diets = setOf("Vegetarian"))
        for ((detail, reason) in listOf(
            null to PreferenceIssueKind.MISSING_DETAIL,
            recipe() to PreferenceIssueKind.MISSING_INGREDIENTS,
            recipe(20, "Mystery ingredient") to PreferenceIssueKind.UNKNOWN_INGREDIENT,
            recipe(20, "Stock") to PreferenceIssueKind.AMBIGUOUS_INGREDIENT,
        )) {
            val result = evaluator.evaluate(listOf(candidate), preferences, mapOf("1" to detail))
            assertEquals(listOf(candidate.id), result.unverified.map { it.id })
            assertEquals(reason, result.unverifiedReasons.getValue("1").single().kind)
        }
        val mixed = evaluator.evaluate(listOf(candidate), preferences, mapOf("1" to recipe(20, "Mystery ingredient", "Sauce")))
        assertEquals(setOf(PreferenceIssueKind.UNKNOWN_INGREDIENT, PreferenceIssueKind.AMBIGUOUS_INGREDIENT),
            mixed.unverifiedReasons.getValue("1").map { it.kind }.toSet())
        assertEquals(listOf(candidate.id), evaluator.evaluate(listOf(candidate), preferences,
            mapOf("1" to recipe(20, "Eggplant", "Oyster mushrooms", "Coconut milk"))).matches.map { it.id })
    }

    @Test fun boundsConcurrencyDeduplicatesAndReusesEachDetailAcrossRules() = runTest {
        val source = Source()
        val evaluator = EvaluateRecipePreferences(source)
        val candidates = (1..20).map { RecipePreview(it.toString(), "Recipe $it") }
        val prefs = UserPreferences(time = "10–30 min", diets = setOf("Vegetarian", "Halal-friendly"))
        val result = evaluator.evaluate(candidates + candidates.first(), prefs)
        assertEquals(20, source.calls)
        assertEquals(4, source.maximum)
        assertEquals(20, result.matches.size)
        evaluator.evaluate(candidates, prefs, result.details)
        assertEquals(20, source.calls)
        try { evaluator.evaluate(candidates + RecipePreview("21", "Extra"), prefs); fail("Expected batch limit") }
        catch (_: IllegalArgumentException) { }
        assertEquals(20, source.calls)
    }

    @Test fun networkFailureAndWrongIdsDoNotBecomeUnverifiedOrMutateCallerCache() = runTest {
        val source = Source()
        val cache = mutableMapOf<String, Recipe?>("cached" to recipe())
        val evaluator = EvaluateRecipePreferences(source)
        val prefs = UserPreferences(diets = setOf("Vegetarian"))
        source.failure = true
        try { evaluator.evaluate(listOf(candidate), prefs, cache); fail("Expected network error") }
        catch (_: IOException) { }
        assertEquals(setOf("cached"), cache.keys)
        source.failure = false; source.wrongId = true
        try { evaluator.evaluate(listOf(candidate), prefs); fail("Expected ID validation") }
        catch (_: IllegalArgumentException) { }
    }
}
