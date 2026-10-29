package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class RecipeSupportRulesTest {
    private val fact = RecipeFactSource("https://example.org/recipe", "2026-10-29", "Explicit offline fixture")
    private val source = object : RecipeDataSource {
        override suspend fun getRecipes(query: String, category: String) = emptyList<Recipe>()
        override suspend fun getRecipe(id: String): Recipe? = error("Cached details must be reused")
    }
    private fun recipe(id: String = "a", protein: Double? = 20.0, kcal: Double? = 400.0) = Recipe(id, id,
        minutes = 20, ingredients = listOf(Ingredient("Tomato")), support = RecipeSupport(
            timeSource = fact, nutrition = RecipeNutrition(kcal, protein, 2.0, "Half the recipe", fact)))
    private suspend fun assess(recipe: Recipe, preferences: UserPreferences) = EvaluateRecipePreferences(source)
        .evaluate(listOf(RecipePreview(recipe.id, recipe.title)), preferences, mapOf(recipe.id to recipe))

    @Test fun exactNutrientThresholdsPassAndEitherExplicitFailureExcludes() = runTest {
        val prefs = UserPreferences(diets = setOf("High protein", "Low calorie"))
        assertEquals(1, assess(recipe(), prefs).matches.size)
        assertEquals(1, assess(recipe(protein = 19.99), prefs).excludedCount)
        assertEquals(1, assess(recipe(kcal = 400.01), prefs).excludedCount)
        assertEquals(1, assess(recipe(protein = 0.0), prefs).excludedCount)
        assertEquals(1, assess(recipe(protein = 19.0, kcal = null), prefs.copy(time = "Under 10 min")).excludedCount)
        val conflict = recipe().copy(ingredients = listOf(Ingredient("Chicken")), support = RecipeSupport())
        assertEquals(1, assess(conflict, prefs.copy(diets = prefs.diets + "Vegetarian")).excludedCount)
    }

    @Test fun missingInvalidAndUnbasedValuesHaveDistinctReasonsAndIndependentFields() = runTest {
        val prefs = UserPreferences(diets = setOf("High protein", "Low calorie"))
        for ((protein, kcal) in listOf(-1.0 to 400.0, Double.NaN to 400.0, 20.0 to 0.0,
            20.0 to Double.POSITIVE_INFINITY, 20.0 to -10.0)) {
            val checked = assess(recipe(protein = protein, kcal = kcal), prefs)
            assertEquals(1, checked.unverified.size)
            assertEquals(PreferenceIssueKind.INVALID_NUTRITION, checked.unverifiedReasons.getValue("a").single().kind)
        }
        val base = recipe()
        for (nutrition in listOf(base.support.nutrition!!.copy(servings = null), base.support.nutrition.copy(servings = 0.0),
            base.support.nutrition.copy(servings = Double.NaN), base.support.nutrition.copy(portionDescription = ""))) {
            val checked = assess(base.copy(support = base.support.copy(nutrition = nutrition)), prefs)
            assertEquals(setOf(PreferenceIssueKind.MISSING_PORTION), checked.unverifiedReasons.getValue("a").map { it.kind }.toSet())
        }
        assertEquals(1, assess(recipe(kcal = null), UserPreferences(diets = setOf("High protein"))).matches.size)
        val missing = assess(recipe().copy(support = RecipeSupport()), prefs)
        assertEquals(setOf(PreferenceIssueKind.MISSING_NUTRITION), missing.unverifiedReasons.getValue("a").map { it.kind }.toSet())
        val stale = assess(base.copy(support = base.support.copy(status = SupplementStatus.STALE)), prefs.copy(time = "10–30 min"))
        assertEquals(setOf(PreferenceIssueKind.STALE_SUPPLEMENT), stale.unverifiedReasons.getValue("a").map { it.kind }.toSet())
        val outdated = base.copy(support = base.support.copy(status = SupplementStatus.VERIFIED, version = "old",
            flavors = mapOf("Spicy" to fact)))
        val expired = assess(outdated, prefs.copy(time = "10–30 min", flavors = setOf("Spicy")))
        assertEquals(setOf(PreferenceIssueKind.STALE_SUPPLEMENT), expired.unverifiedReasons.getValue("a").map { it.kind }.toSet())
        assertTrue(expired.matchedFlavors.getValue("a").isEmpty())
        assertEquals(RecipeDataCoverage(), RecipeDataCoverage.from(listOf(outdated)))
    }

    @Test fun flavorFactsAreSoftAndNeverInferredFromTitleTagsOrIngredients() = runTest {
        val prefs = UserPreferences(flavors = setOf("Sweet", "Spicy", "Umami"))
        val plain = recipe().copy(title = "Spicy soup", tags = listOf("Spicy"), ingredients = listOf(Ingredient("Chilli")))
        val unknown = assess(plain, prefs)
        assertEquals(1, unknown.matches.size); assertTrue(unknown.unverified.isEmpty())
        assertTrue(unknown.matchedFlavors.getValue("a").isEmpty())
        val declared = plain.copy(support = plain.support.copy(flavors = mapOf("Spicy" to fact, "Sweet" to fact, "Umami" to fact)))
        assertEquals(setOf("Sweet", "Spicy"), assess(declared, prefs).matchedFlavors.getValue("a"))
        val noSource = declared.copy(support = declared.support.copy(flavors = mapOf("Spicy" to fact.copy(url = ""))))
        assertTrue(assess(noSource, prefs).matchedFlavors.getValue("a").isEmpty())
        val missing = EvaluateRecipePreferences(source).evaluate(listOf(RecipePreview("a", "A")), prefs, mapOf("a" to null))
        assertEquals(1, missing.matches.size); assertTrue(missing.unverified.isEmpty())
    }

    @Test fun pantryCountsComeBeforeFlavorAndUnknownCountsStayLastInBothSections() = runTest {
        val details = listOf(recipe("a"), recipe("b"), recipe("c"), recipe("d"), recipe("e")).associate { r -> r.id to when (r.id) {
            "b" -> r.copy(support = r.support.copy(flavors = mapOf("Spicy" to fact)))
            "c" -> r.copy(ingredients = r.ingredients + Ingredient("Salt"), support = r.support.copy(flavors = mapOf("Spicy" to fact)))
            "e" -> r.copy(ingredients = emptyList(), support = r.support.copy(flavors = mapOf("Spicy" to fact)))
            else -> r
        } }
        val candidates = details.values.map { RecipePreview(it.id, it.title) }
        val checker = FindRecipesWithMissingIngredients(source)
        val prefs = UserPreferences(flavors = setOf("Spicy"))
        val passed = checker.evaluateBatch(candidates, listOf("tomato"), prefs, details)
        assertEquals(listOf("b", "a", "d", "c"), passed.matches.map { it.recipe.id })
        assertEquals(listOf("e"), passed.unverified.map { it.id })
        val pending = checker.evaluateBatch(candidates, listOf("tomato"), prefs.copy(time = "Unknown time"), details)
        assertEquals(listOf("b", "a", "d", "c", "e"), pending.unverified.map { it.id })
    }
}
