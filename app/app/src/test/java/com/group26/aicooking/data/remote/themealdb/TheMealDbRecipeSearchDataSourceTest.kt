package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.usecase.ExcludeIngredientsFromRecipes
import com.group26.aicooking.domain.usecase.SearchRecipesByIngredients
import java.util.Collections
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TheMealDbRecipeSearchDataSourceTest {
    @Test fun nameAndCategoryQueriesUseTheirEndpointsAndMapPreviews() = runBlocking {
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            val path = url.encodedPath.substringAfterLast('/')
            requests += path
            val body = when (path) {
                "search.php" -> {
                    assertEquals("soup", url.queryParameter("s"))
                    """{"meals":[{"idMeal":"42","strMeal":"Tomato soup","strCategory":"Vegetarian","strArea":"Italian","strMealThumb":"https://example.org/soup.jpg"}]}"""
                }
                "filter.php" -> {
                    assertEquals("Vegetarian", url.queryParameter("c"))
                    """{"meals":[{"idMeal":"42","strMeal":"Tomato soup"}]}"""
                }
                else -> error("Unexpected endpoint: $path")
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val source = TheMealDbRecipeSearchDataSource(TheMealDbServiceFactory.create(client = client))

        val named = source.findByName(" soup ")
        val categorized = source.findByCategory(" Vegetarian ")

        assertEquals(listOf("themealdb-42"), named.map { it.id })
        assertEquals("Vegetarian", named.single().category)
        assertEquals("Italian", named.single().cuisine)
        assertEquals("https://example.org/soup.jpg", named.single().imageUrl)
        assertEquals("Vegetarian", categorized.single().category)
        assertEquals(listOf("search.php", "filter.php"), requests)
    }

    @Test fun areaSearchAndExclusionUsePreviewThenFullDetails() = runBlocking {
        val paths = Collections.synchronizedList(mutableListOf<String>())
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            paths += url.encodedPath.substringAfterLast('/')
            val body = when (paths.last()) {
                "list.php" -> {
                    assertEquals("list", url.queryParameter("a"))
                    """{"meals":[{"strArea":"Canadian"},{"strArea":" British "},{"strArea":"Canadian"}]}"""
                }
                "filter.php" -> {
                    assertEquals("Canadian", url.queryParameter("a"))
                    """{"meals":[{"idMeal":"42","strMeal":"Maple pie"},{"idMeal":"43","strMeal":"Mushroom pie"}]}"""
                }
                "lookup.php" -> when (url.queryParameter("i")) {
                    "42" -> """{"meals":[{"idMeal":"42","strMeal":"Maple pie","strIngredient1":"Flour"}]}"""
                    "43" -> """{"meals":[{"idMeal":"43","strMeal":"Mushroom pie","strIngredient1":"Mushroom"}]}"""
                    else -> error("Unexpected recipe ID")
                }
                else -> error("Unexpected endpoint")
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val source = TheMealDbRecipeSearchDataSource(TheMealDbServiceFactory.create(client = client))

        assertEquals(listOf("British", "Canadian"), source.listAreas())
        val candidates = source.findByArea(" Canadian ")
        assertEquals(listOf("themealdb-42", "themealdb-43"), candidates.map { it.id })
        assertTrue(candidates.all { it.cuisine == "Canadian" })
        assertEquals(listOf("list.php", "filter.php"), paths)

        val filtered = ExcludeIngredientsFromRecipes(source).filter(candidates, listOf("mushroom"))
        assertEquals(listOf("themealdb-42"), filtered.matches.map { it.id })
        assertTrue(filtered.unverified.isEmpty())
        assertEquals(2, paths.count { it == "lookup.php" })
    }

    @Test fun multiIngredientSearchIntersectsResponsesFromSingleIngredientRequests() = runBlocking {
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val ingredient = chain.request().url.queryParameter("i").orEmpty()
            requests += ingredient
            val body = when (ingredient) {
                "egg" -> """{"meals":[{"idMeal":"41","strMeal":"Egg toast"},{"idMeal":"42","strMeal":"Egg soup"}]}"""
                "tomato" -> """{"meals":[{"idMeal":"42","strMeal":"Egg soup"},{"idMeal":"43","strMeal":"Tomato soup"}]}"""
                else -> error("Unexpected ingredient: $ingredient")
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val source = TheMealDbRecipeSearchDataSource(TheMealDbServiceFactory.create(client = client))

        val result = SearchRecipesByIngredients(source).searchByAllIngredients(listOf("Egg", "tomato"))

        assertEquals(listOf("egg", "tomato"), requests)
        assertEquals(listOf("themealdb-42"), result.map { it.id })
    }

    @Test fun mapsIngredientFilterPreviewsWithoutLoadingDetails() = runBlocking {
        val paths = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            paths += url.encodedPath.substringAfterLast('/')
            assertEquals("chicken_breast", url.queryParameter("i"))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body("""{"meals":[
                    {"idMeal":"42","strMeal":" Chicken pie ","strMealThumb":"https://example.org/pie.jpg"},
                    {"idMeal":"42","strMeal":"Chicken pie duplicate"},
                    {"idMeal":"43","strMeal":"Chicken soup"}
                ]}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val source = TheMealDbRecipeSearchDataSource(TheMealDbServiceFactory.create(client = client))

        val result = source.findByIngredient("chicken breast")

        assertEquals(listOf("themealdb-42", "themealdb-43"), result.map { it.id })
        assertEquals("Chicken pie", result.first().title)
        assertEquals("https://example.org/pie.jpg", result.first().imageUrl)
        assertEquals(listOf("filter.php"), paths)
    }

    @Test fun nullMealsMeansNoMatches() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body("""{"meals":null}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val source = TheMealDbRecipeSearchDataSource(TheMealDbServiceFactory.create(client = client))

        assertTrue(source.findByIngredient("egg").isEmpty())
    }
}
