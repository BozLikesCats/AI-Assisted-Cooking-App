package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.usecase.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

class RecipeCoverageIntegrationTest {
    private val rows = Json.parseToJsonElement(checkNotNull(javaClass.getResource("/themealdb/verified-recipes.json"))
        .readText()).jsonObject.getValue("meals").jsonArray
    private val calls = CopyOnWriteArrayList<String>()
    private var changedId: String? = null
    private var failRequests = false
    private val source = TheMealDbRecipeDataSource(TheMealDbServiceFactory.create(client =
        OkHttpClient.Builder().addInterceptor { chain ->
            if (failRequests) throw IOException("Scripted source failure; no fallback is permitted")
            val url = chain.request().url
            calls += url.encodedPath.substringAfterLast('/') + "?" + url.encodedQuery
            val id = url.queryParameter("i")
            val selected = if (id != null) rows.filter { it.jsonObject.getValue("idMeal").jsonPrimitive.content == id } else rows
            val body = buildJsonObject { put("meals", JsonArray(selected.map { element ->
                val meal = element.jsonObject
                if (meal["idMeal"]?.jsonPrimitive?.content != changedId) element else
                    JsonObject(meal + ("strInstructions" to JsonPrimitive(meal.getValue("strInstructions").jsonPrimitive.content + " Changed.")))
            })) }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Offline fixture")
                .body(body.toString().toResponseBody("application/json".toMediaType())).build()
        }.build()))
    private val preferences = UserPreferences(time = "10–30 min", diets = setOf("High protein"), flavors = setOf("Spicy"))

    @Test fun twentyRealAdapterLookupsExpandTimeNutritionAndExplicitFlavorJudgments() = runTest {
        val originals = rows.map { it.jsonObject.getValue("idMeal").jsonPrimitive.content }
        val candidates = originals.map { RecipePreview("themealdb-$it", "Lookup $it") }
        val result = EvaluateRecipePreferences(source).evaluate(candidates, preferences)
        assertEquals(setOf("themealdb-52835", "themealdb-52837"), result.matches.map { it.id }.toSet())
        assertEquals(setOf("themealdb-52771", "themealdb-52949", "themealdb-52954", "themealdb-52960"),
            result.unverified.map { it.id }.toSet())
        assertEquals(20, calls.size)
        assertEquals(RecipeDataCoverage(17, 8, 5), RecipeDataCoverage.from(result.details.values))
        assertEquals(setOf("Spicy"), result.matchedFlavors.getValue("themealdb-52837"))
        val before = calls.size
        val fast = EvaluateRecipePreferences(source).evaluate(candidates, UserPreferences(time = "Under 10 min"), result.details)
        assertEquals(17, fast.excludedCount); assertEquals(3, fast.unverified.size)
        val nutritious = EvaluateRecipePreferences(source).evaluate(candidates,
            UserPreferences(diets = setOf("High protein", "Low calorie")), result.details)
        assertEquals(listOf("themealdb-52959"), nutritious.matches.map { it.id })
        assertEquals(before, calls.size)
    }

    @Test fun sharedAssessmentAndPantryKeepIngredientCountsAheadOfFlavor() = runTest {
        val recipes = source.getRecipes()
        val candidates = recipes.map { RecipePreview(it.id, it.title, category = it.category, cuisine = it.cuisine) }
        val cache = recipes.associateBy { it.id }
        val checked = EvaluateRecipePreferences(source).evaluate(candidates, preferences, cache)
        assertEquals(setOf("themealdb-52835", "themealdb-52837"), checked.matches.map { it.id }.toSet())
        val before = calls.size
        val pantry = FindRecipesWithMissingIngredients(source).evaluateBatch(candidates, listOf("butter", "olive oil"), preferences, cache)
        assertEquals(listOf("themealdb-52835", "themealdb-52837"), pantry.matches.map { it.recipe.id })
        assertTrue(pantry.matches[0].missingIngredientCount < pantry.matches[1].missingIngredientCount)
        assertEquals(checked.matches.map { it.id }.toSet(), pantry.matches.map { it.recipe.id }.toSet())
        assertEquals(before, calls.size)
    }

    @Test fun changedDetailsLoseFactsAndNetworkErrorsNeverReturnTheFrozenCatalog() = runTest {
        changedId = "52837"
        val changed = checkNotNull(source.getRecipe("themealdb-52837"))
        assertEquals(SupplementStatus.STALE, changed.support.status)
        assertNull(changed.minutes); assertNull(changed.support.nutrition); assertTrue(changed.support.flavors.isEmpty())
        val checked = EvaluateRecipePreferences(source).evaluate(listOf(RecipePreview(changed.id, changed.title)),
            preferences, mapOf(changed.id to changed))
        assertEquals(listOf(changed.id), checked.unverified.map { it.id })
        failRequests = true
        try { source.getRecipes(); fail("Network error must propagate") } catch (_: IOException) { }
    }
}
