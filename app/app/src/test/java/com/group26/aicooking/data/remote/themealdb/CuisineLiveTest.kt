package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.usecase.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** One opt-in budget shared by cuisine, pantry and supplementary-data checks. */
class CuisineLiveTest {
    @Test fun boundedCuisinePantryAndSupplementCheck() = runBlocking {
        assumeTrue("Set PREFERENCE_DATA_LIVE_TESTS=true for the combined real-data check",
            listOf("PREFERENCE_DATA_LIVE_TESTS", "CUISINE_LIVE_TESTS").any {
                System.getenv(it).equals("true", ignoreCase = true)
            })
        val sent = AtomicInteger()
        val client = TheMealDbServiceFactory.httpClient().newBuilder().addNetworkInterceptor { chain ->
            val request = chain.request()
            check(request.method == "GET" && request.url.isHttps && request.url.host == "www.themealdb.com")
            check(request.url.pathSegments.last() in setOf("list.php", "filter.php", "search.php", "lookup.php"))
            check(sent.get() < 12) { "JSON request limit reached; request not sent" }
            val number = sent.incrementAndGet()
            println("PREFERENCE_LIVE request=$number path=${request.url.encodedPath} query=${request.url.encodedQuery}")
            chain.proceed(request)
        }.build()
        try {
            val source = TheMealDbRecipeDataSource(TheMealDbServiceFactory.create(client = client))
            val mapping = resolveCuisines(setOf("Italian", "British"), source.listAreas()) // 1
            println("PREFERENCE_LIVE applied=${mapping.applied} unsupported=${mapping.unsupported}")
            assertTrue("Italian and British must be confirmed by the service", mapping.unsupported.isEmpty())
            val search = SearchRecipes(source)
            val italian = search.search(RecipeQuery(), setOf("Italian")).matches // 2
            val combined = search.search(RecipeQuery(), mapping.applied.toSet()).matches // 3–4
            assertTrue(italian.isNotEmpty())
            assertTrue(combined.map { it.id }.containsAll(italian.map { it.id }))
            assertEquals(combined.size, combined.map { it.id }.distinct().size)
            val detail = requireNotNull(source.getRecipe("themealdb-52959")) // 5
            assertEquals("themealdb-52959", detail.id)
            assertTrue(combined.any { it.id == detail.id })
            assertFalse(detail.rawInstructions.isNullOrBlank())
            assertEquals(SupplementStatus.VERIFIED, detail.support.status)
            assertEquals(45, detail.minutes)
            assertEquals(398.0, detail.support.nutrition!!.kcalPerServing!!, 0.0)
            assertEquals(37.0, detail.support.nutrition.proteinGramsPerServing!!, 0.0)
            println("PREFERENCE_LIVE verifiedId=${detail.id} version=${detail.support.version} minutes=${detail.minutes} nutrition=${detail.support.nutrition}")
            // A plain keyword avoids relying on the service's handling of '&' in a full title.
            val filtered = search.search(RecipeQuery(name = "salmon", category = detail.category),
                mapping.applied.toSet()).matches // 6–9: name, category, two cuisines
            assertTrue("The verified salmon recipe must survive the name/category/cuisine intersection", filtered.any { it.id == detail.id })
            println("PREFERENCE_LIVE cuisine single=${italian.size} union=${combined.size} nameCategoryIntersection=${filtered.size}")

            val available = listOf("salmon", "tomato")
            val pantry = SearchRecipesByIngredients(source).searchByAnyIngredients(available) // 10–11
            val areaIds = combined.map { it.id }.toSet()
            val candidates = pantry.candidates.filter { it.id in areaIds }.sortedBy { it.id }
            assertTrue(candidates.any { it.id == detail.id })
            val unknown = candidates.first { it.id !in VerifiedRecipeData.entries }
            val other = source.getRecipe(unknown.id) // 12; all later evaluations reuse these two details
            assertEquals(unknown.id, requireNotNull(other).id)
            val sample = listOf(candidates.first { it.id == detail.id }, unknown)
            val cache = mapOf(detail.id to detail, unknown.id to other)
            val prefs = UserPreferences(time = "30–60 min", diets = setOf("High protein", "Low calorie"), flavors = setOf("Spicy"))
            val beforeReuse = sent.get()
            val evaluator = EvaluateRecipePreferences(source)
            val evaluated = evaluator.evaluate(sample, prefs, cache)
            assertEquals(listOf(detail.id), evaluated.matches.map { it.id })
            assertEquals(listOf(unknown.id), evaluated.unverified.map { it.id })
            assertTrue(evaluated.unverifiedReasons.getValue(unknown.id).any { it.kind == PreferenceIssueKind.MISSING_NUTRITION })
            val checker = FindRecipesWithMissingIngredients(source)
            val matched = checker.evaluateBatch(sample, available, prefs, cache)
            val salmon = matched.matches.single { it.recipe.id == detail.id }
            assertTrue(salmon.matchedIngredientCount > 0)
            assertTrue(salmon.missingIngredients.isNotEmpty())
            val repeated = checker.evaluateBatch(sample, available, prefs, matched.details)
            assertEquals(matched, repeated)
            val excluded = evaluator.evaluate(sample.take(1), prefs.copy(time = "Under 10 min"), cache)
            assertEquals(1, excluded.excludedCount)
            assertEquals(beforeReuse, sent.get())
            assertEquals(12, sent.get())
            println("PREFERENCE_LIVE pantryUnion=${pantry.candidates.size} cuisineIntersection=${candidates.size} emptyIngredients=${pantry.emptyIngredients}")
            println("PREFERENCE_LIVE matched=${salmon.matchedIngredientCount} missing=${salmon.missingIngredients} unknownId=${unknown.id} reasons=${evaluated.unverifiedReasons[unknown.id]}")
            println("PREFERENCE_LIVE success phases=2,3,4,5 cachedIds=${cache.keys} repeatDetailRequests=${sent.get() - beforeReuse}; only two details checked")
        } finally {
            println("PREFERENCE_LIVE sentJsonRequests=${sent.get()} limit=12")
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }
}
