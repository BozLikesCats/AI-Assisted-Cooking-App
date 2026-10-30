package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.usecase.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Separate opt-in from the existing twelve-request suite. Never updates source facts or fixtures. */
class RecipeCoverageLiveTest {
    @Test fun twentyFrozenRecipesRemainBoundToLiveDetailsWithinThirtyTwoRequests() = runBlocking {
        assumeTrue("Set RECIPE_COVERAGE_LIVE_TESTS=true for this separate bounded check",
            System.getenv("RECIPE_COVERAGE_LIVE_TESTS").equals("true", true))
        val runId = System.getenv("RECIPE_COVERAGE_RUN_ID") ?: "live-${System.currentTimeMillis()}"
        require(runId.matches(Regex("[A-Za-z0-9_-]+")))
        val directory = File("build/reports/preference-coverage-stage2/$runId")
        check(!directory.exists() && directory.mkdirs()) { "Use a new run ID" }
        val sent = AtomicInteger()
        var outcome = "failed"
        val client = TheMealDbServiceFactory.httpClient().newBuilder().addNetworkInterceptor { chain ->
            val request = chain.request()
            check(request.method == "GET" && request.url.isHttps && request.url.host == "www.themealdb.com")
            check(request.url.pathSegments.last() in setOf("list.php", "filter.php", "lookup.php"))
            check(sent.get() < 32) { "Request budget exhausted; next request not sent" }
            val number = sent.incrementAndGet()
            println("COVERAGE_LIVE request=$number path=${request.url.encodedPath} query=${request.url.encodedQuery}")
            chain.proceed(request).also { response ->
                File(directory, "request-$number.json").writeText(response.peekBody(2_000_000).string())
            }
        }.build()
        try {
            val source = TheMealDbRecipeDataSource(TheMealDbServiceFactory.create(client = client))
            val areas = source.listAreas()
            val selected = listOf("Italian", "Indian", "Chinese", "British")
            assertTrue(areas.containsAll(selected))
            val areaCandidates = selected.associateWith { source.findByArea(it) }
            // Indian is listed but currently returns no candidates; report it without inventing a mapping.
            println("COVERAGE_LIVE areaCounts=${areaCandidates.mapValues { it.value.size }}")
            File(directory, "area-counts.json").writeText(buildJsonObject {
                areaCandidates.forEach { (area, recipes) -> put(area, recipes.size) }
            }.toString())
            val details = linkedMapOf<String, Recipe?>()
            for ((id, expected) in VerifiedRecipeData.entries.toSortedMap()) {
                val recipe = checkNotNull(source.getRecipe(id))
                assertEquals(id, recipe.id)
                assertEquals("Source changed: $id", expected.fingerprint, VerifiedRecipeData.fingerprint(recipe))
                assertEquals(SupplementStatus.VERIFIED, recipe.support.status)
                assertEquals(VerifiedRecipeData.VERSION, recipe.support.version)
                details[id] = recipe
            }
            assertEquals(20, details.size)
            assertEquals(RecipeDataCoverage(17, 8, 5), RecipeDataCoverage.from(details.values))
            val originalIds = setOf("themealdb-52855", "themealdb-52959", "themealdb-52771", "themealdb-52949", "themealdb-52954")
            val reachable = areaCandidates.values.flatten().map { it.id }.toSet()
            assertTrue(reachable.containsAll(details.keys - originalIds))
            val pantryCandidates = SearchRecipesByIngredients(source).searchByAnyIngredients(listOf("butter", "olive oil", "salmon"))
            val before = sent.get()
            assertEquals(28, before)
            val candidates = pantryCandidates.candidates.filter { it.id in details }
            val prefs = UserPreferences(time = "10–30 min", diets = setOf("High protein"), flavors = setOf("Spicy"))
            val checked = EvaluateRecipePreferences(source).evaluate(candidates, prefs, details)
            assertEquals(setOf("themealdb-52835", "themealdb-52837"), checked.matches.map { it.id }.toSet())
            val pantry = FindRecipesWithMissingIngredients(source).evaluateBatch(candidates, listOf("butter", "olive oil"), prefs, details)
            assertEquals(listOf("themealdb-52835", "themealdb-52837"), pantry.matches.map { it.recipe.id })
            assertEquals(before, sent.get())
            outcome = "passed"
        } finally {
            File(directory, "result.json").writeText(buildJsonObject {
                put("runId", runId); put("result", outcome); put("sentJsonRequests", sent.get()); put("limit", 32)
                put("supplementVersion", VerifiedRecipeData.VERSION); put("modelCalls", 0)
            }.toString())
            println("COVERAGE_LIVE result=$outcome sentJsonRequests=${sent.get()} limit=32")
            client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
        }
    }
}
