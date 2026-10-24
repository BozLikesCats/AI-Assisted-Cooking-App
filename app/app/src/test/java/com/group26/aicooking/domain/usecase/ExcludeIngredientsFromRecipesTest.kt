package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.repository.RecipeDataSource
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExcludeIngredientsFromRecipesTest {
    private fun preview(id: String) = RecipePreview(id, "Recipe $id")
    private fun recipe(id: String, vararg ingredients: String) = Recipe(
        id = id,
        title = "Recipe $id",
        ingredients = ingredients.map { Ingredient(it) },
    )

    private class FakeSource(
        private val details: Map<String, Recipe?>,
        private val failure: String? = null,
    ) : RecipeDataSource {
        val lookedUp = mutableListOf<String>()

        override suspend fun getRecipes(query: String, category: String): List<Recipe> =
            error("Browse is not used in this test.")

        override suspend fun findByIngredient(ingredient: String): List<RecipePreview> = emptyList()
        override suspend fun findByName(name: String): List<RecipePreview> = emptyList()
        override suspend fun findByCategory(category: String): List<RecipePreview> = emptyList()
        override suspend fun findByArea(area: String): List<RecipePreview> = emptyList()
        override suspend fun listAreas(): List<String> = emptyList()

        override suspend fun getRecipe(id: String): Recipe? {
            lookedUp += id
            if (id == failure) throw IOException("Detail request failed")
            return details[id]
        }
    }

    @Test fun removesRecipesWithExcludedIngredientsAndKeepsUnknownsSeparate() = runBlocking {
        val source = FakeSource(mapOf(
            "1" to recipe("1", "Tomato", " Mushroom "),
            "2" to recipe("2", "Tomato", "Egg"),
            "3" to null,
            "4" to recipe("4"),
        ))

        val result = ExcludeIngredientsFromRecipes(source).filter(
            listOf(preview("1"), preview("2"), preview("3"), preview("4")),
            listOf(" MUSHROOM "),
        )

        assertEquals(listOf("2"), result.matches.map { it.id })
        assertEquals(listOf("3", "4"), result.unverified.map { it.id })
        assertEquals(listOf("1", "2", "3", "4"), source.lookedUp)
    }

    @Test fun exactNamesDoNotExcludeUnrelatedIngredients() = runBlocking {
        val source = FakeSource(mapOf("1" to recipe("1", "Eggplant", "Tomato")))

        val result = ExcludeIngredientsFromRecipes(source).filter(listOf(preview("1")), listOf("egg"))

        assertEquals(listOf("1"), result.matches.map { it.id })
        assertTrue(result.unverified.isEmpty())
    }

    @Test fun excludesPluralAndDescriptiveIngredientNames() = runBlocking {
        val source = FakeSource(mapOf(
            "1" to recipe("1", "Oyster Mushrooms"),
            "2" to recipe("2", "Chicken breasts"),
            "3" to recipe("3", "Coconut milk"),
        ))

        val result = ExcludeIngredientsFromRecipes(source).filter(
            listOf(preview("1"), preview("2"), preview("3")),
            listOf("mushroom", "chicken breast", "milk"),
        )

        assertEquals(listOf("3"), result.matches.map { it.id })
    }

    @Test fun emptyExclusionsReturnDistinctCandidatesWithoutLoadingDetails() = runBlocking {
        val source = FakeSource(emptyMap())

        val result = ExcludeIngredientsFromRecipes(source).filter(
            listOf(preview("1"), preview("1"), preview("2")), emptyList(),
        )

        assertEquals(listOf("1", "2"), result.matches.map { it.id })
        assertTrue(result.unverified.isEmpty())
        assertTrue(source.lookedUp.isEmpty())
    }

    @Test fun blankExcludedNameIsRejectedBeforeLoadingDetails() {
        val source = FakeSource(emptyMap())

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { ExcludeIngredientsFromRecipes(source).filter(listOf(preview("1")), listOf(" ")) }
        }
        assertTrue(source.lookedUp.isEmpty())
    }

    @Test fun detailFailureIsNotTreatedAsAnAcceptedRecipe() {
        val source = FakeSource(emptyMap(), failure = "1")

        assertThrows(IOException::class.java) {
            runBlocking { ExcludeIngredientsFromRecipes(source).filter(listOf(preview("1")), listOf("egg")) }
        }
    }
}
