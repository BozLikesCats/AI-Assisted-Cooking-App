package com.group26.aicooking

import com.group26.aicooking.ai.*
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.whatcanicook.*
import com.group26.aicooking.ui.recipe.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class IngredientsRecommendationStateTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }
    private class Source(size: Int = 65, override val catalogDescription: String? = null) : RecipeDataSource {
        var catalog = (1..size).map { Recipe("pantry-$it", "Candidate ${it.toString().padStart(3, '0')}",
            category = "Vegetarian", cuisine = if (it % 2 == 0) "British" else "Italian", minutes = 20,
            ingredients = listOf(Ingredient("Tomato"), Ingredient("Salt")), rawInstructions = "Prepare $it.\nServe the meal.") }
        var failure: String? = null
        var slow: String? = null
        var areas = listOf("Italian", "British")
        val calls = mutableListOf<String>()
        private suspend fun request(key: String) {
            calls += key
            if (key == slow) withContext(NonCancellable) { delay(1_000) } else delay(1)
            if (key == failure) throw IOException("Scripted $key failure")
        }
        private fun preview(recipe: Recipe) = RecipePreview(recipe.id, recipe.title, category = recipe.category, cuisine = recipe.cuisine)
        override suspend fun getRecipes(query: String, category: String): List<Recipe> { request("browse"); return emptyList() }
        override suspend fun listAreas(): List<String> { request("areas"); return areas }
        override suspend fun findByIngredient(ingredient: String): List<RecipePreview> {
            val result = when (ingredient) { "tomato" -> catalog; "salt" -> catalog.takeLast(2); else -> emptyList() }.map(::preview)
            request("ingredient:$ingredient"); return result
        }
        override suspend fun findByArea(area: String): List<RecipePreview> {
            val result = catalog.filter { it.cuisine == area }.map(::preview)
            request("area:$area"); return result
        }
        override suspend fun getRecipe(id: String): Recipe? {
            val result = catalog.find { it.id == id }
            request(id); return result
        }
    }
    private fun viewModel(source: Source, prefs: UserPreferences = UserPreferences()) =
        IngredientsViewModel(FixedAiGatewayClient(), source).also {
            it.onPreferencesSaved(prefs)
            it.onEvent(IngredientsEvent.AddSuggestion("tomato"))
        }

    private fun discoveryModel(source: Source, prefs: UserPreferences,
        includeLimit: Boolean = true, slow: Boolean = false): IngredientsViewModel {
        val ai = object : AiGatewayClient by FixedAiGatewayClient() {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_PROMPT_VERSION
            override suspend fun extractIngredients(request: AiRequest): AiReply {
                assertEquals(RECIPE_DISCOVERY_PROMPT_VERSION, request.promptVersion)
                assertEquals(setOf("description"), request.input.keys)
                if (slow) withContext(NonCancellable) { delay(1_000) }
                val limit = if (includeLimit) """{"minutes":20,"inclusive":true,"quote":"within twenty minutes"}""" else "null"
                val result = AiResponseParser.json.parseToJsonElement("""
                    {"ingredients":[{"name":"tomato","quote":"I have tomato"}],"timeLimit":$limit,
                     "cuisine":{"name":"Italian","quote":"Italian"},"unapplied":[]}
                """).jsonObject
                return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context, "fixture", "stop", result)
            }
        }
        return IngredientsViewModel(ai, source, prefs)
    }

    private fun IngredientsViewModel.submitDescription() {
        onEvent(IngredientsEvent.Description("I have tomato. Italian, within twenty minutes."))
        onEvent(IngredientsEvent.Extract)
    }

    private fun IngredientsViewModel.confirmDraft() {
        val draft = checkNotNull(state.value.candidates)
        onEvent(IngredientsEvent.ConfirmCandidates(draft.id, draft.revision))
    }

    @Test fun cookieOffersDirectSearchAndAutomaticallySearchesWhenTheSixthConditionArrives() = runTest(dispatcher) {
        val fact = RecipeFactSource("https://example.com/recipe", "2026-11-26")
        val source = Source(3).apply {
            catalog = catalog.mapIndexed { index, recipe ->
                recipe.copy(minutes = listOf(9, 15, 25)[index], cuisine = "Italian",
                    support = RecipeSupport(estimatedDifficulty = RecipeDifficulty.EASY, flavors = mapOf("Spicy" to fact),
                        flavorAssessmentComplete = true))
            }
        }
        val ai = object : AiGatewayClient by FixedAiGatewayClient() {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION
            override val cookieRecipeSearch = true
            override suspend fun interpretIngredients(request: AiRequest): AiReply {
                assertEquals(COOKIE_SEARCH_PROMPT_VERSION, request.promptVersion)
                val patch = if (request.context.inputRevision == 1L) CookieSearchCriteria(time = CookieTime(10, 20))
                    else CookieSearchCriteria(ingredients = listOf(VoiceIngredient("tomato", "tomato")),
                        cuisines = setOf("Italian"), difficulties = setOf("Easy"), flavors = setOf("Spicy"), diets = emptySet())
                return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context, "fixture", "stop",
                    AiResponseParser.json.encodeToJsonElement(patch).jsonObject)
            }
        }
        val searchSource = object : RecipeDataSource by source {
            override suspend fun getRecipes(query: String, category: String): List<Recipe> {
                source.calls += "browse"
                return source.catalog
            }
        }
        val vm = IngredientsViewModel(ai, searchSource, UserPreferences(diets = setOf("High protein")))
        vm.onEvent(IngredientsEvent.VoiceTranscript("Between ten and twenty minutes"))
        advanceUntilIdle()
        assertEquals(5, vm.state.value.cookieCriteria.missingAttributes().size)
        assertTrue(source.calls.isEmpty())
        vm.onEvent(IngredientsEvent.SearchInCookie)
        advanceUntilIdle()
        assertTrue(vm.state.value.cookieSearchRequested)
        assertTrue(vm.state.value.results!!.isEmpty()) // The unspecified diet inherits the saved preference.

        vm.onEvent(IngredientsEvent.VoiceTranscript("Tomato, Italian, easy and spicy, any diet"))
        advanceUntilIdle()
        assertTrue(vm.state.value.cookieCriteria.missingAttributes().isEmpty())
        assertEquals(IngredientSearchOrigin.COOKIE, vm.state.value.searchOrigin)
        assertEquals(listOf("pantry-2"), vm.state.value.results!!.map { it.recipe.id })
        assertTrue(vm.state.value.ingredients.isEmpty())
        assertEquals(setOf("High protein"), vm.state.value.savedPreferences.diets)
        assertTrue("browse" in source.calls && "ingredient:tomato" in source.calls)
    }

    @Test fun exclusionsKeepUnknownsSeparateAndFeedbackOverridesThePriorityTier() = runTest(dispatcher) {
        val source = Source(4).apply {
            catalog = catalog.mapIndexed { index, recipe ->
                recipe.copy(ingredients = when (index) {
                    0 -> listOf(Ingredient("Tomato"))
                    1 -> listOf(Ingredient("Salt"))
                    2 -> listOf(Ingredient("Tomato"), Ingredient("Cilantro"))
                    else -> emptyList()
                })
            }
        }
        val vm = viewModel(source)
        vm.onEvent(IngredientsEvent.AddSuggestion("salt"))
        vm.onEvent(IngredientsEvent.EditSearchConditions)
        val id = vm.state.value.candidates!!.id
        vm.onEvent(IngredientsEvent.TogglePriority(id, "tomato"))
        vm.onEvent(IngredientsEvent.ExclusionInput(id, "coriander"))
        vm.onEvent(IngredientsEvent.AddExclusion(id))
        val favorite = RecommendationSignals(favoriteIds = setOf("pantry-2", "pantry-3"))
        vm.onRecommendationSignals(favorite)
        vm.confirmDraft()
        advanceUntilIdle()
        assertEquals(listOf("pantry-1", "pantry-2"), vm.state.value.results!!.map { it.recipe.id })
        assertEquals(listOf("pantry-4"), vm.state.value.unverified.map { it.id })
        assertEquals(1, vm.state.value.excludedCount)
        val calls = source.calls.toList()
        vm.onRecommendationSignals(favorite.copy(lessRecommendedIds = setOf("pantry-1")))
        assertEquals(listOf("pantry-2", "pantry-1"), vm.state.value.results!!.map { it.recipe.id })
        vm.onEvent(IngredientsEvent.Shuffle)
        assertEquals(listOf("pantry-1", "pantry-2"), vm.state.value.results!!.map { it.recipe.id })
        vm.onRecommendationSignals(favorite)
        assertEquals("pantry-1", vm.state.value.results!!.first().recipe.id)
        assertEquals(calls, source.calls)
    }

    @Test fun loadingTemplateKeepsTodaysPantryAndSuggestionOnlyChangesTheSelectedCondition() = runTest(dispatcher) {
        val source = Source(4).apply { catalog = catalog.map { it.copy(minutes = 25) } }
        val vm = viewModel(source)
        vm.onEvent(IngredientsEvent.AddSuggestion("salt"))
        val template = SavedIngredientSearch("weekday", "Weekday dinner", 20, true, "Italian",
            setOf("Spicy"), setOf("cilantro"))
        vm.onEvent(IngredientsEvent.LoadTemplate(template))
        val draft = vm.state.value.candidates!!
        vm.onEvent(IngredientsEvent.TogglePriority(draft.id, "tomato"))
        assertEquals(listOf("tomato", "salt"), vm.state.value.ingredients)
        assertTrue(source.calls.isEmpty())
        vm.confirmDraft()
        advanceUntilIdle()
        assertEquals(0, vm.state.value.results!!.size)
        assertEquals(30, vm.state.value.suggestedMinutes)
        assertTrue(vm.state.value.canSuggestClearingCuisine)
        val before = vm.state.value.searchConditions
        vm.onEvent(IngredientsEvent.ApplyTimeSuggestion(30))
        advanceUntilIdle()
        assertEquals(before.copy(minutes = 30), vm.state.value.searchConditions)
        assertEquals(2, vm.state.value.results!!.size)
        vm.onEvent(IngredientsEvent.ApplyCuisineSuggestion)
        advanceUntilIdle()
        assertEquals(before.copy(minutes = 30, cuisine = null), vm.state.value.searchConditions)
        assertEquals(4, vm.state.value.results!!.size)
        assertNull(vm.state.value.suggestedMinutes)
        assertEquals(20, template.minutes)
    }

    @Test fun aiIngredientResultsRequireEvidenceForEverySavedPreference() = runTest(dispatcher) {
        val fact = RecipeFactSource("https://example.com/recipe", "2026-11-26")
        val source = Source(6).apply {
            catalog = catalog.mapIndexed { index, recipe -> recipe.copy(cuisine = "Italian", minutes = 20,
                ingredients = listOf(Ingredient("Tomato")), support = RecipeSupport(
                    flavors = mapOf("Spicy" to fact), flavorAssessmentComplete = true)).let {
                    when (index) {
                        1 -> it.copy(support = RecipeSupport(flavors = mapOf("Sweet" to fact), flavorAssessmentComplete = true))
                        2 -> it.copy(support = RecipeSupport())
                        3 -> it.copy(minutes = 40)
                        4 -> it.copy(cuisine = "British")
                        5 -> it.copy(ingredients = listOf(Ingredient("Tomato"), Ingredient("Pork")))
                        else -> it
                    }
                }
            }
        }
        val saved = UserPreferences(cuisines = setOf("Italian"), time = "10–30 min", flavors = setOf("Spicy"),
            diets = setOf("Vegetarian"), difficulties = setOf("Beginner"))
        val vm = discoveryModel(source, saved)
        vm.startIngredientSession()
        vm.onEvent(IngredientsEvent.AddSuggestion("tomato"))
        vm.onEvent(IngredientsEvent.Find)
        advanceUntilIdle()
        assertEquals(listOf("pantry-1"), vm.state.value.results!!.map { it.recipe.id })
        assertTrue(vm.state.value.unverified.isEmpty())
        assertNull(vm.assessedDetail("pantry-3"))
        assertEquals(saved, vm.state.value.savedPreferences)
    }

    @Test fun aiIngredientResultsNeverRelaxPreferencesOrOfferUnverifiedFallbacks() = runTest(dispatcher) {
        val source = Source(65).apply { catalog = catalog.map { it.copy(cuisine = "Italian") } }
        val saved = UserPreferences(flavors = setOf("Spicy"))
        val vm = discoveryModel(source, saved)
        vm.onEvent(IngredientsEvent.AddSuggestion("tomato"))
        // Old temporary conditions must not replace the saved flavor preference.
        vm.onEvent(IngredientsEvent.EditSearchConditions)
        vm.onEvent(IngredientsEvent.ToggleFlavor(vm.state.value.candidates!!.id, "Sweet"))
        vm.confirmDraft()
        advanceUntilIdle()
        assertEquals(saved, vm.state.value.filterPreferences)
        assertTrue(vm.state.value.results!!.isEmpty())
        assertTrue(vm.state.value.unverified.isEmpty())
        assertEquals(0, vm.state.value.pendingCount)
        assertEquals(65, vm.state.value.evaluatedCount)
        assertEquals(65, vm.state.value.excludedCount)
        assertNull(vm.state.value.batchError)
        assertNull(vm.state.value.errorMessage)
    }

    @Test fun editedInputOrLeavingDiscardsDelayedDiscoveryWithoutBreakingManualSearch() = runTest(dispatcher) {
        val vm = discoveryModel(Source(1), UserPreferences(), includeLimit = false, slow = true)
        val release = vm.enterPage()
        vm.submitDescription()
        runCurrent()
        vm.onEvent(IngredientsEvent.Description("Edited description"))
        advanceUntilIdle()
        assertNull(vm.state.value.candidates)
        assertEquals("Edited description", vm.state.value.description)
        vm.submitDescription()
        runCurrent()
        vm.dismissDiscovery()
        advanceUntilIdle()
        assertNull(vm.state.value.candidates)
        assertEquals("I have tomato. Italian, within twenty minutes.", vm.state.value.description)
        vm.submitDescription()
        runCurrent()
        release()
        vm.leaveDiscovery()
        advanceUntilIdle()
        assertNull(vm.state.value.candidates)
        vm.onEvent(IngredientsEvent.AddSuggestion("tomato"))
        vm.onEvent(IngredientsEvent.Find)
        advanceUntilIdle()
        assertEquals("pantry-1", vm.state.value.results!!.single().recipe.id)
    }

    @Test fun discoveryChecksTheWholeCatalogueAndManualSearchCanReuseThoseResults() = runTest(dispatcher) {
        val source = Source(catalogDescription = "Test catalogue").apply {
            catalog = catalog.map { it.copy(cuisine = "Italian") }
        }
        val vm = discoveryModel(source, UserPreferences())
        vm.submitDescription()
        advanceUntilIdle()
        vm.confirmDraft()
        advanceUntilIdle()
        val discovery = vm.state.value
        assertEquals(IngredientSearchOrigin.DISCOVERY, discovery.searchOrigin)
        assertEquals(65, discovery.results?.size)
        assertEquals(0, discovery.pendingCount)
        val calls = source.calls.toList()
        vm.onEvent(IngredientsEvent.Find)
        advanceUntilIdle()
        assertEquals(IngredientSearchOrigin.MANUAL, vm.state.value.searchOrigin)
        assertEquals(discovery.results, vm.state.value.results)
        assertEquals(calls, source.calls)
    }

    @Test fun temporaryTastesOverrideSavedFlavorFilteringAndClearRestoresIt() = runTest(dispatcher) {
        val source = Source(3)
        val fact = RecipeFactSource("https://example.com/recipe", "2026-11-26")
        source.catalog = source.catalog.mapIndexed { index, recipe -> recipe.copy(support =
            if (index == 2) RecipeSupport() else RecipeSupport(flavors = mapOf(
                (if (index == 0) "Sweet" else "Spicy") to fact), flavorAssessmentComplete = true)) }
        val saved = UserPreferences(flavors = setOf("Sweet"))
        val vm = viewModel(source, saved)
        vm.onEvent(IngredientsEvent.Find)
        advanceUntilIdle()
        assertEquals(listOf("pantry-1"), vm.state.value.results!!.map { it.recipe.id })
        vm.onEvent(IngredientsEvent.EditSearchConditions)
        val draft = vm.state.value.candidates!!
        vm.onEvent(IngredientsEvent.ToggleFlavor(draft.id, "Spicy"))
        vm.confirmDraft()
        advanceUntilIdle()
        assertEquals(listOf("pantry-2", "pantry-1", "pantry-3"), vm.state.value.results!!.map { it.recipe.id })
        assertEquals(saved, vm.state.value.savedPreferences)
        assertEquals(setOf("Spicy"), vm.state.value.searchConditions.flavors)
        vm.onEvent(IngredientsEvent.ClearTemporaryFlavors)
        advanceUntilIdle()
        assertEquals(listOf("pantry-1"), vm.state.value.results!!.map { it.recipe.id })
        assertEquals(saved, vm.state.value.savedPreferences)
        assertTrue(vm.state.value.searchConditions.flavors.isEmpty())
    }

    @Test fun sameTemporaryAndSavedTasteStillChangesHardFilteringToSoftRanking() = runTest(dispatcher) {
        val source = Source(2)
        val fact = RecipeFactSource("https://example.com/recipe", "2026-11-26")
        source.catalog = source.catalog.mapIndexed { index, recipe -> recipe.copy(support = RecipeSupport(
            flavors = if (index == 0) mapOf("Spicy" to fact) else emptyMap(), flavorAssessmentComplete = true)) }
        val vm = viewModel(source, UserPreferences(flavors = setOf("Spicy")))
        vm.onEvent(IngredientsEvent.Find)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.results!!.size)
        vm.onEvent(IngredientsEvent.EditSearchConditions)
        vm.onEvent(IngredientsEvent.ToggleFlavor(vm.state.value.candidates!!.id, "Spicy"))
        vm.confirmDraft()
        advanceUntilIdle()
        assertEquals(2, vm.state.value.results!!.size)
    }

    @Test fun accountSignalsRankResultsAndExplicitShufflePreservesTheFilteredCandidates() = runTest(dispatcher) {
        val source = Source(5).apply { catalog = catalog.map { recipe -> when (recipe.id) {
            "pantry-2", "pantry-3" -> recipe.copy(ingredients = recipe.ingredients + Ingredient("Oil"))
            "pantry-5" -> recipe.copy(minutes = 45)
            else -> recipe
        } } }
        val vm = viewModel(source, UserPreferences(time = "10–30 min"))
        val recent = mapOf("pantry-2" to 100L, "pantry-5" to 200L)
        vm.onRecommendationSignals(RecommendationSignals(setOf("pantry-3", "pantry-5"), recent))
        vm.onEvent(IngredientsEvent.Find)
        advanceUntilIdle()
        assertEquals(listOf("pantry-3", "pantry-2", "pantry-1", "pantry-4"), vm.state.value.results!!.map { it.recipe.id })
        assertEquals(1, vm.state.value.excludedCount)
        val calls = source.calls.toList()
        val signals = RecommendationSignals(setOf("pantry-4", "pantry-5"), recent)
        vm.onRecommendationSignals(signals)
        val ranked = vm.state.value.results!!
        vm.onEvent(IngredientsEvent.Shuffle)
        assertNotEquals(ranked, vm.state.value.results)
        assertEquals(ranked.toSet(), vm.state.value.results!!.toSet())
        assertEquals(signals, vm.state.value.recommendationSignals)
        assertEquals(calls, source.calls)
    }

    @Test fun aiOriginShuffleChangesUnequalMatchesWithoutRepeatingTheSearch() = runTest(dispatcher) {
        val source = Source(3).apply { catalog = catalog.mapIndexed { index, recipe ->
            recipe.copy(ingredients = recipe.ingredients + List(index) { Ingredient("Extra $it") })
        } }
        val ai = object : AiGatewayClient by FixedAiGatewayClient() {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_PROMPT_VERSION
        }
        val vm = IngredientsViewModel(ai, source)
        vm.onEvent(IngredientsEvent.AddSuggestion("tomato"))
        vm.onEvent(IngredientsEvent.EditConditionsFor(IngredientSearchOrigin.DISCOVERY))
        vm.confirmDraft(); advanceUntilIdle()
        val original = vm.state.value
        assertTrue(original.discoveryEnabled)
        assertEquals(IngredientSearchOrigin.DISCOVERY, original.searchOrigin)
        assertEquals(3, original.results!!.size)
        val calls = source.calls.toList()
        repeat(3) {
            val before = vm.state.value
            vm.onEvent(IngredientsEvent.Shuffle)
            val after = vm.state.value
            assertNotEquals(before.results, after.results)
            assertEquals(original.results.toSet(), after.results!!.toSet())
            assertEquals(original.copy(results = after.results), after)
            assertEquals(calls, source.calls)
        }
    }

    @Test fun shuffleKeepsMatchesCountsConditionsAndCachedDetailsWithoutSourceRequests() = runTest(dispatcher) {
        val source = Source(25).apply { catalog = catalog.mapIndexed { index, recipe -> when (index) {
            0, 1 -> recipe.copy(minutes = null)
            2 -> recipe.copy(ingredients = emptyList())
            3 -> recipe.copy(minutes = 60)
            else -> recipe
        } } }
        val vm = viewModel(source, UserPreferences(cuisines = setOf("Italian", "British"), time = "10–30 min"))
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        vm.onEvent(IngredientsEvent.Input("keep input"))
        vm.onEvent(IngredientsEvent.Description("keep description"))
        val original = vm.state.value
        assertEquals(16, original.results!!.size)
        assertEquals(3, original.unverified.size)
        assertEquals(1, original.excludedCount)
        assertEquals(5, original.pendingCount)
        val calls = source.calls.toList()
        val cached = source.catalog.take(20).associate { it.id to vm.assessedDetail(it.id) }
        repeat(5) {
            val before = vm.state.value
            vm.onEvent(IngredientsEvent.Shuffle); advanceUntilIdle()
            val after = vm.state.value
            assertNotEquals(before.results, after.results)
            assertNotEquals(before.unverified, after.unverified)
            assertEquals(original.results.toSet(), after.results!!.toSet())
            assertEquals(original.unverified.toSet(), after.unverified.toSet())
            assertEquals(original.results.size, after.results.size)
            assertEquals(original.unverified.size, after.unverified.size)
            assertEquals(original.copy(results = after.results, unverified = after.unverified), after)
            assertEquals(calls, source.calls)
            cached.forEach { (id, detail) -> assertEquals(detail, vm.assessedDetail(id)) }
            vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
            assertEquals(after, vm.state.value)
            assertEquals(calls, source.calls)
        }
        vm.onEvent(IngredientsEvent.ContinueChecking); advanceUntilIdle()
        assertEquals(25, vm.state.value.evaluatedCount)
        assertEquals(21, vm.state.value.results!!.size)
        assertEquals(calls.size + 5, source.calls.size)
    }

    @Test fun shuffleLeavesEmptySingleAndLoadingResultsAlone() = runTest(dispatcher) {
        for (size in listOf(0, 1)) {
            val source = Source(size)
            val vm = viewModel(source)
            val initial = vm.state.value
            vm.onEvent(IngredientsEvent.Shuffle); advanceUntilIdle()
            assertEquals(initial, vm.state.value)
            assertTrue(source.calls.isEmpty())
            vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
            val completed = vm.state.value
            val calls = source.calls.toList()
            vm.onEvent(IngredientsEvent.Shuffle); advanceUntilIdle()
            assertEquals(completed, vm.state.value)
            assertEquals(calls, source.calls)
        }
        val source = Source(25).apply { slow = "pantry-21" }
        val vm = viewModel(source)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        vm.onEvent(IngredientsEvent.ContinueChecking); runCurrent()
        val loading = vm.state.value
        assertTrue(loading.loading)
        assertEquals(20, loading.results!!.size)
        val calls = source.calls.toList()
        vm.onEvent(IngredientsEvent.Shuffle)
        assertEquals(loading, vm.state.value)
        assertEquals(calls, source.calls)
        advanceUntilIdle()
        assertEquals(25, vm.state.value.results!!.size)
    }

    @Test fun standaloneFindIsManualBoundedAndRepeatedActionsDoNotRestartIt() = runTest(dispatcher) {
        val source = Source()
        val vm = viewModel(source)
        advanceUntilIdle(); assertTrue(source.calls.isEmpty())
        vm.onEvent(IngredientsEvent.Find); vm.onEvent(IngredientsEvent.Find); vm.onEvent(IngredientsEvent.Refresh)
        advanceUntilIdle()
        assertEquals(20, vm.state.value.evaluatedCount)
        assertEquals(40, vm.state.value.pendingCount)
        assertEquals(65, vm.state.value.totalCandidateCount)
        assertEquals(21, source.calls.size)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle(); assertEquals(21, source.calls.size)
        vm.onEvent(IngredientsEvent.ContinueChecking); vm.onEvent(IngredientsEvent.ContinueChecking); advanceUntilIdle()
        assertEquals(40, vm.state.value.evaluatedCount)
        vm.onEvent(IngredientsEvent.ContinueChecking); advanceUntilIdle()
        vm.onEvent(IngredientsEvent.ContinueChecking); advanceUntilIdle()
        assertEquals(60, vm.state.value.evaluatedCount)
        assertEquals(0, vm.state.value.pendingCount)
        assertEquals(61, source.calls.size)
        assertFalse(source.calls.contains("browse"))
    }

    @Test fun foodUnionAndCuisineUnionIntersectAndZeroResultIngredientsAreReported() = runTest(dispatcher) {
        val source = Source(6)
        val vm = viewModel(source, UserPreferences(cuisines = setOf("Italian", "British", "Mediterranean")))
        vm.onEvent(IngredientsEvent.AddSuggestion("salt")); vm.onEvent(IngredientsEvent.AddSuggestion("missing"))
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(6, vm.state.value.results!!.size)
        assertEquals(listOf("Mediterranean"), vm.state.value.unsupportedCuisines)
        assertEquals(listOf("missing"), vm.state.value.emptyIngredients)
        assertEquals(listOf("areas", "ingredient:missing", "ingredient:salt", "ingredient:tomato", "area:British", "area:Italian"), source.calls.take(6))
        assertEquals(6, source.calls.count { it.startsWith("pantry-") })
        vm.onPreferencesSaved(UserPreferences(cuisines = setOf("Italian"))); advanceUntilIdle()
        assertNull(vm.state.value.results)
        assertEquals(12, source.calls.size)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(listOf("pantry-1", "pantry-3", "pantry-5"), vm.state.value.results!!.map { it.recipe.id })
    }

    @Test fun onlyEffectiveSavedChangesInvalidateAndTimeDietRechecksReuseCandidateDetails() = runTest(dispatcher) {
        val source = Source(25)
        val vm = viewModel(source)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        val first = vm.state.value.results
        vm.onEvent(IngredientsEvent.Input("not added")); vm.onEvent(IngredientsEvent.Description("keep my description"))
        vm.onPreferencesSaved(UserPreferences(requiredIngredients = listOf("beef")))
        assertSame(first, vm.state.value.results)
        val calls = source.calls.toList()
        vm.onPreferencesSaved(UserPreferences(flavors = setOf("Spicy")))
        assertNull(vm.state.value.results)
        assertEquals(calls, source.calls)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertTrue(vm.state.value.results!!.isEmpty())
        assertEquals(first!!.size, vm.state.value.unverified.size)
        assertEquals(calls, source.calls)
        val selected = UserPreferences(time = "Under 10 min", diets = setOf("Vegetarian"))
        vm.onPreferencesSaved(selected); advanceUntilIdle()
        assertNull(vm.state.value.results)
        assertEquals(calls, source.calls)
        assertEquals("not added", vm.state.value.input)
        assertEquals("keep my description", vm.state.value.description)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(20, vm.state.value.excludedCount)
        assertEquals(5, vm.state.value.pendingCount)
        assertEquals(calls, source.calls)
        vm.onPreferencesSaved(selected); vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(calls, source.calls)
        vm.onPreferencesSaved(UserPreferences()); vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(first, vm.state.value.results)
        assertEquals(calls, source.calls)
    }

    @Test fun savedFlavorWaitsForFindThenFiltersWithoutNewRequestsOrLosingCounts() = runTest(dispatcher) {
        val fact = RecipeFactSource("https://example.org/source", "2026-10-29")
        val source = Source(25).apply { catalog = catalog.mapIndexed { index, recipe -> when (index) {
            0 -> recipe.copy(ingredients = listOf(Ingredient("Tomato")))
            19 -> recipe.copy(support = RecipeSupport(flavors = mapOf("Spicy" to fact)))
            else -> recipe
        } } }
        val vm = viewModel(source)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        val before = source.calls.toList()
        vm.onPreferencesSaved(UserPreferences(flavors = setOf("Spicy")))
        assertNull(vm.state.value.results); assertEquals(before, source.calls)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(listOf("pantry-20"), vm.state.value.results!!.map { it.recipe.id })
        assertEquals(19, vm.state.value.unverified.size)
        assertEquals(before, source.calls)
        assertEquals(20, vm.state.value.evaluatedCount)
        assertEquals(RecipeDataCoverage(20, 0, 1), vm.state.value.dataCoverage)
        assertEquals(setOf("Spicy"), vm.assessedDetail("pantry-20")!!.recipe!!.support.flavors.keys)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle(); assertEquals(before, source.calls)
    }

    @Test fun firstAndLaterBatchFailuresKeepTheirOffsetsAndRetryAllFailedBatchDetails() = runTest(dispatcher) {
        val source = Source(45).apply { failure = "pantry-3" }
        val vm = viewModel(source)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertNotNull(vm.state.value.batchError); assertNull(vm.state.value.results)
        assertEquals(0, vm.state.value.evaluatedCount)
        assertNull(vm.assessedDetail("pantry-1"))
        source.failure = null
        vm.onEvent(IngredientsEvent.Retry); vm.onEvent(IngredientsEvent.Retry); advanceUntilIdle()
        assertEquals(20, vm.state.value.evaluatedCount)
        assertEquals(2, source.calls.count { it == "pantry-1" })
        source.failure = "pantry-23"
        vm.onEvent(IngredientsEvent.ContinueChecking); advanceUntilIdle()
        assertEquals(20, vm.state.value.results!!.size)
        assertEquals(20, vm.state.value.evaluatedCount)
        assertNotNull(vm.state.value.batchError)
        source.failure = null
        vm.onEvent(IngredientsEvent.Retry); advanceUntilIdle()
        assertEquals(40, vm.state.value.evaluatedCount)
        assertEquals(2, source.calls.count { it == "pantry-21" })
        assertEquals(2, source.calls.count { it == "pantry-1" })
        assertEquals(1, source.calls.count { it == "ingredient:tomato" })
    }

    @Test fun unsupportedEmptyAndNetworkFailuresRemainDistinct() = runTest(dispatcher) {
        val source = Source(2)
        val vm = viewModel(source, UserPreferences(cuisines = setOf("Mediterranean")))
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(listOf("areas"), source.calls)
        assertEquals(listOf("Mediterranean"), vm.state.value.unsupportedCuisines)
        assertTrue(vm.state.value.results!!.isEmpty())
        vm.onPreferencesSaved(UserPreferences(cuisines = setOf("Italian")))
        source.failure = "area:Italian"
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertNull(vm.state.value.results); assertTrue(vm.state.value.errorMessage!!.contains("Cuisine search"))
        assertFalse(source.calls.any { it.startsWith("pantry-") })
        source.failure = "areas"
        vm.onEvent(IngredientsEvent.Retry); advanceUntilIdle()
        assertTrue(vm.state.value.errorMessage!!.contains("Cuisine list"))
        source.failure = "ingredient:tomato"
        vm.onEvent(IngredientsEvent.Retry); advanceUntilIdle()
        assertTrue(vm.state.value.errorMessage!!.contains("Ingredient search"))
        source.failure = null
        vm.onEvent(IngredientsEvent.Remove("tomato")); vm.onEvent(IngredientsEvent.AddSuggestion("missing"))
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertTrue(vm.state.value.results!!.isEmpty())
        assertEquals(listOf("missing"), vm.state.value.emptyIngredients)
        assertNull(vm.state.value.errorMessage)
    }

    @Test fun changesCancelLateCandidatesWithoutQueryingUntilTheNextFind() = runTest(dispatcher) {
        val source = Source(3).apply { slow = "ingredient:tomato" }
        val vm = viewModel(source)
        vm.onEvent(IngredientsEvent.Find); runCurrent()
        vm.onEvent(IngredientsEvent.Remove("tomato")); advanceUntilIdle()
        assertNull(vm.state.value.results)
        assertEquals(listOf("ingredient:tomato"), source.calls)
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(1, source.calls.size)
        source.slow = null
        vm.onEvent(IngredientsEvent.AddSuggestion("salt")); vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(listOf("pantry-2", "pantry-3"), vm.state.value.results!!.map { it.recipe.id })
    }

    @Test fun cancelledLateDetailsDoNotSeedTheNextEvaluation() = runTest(dispatcher) {
        val source = Source(3).apply { slow = "pantry-1" }
        val vm = viewModel(source)
        vm.onEvent(IngredientsEvent.Find); advanceTimeBy(2); runCurrent()
        vm.onPreferencesSaved(UserPreferences(diets = setOf("High protein")))
        advanceUntilIdle()
        assertNull(vm.state.value.results)
        assertNull(vm.assessedDetail("pantry-1"))
        source.slow = null
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(2, source.calls.count { it == "pantry-1" })
        assertEquals(3, vm.state.value.unverified.size)
        assertEquals(1, source.calls.count { it == "ingredient:tomato" })
    }

    @Test fun refreshReloadsAreasAndDetailsAndReordersOnlyCompletedBatches() = runTest(dispatcher) {
        val source = Source(25).apply { catalog = catalog.mapIndexed { index, recipe ->
            if (index == 20) recipe.copy(ingredients = listOf(Ingredient("Tomato"))) else recipe
        } }
        val vm = viewModel(source, UserPreferences(cuisines = setOf("Italian", "British")))
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals("pantry-1", vm.state.value.results!!.first().recipe.id)
        vm.onEvent(IngredientsEvent.ContinueChecking); advanceUntilIdle()
        assertEquals("pantry-21", vm.state.value.results!!.first().recipe.id)
        source.catalog = source.catalog.map { it.copy(rawInstructions = "New original.\nServe differently.") }
        vm.onEvent(IngredientsEvent.Refresh); advanceUntilIdle()
        assertEquals(20, vm.state.value.evaluatedCount)
        assertEquals(2, source.calls.count { it == "areas" })
        assertEquals(2, source.calls.count { it == "pantry-1" })
        assertEquals("New original.\nServe differently.", vm.assessedDetail("pantry-1")!!.recipe!!.rawInstructions)
    }

    @Test fun pantryDetailOverridesOlderBrowseSourceWithoutBulkRegistrationOrExtraLookup() = runTest(dispatcher) {
        val source = Source(2)
        val browse = RecipeViewModel(source); advanceUntilIdle()
        val old = source.catalog.first()
        browse.registerSource(RecipeSourceInput.fromRecipe(old))
        val displayed = browse.state.value.recipes
        source.catalog = source.catalog.map { it.copy(rawInstructions = "New version.\nServe.") }
        val vm = viewModel(source, UserPreferences(diets = setOf("High protein")))
        vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
        assertEquals(displayed, source.catalog.mapNotNull { browse.sourceFor(it)?.recipe })
        val assessed = vm.assessedDetail(old.id)!!
        browse.loadDetail(old.id, assessedDetail = assessed); advanceUntilIdle()
        assertEquals("New version.\nServe.", browse.detail.value.source!!.rawText)
        assertEquals(PreferenceIssueKind.MISSING_NUTRITION, browse.detail.value.preferenceIssues.single().kind)
        assertEquals(displayed, browse.state.value.recipes)
        assertEquals(1, source.calls.count { it == old.id })
        browse.loadDetail(old.id, assessedDetail = AssessedRecipeDetail(null, assessed.issues)); advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, browse.detail.value.status)
        assertEquals(1, source.calls.count { it == old.id })
        browse.loadDetail(old.id, assessedDetail = AssessedRecipeDetail(old.copy(id = "wrong"), emptyList())); advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, browse.detail.value.status)
        browse.loadDetail(old.id, assessedDetail = AssessedRecipeDetail(old.copy(rawInstructions = null), emptyList())); advanceUntilIdle()
        assertEquals(ContentStatus.ERROR, browse.detail.value.status)
    }
}
