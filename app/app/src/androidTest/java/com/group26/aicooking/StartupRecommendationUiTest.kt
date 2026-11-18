package com.group26.aicooking

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.ui.CookingApp
import com.group26.aicooking.ui.theme.CookingTheme
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StartupRecommendationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun noMatchesCanOpenPreferencesWithoutChangingSavedChoices() {
        val preferences = UserPreferences(time = "Under 10 min")
        val repository = InMemoryUserPreferencesRepository()
        runBlocking { repository.save(preferences) }
        val dependencies = AppDependencies.fixed(preferences = repository, startupRecommendationEnabled = true,
            localTimeProvider = { LocalTime.NOON })
        compose.setContent { CookingTheme { CookingApp(dependencies) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("startup-no-matches").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("startup-adjust-preferences").assertIsDisplayed().performClick()
        compose.onNodeWithTag("startup-no-matches").assertDoesNotExist()
        compose.onNodeWithText("Preferences", substring = false).assertExists()
        assertEquals(preferences, runBlocking { repository.get() })
    }

    @Test fun skipClosesPromptAndKeepsBrowseUsable() {
        val repository = InMemoryUserPreferencesRepository()
        runBlocking { repository.save(UserPreferences(time = "Under 10 min")) }
        val dependencies = AppDependencies.fixed(preferences = repository, startupRecommendationEnabled = true)
        compose.setContent { CookingTheme { CookingApp(dependencies) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("startup-no-matches").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("startup-skip").assertIsDisplayed().performClick()
        compose.onNodeWithTag("startup-no-matches").assertDoesNotExist()
        compose.onNodeWithTag("nav-saved").performClick()
        compose.onNodeWithTag("saved-screen").assertExists()
    }

    @Test fun unavailableBreakfastFallsBackToRecipeMatchingSavedCuisine() {
        val repository = InMemoryUserPreferencesRepository()
        runBlocking { repository.save(UserPreferences(cuisines = setOf("Italian"))) }
        val dependencies = AppDependencies.fixed(preferences = repository, startupRecommendationEnabled = true,
            localTimeProvider = { LocalTime.of(7, 0) })
        compose.setContent { CookingTheme { CookingApp(dependencies) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("startup-recommendation").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("A recipe for you").assertExists()
        compose.onNodeWithText("Cuisine: Italian").assertExists()
        compose.onNodeWithTag("startup-no-matches").assertDoesNotExist()
    }
}
