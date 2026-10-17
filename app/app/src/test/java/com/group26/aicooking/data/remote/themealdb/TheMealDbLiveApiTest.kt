package com.group26.aicooking.data.remote.themealdb

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Optional exploratory tests against the real service.
 *
 * They are skipped during normal builds because an external network is not a stable unit-test
 * dependency. Set THEMEALDB_LIVE_TESTS=true to run them. A test-only interceptor prints each raw
 * JSON response before Retrofit converts it to a DTO, so both the actual payload and our decoding
 * code can be inspected in the test log.
 */
class TheMealDbLiveApiTest {
    private val api = TheMealDbServiceFactory.create(client = loggingClient())

    @Before
    fun requireExplicitOptIn() {
        assumeTrue(
            "Set THEMEALDB_LIVE_TESTS=true to make real TheMealDB requests",
            System.getenv("THEMEALDB_LIVE_TESTS").equals("true", ignoreCase = true),
        )
    }

    @Test
    fun searchMealByNamePrintsFullJson() = runBlocking {
        assertTrue(api.searchMealsByName("Arrabiata").meals.orEmpty().isNotEmpty())
    }

    @Test
    fun listMealsByFirstLetterPrintsFullJson() = runBlocking {
        assertTrue(api.listMealsByFirstLetter("a").meals.orEmpty().isNotEmpty())
    }

    @Test
    fun lookupMealDetailsByIdPrintsFullJson() = runBlocking {
        val meal = api.getMealDetails("52772").meals.orEmpty().single()

        assertEquals("52772", meal.id)
        assertTrue(meal.instructions.orEmpty().isNotBlank())
        assertTrue(meal.toIngredients().isNotEmpty())
    }

    @Test
    fun lookupOneRandomMealPrintsFullJson() = runBlocking {
        assertEquals(1, api.getRandomMeal().meals.orEmpty().size)
    }

    @Test
    fun listDetailedCategoriesPrintsFullJson() = runBlocking {
        assertTrue(api.getCategories().categories.orEmpty().isNotEmpty())
    }

    @Test
    fun listCategoryNamesPrintsFullJson() = runBlocking {
        assertTrue(api.listCategoryNames().meals.orEmpty().isNotEmpty())
    }

    @Test
    fun listAreasPrintsFullJson() = runBlocking {
        assertTrue(api.listAreas().meals.orEmpty().isNotEmpty())
    }

    @Test
    fun listIngredientsPrintsFullJson() = runBlocking {
        assertTrue(api.listIngredients().meals.orEmpty().isNotEmpty())
    }

    @Test
    fun filterByMainIngredientPrintsSummaryJson() = runBlocking {
        assertTrue(api.filterByMainIngredient("chicken_breast").meals.orEmpty().isNotEmpty())
    }

    @Test
    fun filterByCategoryPrintsSummaryJson() = runBlocking {
        assertTrue(api.filterByCategory("Seafood").meals.orEmpty().isNotEmpty())
    }

    @Test
    fun filterByAreaPrintsSummaryJson() = runBlocking {
        assertTrue(api.filterByArea("Canadian").meals.orEmpty().isNotEmpty())
    }

    @Test
    fun mealAndIngredientImagesAreDownloadable() {
        assertImage("https://www.themealdb.com/images/media/meals/ustsqw1468250014.jpg/small")
        assertImage(ingredientImageUrl("lime", IngredientImageSize.SMALL)!!)
    }

    private fun assertImage(url: String) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.requestMethod = "GET"
        assertEquals(200, connection.responseCode)

        val contentType = connection.contentType
        connection.inputStream.use { input -> assertTrue(input.read() >= 0) }
        println("\n=== IMAGE " + url + " ===\nContent-Type: " + contentType + "\n")
        assertNotNull(contentType)
        assertTrue(contentType.startsWith("image/"))
    }

    private companion object {
        fun loggingClient(): OkHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val response = chain.proceed(chain.request())
                val rawBody = response.peekBody(Long.MAX_VALUE).string()
                println(
                    "\n=== " + chain.request().method + " " + chain.request().url + " ===\n" +
                        rawBody + "\n",
                )
                response
            }
            .build()
    }
}
