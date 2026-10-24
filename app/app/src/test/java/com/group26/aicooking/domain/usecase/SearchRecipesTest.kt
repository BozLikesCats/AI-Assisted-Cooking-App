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

class SearchRecipesTest {
    private fun preview(id: String) = RecipePreview(id, "Recipe $id")
    private fun recipe(id: String, minutes: Int?, vararg ingredients: String) = Recipe(
        id = id,
        title = "Recipe $id",
        minutes = minutes,
        ingredients = ingredients.map { Ingredient(it) },
    )

    private class FakeSource(
        val names: Map<String, List<RecipePreview>> = emptyMap(),
        val categories: Map<String, List<RecipePreview>> = emptyMap(),
        val areas: Map<String, List<RecipePreview>> = emptyMap(),
        val ingredients: Map<String, List<RecipePreview>> = emptyMap(),
        val details: Map<String, Recipe?> = emptyMap(),
        val failure: String? = null,
    ) : RecipeSearchDataSource {
        val requests = mutableListOf<String>()
        val detailsRequested = mutableListOf<String>()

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

    @Test fun localFiltersCheckEachDetailOnceAndSeparateUnknowns() = runBlocking {
        val candidates = (1..6).map { preview(it.toString()) }
        val source = FakeSource(
            areas = mapOf("Canadian" to candidates),
            details = mapOf(
                "1" to recipe("1", 25, "Tomato"),
                "2" to recipe("2", 20, "Mushroom"),
                "3" to recipe("3", 45, "Tomato"),
                "4" to recipe("4", null, "Tomato"),
                "5" to null,
                "6" to recipe("6", 30),
            ),
        )

        val result = SearchRecipes(source).search(RecipeQuery(
            area = "Canadian",
            excludedIngredients = listOf(" mushroom ", ""),
            minDurationMinutes = 20,
            maxDurationMinutes = 30,
        ))

        assertEquals(listOf("1"), result.matches.map { it.id })
        assertEquals(listOf("4", "5", "6"), result.unverified.map { it.id })
        assertEquals(candidates.map { it.id }, source.detailsRequested)
    }

    @Test fun unknownDurationIsNotAcceptedAsMatch() = runBlocking {
        val source = FakeSource(
            names = mapOf("soup" to listOf(preview("1"), preview("2"))),
            details = mapOf("1" to recipe("1", null), "2" to recipe("2", 20)),
        )

        val result = SearchRecipes(source).search(RecipeQuery(name = "soup", maxDurationMinutes = 30))

        assertEquals(listOf("2"), result.matches.map { it.id })
        assertEquals(listOf("1"), result.unverified.map { it.id })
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

    @Test fun rejectsNoPositiveCandidateSourceAndInvalidDurations() {
        val source = FakeSource()
        val search = SearchRecipes(source)
        for (query in listOf(
            RecipeQuery(),
            RecipeQuery(name = " ", excludedIngredients = listOf("egg")),
            RecipeQuery(maxDurationMinutes = 20),
            RecipeQuery(specialRequirements = setOf(SpecialRequirement.VEGAN)),
            RecipeQuery(name = "soup", minDurationMinutes = -1),
            RecipeQuery(name = "soup", maxDurationMinutes = -1),
            RecipeQuery(name = "soup", minDurationMinutes = 40, maxDurationMinutes = 20),
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { search.search(query) }
            }
        }
        assertTrue(source.requests.isEmpty())
    }

    @Test fun specialRequirementsCombineWithDurationAndReadEachDetailOnce() = runBlocking {
        val source = FakeSource(
            names = mapOf("soup" to listOf(preview("1"), preview("2"), preview("3"), preview("4"))),
            details = mapOf(
                "1" to recipe("1", 20, "Chicken", "Tomato"),
                "2" to recipe("2", 20, "Pork"),
                "3" to recipe("3", 20, "Gelatin"),
                "4" to recipe("4", null, "Pork"),
            ),
        )

        val result = SearchRecipes(source).search(RecipeQuery(
            name = "soup", maxDurationMinutes = 30,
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
}
