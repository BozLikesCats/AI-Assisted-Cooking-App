package com.group26.aicooking

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.data.demo.InMemoryFavoriteRepository
import com.group26.aicooking.ai.FixedAiGatewayClient
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.*
import com.group26.aicooking.ui.CookingApp
import com.group26.aicooking.ui.AppPage
import com.group26.aicooking.ui.theme.CookingTheme
import com.group26.aicooking.ui.whatcanicook.*
import java.time.LocalTime
import java.util.Locale
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PersonalizedRecommendationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun searchResultsHideReasonsInEnglish() = hideReasons("en")
    @Test fun searchResultsHideReasonsInChinese() = hideReasons("zh-CN")

    private fun hideReasons(language: String) {
        val preview = RecipePreview("reason-recipe", "Tomato soup")
        val match = MissingIngredientMatch(preview, listOf("Salt"), 1, 2, listOf("Tomato"))
        val state = IngredientsUiState(ingredients = listOf("Tomato"), results = listOf(match),
            recommendationSignals = RecommendationSignals(setOf(preview.id), mapOf(preview.id to 100)))
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply { setLocale(Locale.forLanguageTag(language)) }
            val context = LocalContext.current.createConfigurationContext(configuration)
            CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides configuration) {
                CookingTheme { WhatCanICookScreen(state, {}) {} }
            }
        }
        compose.onNodeWithTag("ingredients-screen").performScrollToNode(hasTestTag("recipe-card-${preview.id}"))
        compose.onNodeWithTag("recipe-card-${preview.id}").assertIsDisplayed()
        compose.onNodeWithTag("recommendation-reasons-${preview.id}").assertDoesNotExist()
        val bitmap = compose.onNodeWithTag("ingredients-screen").captureToImage().asAndroidBitmap()
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "screenshots/personalized-reasons-$language.png").apply { parentFile!!.mkdirs() }
        output.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun manualConditionsSupportTemplateAndFeedbackActions() {
        val vm = IngredientsViewModel(FixedAiGatewayClient(), DemoRecipeDataSource())
        val store = InMemorySearchPersonalizationRepository()
        val language = InstrumentationRegistry.getArguments().getString("actionLanguage") ?: "en"
        var preferenceOpens = 0
        vm.onEvent(IngredientsEvent.AddSuggestion("tomato"))
        compose.setContent {
            val state = vm.state.collectAsState().value
            val templates = store.observeTemplates().collectAsState(initial = emptyList()).value
            val configuration = Configuration(LocalConfiguration.current).apply { setLocale(Locale.forLanguageTag(language)) }
            val context = LocalContext.current.createConfigurationContext(configuration)
            CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides configuration) {
                CookingTheme {
                    AppPage("whatcanicook", {}, {}) {
                        WhatCanICookScreen(state, vm::onEvent, templates = templates,
                            onPreferences = { preferenceOpens++ },
                            onSaveTemplate = { template, create -> runBlocking { store.saveTemplate(template, create) } },
                            onDeleteTemplate = { id -> runBlocking { store.deleteTemplate(id) } },
                            onRecipeFeedback = { id, enabled ->
                                runBlocking {
                                    store.setLessRecommended(id, enabled)
                                    vm.onRecommendationSignals(RecommendationSignals(lessRecommendedIds = store.observeFeedback().first()))
                                }
                            }, onRecipe = {})
                    }
                }
            }
        }
        fun click(tag: String) {
            compose.scrollToNode("ingredients-screen", hasTestTag(tag))
            compose.onNodeWithTag(tag).performClick()
        }
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-search-actions"))
        val actions = listOf("edit-temporary-flavors", "open-search-templates", "edit-ingredient-preferences").map { tag ->
            compose.onNodeWithTag(tag).assertIsDisplayed().assertIsEnabled().fetchSemanticsNode().boundsInRoot
        }
        assertTrue(actions[0].bottom <= actions[1].top && actions[1].bottom <= actions[2].top)
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "screenshots/ingredient-actions-$language.png").apply { parentFile!!.mkdirs() }
        val bitmap = compose.onNodeWithTag("ingredient-search-actions").captureToImage().asAndroidBitmap()
        output.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        click("edit-ingredient-preferences")
        assertEquals(1, preferenceOpens)
        click("edit-temporary-flavors")
        click("priority-ingredient-tomato")
        compose.onNodeWithTag("ingredients-screen").performScrollToNode(hasTestTag("excluded-ingredient-input"))
        compose.onNodeWithTag("excluded-ingredient-input").performTextInput("cilantro")
        click("add-excluded-ingredient")
        click("confirm-candidates")
        compose.waitUntil(10_000) { vm.state.value.results != null }
        compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-results-summary"))
        val recipeId = "demo-tomato-soup"
        compose.onNodeWithTag("ingredients-screen").performScrollToNode(hasTestTag("recipe-card-$recipeId"))
        compose.onNodeWithTag("recommendation-reasons-$recipeId").assertDoesNotExist()
        assertEquals(setOf("tomato"), vm.state.value.searchConditions.priorityIngredients)
        click("recipe-feedback-$recipeId")
        assertEquals(setOf(recipeId), vm.state.value.recommendationSignals.lessRecommendedIds)
        click("recipe-feedback-$recipeId")
        assertTrue(vm.state.value.recommendationSignals.lessRecommendedIds.isEmpty())
        click("open-search-templates")
        compose.onNodeWithTag("save-search-template").performClick()
        compose.onNodeWithTag("search-template-name").performTextInput("Weekday dinner")
        compose.onNodeWithTag("confirm-search-template").performClick()
        val saved = runBlocking { store.observeTemplates().first().single() }
        assertEquals(setOf("cilantro"), saved.excludedIngredients)
        vm.onEvent(IngredientsEvent.Remove("tomato"))
        compose.onNodeWithTag("load-search-template-${saved.id}").performClick()
        assertTrue(vm.state.value.ingredients.isEmpty())
        assertEquals(setOf("cilantro"), vm.state.value.candidates?.excludedIngredients)
        compose.onNodeWithTag("ingredients-screen").performScrollToNode(hasTestTag("review-ingredient-input"))
        compose.onNodeWithTag("review-ingredient-input").performTextInput("garlic")
        click("review-add-ingredient")
        assertEquals(listOf("garlic"), vm.state.value.ingredients)
    }

    @Test fun startupExcludesFavoritesAndNavigationStillRecordsHistoryMilestones() {
        val source = DemoRecipeDataSource()
        val favorites = InMemoryFavoriteRepository()
        val memory = InMemoryBrowseHistoryRepository()
        val visits = mutableListOf<String>()
        val history = object : BrowseHistoryRepository by memory {
            override suspend fun record(recipeId: String, visitId: String, viewedAt: Long) {
                memory.record(recipeId, visitId, viewedAt)
                visits += visitId
            }
        }
        val recipes = runBlocking { source.getRecipes() }
        val target = recipes.first { it.id == "demo-tomato-soup" }
        runBlocking { recipes.filterNot { it == target }.forEach { favorites.save(it) } }
        val dependencies = AppDependencies.fixed(recipes = source, favorites = favorites,
            startupRecommendationEnabled = true, localTimeProvider = { LocalTime.NOON }, browseHistory = history)
        val revision = mutableIntStateOf(0)
        compose.setContent {
            revision.intValue
            CookingTheme { CookingApp(dependencies, launching = true) }
        }
        val home = hasAnyAncestor(hasTestTag("startup-recommendation"))
        val favorite = home and hasTestTag("favorite-${target.id}") and isOff()
        val reasons = home and hasTestTag("recommendation-reasons-${target.id}")
        compose.waitUntil(10_000) { compose.onAllNodes(favorite).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(reasons).assertTextEquals("Available under your current preferences")
        compose.onNodeWithTag("startup-recommendation-open").performClick()
        compose.onNodeWithTag("recipe-detail-screen").assertExists()
        compose.waitUntil(10_000) { visits.size == 1 }
        compose.runOnIdle { revision.intValue++ }
        compose.waitForIdle()
        assertEquals(1, visits.size)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNode(reasons).assertTextEquals("Available under your current preferences")
        compose.onNodeWithTag("startup-recommendation-open").performClick()
        compose.waitUntil(10_000) { visits.size == 2 }
        assertEquals(2, visits.distinct().size)
        assertEquals(setOf(target.id), runBlocking { memory.observe().first().keys })
        assertTrue(runBlocking { memory.observeCooking().first().isEmpty() })
        compose.onNodeWithTag("start-cooking").performClick()
        compose.confirmReviewAndStart()
        fun cookingHistory() = runBlocking { memory.observeCooking().first()[target.id] }
        compose.waitUntil(10_000) { (cookingHistory()?.lastStartedAt ?: 0L) > 0 }
        assertEquals(0L, cookingHistory()?.lastCompletedAt)
        repeat(target.steps.size) {
            compose.onNodeWithTag("complete-step").performClick()
        }
        compose.onNodeWithTag("cooking-confirm-action").performClick()
        compose.waitUntil(10_000) { (cookingHistory()?.lastCompletedAt ?: 0L) > 0 }
        val recorded = checkNotNull(cookingHistory())
        assertTrue(recorded.lastCompletedAt >= recorded.lastStartedAt)
    }
}
