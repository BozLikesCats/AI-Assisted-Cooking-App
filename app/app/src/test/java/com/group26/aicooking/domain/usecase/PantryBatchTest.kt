package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class PantryBatchTest {
    private fun preview(id: String, title: String = id) = RecipePreview(id, title)
    private fun recipe(id: String, vararg names: String) = Recipe(id, id, minutes = 20,
        ingredients = names.map { Ingredient(it, "100 g") })
    private class Source : RecipeDataSource {
        var candidates = emptyMap<String, List<RecipePreview>>()
        var details = emptyMap<String, Recipe?>()
        var failure: String? = null
        val calls = mutableListOf<String>()
        var active = 0
        var maximum = 0
        override suspend fun getRecipes(query: String, category: String) = error("Browse is not a pantry source")
        override suspend fun findByIngredient(ingredient: String): List<RecipePreview> {
            calls += ingredient
            if (failure == ingredient) throw IOException("Candidate failure")
            return candidates[ingredient].orEmpty()
        }
        override suspend fun getRecipe(id: String): Recipe? {
            calls += id; active++; maximum = maxOf(maximum, active)
            try { delay(10); if (failure == id) throw IOException("Detail failure"); return details[id] }
            finally { active-- }
        }
    }

    @Test fun pantryUnionIsOrderedDeduplicatedAndReportsEmptyInputsWithoutChangingAllIngredientSearch() = runTest {
        val source = Source().apply { candidates = mapOf(
            "egg" to listOf(preview("1"), preview("2")),
            "tomato" to listOf(preview("2").copy(category = "Vegetarian", cuisine = "Italian"), preview("3")),
        ) }
        val search = SearchRecipesByIngredients(source)
        val union = search.searchByAnyIngredients(listOf(" Tomato ", "egg", " EGG ", "missing"))
        assertEquals(listOf("1", "2", "3"), union.candidates.map { it.id })
        assertEquals("Italian", union.candidates[1].cuisine)
        assertEquals("Vegetarian", union.candidates[1].category)
        assertEquals(listOf("missing"), union.emptyIngredients)
        assertEquals(listOf("egg", "missing", "tomato"), source.calls)
        assertEquals(listOf("2"), search.searchByAllIngredients(listOf("egg", "tomato")).map { it.id })
        source.failure = "tomato"
        try { search.searchByAnyIngredients(listOf("egg", "tomato")); fail("Expected full candidate failure") }
        catch (_: IOException) { }
        val before = source.calls.size
        for (invalid in listOf(emptyList(), (1..13).map { "ingredient $it" })) {
            try { search.searchByAnyIngredients(invalid); fail("Expected input limit") }
            catch (_: IllegalArgumentException) { }
        }
        assertEquals(before, source.calls.size)
    }

    @Test fun missingIngredientCountsAreSharedSortedAndDoNotAssumeStaplesOrAmounts() = runTest {
        val source = Source().apply { details = mapOf(
            "a" to recipe("a", " Egg ", "egg", "Tomato", "Salt"),
            "b" to recipe("b", "Egg"),
            "c" to recipe("c", "Egg", "Mushroom"),
            "d" to recipe("d", "Eggplant"),
            "e" to null,
            "f" to recipe("f"),
        ) }
        val batch = ('a'..'f').map { preview(it.toString()) }
        val result = FindRecipesWithMissingIngredients(source).evaluateBatch(batch + batch.first(), listOf("EGG", "tomato"), UserPreferences())
        assertEquals(listOf("b", "a", "c"), result.matches.map { it.recipe.id })
        assertEquals(listOf("Salt"), result.matches[1].missingIngredients)
        assertEquals(3, result.matches[1].totalIngredientCount)
        assertEquals(2, result.matches[1].matchedIngredientCount)
        assertEquals(1, result.excludedCount)
        assertEquals(listOf("e", "f"), result.unverified.map { it.id })
        assertEquals(PreferenceIssueKind.MISSING_DETAIL, result.unverifiedReasons.getValue("e").single().kind)
        assertEquals(PreferenceIssueKind.MISSING_INGREDIENTS, result.unverifiedReasons.getValue("f").single().kind)
        assertTrue(result.unverifiedIngredientMatches.isEmpty())
        assertEquals(6, source.calls.size)
        assertEquals(4, source.maximum)
        FindRecipesWithMissingIngredients(source).evaluateBatch(batch, listOf("egg"), UserPreferences(diets = setOf("High protein")), result.details)
        assertEquals(6, source.calls.size)
    }

    @Test fun hardConflictsWinAndUnverifiedRecipesKeepUsefulMissingIngredientCounts() = runTest {
        val source = Source().apply { details = mapOf(
            "a" to recipe("a", "Egg", "Bacon").copy(minutes = null),
            "b" to recipe("b", "Egg", "Mystery ingredient").copy(minutes = null),
            "c" to recipe("c", "Carrot").copy(minutes = null),
            "d" to recipe("d", "Egg").copy(minutes = null),
        ) }
        val prefs = UserPreferences(time = "Under 10 min", diets = setOf("Vegetarian", "Halal-friendly", "High protein"),
            excludedIngredients = listOf("egg"), specialRequirements = setOf(SpecialRequirement.VEGAN))
        val result = FindRecipesWithMissingIngredients(source).evaluateBatch(('a'..'d').map { preview(it.toString()) }, listOf("egg"), prefs)
        assertTrue(result.matches.isEmpty())
        assertEquals(2, result.excludedCount)
        assertEquals(listOf("d", "b"), result.unverified.map { it.id })
        assertEquals(listOf("Mystery ingredient"), result.unverifiedIngredientMatches.getValue("b").missingIngredients)
        assertTrue(result.unverifiedReasons.getValue("b").any { it.kind == PreferenceIssueKind.UNKNOWN_INGREDIENT })
        assertEquals(setOf(SpecialRequirement.VEGAN), prefs.specialRequirements)
        assertEquals(4, source.calls.size)
    }

    @Test fun pantryAlwaysNeedsIngredientsButStillSharesBoundedDetailsAndFailsAtomically() = runTest {
        val source = Source().apply { details = (1..21).associate { "$it" to recipe("$it", "Oyster Mushrooms", "Coconut milk") } }
        val candidates = (1..20).map { preview("$it") }
        val evaluator = FindRecipesWithMissingIngredients(source)
        val result = evaluator.evaluateBatch(candidates, listOf("mushroom", "milk"), UserPreferences(diets = setOf("Low calorie")))
        assertEquals(20, source.calls.size)
        assertEquals(4, source.maximum)
        assertEquals(20, result.unverified.size)
        assertEquals(listOf("Coconut milk"), result.unverifiedIngredientMatches.getValue("1").missingIngredients)
        val cache = result.details.toMutableMap()
        source.failure = "21"
        try { evaluator.evaluateBatch(listOf(candidates.first(), preview("21")), listOf("mushroom"), UserPreferences(), cache); fail("Expected batch failure") }
        catch (_: IOException) { }
        assertFalse(cache.containsKey("21"))
        try { evaluator.evaluateBatch(candidates + preview("21"), listOf("mushroom"), UserPreferences()); fail("Expected batch limit") }
        catch (_: IllegalArgumentException) { }
        source.failure = null
        source.details = mapOf("21" to recipe("different", "Mushroom"))
        try { evaluator.evaluateBatch(listOf(preview("21")), listOf("mushroom"), UserPreferences()); fail("Expected ID check") }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun cuisineMappingUsesOnlyExactSupportedPageOptions() {
        val mapped = resolveCuisines(setOf(" italian ", "British", "Mediterranean", "Old cuisine"), listOf("ITALIAN", " italian ", "British", "Old cuisine"))
        assertEquals(listOf("British", "ITALIAN"), mapped.applied)
        assertEquals(listOf("Mediterranean", "Old cuisine"), mapped.unsupported)
        assertThrows(IllegalArgumentException::class.java) { resolveCuisines(setOf("Italian"), listOf(" ")) }
    }
}
