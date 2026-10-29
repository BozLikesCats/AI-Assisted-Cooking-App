package com.group26.aicooking.data.remote.themealdb

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class TheMealDbRecipeDataSourceTest {
    private val detail = """{"idMeal":"42","strMeal":"Chicken pie","strCategory":"Chicken",
        "strArea":"British","strInstructions":"Prepare the ingredients.\r\nCook according to the source.",
        "strIngredient1":"Chicken","strMeasure1":"200 g","strMealThumb":"https://example.org/pie.jpg"}"""

    private fun source(reply: (HttpUrl) -> String): TheMealDbRecipeDataSource {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(reply(chain.request().url).toResponseBody("application/json".toMediaType())).build()
        }.build()
        return TheMealDbRecipeDataSource(TheMealDbServiceFactory.create(client = client))
    }

    @Test fun initialAndNamedSearchUseTheApiAndKeepOriginalDetails() = runBlocking {
        val requests = mutableListOf<String>()
        val source = source { url ->
            assertTrue(url.encodedPath.endsWith("/search.php"))
            requests += url.queryParameter("s").orEmpty()
            """{"meals":[$detail]}"""
        }
        val recipe = source.getRecipes().single()
        assertEquals("themealdb-42", recipe.id)
        assertEquals("https://example.org/pie.jpg", recipe.imageUrl)
        assertEquals("Prepare the ingredients.\r\nCook according to the source.", recipe.rawInstructions)
        assertEquals("200 g", recipe.ingredients.single().amount)
        assertNull(recipe.minutes)
        assertTrue(source.getRecipes(" pie ", "Vegetarian").isEmpty())
        assertEquals(listOf("", "pie"), requests)
    }

    @Test fun categoryLoadsPreviewsAndOnlyAnOpenedRecipeLoadsDetails() = runBlocking {
        val paths = mutableListOf<String>()
        val source = source { url ->
            paths += url.encodedPath.substringAfterLast('/')
            if (url.encodedPath.endsWith("filter.php")) {
                assertEquals("Chicken", url.queryParameter("c"))
                """{"meals":[{"idMeal":"42","strMeal":"Chicken pie","strMealThumb":"https://example.org/pie.jpg"}]}"""
            } else {
                assertEquals("42", url.queryParameter("i"))
                """{"meals":[$detail]}"""
            }
        }
        val preview = source.getRecipes(category = "Chicken").single()
        assertEquals("Chicken", preview.category)
        assertNull(preview.rawInstructions)
        assertEquals(listOf("filter.php"), paths)
        assertNotNull(source.getRecipe(preview.id)?.rawInstructions)
        assertEquals(listOf("filter.php", "lookup.php"), paths)
    }

    @Test fun nullResultsStayEmptyAndCategoriesComeFromTheApi() = runBlocking {
        val source = source { url ->
            if (url.encodedPath.endsWith("list.php")) {
                assertEquals("list", url.queryParameter("c"))
                """{"meals":[{"strCategory":"Seafood"},{"strCategory":"Chicken"},{"strCategory":"Seafood"}]}"""
            } else """{"meals":null}"""
        }
        assertTrue(source.getRecipes("does-not-exist").isEmpty())
        assertNull(source.getRecipe("themealdb-404"))
        assertEquals(listOf("Chicken", "Seafood"), source.getCategories())
    }

    @Test fun wrongDetailIdIsAnErrorRatherThanMissingData() {
        val source = source { """{"meals":[$detail]}""" }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { source.getRecipe("themealdb-43") }
        }
    }

}
