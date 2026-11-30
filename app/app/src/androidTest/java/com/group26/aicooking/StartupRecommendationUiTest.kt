package com.group26.aicooking

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.account.AccountApp
import com.group26.aicooking.data.demo.InMemoryFavoriteRepository
import com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipeHistoryStage
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.repository.InMemoryBrowseHistoryRepository
import com.group26.aicooking.ui.CookingApp
import com.group26.aicooking.ui.theme.CookingTheme
import java.time.LocalTime
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test

class StartupRecommendationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun completedRecipeWithoutOtherReasonsDoesNotShowAHint() {
        val recipeId = "demo-lemon-chicken"
        val history = InMemoryBrowseHistoryRepository()
        runBlocking { history.recordCooking(recipeId, "completed-session", RecipeHistoryStage.COMPLETED, 1L) }
        val dependencies = AppDependencies.fixed(startupRecommendationEnabled = true, browseHistory = history,
            localTimeProvider = { LocalTime.NOON })
        compose.setContent { CookingTheme { CookingApp(dependencies) } }
        val recommended = hasText("Lemon chicken bowl") and hasAnyAncestor(hasTestTag("browse-recommendation-sheet"))
        compose.waitUntil(10_000) { compose.onAllNodes(recommended).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("recommendation-reasons-$recipeId").assertDoesNotExist()
        compose.onNodeWithTag("browse-recommendation-sheet-close").performClick()
        compose.onNodeWithTag("startup-recommendation").assertIsDisplayed()
        compose.onNodeWithTag("recommendation-reasons-$recipeId").assertDoesNotExist()
    }

    @Test fun noMatchesCanOpenPreferencesWithoutChangingSavedChoices() {
        val preferences = UserPreferences(time = "Under 10 min")
        val repository = InMemoryUserPreferencesRepository()
        runBlocking { repository.save(preferences) }
        val dependencies = AppDependencies.fixed(preferences = repository, startupRecommendationEnabled = true,
            localTimeProvider = { LocalTime.NOON })
        compose.setContent { CookingTheme { CookingApp(dependencies) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("startup-no-matches").fetchSemanticsNodes().isNotEmpty() }
        val image = compose.onNodeWithTag("startup-no-matches").captureToImage().asAndroidBitmap()
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "screenshots/no-recommendation.png").apply { parentFile!!.mkdirs() }
        output.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        compose.onNodeWithTag("startup-adjust-preferences").assertIsDisplayed().performClick()
        compose.onNodeWithTag("startup-no-matches").assertDoesNotExist()
        compose.onNodeWithText("Preferences", substring = false).assertExists()
        assertEquals(preferences, runBlocking { repository.get() })
    }

    @Test fun skipClosesPromptAndKeepsBrowseUsable() {
        val repository = InMemoryUserPreferencesRepository()
        val favorites = InMemoryFavoriteRepository()
        runBlocking { repository.save(UserPreferences(time = "Under 10 min")) }
        val dependencies = AppDependencies.fixed(preferences = repository, favorites = favorites, startupRecommendationEnabled = true)
        compose.setContent { CookingTheme { CookingApp(dependencies) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("startup-no-matches").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("startup-skip").assertIsDisplayed().performClick()
        compose.onNodeWithTag("startup-no-matches").assertDoesNotExist()
        compose.onNodeWithTag("nav-saved").performClick()
        compose.onNodeWithTag("saved-screen").assertExists()
        compose.onNodeWithTag("empty-state").assertIsDisplayed()
        compose.onNodeWithTag("recipe-search").assertDoesNotExist()
        compose.onNodeWithTag("saved-add-recipe").assertIsDisplayed().assertTextContains("Add to favorites").performClick()
        compose.onNodeWithTag("recipes-screen").assertExists()

        runBlocking { favorites.save(Recipe("demo-tomato-soup", "Garden tomato soup", rawInstructions = "Simmer the tomatoes."), null) }
        compose.onNodeWithTag("nav-saved").performClick()
        compose.onNodeWithTag("recipe-search").performTextReplacement("no matching dish")
        compose.onNodeWithTag("recipe-search").assertIsDisplayed()
        compose.onNodeWithTag("saved-add-recipe").assertIsDisplayed()
        compose.onNodeWithText("No matching saved recipes").assertExists()
        compose.onNodeWithTag("empty-state").assertDoesNotExist()
    }

    @Test fun startupSheetWaitsForLaunchAndOpensMatchingRecipe() {
        val repository = InMemoryUserPreferencesRepository()
        runBlocking { repository.save(UserPreferences(cuisines = setOf("Italian"))) }
        val dependencies = AppDependencies.fixed(preferences = repository, startupRecommendationEnabled = true,
            localTimeProvider = { LocalTime.of(7, 0) })
        val launching = mutableStateOf(true)
        compose.setContent { CookingTheme { AccountApp(dependencies, launching = launching.value) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("startup-recommendation").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("browse-recommendation-sheet").assertDoesNotExist()
        compose.runOnIdle { launching.value = false }

        val title = hasTestTag("browse-cover-title")
        val sheet = hasAnyAncestor(hasTestTag("browse-recommendation-sheet"))
        val result = compose.onNode(title and sheet)
        compose.waitUntil(10_000) { compose.onAllNodes(title and sheet).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("A recipe for you") and sheet).assertExists()
        compose.onNode(hasText("Italian", substring = true) and sheet).assertExists()
        val oldTitle = result.fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        compose.onNodeWithTag("browse-recommendation-sheet-open").performClick()
        compose.onNodeWithTag("recipe-detail-screen").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("browse-recommendation-sheet").assertDoesNotExist()
        compose.onNodeWithTag("recipe-search").assertIsDisplayed()
        compose.onNodeWithTag("home-ingredients").assertIsDisplayed()
        compose.onNodeWithTag("startup-no-matches").assertDoesNotExist()

        val imageIds = listOf("demo-tomato-soup", "demo-mushroom-pasta")
        val oldImageId = imageIds.single { id ->
            compose.onAllNodes(hasTestTag("recipe-image-button-$id") and hasAnyAncestor(hasTestTag("startup-recommendation")))
                .fetchSemanticsNodes().isNotEmpty()
        }
        val homeImage = hasTestTag("recipe-image-button-$oldImageId") and hasAnyAncestor(hasTestTag("startup-recommendation"))
        compose.onNode(homeImage).performClick()
        compose.onNodeWithTag("recipe-image-viewer-$oldImageId").assertIsDisplayed()
        compose.onNodeWithTag("recipe-image-close").performClick()

        compose.onNodeWithTag("browse-recommend-another").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(title and sheet).fetchSemanticsNodes().isNotEmpty() }
        val newTitle = result.fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        assertNotEquals(oldTitle, newTitle)
        val newImageId = imageIds.single { it != oldImageId }
        compose.onNode(hasTestTag("recipe-image-button-$newImageId") and sheet).performClick()
        compose.onNodeWithTag("recipe-image-viewer-$newImageId").assertIsDisplayed()
        compose.onNodeWithTag("recipe-image-zoom-in").performClick()
        compose.onNodeWithTag("recipe-image-viewport").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "150%"))
        compose.onNodeWithTag("recipe-image-close").performClick()
        compose.onNodeWithTag("browse-recommendation-sheet-close").performClick()
        compose.onNode(title).assertTextEquals(newTitle)
        compose.onNodeWithTag("startup-recommendation-open").performClick()
        compose.onNodeWithTag("recipe-detail-screen").assertIsDisplayed()
    }

    @Test fun initialRecommendationUsesTheConfirmedPreferences() {
        val repository = InMemoryUserPreferencesRepository()
        val dependencies = AppDependencies.fixed(preferences = repository, startupRecommendationEnabled = true,
            localTimeProvider = { LocalTime.of(7, 0) })
        val settingUp = mutableStateOf(true)
        val confirmed: suspend () -> Unit = { settingUp.value = false }
        compose.setContent {
            CookingTheme { CookingApp(dependencies, completePreferenceSetup = confirmed.takeIf { settingUp.value }) }
        }
        compose.onNodeWithTag("browse-recommendation-sheet").assertDoesNotExist()
        compose.onNodeWithText("30–60 min").performClick()
        compose.onNodeWithTag("preferences-save").performClick()
        val recommendation = hasText("Lemon chicken bowl") and hasAnyAncestor(hasTestTag("browse-recommendation-sheet"))
        compose.waitUntil(10_000) { compose.onAllNodes(recommendation).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("30–60 min", runBlocking { repository.get().time })
    }
}
