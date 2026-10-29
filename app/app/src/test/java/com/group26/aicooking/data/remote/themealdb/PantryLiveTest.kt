package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.usecase.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** Opt-in, bounded JSON-only verification. The default test run never contacts the service. */
class PantryLiveTest {
    @Test fun boundedPantryAndPreferenceCheck() = runBlocking {
        assumeTrue("Set PANTRY_LIVE_TESTS=true to run the bounded real-data check",
            System.getenv("PANTRY_LIVE_TESTS").equals("true", ignoreCase = true))
        val sent = AtomicInteger()
        val client = TheMealDbServiceFactory.httpClient().newBuilder().addNetworkInterceptor { chain ->
            val request = chain.request()
            check(request.method == "GET" && request.url.isHttps && request.url.host == "www.themealdb.com")
            check(request.url.pathSegments.last() in setOf("list.php", "filter.php", "lookup.php"))
            check(sent.get() < 12) { "JSON request limit reached; request not sent" }
            val number = sent.incrementAndGet()
            println("PANTRY_LIVE request=$number path=${request.url.encodedPath} query=${request.url.encodedQuery}")
            chain.proceed(request)
        }.build()
        try {
            val source = TheMealDbRecipeDataSource(TheMealDbServiceFactory.create(client = client))
            val mapping = resolveCuisines(setOf("Italian", "British"), source.listAreas())
            println("PANTRY_LIVE applied=${mapping.applied} unsupported=${mapping.unsupported}")
            assertTrue("Italian and British must be confirmed by the service", mapping.unsupported.isEmpty())
            val available = listOf("egg", "tomato")
            val pantry = SearchRecipesByIngredients(source).searchByAnyIngredients(available)
            val areaIds = SearchRecipes(source).search(RecipeQuery(), mapping.applied.toSet()).matches.map { it.id }.toSet()
            val candidates = pantry.candidates.filter { it.id in areaIds }.sortedBy { it.id }
            println("PANTRY_LIVE union=${pantry.candidates.size} intersection=${candidates.size} emptyIngredients=${pantry.emptyIngredients}")
            assertTrue("No real combined candidates to verify", candidates.isNotEmpty())
            val sample = candidates.take(3)
            val cache = mutableMapOf<String, Recipe?>()
            val checker = FindRecipesWithMissingIngredients(source)
            val prefs = UserPreferences(time = "Under 10 min", diets = setOf("High protein"))
            var unknown = 0
            // Single-candidate batches keep live detail requests serial, regardless of the production concurrency limit.
            for (candidate in sample) {
                val result = checker.evaluateBatch(listOf(candidate), available, prefs, cache)
                cache.putAll(result.details)
                assertEquals(1, result.matches.size + result.unverified.size + result.excludedCount)
                result.unverified.forEach { assertFalse(result.unverifiedReasons.getValue(it.id).isEmpty()) }
                unknown += result.unverified.size
                println("PANTRY_LIVE id=${candidate.id} unknown=${result.unverified.size} excluded=${result.excludedCount} " +
                    "missing=${result.unverifiedIngredientMatches[candidate.id]?.missingIngredients} reasons=${result.unverifiedReasons[candidate.id]}")
            }
            println("PANTRY_LIVE uncertainSampleCount=$unknown")
            val before = sent.get()
            val reused = checker.evaluateBatch(sample, available, prefs.copy(diets = setOf("Vegetarian", "High protein")), cache)
            assertEquals(before, sent.get())
            assertEquals(sample.size, reused.matches.size + reused.unverified.size + reused.excludedCount)
            println("PANTRY_LIVE success cachedIds=${cache.keys.sorted()} dietaryUnverified=${reused.unverified.size} dietaryExcluded=${reused.excludedCount}")
        } finally {
            println("PANTRY_LIVE sentJsonRequests=${sent.get()} limit=12")
            client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
        }
    }
}
