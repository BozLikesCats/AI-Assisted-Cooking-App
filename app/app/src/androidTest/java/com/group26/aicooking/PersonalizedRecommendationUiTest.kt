package com.group26.aicooking

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.data.demo.InMemoryFavoriteRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.*
import com.group26.aicooking.ui.CookingApp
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

    @Test fun checkedReasonsAreShownInEnglish() = showReasons("en", "Saved recipe", "Recently viewed", "Matches")
    @Test fun checkedReasonsAreShownInChinese() = showReasons("zh-CN", "已收藏", "最近浏览过", "命中食材")

    private fun showReasons(language: String, saved: String, viewed: String, matched: String) {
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
        compose.onNodeWithTag("ingredients-screen").performScrollToNode(hasTestTag("recommendation-reasons-${preview.id}"))
        compose.onNodeWithTag("recommendation-reasons-${preview.id}")
            .performScrollTo().assertIsDisplayed()
            .assertTextContains(saved, substring = true).assertTextContains(viewed, substring = true).assertTextContains(matched, substring = true)
        val bitmap = compose.onNodeWithTag("ingredients-screen").captureToImage().asAndroidBitmap()
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "screenshots/personalized-reasons-$language.png").apply { parentFile!!.mkdirs() }
        output.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun startupUsesSavedReasonAndEachSuccessfulNavigationRecordsOneVisit() {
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
        val target = runBlocking { source.getRecipes().first { it.id == "demo-tomato-soup" } }
        runBlocking { favorites.save(target) }
        val dependencies = AppDependencies.fixed(recipes = source, favorites = favorites,
            startupRecommendationEnabled = true, localTimeProvider = { LocalTime.NOON }, browseHistory = history)
        val revision = mutableIntStateOf(0)
        compose.setContent {
            revision.intValue
            CookingTheme { CookingApp(dependencies, launching = true) }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("recommendation-reasons-${target.id}").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("recommendation-reasons-${target.id}").assertTextContains("Saved recipe")
        compose.onNodeWithTag("startup-recommendation-open").performClick()
        compose.onNodeWithTag("recipe-detail-screen").assertExists()
        compose.waitUntil(10_000) { visits.size == 1 }
        compose.runOnIdle { revision.intValue++ }
        compose.waitForIdle()
        assertEquals(1, visits.size)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("startup-recommendation-open").performClick()
        compose.waitUntil(10_000) { visits.size == 2 }
        assertEquals(2, visits.distinct().size)
        assertEquals(setOf(target.id), runBlocking { memory.observe().first().keys })
    }
}
