package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.RecipeQuery
import com.group26.aicooking.domain.model.SpecialRequirement
import com.group26.aicooking.domain.repository.RecipeDataSource
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRecipesTest {
    private fun preview(id: String) = RecipePreview(id, "Recipe $id")
    private fun recipe(id: String, vararg ingredients: String) = Recipe(
        id = id,
        title = "Recipe $id",
        ingredients = ingredients.map { Ingredient(it) },
    )

    private class FakeSource(
        val names: Map<String, List<RecipePreview>> = emptyMap(),
        val categories: Map<String, List<RecipePreview>> = emptyMap(),
        val areas: Map<String, List<RecipePreview>> = emptyMap(),
        val ingredients: Map<String, List<RecipePreview>> = emptyMap(),
        val details: Map<String, Recipe?> = emptyMap(),
        val failure: String? = null,
    ) : RecipeDataSource {
        val requests = mutableListOf<String>()
        val detailsRequested = mutableListOf<String>()

        override suspend fun getRecipes(query: String, category: String): List<Recipe> =
            error("Browse is not used in this test.")

        override suspend fun findByName(name: String): List<RecipePreview> {
            requests += "name:$name"
            return names[name].orEmpty()
        }

        override suspend fun findByCategory(category: String): List<RecipePreview> {
            requests += "category:$category"
            return categories[category].orEmpty()
        }

        override suspend fun findByArea(area: String): List<RecipePreview> {
            requests += "area:$area"
            if (area == failure) throw IOException("Area request failed")
            return areas[area].orEmpty()
        }

        override suspend fun findByIngredient(ingredient: String): List<RecipePreview> {
            requests += "ingredient:$ingredient"
            return ingredients[ingredient].orEmpty()
        }

        override suspend fun listAreas(): List<String> = emptyList()

        override suspend fun getRecipe(id: String): Recipe? {
            detailsRequested += id
            return details[id]
        }
    }

    @Test fun intersectsAllPositiveCriteriaAndSkipsBlankEntries() = runBlocking {
        val source = FakeSource(
            names = mapOf("soup" to listOf(preview("1"), preview("2"), preview("3"))),
            categories = mapOf("Vegetarian" to listOf(preview("2"), preview("3"))),
            areas = mapOf("Italian" to listOf(preview("3"), preview("2"))),
            ingredients = mapOf(
                "tomato" to listOf(preview("2"), preview("3")),
                "basil" to listOf(preview("3")),
            ),
        )

        val result = SearchRecipes(source).search(RecipeQuery(
            name = " soup ", category = " Vegetarian ", area = " Italian ",
            requiredIngredients = listOf(" Tomato ", "  ", "basil", "TOMATO"),
            excludedIngredients = listOf(" "),
        ))

        assertEquals(listOf("3"), result.matches.map { it.id })
        assertTrue(result.unverified.isEmpty())
        assertEquals(listOf(
            "name:soup", "category:Vegetarian", "area:Italian",
            "ingredient:tomato", "ingredient:basil",
        ), source.requests)
        assertTrue(source.detailsRequested.isEmpty())
    }

    @Test fun exclusionsCheckEachDetailOnceAndSeparateUnknowns() = runBlocking {
        val candidates = (1..6).map { preview(it.toString()) }
        val source = FakeSource(
            areas = mapOf("Canadian" to candidates),
            details = mapOf(
                "1" to recipe("1", "Tomato"),
                "2" to recipe("2", "Mushroom"),
                "3" to recipe("3", "Tomato"),
                "4" to recipe("4", "Tomato"),
                "5" to null,
                "6" to recipe("6"),
            ),
        )

        val result = SearchRecipes(source).search(RecipeQuery(
            area = "Canadian",
            excludedIngredients = listOf(" mushroom ", ""),
        ))

        assertEquals(listOf("1", "3", "4"), result.matches.map { it.id })
        assertEquals(listOf("5", "6"), result.unverified.map { it.id })
        assertEquals(candidates.map { it.id }, source.detailsRequested)
    }

    @Test fun emptyPositiveResultStopsLaterRequests() = runBlocking {
        val source = FakeSource(categories = mapOf("Vegetarian" to listOf(preview("1"))))

        val result = SearchRecipes(source).search(RecipeQuery(name = "missing", category = "Vegetarian"))

        assertTrue(result.matches.isEmpty())
        assertTrue(result.unverified.isEmpty())
        assertEquals(listOf("name:missing"), source.requests)
    }

    @Test fun nullableAndBlankOptionalFieldsAreSkipped() = runBlocking {
        val source = FakeSource(areas = mapOf("Italian" to listOf(preview("1"))))

        val result = SearchRecipes(source).search(RecipeQuery(
            name = "  ", category = null, area = "Italian",
            requiredIngredients = null, excludedIngredients = null, specialRequirements = null,
        ))

        assertEquals(listOf("1"), result.matches.map { it.id })
        assertEquals(listOf("area:Italian"), source.requests)
        assertTrue(source.detailsRequested.isEmpty())
    }

    @Test fun rejectsNoPositiveCandidateSource() {
        val source = FakeSource()
        val search = SearchRecipes(source)
        for (query in listOf(
            RecipeQuery(),
            RecipeQuery(name = " ", excludedIngredients = listOf("egg")),
            RecipeQuery(specialRequirements = setOf(SpecialRequirement.VEGAN)),
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { search.search(query) }
            }
        }
        assertTrue(source.requests.isEmpty())
    }

    @Test fun specialRequirementsReadEachDetailOnce() = runBlocking {
        val source = FakeSource(
            names = mapOf("soup" to listOf(preview("1"), preview("2"), preview("3"), preview("4"))),
            details = mapOf(
                "1" to recipe("1", "Chicken", "Tomato"),
                "2" to recipe("2", "Pork"),
                "3" to recipe("3", "Gelatin"),
                "4" to recipe("4", "Pork"),
            ),
        )

        val result = SearchRecipes(source).search(RecipeQuery(
            name = "soup",
            specialRequirements = setOf(SpecialRequirement.HALAL_FRIENDLY),
        ))

        assertEquals(listOf("1"), result.matches.map { it.id })
        assertEquals(listOf("3"), result.unverified.map { it.id })
        assertEquals(listOf("1", "2", "3", "4"), source.detailsRequested)
    }

    @Test fun remoteFailureIsNotReportedAsEmptyResult() {
        val source = FakeSource(names = mapOf("soup" to listOf(preview("1"))), failure = "Italian")

        assertThrows(IOException::class.java) {
            runBlocking { SearchRecipes(source).search(RecipeQuery(name = "soup", area = "Italian")) }
        }
    }

    @Test fun multipleAreasUnionBeforeIntersectingAndPreservePreviewMetadata() = runBlocking {
        val source = FakeSource(
            names = mapOf("soup" to listOf(RecipePreview("1", "Soup", imageUrl = "image"), preview("2"), preview("3"))),
            categories = mapOf("Vegetarian" to listOf(preview("1"), preview("2"))),
            areas = mapOf("Italian" to listOf(preview("1"), preview("1"), preview("3")),
                "British" to listOf(preview("2")), "Indian" to emptyList()),
        )
        val result = SearchRecipes(source).search(RecipeQuery(name = "soup", category = "Vegetarian"),
            setOf(" Italian ", "italian", "British", "Indian"))
        assertEquals(setOf("1", "2"), result.matches.map { it.id }.toSet())
        assertTrue(result.matches.all { it.category == "Vegetarian" })
        assertEquals("Italian", result.matches.single { it.id == "1" }.cuisine)
        assertEquals("British", result.matches.single { it.id == "2" }.cuisine)
        assertEquals("image", result.matches.single { it.id == "1" }.imageUrl)
        assertEquals(listOf("name:soup", "category:Vegetarian", "area:British", "area:Indian", "area:Italian"), source.requests)
        assertTrue(source.detailsRequested.isEmpty())
    }

    @Test fun multipleAreasRejectAmbiguousOrEmptyInputAndPropagateFailures() {
        val source = FakeSource(areas = mapOf("British" to listOf(preview("1"))), failure = "Italian")
        val search = SearchRecipes(source)
        for (areas in listOf(emptySet(), setOf(" "))) {
            assertThrows(IllegalArgumentException::class.java) { runBlocking { search.search(RecipeQuery(), areas) } }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { search.search(RecipeQuery(area = "British"), setOf("Italian")) }
        }
        assertTrue(source.requests.isEmpty())
        assertThrows(IOException::class.java) {
            runBlocking { search.search(RecipeQuery(), setOf("Italian", "British")) }
        }
        assertEquals(listOf("area:British", "area:Italian"), source.requests)
    }
}
