package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.repository.RecipeDataSource
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRecipesByIngredientsTest {
    private fun preview(id: String) = RecipePreview(id, "Recipe $id")

    private class FakeSource(
        private val results: Map<String, List<RecipePreview>>,
        private val failure: String? = null,
    ) : RecipeDataSource {
        val requests = mutableListOf<String>()

        override suspend fun getRecipes(query: String, category: String): List<Recipe> =
            error("Browse is not used in this test.")

        override suspend fun findByIngredient(ingredient: String): List<RecipePreview> {
            requests += ingredient
            if (ingredient == failure) throw IOException("Search failed")
            return results[ingredient].orEmpty()
        }

        override suspend fun findByName(name: String): List<RecipePreview> = emptyList()
        override suspend fun findByCategory(category: String): List<RecipePreview> = emptyList()
        override suspend fun findByArea(area: String): List<RecipePreview> = emptyList()
        override suspend fun listAreas(): List<String> = emptyList()
        override suspend fun getRecipe(id: String): Recipe? = null
    }

    @Test fun returnsOnlyIdsPresentInEveryIngredientList() = runBlocking {
        val source = FakeSource(mapOf(
            "egg" to listOf(preview("1"), preview("2"), preview("3")),
            "tomato" to listOf(preview("3"), preview("2")),
            "garlic" to listOf(preview("2"), preview("4"), preview("5")),
        ))

        val result = SearchRecipesByIngredients(source)
            .searchByAllIngredients(listOf("egg", "tomato", "garlic"))

        assertEquals(listOf("2"), result.map { it.id })
        assertEquals(listOf("egg", "tomato", "garlic"), source.requests)
    }

    @Test fun normalizesAndQueriesEachIngredientOnlyOnce() = runBlocking {
        val source = FakeSource(mapOf(
            "chicken breast" to listOf(preview("2"), preview("2"), preview("3")),
            "garlic" to listOf(preview("2"), preview("3")),
        ))

        val result = SearchRecipesByIngredients(source).searchByAllIngredients(
            listOf(" Chicken   Breast ", "chicken breast", " GARLIC "),
        )

        assertEquals(listOf("2", "3"), result.map { it.id })
        assertEquals(listOf("chicken breast", "garlic"), source.requests)
    }

    @Test fun singleIngredientDeduplicatesRecipes() = runBlocking {
        val source = FakeSource(mapOf("egg" to listOf(preview("1"), preview("1"), preview("2"))))

        val result = SearchRecipesByIngredients(source).searchByAllIngredients(listOf("egg"))

        assertEquals(listOf("1", "2"), result.map { it.id })
    }

    @Test fun emptyResultStopsBeforeLaterRequests() = runBlocking {
        val source = FakeSource(mapOf("egg" to emptyList(), "tomato" to listOf(preview("1"))))

        val result = SearchRecipesByIngredients(source).searchByAllIngredients(listOf("egg", "tomato"))

        assertTrue(result.isEmpty())
        assertEquals(listOf("egg"), source.requests)
    }

    @Test fun rejectsEmptyOrBlankIngredientNamesBeforeRequesting() {
        val source = FakeSource(emptyMap())
        val search = SearchRecipesByIngredients(source)

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { search.searchByAllIngredients(emptyList()) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { search.searchByAllIngredients(listOf("egg", "  ")) }
        }
        assertTrue(source.requests.isEmpty())
    }

    @Test fun requestFailureIsNotReportedAsNoMatches() {
        val source = FakeSource(mapOf("egg" to listOf(preview("1"))), failure = "tomato")

        assertThrows(IOException::class.java) {
            runBlocking {
                SearchRecipesByIngredients(source).searchByAllIngredients(listOf("egg", "tomato"))
            }
        }
        assertEquals(listOf("egg", "tomato"), source.requests)
    }
}
