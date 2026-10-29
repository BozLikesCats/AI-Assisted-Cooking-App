package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.RecipeQuery
import com.group26.aicooking.domain.usecase.SearchRecipes
import com.group26.aicooking.domain.usecase.EvaluateRecipePreferences
import com.group26.aicooking.domain.usecase.SearchRecipesByIngredients
import com.group26.aicooking.domain.usecase.FindRecipesWithMissingIngredients
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.model.PreferenceIssueKind
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

class CuisineSearchIntegrationTest {
    @Test fun actualClientPantryUnionCuisineIntersectionAndAssessmentShareDetails() = runBlocking {
        val requests = java.util.Collections.synchronizedList(mutableListOf<String>())
        val client = TheMealDbServiceFactory.httpClient().newBuilder().addInterceptor { chain ->
            val request = chain.request()
            val key = request.url.pathSegments.last() + "?" + request.url.query
            requests += key
            val body = when (key) {
                "list.php?a=list" -> """{"meals":[{"strArea":"Italian"},{"strArea":"British"}]}"""
                "filter.php?i=egg" -> """{"meals":[{"idMeal":"2","strMeal":"Egg dish"}]}"""
                "filter.php?i=tomato" -> """{"meals":[{"idMeal":"1","strMeal":"Soup"},{"idMeal":"2","strMeal":"Egg dish"},{"idMeal":"3","strMeal":"Other cuisine"}]}"""
                "filter.php?a=British" -> """{"meals":[{"idMeal":"2","strMeal":"Egg dish"}]}"""
                "filter.php?a=Italian" -> """{"meals":[{"idMeal":"1","strMeal":"Soup"}]}"""
                "lookup.php?i=1" -> """{"meals":[{"idMeal":"1","strMeal":"Soup","strInstructions":"Prepare. Serve.","strIngredient1":"Tomato","strIngredient2":"Salt"}]}"""
                "lookup.php?i=2" -> """{"meals":[{"idMeal":"2","strMeal":"Egg dish","strInstructions":"Prepare. Serve.","strIngredient1":"Egg","strIngredient2":"Tomato"}]}"""
                else -> error("Unexpected request: $key")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val source = TheMealDbRecipeDataSource(TheMealDbServiceFactory.create(client = client))
            val available = listOf("egg", "tomato")
            val pantry = SearchRecipesByIngredients(source).searchByAnyIngredients(available)
            val areaIds = SearchRecipes(source).search(RecipeQuery(), source.listAreas().toSet()).matches.map { it.id }.toSet()
            val candidates = pantry.candidates.filter { it.id in areaIds }
            assertEquals(5, requests.size)
            assertEquals(setOf("themealdb-1", "themealdb-2"), candidates.map { it.id }.toSet())
            val check = FindRecipesWithMissingIngredients(source)
            val result = check.evaluateBatch(candidates, available,
                UserPreferences(time = "Under 10 min", diets = setOf("Vegetarian", "High protein")))
            assertEquals(listOf("themealdb-2", "themealdb-1"), result.unverified.map { it.id })
            assertEquals(listOf("Salt"), result.unverifiedIngredientMatches.getValue("themealdb-1").missingIngredients)
            assertEquals(7, requests.size)
            assertEquals(2, requests.count { it.startsWith("lookup") })
            val passed = check.evaluateBatch(candidates, available, UserPreferences(diets = setOf("Vegetarian")), result.details)
            assertEquals(listOf("themealdb-2", "themealdb-1"), passed.matches.map { it.recipe.id })
            assertEquals(7, requests.size)
        } finally { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }

    @Test fun actualClientCombinesMultipleAreasAndFetchesDetailsOnlyWhenSelected() = runBlocking {
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val key = request.url.encodedPath.substringAfterLast('/') + "?" + request.url.query
            requests += key
            val body = when (key) {
                "list.php?a=list" -> """{"meals":[{"strArea":"Italian"},{"strArea":"British"}]}"""
                "search.php?s=soup" -> """{"meals":[{"idMeal":"1","strMeal":"Soup","strCategory":"Vegetarian"}]}"""
                "filter.php?c=Vegetarian" -> """{"meals":[{"idMeal":"1","strMeal":"Soup"}]}"""
                "filter.php?a=British" -> """{"meals":null}"""
                "filter.php?a=Italian" -> """{"meals":[{"idMeal":"1","strMeal":"Soup"},{"idMeal":"2","strMeal":"Pasta"}]}"""
                "lookup.php?i=1" -> """{"meals":[{"idMeal":"1","strMeal":"Soup","strArea":"Italian","strInstructions":"Prepare the vegetables. Serve.","strIngredient1":"Tomato"}]}"""
                else -> error("Unexpected request: $key")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val source = TheMealDbRecipeDataSource(TheMealDbServiceFactory.create(client = client))
        val result = SearchRecipes(source).search(RecipeQuery(name = "soup", category = "Vegetarian"), source.listAreas().toSet())
        assertEquals(listOf("themealdb-1"), result.matches.map { it.id })
        assertEquals("Italian", result.matches.single().cuisine)
        assertEquals("Vegetarian", result.matches.single().category)
        assertEquals(5, requests.size)
        assertTrue(requests.none { it.startsWith("lookup") })
        assertEquals("Prepare the vegetables. Serve.", source.getRecipe(result.matches.single().id)?.rawInstructions)
        assertEquals("lookup.php?i=1", requests.last())
        val evaluated = EvaluateRecipePreferences(source).evaluate(result.matches,
            UserPreferences(time = "Under 10 min", diets = setOf("Vegetarian", "High protein")))
        assertEquals(listOf("themealdb-1"), evaluated.unverified.map { it.id })
        assertEquals(setOf(PreferenceIssueKind.UNKNOWN_TIME, PreferenceIssueKind.MISSING_NUTRITION),
            evaluated.unverifiedReasons.getValue("themealdb-1").map { it.kind }.toSet())
        val count = requests.size
        EvaluateRecipePreferences(source).evaluate(result.matches, UserPreferences(diets = setOf("Vegetarian")), evaluated.details)
        assertEquals(count, requests.size)
    }

    @Test fun recipeTransportRejectsRetryableHttpErrorsBeforeAutomaticReplay() {
        val client = TheMealDbServiceFactory.httpClient()
        assertFalse(client.retryOnConnectionFailure)
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        var attempts = 0
        val request = Request.Builder().url("https://www.themealdb.com/api/json/v1/1/list.php?a=list").build()
        val chain = object : Interceptor.Chain {
            override fun request() = request
            override fun proceed(request: Request): Response {
                attempts++
                return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(503).message("Unavailable")
                    .header("Retry-After", "0").body("unavailable".toResponseBody()).build()
            }
            override fun connection(): Connection? = null
            override fun call(): Call = error("No transport in this test")
            override fun connectTimeoutMillis() = 0
            override fun readTimeoutMillis() = 0
            override fun writeTimeoutMillis() = 0
            override fun withConnectTimeout(timeout: Int, unit: TimeUnit) = this
            override fun withReadTimeout(timeout: Int, unit: TimeUnit) = this
            override fun withWriteTimeout(timeout: Int, unit: TimeUnit) = this
        }
        assertThrows(IOException::class.java) { client.networkInterceptors.single().intercept(chain) }
        assertEquals(1, attempts)
    }
}
