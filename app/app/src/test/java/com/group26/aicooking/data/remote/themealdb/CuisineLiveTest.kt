package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.RecipeQuery
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.model.PreferenceIssueKind
import com.group26.aicooking.domain.usecase.EvaluateRecipePreferences
import com.group26.aicooking.domain.usecase.SearchRecipes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Explicit opt-in; no images, credentials, models or other exploratory live tests. */
class CuisineLiveTest {
    @Test fun boundedCuisineSearchAndDetailSmokeCheck() = runBlocking {
        assumeTrue("Set CUISINE_LIVE_TESTS=true for the bounded real-data check",
            System.getenv("CUISINE_LIVE_TESTS").equals("true", ignoreCase = true))
        val requests = AtomicInteger()
        val client = TheMealDbServiceFactory.httpClient().newBuilder()
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                check(request.method == "GET" && request.url.isHttps && request.url.host == "www.themealdb.com")
                check(request.url.pathSegments.last() in setOf("list.php", "filter.php", "search.php", "lookup.php"))
                val number = requests.incrementAndGet()
                check(number <= 12) { "Live request limit reached; request not sent" }
                println("CUISINE_LIVE request=$number path=${request.url.encodedPath} query=${request.url.encodedQuery}")
                chain.proceed(request)
            }.build()
        try {
            val source = TheMealDbRecipeDataSource(TheMealDbServiceFactory.create(client = client))
            val areas = source.listAreas()
            println("CUISINE_LIVE areas=${areas.joinToString()}")
            assertTrue("Italian and British must be confirmed in the real area list", areas.containsAll(listOf("Italian", "British")))
            val search = SearchRecipes(source)
            val italian = search.search(RecipeQuery(), setOf("Italian")).matches
            assertTrue("No real Italian candidates", italian.isNotEmpty())
            val combined = search.search(RecipeQuery(), setOf("Italian", "British")).matches
            assertTrue(combined.map { it.id }.containsAll(italian.map { it.id }))
            assertEquals(combined.size, combined.map { it.id }.distinct().size)
            val chosen = italian.sortedBy { it.id }.first()
            val detail = requireNotNull(source.getRecipe(chosen.id))
            assertEquals(chosen.id, detail.id)
            assertEquals("Italian", detail.cuisine)
            assertFalse(detail.rawInstructions.isNullOrBlank())
            assertTrue(detail.category.isNotBlank())
            val filtered = search.search(RecipeQuery(name = detail.title, category = detail.category), setOf("Italian", "British"))
            assertTrue(filtered.matches.any { it.id == detail.id })
            // Three candidates, at most two further lookups; each call contains one candidate so requests stay serial.
            val sample = italian.sortedBy { it.id }.take(3)
            val cache = mutableMapOf<String, com.group26.aicooking.domain.model.Recipe?>(detail.id to detail)
            val evaluator = EvaluateRecipePreferences(source)
            val prefs = UserPreferences(time = "Under 10 min", diets = setOf("High protein"))
            for (candidate in sample) {
                val result = evaluator.evaluate(listOf(candidate), prefs, cache)
                cache.putAll(result.details)
                assertEquals(listOf(candidate), result.unverified)
                assertEquals(setOf(PreferenceIssueKind.UNKNOWN_TIME, PreferenceIssueKind.MISSING_NUTRITION),
                    result.unverifiedReasons.getValue(candidate.id).map { it.kind }.toSet())
                println("CUISINE_LIVE assessedId=${candidate.id} reasons=${result.unverifiedReasons.getValue(candidate.id)}")
            }
            val beforeReuse = requests.get()
            val dietary = evaluator.evaluate(sample, prefs.copy(diets = setOf("Vegetarian", "High protein")), cache)
            assertTrue(dietary.matches.isEmpty())
            assertEquals(sample.size, dietary.unverified.size + dietary.excludedCount)
            assertEquals(beforeReuse, requests.get())
            println("CUISINE_LIVE dietaryUnverified=${dietary.unverified.size} dietaryExcluded=${dietary.excludedCount} cachedDetails=${cache.keys.sorted()}")
            println("CUISINE_LIVE success single=${italian.size} union=${combined.size} combinedFilter=${filtered.matches.size} detailId=${detail.id} detailCategory=${detail.category}")
        } finally {
            println("CUISINE_LIVE attemptedJsonRequests=${requests.get()} limit=12")
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }
}
