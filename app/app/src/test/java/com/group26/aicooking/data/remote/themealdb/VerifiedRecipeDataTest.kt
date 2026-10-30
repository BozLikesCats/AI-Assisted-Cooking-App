package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.data.local.RecipeSnapshotCodec
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.usecase.EvaluateRecipePreferences
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class VerifiedRecipeDataTest {
    private val fixture = checkNotNull(javaClass.getResource("/themealdb/verified-recipes.json")).readText()
    private val json = Json { ignoreUnknownKeys = true }
    private val original = json.decodeFromString<MealDetailResponseDto>(fixture)
        .meals!!.map { it.toRecipe().let { r -> r.copy(id = "themealdb-${r.id}") } }

    @Test fun twentySourceRecordsMeetCoverageTargetsAndKeepOriginalFacts() {
        assertEquals(20, VerifiedRecipeData.entries.size)
        assertEquals(20, original.map { it.id }.distinct().size)
        assertEquals(original.map { it.id }.toSet(), VerifiedRecipeData.entries.keys)
        val enriched = original.map(VerifiedRecipeData::enrich)
        enriched.forEach { recipe ->
            assertEquals(SupplementStatus.VERIFIED, recipe.support.status)
            assertEquals(VerifiedRecipeData.VERSION, recipe.support.version)
            assertEquals(original.first { it.id == recipe.id }.rawInstructions, recipe.rawInstructions)
            assertEquals(original.first { it.id == recipe.id }.ingredients, recipe.ingredients)
            (listOfNotNull(recipe.support.timeSource, recipe.support.nutrition?.source) + recipe.support.flavors.values)
                .forEach { assertTrue(it.usable); assertTrue(it.note.isNotBlank()) }
            assertTrue(recipe.minutes != null || recipe.support.nutrition != null || recipe.support.flavors.isNotEmpty())
        }
        val coverage = RecipeDataCoverage.from(enriched)
        assertEquals(RecipeDataCoverage(17, 8, 5), coverage)
        assertTrue(coverage.time >= 12); assertTrue(coverage.nutrition >= 8)
        val banana = enriched.first { it.id == "themealdb-52855" }
        assertEquals(10, banana.minutes); assertEquals(243.0, banana.support.nutrition!!.kcalPerServing!!, 0.0)
        val salmon = enriched.first { it.id == "themealdb-52959" }
        assertEquals(45, salmon.minutes); assertEquals(37.0, salmon.support.nutrition!!.proteinGramsPerServing!!, 0.0)
        assertEquals(setOf("Sour"), enriched.first { it.id == "themealdb-52954" }.support.flavors.keys)
        val pilchard = enriched.first { it.id == "themealdb-52837" }
        assertEquals(setOf("Spicy"), pilchard.support.flavors.keys)
        // Similar methods do not establish corresponding nutritional quantities or portions.
        for (id in listOf("52846", "52848", "52864", "52867", "52884", "52885", "52893", "52960")) {
            assertNull(enriched.first { it.id == "themealdb-$id" }.support.nutrition)
        }
    }

    @Test fun sourceChangesInvalidateFactsButPresentationChangesDoNot() {
        val base = original.first()
        listOf(base.copy(rawInstructions = base.rawInstructions + " Changed."), base.copy(title = "New title"),
            base.copy(tags = emptyList()), base.copy(sourceUrl = "https://example.org/other"),
            base.copy(ingredients = base.ingredients.mapIndexed { index, ingredient -> if (index == 0) ingredient.copy(amount = "2") else ingredient }))
            .forEach { changed ->
                val result = VerifiedRecipeData.enrich(changed)
                assertEquals(SupplementStatus.STALE, result.support.status)
                assertNull(result.minutes); assertNull(result.support.nutrition); assertTrue(result.support.flavors.isEmpty())
            }
        assertEquals(SupplementStatus.VERIFIED, VerifiedRecipeData.enrich(base.copy(imageUrl = "https://example.org/new.jpg")).support.status)
        val unknown = base.copy(id = "themealdb-unknown", minutes = null)
        assertEquals(unknown, VerifiedRecipeData.enrich(unknown))
    }

    @Test fun realAdapterEnrichesSearchAndLookupButKeepsFilterPreviewsEmpty() = runTest {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val payload = if (chain.request().url.encodedPath.endsWith("filter.php"))
                """{"meals":[{"idMeal":"52855","strMeal":"Banana Pancakes"}]}""" else fixture
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val source = TheMealDbRecipeDataSource(TheMealDbServiceFactory.create(client = client))
        val listed = source.getRecipes("Banana").first { it.id == "themealdb-52855" }
        assertEquals(listed, source.getRecipe(listed.id))
        val preview = source.findByArea("Italian").single()
        assertNull(preview.minutes); assertEquals(RecipeSupport(), preview.support)
        val candidates = listOf(RecipePreview(listed.id, listed.title), RecipePreview("themealdb-52959", "Salmon"))
        val checked = EvaluateRecipePreferences(source).evaluate(candidates,
            UserPreferences(diets = setOf("High protein", "Low calorie")))
        assertEquals(listOf("themealdb-52959"), checked.matches.map { it.id })
        assertEquals(1, checked.excludedCount)
        assertTrue(checked.unverified.isEmpty())
    }

    @Test fun savedSnapshotsRetainFactsAndOldSnapshotsStillDecode() {
        original.map(VerifiedRecipeData::enrich).forEach { recipe ->
            assertEquals(recipe, RecipeSnapshotCodec.decode(RecipeSnapshotCodec.encode(recipe)))
        }
        val old = RecipeSnapshotCodec.decode("""{"id":"legacy","title":"Old recipe","minutes":12}""")
        assertEquals(12, old.minutes); assertEquals(RecipeSupport(), old.support)
        assertEquals(old, RecipeSnapshotCodec.decode(RecipeSnapshotCodec.encode(old)))
    }
}
