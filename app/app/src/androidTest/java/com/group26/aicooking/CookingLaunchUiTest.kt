package com.group26.aicooking

import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.group26.aicooking.account.AccountApp
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.startup.CookingLaunch
import com.group26.aicooking.ui.theme.CookingTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class CookingLaunchUiTest {
    @get:Rule val compose = createComposeRule(effectContext = object : MotionDurationScale {
        override val scaleFactor = 1f
    })

    @Test fun readyRecipesAreRevealedOnlyAfterTheAnimationFinishes() {
        launchRecipes(CompletableDeferred(Unit))

        compose.onNodeWithTag("recipes-screen", useUnmergedTree = true).assert(recipeStatus("Recipes loaded"))
        compose.mainClock.advanceTimeBy(1_360)
        compose.onNodeWithTag("launch-animation").assertIsDisplayed()
        compose.onNodeWithText("A Different Way to Cook").assertIsDisplayed()
        compose.onNodeWithTag("recipes-screen").assertDoesNotExist()

        compose.mainClock.advanceTimeBy(160)
        compose.onNodeWithTag("launch-animation").assertDoesNotExist()
        compose.onNodeWithTag("recipes-screen").assertIsDisplayed()
        compose.onNodeWithTag("recipes-screen").assert(recipeStatus("Recipes loaded"))
    }

    @Test fun pendingRecipesContinueLoadingAfterTheAnimationFinishes() {
        val ready = CompletableDeferred<Unit>()
        launchRecipes(ready)

        compose.onNodeWithTag("launch-animation").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(1_520)
        compose.onNodeWithTag("launch-animation").assertDoesNotExist()
        compose.onNodeWithTag("recipes-screen").assert(recipeStatus("Loading recipes"))

        ready.complete(Unit)
        compose.mainClock.autoAdvance = true
        compose.waitUntilAtLeastOneExists(hasTestTag("recipes-screen") and recipeStatus("Recipes loaded"), 5_000)
    }

    private fun launchRecipes(ready: CompletableDeferred<Unit>) {
        val started = CompletableDeferred<Unit>()
        val demo = DemoRecipeDataSource()
        val source = object : RecipeDataSource by demo {
            override suspend fun getRecipes(query: String, category: String) = demo.getRecipes(query, category).also {
                started.complete(Unit)
                ready.await()
            }
        }
        val dependencies = AppDependencies.fixed(recipes = source)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CookingTheme {
                CookingLaunch(playAnimation = true) { launching -> AccountApp(dependencies, launching) }
            }
        }
        compose.mainClock.advanceTimeBy(160)
        compose.waitUntil(5_000) { started.isCompleted }
    }

    private fun recipeStatus(status: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, status)
}
