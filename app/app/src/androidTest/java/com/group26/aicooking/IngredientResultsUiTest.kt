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
import kotlinx.coroutines.cancel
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

    private fun snapshot(name: String) {
        val bitmap = compose.onNodeWithTag("ingredients-screen").captureToImage().asAndroidBitmap()
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "screenshots/ingredient-results-$name.png").apply { parentFile!!.mkdirs() }
        output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
