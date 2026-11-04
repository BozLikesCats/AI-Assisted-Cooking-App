package com.group26.aicooking

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.group26.aicooking.data.demo.InMemoryFavoriteRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.*
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.recipe.RecipeEvent
import com.group26.aicooking.ui.recipe.RecipeViewModel
import com.group26.aicooking.ui.review.RecipeReviewViewModel
import com.group26.aicooking.ui.saved.FavoritesViewModel
import com.group26.aicooking.ui.whatcanicook.IngredientsViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.IOException

internal fun favoriteUiRecipe(id: String = "themealdb-90001") = Recipe(id, "Tomato soup", "Vegetarian", "Italian", null,
    ingredients = listOf(Ingredient("Tomato", "2")), rawInstructions = "Simmer tomatoes gently.\nServe the soup.",
    sourceUrl = "https://example.com/original-soup", support = RecipeSupport(estimatedTime = "10–30 min"))

internal class FavoriteUiSource : RecipeDataSource {
    var recipes = listOf(favoriteUiRecipe(), favoriteUiRecipe("themealdb-90002").copy(title = "Second soup"))
    var failDetails = false
    var detailCalls = 0
    var previewsOnly = false
    var detailGate: CompletableDeferred<Unit>? = null
    override suspend fun getRecipes(query: String, category: String) = recipes.filter { it.title.contains(query, true) }
        .map { if (previewsOnly) it.copy(ingredients = emptyList(), rawInstructions = null) else it }
    override suspend fun getRecipe(id: String): Recipe? {
        detailCalls++
        detailGate?.await()
        if (failDetails) throw IOException("Offline test source")
        return recipes.find { it.id == id }
    }
    private fun previews() = recipes.map { RecipePreview(it.id, it.title, category = it.category, cuisine = it.cuisine) }
    override suspend fun findByIngredient(ingredient: String) = previews()
    override suspend fun findByName(name: String) = previews()
    override suspend fun listAreas() = listOf("Italian", "Indian")
    override suspend fun findByArea(area: String) = previews().filter { it.cuisine == area }
}

@RunWith(AndroidJUnit4::class)
class FavoritesUiTest {
    private class Store(val memory: InMemoryFavoriteRepository = InMemoryFavoriteRepository()) : FavoriteRepository by memory {
        var failRead = false
        var failWrite = false
        var gate: CompletableDeferred<Unit>? = null
        override fun observeAll() = flow {
            if (failRead) throw IOException("Read failure")
            emitAll(memory.observeAll())
        }
        override suspend fun save(recipe: Recipe, source: RecipeSourceMetadata?): Boolean {
            gate?.await()
            if (failWrite) throw IOException("Write failure")
            return memory.save(recipe, source)
        }
    }
    private val source = FavoriteUiSource()
    private val store = Store()
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            previous = AppDependencyProvider.current()
            AppDependencyProvider.installForTests(AppDependencies.fixed(source, favorites = store))
        }
        override fun after() { AppDependencyProvider.installForTests(previous) }
    }).around(compose)
    private val vm get() = ViewModelProvider(compose.activity)[FavoritesViewModel::class.java]
    private val id = "themealdb-90001"
    private fun ready() {
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("nav-saved").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }
    private fun openBrowse() {
        ready()
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-$id"))
        compose.openRecipeDetails("recipe-card-$id")
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("favorite-$id").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun saved() { compose.onNodeWithTag("nav-saved").performClick(); compose.waitForIdle() }
    private fun waitFavorite(value: Boolean) = compose.waitUntil(5_000) { vm.state.value.isFavorite(id) == value }

    @Test fun browseHeartLoadsCompleteRecipeAndSyncsSavedAndDetailWithoutOpeningPreview() {
        ready()
        val recipes = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
        compose.runOnIdle {
            source.previewsOnly = true
            source.detailGate = CompletableDeferred()
            recipes.onEvent(RecipeEvent.Search("Tomato"))
        }
        compose.waitUntil(5_000) { recipes.state.value.recipes.singleOrNull()?.rawInstructions == null &&
            recipes.state.value.recipes.size == 1 }
        compose.scrollToNode("recipes-screen", hasTestTag("favorite-$id"))
        compose.onNodeWithTag("favorite-$id").assertIsOff().assertIsDisplayed().performClick()
        compose.onNodeWithTag("favorite-$id").assertIsNotEnabled().assertIsOff()
        compose.onNodeWithTag("recipe-preview-$id").assertDoesNotExist()
        compose.onNodeWithTag("recipe-detail-screen").assertDoesNotExist()
        compose.onNodeWithTag("recipe-image-viewer-$id").assertDoesNotExist()
        compose.runOnIdle { source.detailGate!!.complete(Unit) }
        waitFavorite(true)
        compose.onNodeWithTag("favorite-$id").assertIsOn()
        assertEquals(1, source.detailCalls)
        val original = runBlocking { store.getById(id)!! }
        assertEquals(favoriteUiRecipe().ingredients, original.recipe.ingredients)
        assertEquals(favoriteUiRecipe().rawInstructions, original.source!!.rawText)
        assertEquals(2, original.recipe.steps.size)
        compose.activityRule.scenario.recreate()
        compose.scrollToNode("recipes-screen", hasTestTag("favorite-$id"))
        compose.onNodeWithTag("favorite-$id").assertIsOn()
        saved()
        compose.onNodeWithTag("favorite-$id").assertIsOn().performClick()
        waitFavorite(false)
        compose.onNodeWithTag("nav-recipes").performClick()
        compose.scrollToNode("recipes-screen", hasTestTag("favorite-$id"))
        compose.onNodeWithTag("favorite-$id").assertIsOff()
        compose.onNodeWithText("Undo").performClick()
        waitFavorite(true)
        assertEquals(original, runBlocking { store.getById(id) })
        compose.openRecipeDetails("recipe-card-$id")
        compose.onNodeWithTag("favorite-$id").assertIsOn().performClick()
        waitFavorite(false)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.scrollToNode("recipes-screen", hasTestTag("favorite-$id"))
        compose.onNodeWithTag("favorite-$id").assertIsOff()
    }

    @Test fun addRemoveUndoAndPreferencesKeepTheSameCollectionAfterRecreation() {
        openBrowse()
        compose.onNodeWithTag("favorite-$id").assertIsOff()
            .assertContentDescriptionEquals("Save Tomato soup")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Not saved"))
            .performClick()
        waitFavorite(true)
        compose.onNodeWithTag("favorite-$id").assertIsOn()
            .assertContentDescriptionEquals("Remove Tomato soup from saved recipes")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Saved"))
        compose.onNodeWithTag("recipe-more-options").performClick()
        compose.onNodeWithTag("recipe-source-menu-item").performClick()
        compose.onNodeWithTag("recipe-source-dialog").assertIsDisplayed()
        compose.onNodeWithTag("recipe-source-close").performClick()
        compose.onNodeWithContentDescription("Back").performClick(); saved()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("recipe-card-$id").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        compose.waitUntil(10_000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        compose.onNodeWithTag("favorite-$id").assertIsOn().assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        compose.waitUntil(10_000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
        compose.onNodeWithTag("favorite-$id").performClick(); waitFavorite(false)
        compose.onNodeWithText("No saved recipes yet").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick(); waitFavorite(true)
        compose.onNodeWithTag("nav-preferences").performClick()
        compose.scrollToNode("preferences-screen", hasText("Under 10 min"))
        compose.onNodeWithText("Under 10 min").performClick()
        compose.scrollToNode("preferences-screen", hasText("Save preferences"))
        compose.onNodeWithText("Save preferences").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("recipe-card-$id").assertIsDisplayed()
        assertEquals(1, vm.state.value.recipes.size)
    }

    @Test fun offlineSavedVersionFlowsThroughEditedReviewAndCompletionSavesOriginal() {
        val original = RecipeSourceInput.fromRecipe(favoriteUiRecipe())
        runBlocking { store.save(original.recipe, original.metadata()) }
        ready()
        source.recipes = source.recipes.map { it.copy(title = "Changed in catalogue", rawInstructions = "Different instructions.") }
        source.failDetails = true
        val lookups = source.detailCalls
        saved()
        compose.openRecipeDetails("recipe-card-$id")
        compose.onNodeWithTag("favorite-$id").assertIsOn().performClick(); waitFavorite(false)
        assertTrue(compose.onNodeWithText("Removed from saved recipes").fetchSemanticsNode().boundsInRoot.bottom <=
            compose.onNodeWithTag("start-cooking").fetchSemanticsNode().boundsInRoot.top)
        compose.onNodeWithTag("start-cooking").performClick()
        val review = ViewModelProvider(compose.activity)[RecipeReviewViewModel::class.java]
        compose.waitUntil(5_000) { review.state.value.steps.isNotEmpty() }
        val first = review.state.value.steps.first().stepId
        compose.scrollToNode("review-screen", hasTestTag("edit-$first"))
        compose.onNodeWithTag("edit-$first").performClick()
        compose.scrollToNode("review-screen", hasTestTag("instruction-$first"))
        compose.onNodeWithTag("instruction-$first").performTextReplacement("My edited instruction.")
        compose.hideKeyboard()
        compose.onNodeWithTag("confirm-review").performClick()
        val cooking = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
        assertEquals("My edited instruction.", cooking.state.value.recipe!!.steps.first().instruction)
        assertEquals(original.recipe, cooking.state.value.preview!!.originalRecipe)
        repeat(original.recipe.steps.size) {
            compose.onNodeWithTag("complete-step").performClick()
            compose.onNodeWithText("Confirm", useUnmergedTree = true).performClick()
        }
        compose.scrollToNode("cooking-screen", hasTestTag("completion-favorite"))
        compose.onNodeWithTag("completion-favorite").performClick(); waitFavorite(true)
        val saved = runBlocking { store.getById(id)!! }
        assertEquals(original.recipe, saved.recipe)
        assertEquals(original.metadata(), saved.source)
        assertEquals(lookups, source.detailCalls)
        assertTrue(cooking.state.value.completed)
    }

    @Test fun pendingSaveDisablesButtonAndFailedSaveHasRetry() {
        openBrowse()
        compose.runOnIdle { store.gate = CompletableDeferred(); store.failWrite = true }
        compose.onNodeWithTag("favorite-$id").performClick()
        compose.onNodeWithTag("favorite-$id").assertIsNotEnabled().assertIsOff()
        compose.runOnIdle { store.gate!!.complete(Unit) }
        compose.onNodeWithText("Could not save recipe").assertIsDisplayed()
        compose.onNodeWithTag("favorite-$id").assertIsOff().assertIsEnabled()
        compose.runOnIdle { store.failWrite = false }
        compose.onNodeWithText("Retry").performClick(); waitFavorite(true)
    }

    @Test fun failedReadIsNotAnEmptyCollectionAndDoesNotDeleteSavedRecipes() {
        runBlocking { store.save(favoriteUiRecipe(), null) }
        ready(); saved()
        compose.runOnIdle { store.failRead = true; vm.retryLoad() }
        compose.onNodeWithText("Your saved recipes have not been deleted.").assertIsDisplayed()
        compose.onNodeWithText("No saved recipes yet").assertDoesNotExist()
        compose.runOnIdle { store.failRead = false }
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithTag("recipe-card-$id").assertIsDisplayed()
        assertEquals(1, vm.state.value.recipes.size)
    }

    @Test fun ingredientsAndBrowseShareOneFavoriteAndTheSameRemoveState() {
        openBrowse()
        compose.onNodeWithTag("favorite-$id").performClick(); waitFavorite(true)
        val first = runBlocking { store.getById(id)!! }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("nav-whatcanicook").performClick()
        compose.toggleIngredientSuggestion("tomato")
        compose.scrollToNode("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        val ingredients = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java]
        compose.waitUntil(10_000) { !ingredients.state.value.loading && ingredients.state.value.results != null }
        compose.scrollToNode("ingredients-screen", hasText("Tomato soup"))
        compose.openRecipeDetails("recipe-card-$id")
        compose.onNodeWithTag("favorite-$id").assertIsOn()
        assertEquals(first, runBlocking { store.getById(id) })
        assertEquals(1, vm.state.value.recipes.size)
        compose.onNodeWithTag("favorite-$id").performClick(); waitFavorite(false)
        compose.onNodeWithContentDescription("Back").performClick(); saved()
        compose.onNodeWithText("No saved recipes yet").assertIsDisplayed()
    }
}
