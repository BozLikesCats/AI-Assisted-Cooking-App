package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.ai.FixedAiGatewayClient
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.usecase.*
import com.group26.aicooking.ui.recipe.*
import com.group26.aicooking.ui.whatcanicook.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogRecipeDataSourceTest {
    @Before fun setup() { Dispatchers.setMain(Dispatchers.Unconfined) }
    @After fun cleanup() { Dispatchers.resetMain() }
    private val source = CatalogRecipeDataSource()

    @Test fun bilingualSnapshotCoversAllCatalogueStepsAndSearchesTheSameRecipeIds() = runBlocking {
        val recipes = source.getRecipes()
        val raw = checkNotNull(javaClass.getResourceAsStream("/themealdb/catalog.json"))
            .bufferedReader().use { it.readText() }
        assertEquals(catalogFingerprint(raw), CatalogTranslations.sourceFingerprint())
        assertEquals(recipes.map { it.id.removePrefix("themealdb-") }.toSet(), CatalogTranslations.recipeIds())
        recipes.forEach { recipe ->
            val instructions = recipeInstructionParagraphs(recipe.rawInstructions.orEmpty())
            assertTrue("Incomplete translations for ${recipe.id}", instructions.all {
                CatalogTranslations.coversInstruction(recipe.id, it.text)
            })
        }
        val ids = source.findByName("Garides Saganaki").map { it.id }
        assertEquals(listOf("themealdb-52764"), ids)
        assertEquals(ids, source.findByName("希腊番茄奶酪烩虾").map { it.id })
        assertEquals("tomato", CatalogTranslations.canonicalIngredient("番茄", listOf("tomato")))
        assertEquals("Italian", CatalogTranslations.canonicalName("意大利菜", PreferenceOptions.cuisines))
    }

    @Test fun preparedSupportMatchesCurrentCatalogAndRules() = runBlocking {
        val raw = checkNotNull(javaClass.getResourceAsStream("/themealdb/catalog.json"))
            .bufferedReader().use { it.readText() }
        val computed = CatalogRecipeDataSource(usePreparedSupport = false).getRecipes()
        val expected = PreparedCatalogSupport(catalogFingerprint(raw), VerifiedRecipeData.VERSION,
            computed.associate { it.id to PreparedRecipeSupport(it.minutes, it.support) })
        val output = File("build/reports/catalog-enrichment-20261030").apply { mkdirs() }
            .resolve("catalog-support.json")
        output.writeText("""{"sourceSha256":"${expected.sourceSha256}","supplementVersion":"${expected.supplementVersion}","recipes":{""" +
            "\n" + expected.recipes.entries.joinToString(",\n") { (id, support) ->
                "${Json.encodeToString(id)}:${Json.encodeToString(support)}"
            } + "\n}}\n")
        val bundled = javaClass.getResourceAsStream("/themealdb/catalog-support.json")
            ?.bufferedReader()?.use { Json.decodeFromString<PreparedCatalogSupport>(it.readText()) }
        assertTrue("Refresh the bundled catalogue support from ${output.path}", expected == bundled)
        assertEquals(computed, source.getRecipes())
    }

    @Test fun completeSnapshotHasValidAttributesAndExportsEveryDietDecision() = runBlocking {
        source.preloadCatalog()
        val recipes = source.getRecipes()
        assertEquals(793, recipes.size)
        assertEquals(793, recipes.map { it.id }.distinct().size)
        assertEquals(64, PreferenceOptions.cuisines.size)
        assertEquals(PreferenceOptions.cuisines.toSet(), source.listAreas().toSet())
        recipes.forEach { recipe ->
            assertTrue(recipe.id, recipe.cuisine in PreferenceOptions.cuisines)
            assertTrue(recipe.id, (recipe.minutes ?: 0) > 0 || recipe.support.estimatedTime in PreferenceOptions.times.drop(1))
            assertNotNull(recipe.support.estimatedDifficulty)
            assertTrue(recipe.difficulty().label in PreferenceOptions.difficulties)
            assertTrue(recipe.support.flavorAssessmentComplete)
            assertTrue(PreferenceOptions.flavors.containsAll(recipe.support.flavors.keys))
            assertTrue(PreferenceOptions.diets.containsAll(recipe.support.dietaryTags))
            if (recipe.support.estimatedTime != null) assertTrue(recipe.support.timeSource!!.estimated)
            assertEquals(recipe, source.cachedRecipe(recipe.id))
        }
        assertEquals(10, source.getRecipe("themealdb-52855")!!.minutes)
        assertEquals(45, source.getRecipe("themealdb-52959")!!.minutes)
        assertEquals("Indian", source.getRecipe("themealdb-53580")!!.cuisine)
        assertTrue(source.findByArea("Mediterranean").any { it.id == "themealdb-52777" })
        val report = buildJsonObject {
            put("recipes", recipes.size)
            put("verifiedTime", recipes.count { it.minutes != null })
            put("estimatedTime", recipes.count { it.support.estimatedTime != null })
            put("nutrition", recipes.count { it.support.nutrition != null })
            put("noListedTaste", JsonArray(recipes.filter { it.support.flavors.isEmpty() }.map { JsonPrimitive(it.id) }))
            put("records", JsonArray(recipes.map { recipe -> buildJsonObject {
                put("id", recipe.id); put("title", recipe.title); put("cuisine", recipe.cuisine)
                put("sourceCategory", recipe.category)
                put("time", recipe.support.estimatedTime ?: timeBucket(recipe.minutes!!))
                put("timeEstimated", recipe.support.estimatedTime != null)
                put("difficulty", recipe.difficulty().label)
                put("difficultyEstimated", true)
                put("timeReason", recipe.support.timeSource?.note.orEmpty())
                put("flavors", buildJsonObject { recipe.support.flavors.forEach { (flavor, fact) ->
                    put(flavor, if (fact.estimated) "estimated" else "verified")
                } })
                put("types", JsonArray(recipe.support.dietaryTags.sorted().map(::JsonPrimitive)))
                put("dietDecisions", buildJsonObject { PreferenceOptions.diets.forEach { diet ->
                    val (status, issues) = checkRecipePreferences(recipe, UserPreferences(diets = setOf(diet)))
                    put(diet, buildJsonObject {
                        put("status", status.name)
                        put("issues", JsonArray(issues.map { JsonPrimitive(it.kind.name + ": " + it.ingredients.joinToString()) }))
                    })
                } })
                put("source", "https://www.themealdb.com/meal/${recipe.id.removePrefix("themealdb-")}")
            } }))
        }
        val output = File("build/reports/catalog-enrichment-20261030/attributes.json")
        checkNotNull(output.parentFile).mkdirs()
        output.writeText(Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), report))
    }

    @Test fun allTimeBucketsPartitionTheWholeCatalogAndFlavorsReallyFilter() = runBlocking {
        val recipes = source.getRecipes()
        val all = mutableSetOf<String>()
        for (time in PreferenceOptions.times.drop(1)) {
            val vm = RecipeViewModel(source, UserPreferences(time = time))
            val state = withTimeout(20000) { vm.state.first { it.evaluatedCount == recipes.size } }
            assertEquals(0, state.pendingCount); assertTrue(state.unverified.isEmpty())
            state.recipes.forEach { assertTrue("Repeated time bucket: ${it.id}", all.add(it.id)) }
        }
        assertEquals(recipes.map { it.id }.toSet(), all)
        val preferences = UserPreferences(time = "30–60 min", flavors = setOf("Spicy"))
        val vm = RecipeViewModel(source, preferences)
        val state = withTimeout(20000) { vm.state.first { it.evaluatedCount == recipes.size } }
        assertTrue(state.recipes.isNotEmpty()); assertTrue(state.unverified.isEmpty())
        assertTrue(state.recipes.all { it.support.matchedFlavors(setOf("Spicy")).isNotEmpty() })
        val before = state.recipes.map { it.id }
        vm.onBrowseVisible(preferences)
        vm.onPreferencesSaved(preferences.copy(time = "Under 10 min"))
        val after = withTimeout(20000) { vm.state.first { it.savedPreferences.time == "Under 10 min" && it.evaluatedCount == recipes.size } }
        assertTrue(before.intersect(after.recipes.map { it.id }.toSet()).isEmpty())
    }

    @Test fun ingredientSearchChecksBeyondSixtyAndKeepsAssessedDetails() = runBlocking {
        val vm = IngredientsViewModel(FixedAiGatewayClient(), source)
        vm.onEvent(IngredientsEvent.AddSuggestion("salt"))
        vm.onEvent(IngredientsEvent.Find)
        val state = withTimeout(20000) { vm.state.first { it.results != null && !it.loading && it.pendingCount == 0 } }
        assertTrue(state.evaluatedCount > 60)
        assertEquals(state.totalCandidateCount, state.evaluatedCount)
        val id = state.results!!.last().recipe.id
        assertEquals(source.cachedRecipe(id), vm.assessedDetail(id)!!.recipe)
    }

    @Test fun estimatesIncludeRequiredWaitsButNotStorageAndNeutralFoodsStayNeutral() {
        fun range(text: String) = CatalogRecipeEnrichment.estimateTime(Recipe("test", "Test", rawInstructions = text)).first
        assertEquals("Over 1 hour", range("Soak overnight. Cook for 5 minutes."))
        assertEquals("Over 1 hour", range("Simmer for 1½ hours."))
        assertEquals("Over 1 hour", range("Simmer for 1 1/2 hours."))
        assertEquals("30–60 min", range("Chill for half an hour."))
        assertEquals("10–30 min", range("Cook for 10 minutes. Leftovers will keep for 3 days."))
        assertTrue(CatalogRecipeEnrichment.estimateFlavors(Recipe("oil", "Infused oil",
            ingredients = listOf(Ingredient("Vegetable oil"), Ingredient("Achiote seeds")))).isEmpty())
        val recipe = CatalogRecipeEnrichment.enrich(Recipe("test", "Spicy", rawInstructions = "Cook for 5 minutes.",
            ingredients = listOf(Ingredient("Chilli"))), "2026-10-30")
        assertEquals(RecipeDetailStatus.EXCLUDED, checkRecipePreferences(recipe, UserPreferences(flavors = setOf("Sweet"))).first)
        assertEquals(RecipeDetailStatus.MATCH, checkRecipePreferences(recipe, UserPreferences(flavors = setOf("Sweet", "Spicy"))).first)
        assertEquals(RecipeDetailStatus.UNVERIFIED, checkRecipePreferences(recipe, UserPreferences(diets = setOf("High protein"))).first)
    }

    @Test fun difficultyLevelsPartitionAllRecipesAndChangingOnlyDifficultyRefreshesBothSearches() = runBlocking {
        val recipes = source.getRecipes()
        val browse = RecipeViewModel(source)
        val all = mutableSetOf<String>()
        for (difficulty in PreferenceOptions.difficulties) {
            val preferences = UserPreferences(difficulties = setOf(difficulty))
            browse.onBrowseVisible(preferences)
            val state = withTimeout(20_000) { browse.state.first {
                it.savedPreferences == preferences && it.evaluatedCount == recipes.size && !it.batchLoading
            } }
            assertTrue(state.recipes.isNotEmpty())
            assertTrue(state.unverified.isEmpty())
            assertTrue(state.recipes.all { it.difficulty().label == difficulty })
            state.recipes.forEach { assertTrue(all.add(it.id)) }
        }
        assertEquals(recipes.map { it.id }.toSet(), all)
        val ingredients = IngredientsViewModel(FixedAiGatewayClient(), source)
        ingredients.onEvent(IngredientsEvent.AddSuggestion("salt"))
        for (difficulty in listOf("Easy", "Hard")) {
            ingredients.onPreferencesSaved(UserPreferences(difficulties = setOf(difficulty)))
            assertNull(ingredients.state.value.results)
            ingredients.onEvent(IngredientsEvent.Find)
            val state = withTimeout(20_000) { ingredients.state.first {
                it.results != null && !it.loading && it.pendingCount == 0
            } }
            assertTrue(state.results!!.isNotEmpty())
            assertTrue(state.results!!.all { it.recipe.support.estimatedDifficulty?.label == difficulty })
            assertTrue(state.unverified.isEmpty())
        }
    }

    private fun timeBucket(minutes: Int) = when {
        minutes < 10 -> "Under 10 min"
        minutes < 30 -> "10–30 min"
        minutes <= 60 -> "30–60 min"
        else -> "Over 1 hour"
    }
}
