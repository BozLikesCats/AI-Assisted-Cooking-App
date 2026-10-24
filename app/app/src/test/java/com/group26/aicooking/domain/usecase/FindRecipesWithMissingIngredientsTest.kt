package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.RecipeQuery
import com.group26.aicooking.domain.model.SpecialRequirement
import com.group26.aicooking.domain.repository.RecipeSearchDataSource
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FindRecipesWithMissingIngredientsTest {
    private fun preview(id: String, title: String = "Recipe $id") = RecipePreview(id, title)
    private fun recipe(id: String, minutes: Int? = null, vararg ingredients: String) = Recipe(
        id = id,
        title = "Recipe $id",
        minutes = minutes,
        ingredients = ingredients.map { Ingredient(it, amount = "100 g") },
    )

    private class FakeSource(
        val ingredientMatches: Map<String, List<RecipePreview>> = emptyMap(),
        val nameMatches: Map<String, List<RecipePreview>> = emptyMap(),
        val areaMatches: Map<String, List<RecipePreview>> = emptyMap(),
        val details: Map<String, Recipe?> = emptyMap(),
        val failingIngredient: String? = null,
        val failingDetail: String? = null,
    ) : RecipeSearchDataSource {
        val requests = mutableListOf<String>()
        val detailsRequested = mutableListOf<String>()

        override suspend fun findByName(name: String): List<RecipePreview> {
            requests += "name:$name"
            return nameMatches[name].orEmpty()
        }

        override suspend fun findByIngredient(ingredient: String): List<RecipePreview> {
            requests += "ingredient:$ingredient"
            if (ingredient == failingIngredient) throw IOException("Ingredient search failed")
            return ingredientMatches[ingredient].orEmpty()
        }

        override suspend fun findByCategory(category: String): List<RecipePreview> = emptyList()

        override suspend fun findByArea(area: String): List<RecipePreview> {
            requests += "area:$area"
            return areaMatches[area].orEmpty()
        }

        override suspend fun listAreas(): List<String> = emptyList()

        override suspend fun getRecipe(id: String): Recipe? {
            detailsRequested += id
            if (id == failingDetail) throw IOException("Detail lookup failed")
            return details[id]
        }
    }

    @Test fun unionsAvailableIngredientCandidatesAndRanksByMissingThenMatched() = runBlocking {
        val source = FakeSource(
            ingredientMatches = mapOf(
                "egg" to listOf(preview("a"), preview("b"), preview("c"), preview("d"), preview("d")),
                "tomato" to listOf(preview("b"), preview("d"), preview("e")),
            ),
            details = mapOf(
                "a" to recipe("a", null, "Egg", "Salt"),
                "b" to recipe("b", null, "Egg", "Tomato"),
                "c" to recipe("c", null, "Egg", "Mushroom", "Salt"),
                "d" to recipe("d", null, "Egg", "Tomato", "Mushroom"),
                "e" to recipe("e", null, "Tomato", "Salt"),
            ),
        )

        val result = FindRecipesWithMissingIngredients(source).search(
            availableIngredients = listOf(" EGG ", "tomato", "egg", " "),
            maxMissingIngredients = 1,
        )

        assertEquals(listOf("b", "d", "a", "e"), result.matches.map { it.recipe.id })
        assertEquals(listOf(0, 1, 1, 1), result.matches.map { it.missingIngredientCount })
        assertEquals(listOf("Mushroom"), result.matches[1].missingIngredients)
        assertEquals(2, result.matches[1].matchedIngredientCount)
        assertEquals(3, result.matches[1].totalIngredientCount)
        assertEquals(listOf("Salt"), result.matches[2].missingIngredients)
        assertTrue(result.unverified.isEmpty())
        assertEquals(listOf("ingredient:egg", "ingredient:tomato"), source.requests)
        assertEquals(listOf("a", "b", "c", "d", "e"), source.detailsRequested)
    }

    @Test fun countsDistinctIngredientNamesWithoutComparingAmounts() = runBlocking {
        val source = FakeSource(
            ingredientMatches = mapOf("egg" to listOf(preview("1"))),
            details = mapOf("1" to Recipe(
                id = "1", title = "Omelette",
                ingredients = listOf(
                    Ingredient(" Egg ", "200 g"), Ingredient("egg", "2 pieces"),
                    Ingredient("  Spring   onion  ", "1 bunch"),
                ),
            )),
        )

        val result = FindRecipesWithMissingIngredients(source).search(listOf("EGG"), 1)

        assertEquals(listOf("Spring onion"), result.matches.single().missingIngredients)
        assertEquals(2, result.matches.single().totalIngredientCount)
    }

    @Test fun existingPositiveConditionsNarrowCandidatesWithoutPantryUnion() = runBlocking {
        val source = FakeSource(
            nameMatches = mapOf("soup" to listOf(preview("1"), preview("2"))),
            areaMatches = mapOf("Italian" to listOf(preview("2"), preview("3"))),
            details = mapOf("2" to recipe("2", 25, "Egg", "Tomato")),
        )

        val result = FindRecipesWithMissingIngredients(source).search(
            availableIngredients = listOf("egg"), maxMissingIngredients = 1,
            query = RecipeQuery(name = " soup ", area = "Italian", maxDurationMinutes = 30),
        )

        assertEquals(listOf("2"), result.matches.map { it.recipe.id })
        assertEquals(listOf("Tomato"), result.matches.single().missingIngredients)
        assertEquals(listOf("name:soup", "area:Italian"), source.requests)
        assertEquals(listOf("2"), source.detailsRequested)
    }

    @Test fun exclusionsUnknownDetailsAndUnknownTimeAreNotAccepted() = runBlocking {
        val candidates = (1..6).map { preview(it.toString()) }
        val source = FakeSource(
            ingredientMatches = mapOf("egg" to candidates),
            details = mapOf(
                "1" to recipe("1", 20, "Egg", "Mushroom"),
                "2" to recipe("2", 20, "Egg", "Salt"),
                "3" to null,
                "4" to recipe("4", 20),
                "5" to recipe("5", null, "Egg"),
                "6" to recipe("6", null, "Egg", "Salt", "Tomato"),
            ),
        )

        val result = FindRecipesWithMissingIngredients(source).search(
            listOf("egg"), 1,
            RecipeQuery(excludedIngredients = listOf(" mushroom "), maxDurationMinutes = 30),
        )

        assertEquals(listOf("2"), result.matches.map { it.recipe.id })
        assertEquals(listOf("Salt"), result.matches.single().missingIngredients)
        assertEquals(listOf("3", "4", "5"), result.unverified.map { it.id })
    }

    @Test fun exactNamesDoNotTreatEggplantAsEgg() = runBlocking {
        val source = FakeSource(
            nameMatches = mapOf("stew" to listOf(preview("1"))),
            details = mapOf("1" to recipe("1", null, "Eggplant")),
        )

        val result = FindRecipesWithMissingIngredients(source).search(
            listOf("egg"), 1, RecipeQuery(name = "stew"),
        )

        assertEquals(listOf("Eggplant"), result.matches.single().missingIngredients)
        assertEquals(0, result.matches.single().matchedIngredientCount)
    }

    @Test fun rejectsInvalidInputsBeforeAnyRequest() {
        val source = FakeSource()
        val search = FindRecipesWithMissingIngredients(source)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { search.search(listOf("egg"), -1) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { search.search(listOf(" "), 1) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { search.search(listOf("egg"), 1, RecipeQuery(maxDurationMinutes = -1)) }
        }
        assertTrue(source.requests.isEmpty())
    }

    @Test fun specialRequirementsShareDetailLookupWithMissingIngredientCount() = runBlocking {
        val source = FakeSource(
            ingredientMatches = mapOf("tomato" to listOf(preview("1"), preview("2"), preview("3"))),
            details = mapOf(
                "1" to recipe("1", 20, "Tomato", "Tofu"),
                "2" to recipe("2", 20, "Tomato", "Bacon"),
                "3" to recipe("3", 20, "Tomato", "Sauce"),
            ),
        )

        val result = FindRecipesWithMissingIngredients(source).search(
            availableIngredients = listOf("tomato"), maxMissingIngredients = 1,
            query = RecipeQuery(specialRequirements = setOf(SpecialRequirement.VEGAN)),
        )

        assertEquals(listOf("1"), result.matches.map { it.recipe.id })
        assertEquals(listOf("3"), result.unverified.map { it.id })
        assertEquals(listOf("1", "2", "3"), source.detailsRequested)
    }

    @Test fun networkFailuresAreNotReturnedAsNoMatches() {
        val searchFailure = FakeSource(failingIngredient = "egg")
        assertThrows(IOException::class.java) {
            runBlocking { FindRecipesWithMissingIngredients(searchFailure).search(listOf("egg"), 1) }
        }

        val detailFailure = FakeSource(
            ingredientMatches = mapOf("egg" to listOf(preview("1"))), failingDetail = "1",
        )
        assertThrows(IOException::class.java) {
            runBlocking { FindRecipesWithMissingIngredients(detailFailure).search(listOf("egg"), 1) }
        }
    }
}
