package com.group26.aicooking

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.ai.*
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.AppPage
import com.group26.aicooking.ui.theme.CookingTheme
import com.group26.aicooking.ui.whatcanicook.*
import com.group26.aicooking.voice.rememberVoiceInput
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

class IngredientResultsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun manualResultsUseCollectionCardsAndShuffle() = results(false, Locale.US)
    @Test fun aiResultsUseCollectionCardsAndShuffle() = results(true, Locale.US)
    @Test fun chineseAiResultsKeepTheCountOnTheRight() = results(true, Locale.SIMPLIFIED_CHINESE)
    @Test fun largeTextResultsKeepTheCountOnTheRight() = results(false, Locale.US, 1.6f)

    @Test fun cookieShowsRecipeCardsForDirectAndAutomaticSearches() {
        val recipe = Recipe("cookie-tomato", "Tomato toast", category = "Vegetarian", cuisine = "Italian",
            minutes = 15, ingredients = listOf(Ingredient("Tomato")))
        val source = object : RecipeDataSource by DemoRecipeDataSource() {
            override suspend fun findByIngredient(ingredient: String) = listOf(
                RecipePreview(recipe.id, recipe.title, category = recipe.category, cuisine = recipe.cuisine))
            override suspend fun getRecipe(id: String) = recipe.takeIf { it.id == id }
        }
        val ai = object : AiGatewayClient by FixedAiGatewayClient() {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_CONDITIONS_PROMPT_VERSION
            override val cookieRecipeSearch = true
            override suspend fun interpretIngredients(request: AiRequest): AiReply {
                val patch = if ("tomato" in request.input.getValue("transcript").toString().lowercase()) {
                    CookieSearchCriteria(ingredients = listOf(VoiceIngredient("tomato", "tomato")))
                } else CookieSearchCriteria(cuisines = emptySet(), time = CookieTime(), difficulties = emptySet(),
                    flavors = emptySet(), diets = emptySet())
                return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context, "fixture", "stop",
                    AiResponseParser.json.encodeToJsonElement(patch).jsonObject)
            }
        }
        val vm = IngredientsViewModel(ai, source)
        val dependencies = AppDependencies.fixed(recipes = source)
        compose.setContent {
            val state by vm.state.collectAsState()
            CookingTheme { AppPage("whatcanicook", {}, {}) {
                val voice = rememberVoiceInput(dependencies,
                    { "ingredients-${vm.state.value.inputRevision}-${vm.aiState.value.running}" },
                    { vm.onEvent(IngredientsEvent.VoiceDraft(it)) })
                WhatCanICookScreen(state, vm::onEvent, onOpenAssistant = vm::startIngredientSession,
                    voiceInput = voice, recipeDetail = { vm.assessedDetail(it)?.recipe }, onRecipe = {})
            } }
        }
        val chat = "ingredient-discovery-list"
        val card = hasTestTag("recipe-card-cookie-tomato") and hasAnyAncestor(hasTestTag(chat))
        fun send(text: String) {
            compose.onNodeWithTag("ingredient-description").performTextInput(text)
            compose.onNodeWithTag("extract-ingredients").performClick()
        }
        try {
            compose.onNodeWithTag("ingredient-discovery-open").performClick()
            compose.onNodeWithTag("ingredient-voice").performClick()
            compose.onNodeWithTag("ingredient-description").assertTextContains("tomato and garlic")
            assertNull(vm.state.value.cookieCriteria.ingredients)
            compose.onNodeWithTag("extract-ingredients").performClick()
            compose.waitUntil(10_000) { vm.state.value.cookieCriteria.ingredients?.size == 1 }
            compose.scrollToNode(chat, hasTestTag("cookie-search-now"))
            compose.onNodeWithTag("ingredient-ai-message-0").assertIsDisplayed()
            assertEquals(5, vm.state.value.cookieCriteria.missingAttributes().size)
            compose.onNodeWithTag("cookie-search-now").performClick()
            compose.waitUntil(10_000) { vm.state.value.results?.size == 1 }
            compose.scrollToNode(chat, card)
            compose.onNode(card).assertIsDisplayed()

            send("No other requirements")
            compose.waitUntil(10_000) {
                vm.state.value.cookieCriteria.missingAttributes().isEmpty() && vm.state.value.results?.size == 1
            }
            compose.onNodeWithTag("cookie-search-now").assertDoesNotExist()
            compose.scrollToNode(chat, card)
            compose.onNode(card).assertIsDisplayed()
        } finally {
            compose.runOnIdle { vm.viewModelScope.cancel() }
        }
    }

    @Test fun pantryShowsSixSearchRowsAndFindsRecipesUsingTheSelectedTime() {
        val recipes = listOf(15, 45).map { minutes ->
            Recipe("pantry-$minutes", "Tomato in $minutes minutes", category = "Vegetarian",
                cuisine = "Italian", minutes = minutes, ingredients = listOf(Ingredient("Tomato")))
        }
        val source = object : RecipeDataSource by DemoRecipeDataSource() {
            override suspend fun findByIngredient(ingredient: String) =
                recipes.map { RecipePreview(it.id, it.title, category = it.category, cuisine = it.cuisine) }

            override suspend fun getRecipe(id: String) = recipes.firstOrNull { it.id == id }
        }
        val ai = object : AiGatewayClient by FixedAiGatewayClient() {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_PROMPT_VERSION
        }
        val vm = IngredientsViewModel(ai, source)
        compose.setContent {
            val state by vm.state.collectAsState()
            CookingTheme { AppPage("whatcanicook", {}, {}) {
                WhatCanICookScreen(state, vm::onEvent, onRecipe = {})
            } }
        }
        try {
            compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-picker-button"))
            compose.onNodeWithTag("ingredient-picker-button").performClick()
            compose.scrollToNode("ingredient-picker-list", hasTestTag("suggestion-tomato"))
            compose.onNodeWithTag("suggestion-tomato").performClick()
            compose.onNodeWithTag("ingredient-picker-done").performClick()
            compose.onNodeWithTag("ingredient-picker-dialog").assertDoesNotExist()
            val rows = listOf("ingredient-picker-button") +
                listOf("CUISINES", "TIME", "DIFFICULTY", "FLAVORS", "DIET").map { "pantry-filter-group-$it" }
            rows.forEach { compose.onNodeWithTag(it).assertExists() }
            val positions = rows.map { compose.onNodeWithTag(it).fetchSemanticsNode().positionInRoot.y }
            assertTrue(positions.zipWithNext().all { (above, below) -> above < below })
            val options = mapOf("CUISINES" to "pantry-cuisine-search", "DIFFICULTY" to "pantry-option-Beginner",
                "FLAVORS" to "pantry-option-Spicy", "DIET" to "pantry-option-Vegetarian")
            options.forEach { (group, control) ->
                val row = "pantry-filter-group-$group"
                compose.scrollToNode("ingredients-screen", hasTestTag(row))
                compose.onNodeWithTag(row).performClick()
                compose.onNodeWithTag(control).assertIsDisplayed()
                compose.onNodeWithTag("ingredient-picker-done").performClick()
            }
            compose.scrollToNode("ingredients-screen", hasTestTag("pantry-filter-group-TIME"))
            compose.onNodeWithTag("pantry-filter-group-TIME").performClick()
            compose.onNodeWithTag("pantry-option-10–30 min").performClick().assertIsSelected()
            snapshot("pantry-time", "pantry-filter-dialog")
            compose.onNodeWithTag("ingredient-picker-done").performClick()
            compose.onNodeWithTag("pantry-filter-group-TIME").assertTextContains(
                compose.activity.getString(R.string.status_10_30_min))
            compose.scrollToNode("ingredients-screen", hasTestTag("pantry-search-fields"))
            snapshot("pantry-six-rows", "pantry-search-fields")
            compose.onNodeWithTag("pantry-filter-group-TIME").performClick()
            compose.onNodeWithTag("pantry-option-10–30 min").assertIsSelected()
            compose.onNodeWithTag("pantry-find-recipes").performClick()
            compose.onNodeWithTag("pantry-filter-dialog").assertDoesNotExist()
            compose.waitUntil(10_000) { vm.state.value.results?.size == 1 && !vm.state.value.loading }
            compose.runOnIdle { assertEquals("pantry-15", vm.state.value.results!!.single().recipe.id) }
        } finally {
            compose.runOnIdle { vm.viewModelScope.cancel() }
        }
    }

    private fun results(discovery: Boolean, locale: Locale, fontScale: Float = 1f) {
        val recipes = (1..3).map { index -> Recipe("demo-results-$index", "Tomato recipe $index",
            category = "Vegetarian", cuisine = "Italian", minutes = 20,
            ingredients = listOf(Ingredient("Tomato")) + List(index) { Ingredient("Extra $it") }) }
        var detailRequests = 0
        val source = object : RecipeDataSource by DemoRecipeDataSource() {
            override suspend fun findByIngredient(ingredient: String) = recipes.map {
                RecipePreview(it.id, it.title, category = it.category, cuisine = it.cuisine)
            }
            override suspend fun getRecipe(id: String): Recipe? { detailRequests++; return recipes.find { it.id == id } }
        }
        val ai = object : AiGatewayClient by FixedAiGatewayClient() {
            override val ingredientPromptVersion = if (discovery) RECIPE_DISCOVERY_PROMPT_VERSION else "w6-v0"
        }
        val vm = IngredientsViewModel(ai, source)
        var opened: String? = null
        var addedMissing: String? = null
        compose.setContent {
            val state by vm.state.collectAsState()
            val configuration = Configuration(LocalConfiguration.current).apply { setLocale(locale); this.fontScale = fontScale }
            val context = LocalContext.current.createConfigurationContext(configuration)
            CompositionLocalProvider(LocalConfiguration provides configuration, LocalContext provides context,
                LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                CookingTheme { AppPage("whatcanicook", {}, {}) {
                    WhatCanICookScreen(state, vm::onEvent, recipeDetail = { vm.assessedDetail(it)?.recipe },
                        shoppingEnabled = true, onAddMissing = { addedMissing = it },
                        onRecipeFeedback = { id, enabled ->
                            val signals = vm.state.value.recommendationSignals
                            vm.onRecommendationSignals(signals.copy(lessRecommendedIds =
                                if (enabled) signals.lessRecommendedIds + id else signals.lessRecommendedIds - id))
                        },
                        onRecipe = { opened = it.id })
                } }
            }
        }
        try {
            compose.runOnIdle {
                vm.onEvent(IngredientsEvent.AddSuggestion("tomato"))
                vm.onEvent(IngredientsEvent.EditConditionsFor(
                    if (discovery) IngredientSearchOrigin.DISCOVERY else IngredientSearchOrigin.MANUAL))
                val draft = checkNotNull(vm.state.value.candidates)
                vm.onEvent(IngredientsEvent.ConfirmCandidates(draft.id, draft.revision))
            }
            compose.waitUntil(10_000) { vm.state.value.results?.size == 3 && !vm.state.value.loading }
            compose.scrollToNode("ingredients-screen", hasTestTag("refresh-ingredient-recipes"))
            compose.onNodeWithTag("refresh-ingredient-recipes").assertIsEnabled()
            val before = vm.state.value
            val requests = detailRequests
            val find = compose.onNodeWithTag("find-ingredient-recipes").captureToImage().asAndroidBitmap()
            val shuffle = compose.onNodeWithTag("refresh-ingredient-recipes").captureToImage().asAndroidBitmap()
            assertEquals(find.getPixel(find.width / 2, 8), shuffle.getPixel(shuffle.width / 2, 8))
            compose.onNodeWithTag("refresh-ingredient-recipes").performClick()
            compose.runOnIdle {
                assertNotEquals(before.results, vm.state.value.results)
                assertEquals(before.results!!.toSet(), vm.state.value.results!!.toSet())
                assertEquals(before.searchConditions, vm.state.value.searchConditions)
                assertEquals(requests, detailRequests)
            }
            compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-results-summary"))
            val context = compose.activity.createConfigurationContext(Configuration().apply { setLocale(locale) })
            val title = compose.onNodeWithText(context.getString(R.string.ingredients_results_title)).fetchSemanticsNode().boundsInRoot
            val count = compose.onNodeWithTag("ingredient-passed-results")
                .assertTextEquals(context.getString(R.string.ingredients_confirmed_results, 3)).assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
            assertTrue(title.right <= count.left)
            assertEquals(title.center.y, count.center.y, 1f)
            snapshot("header-$discovery-${locale.language}-$fontScale")

            val id = vm.state.value.results!!.first().recipe.id
            val card = hasTestTag("recipe-card-$id")
            compose.scrollToNode("ingredients-screen", card)
            compose.onNodeWithTag("recommendation-reasons-$id").assertDoesNotExist()
            compose.onNode(hasTestTag("recipe-card-difficulty") and hasAnyAncestor(card), useUnmergedTree = true).assertExists()
            listOf("missing-ingredients-$id", "add-missing-$id", "recipe-feedback-$id").forEach { tag ->
                compose.onNode(hasTestTag(tag) and hasAnyAncestor(card), useUnmergedTree = true).assertExists()
            }
            snapshot("card-$discovery-${locale.language}-$fontScale")
            compose.onNodeWithTag("recipe-card-$id").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
            compose.onNodeWithTag("recipe-preview-sheet").assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.detail_no_ingredients)).assertDoesNotExist()
            compose.onNodeWithTag("recipe-preview-open").performClick()
            compose.runOnIdle { assertEquals(id, opened) }
            compose.scrollToNode("ingredients-screen", hasTestTag("missing-ingredients-$id"))
            compose.onNodeWithTag("missing-ingredients-$id").performClick()
            compose.scrollToNode("ingredients-screen", hasTestTag("missing-list-$id"))
            compose.onNodeWithTag("missing-list-$id", useUnmergedTree = true).assertIsDisplayed()
            compose.scrollToNode("ingredients-screen", hasTestTag("add-missing-$id"))
            compose.onNodeWithTag("add-missing-$id").performClick()
            compose.runOnIdle { assertEquals(id, addedMissing) }
            compose.scrollToNode("ingredients-screen", hasTestTag("recipe-feedback-$id"))
            val add = compose.onNodeWithTag("add-missing-$id").fetchSemanticsNode().boundsInRoot
            val feedback = compose.onNodeWithTag("recipe-feedback-$id").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(add.bottom <= feedback.top)
            snapshot("ingredients-$discovery-${locale.language}-$fontScale")
            compose.onNodeWithTag("recipe-feedback-$id").performClick()
                .assertTextEquals(context.getString(R.string.ingredients_undo_feedback))
            compose.onNodeWithTag("recipe-preview-sheet").assertDoesNotExist()
            compose.runOnIdle { assertTrue(id in vm.state.value.recommendationSignals.lessRecommendedIds) }
            compose.onNodeWithTag("recipe-feedback-$id").performClick()
                .assertTextEquals(context.getString(R.string.ingredients_less_recommend))
            compose.runOnIdle { assertFalse(id in vm.state.value.recommendationSignals.lessRecommendedIds) }
        } finally {
            compose.runOnIdle { vm.viewModelScope.cancel() }
        }
    }

    private fun snapshot(name: String, tag: String = "ingredients-screen") {
        val bitmap = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "screenshots/ingredient-results-$name.png").apply { parentFile!!.mkdirs() }
        output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
