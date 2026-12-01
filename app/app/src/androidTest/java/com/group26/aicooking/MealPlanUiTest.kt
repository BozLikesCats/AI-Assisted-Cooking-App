package com.group26.aicooking

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.domain.model.PersonalRecipe
import com.group26.aicooking.domain.model.SavedRecipe
import com.group26.aicooking.domain.model.asPersonalContent
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class MealPlanUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            previous = AppDependencyProvider.current()
            val dependencies = AppDependencies.fixed()
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val original = DemoRecipeDataSource.recipes.first { it.id == "demo-tomato-soup" }
            val personal = original.copy(id = "personal-meal-soup", title = "Sunday tomato soup",
                ingredients = original.ingredients.mapIndexed { index, ingredient ->
                    if (index == 0) ingredient.copy(id = "ingredient-$index", amount = "5")
                    else ingredient.copy(id = "ingredient-$index")
                }).asPersonalContent()
            runBlocking {
                val pasta = DemoRecipeDataSource.recipes.first { it.id == "demo-mushroom-pasta" }
                dependencies.createFavoriteRepository(context).save(pasta, null)
                dependencies.createPersonalRepository(context).save(PersonalRecipe(personal, SavedRecipe(original, 0)), create = true)
            }
            AppDependencyProvider.installForTests(dependencies)
        }
        override fun after() { AppDependencyProvider.installForTests(previous) }
    }).around(compose)

    private fun openPicker(meal: String) {
        compose.scrollToNode("meal-plan-screen", hasTestTag("meal-slot-$meal"))
        compose.onNodeWithTag("meal-slot-$meal").performClick()
    }

    private fun chooseRecipe(id: String) {
        val choice = hasTestTag("meal-pick-$id")
        compose.waitUntilAtLeastOneExists(choice, 10_000)
        compose.scrollToNode("meal-recipe-picker", choice)
        compose.onNode(choice).performClick()
        compose.onNodeWithTag("meal-plan-confirm").performClick()
    }

    private fun assertMushrooms(amount: String) {
        compose.scrollToNode("meal-plan-screen", hasTestTag("meal-plan-groceries"))
        compose.onNodeWithTag("meal-plan-groceries").performClick()
        compose.scrollToNode("meal-groceries-screen", hasTestTag("meal-grocery-mushroom"))
        compose.onNode(hasText(amount) and hasAnyAncestor(hasTestTag("meal-grocery-mushroom")), useUnmergedTree = true)
            .assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
    }

    @Test fun emptyPersonalAndSavedSourcesShowArtworkDescriptionsAndAnAddActionForEveryMeal() {
        val dependencies = AppDependencyProvider.current()
        runBlocking {
            dependencies.createFavoriteRepository(compose.activity).remove("demo-mushroom-pasta")
            dependencies.createPersonalRepository(compose.activity).remove("personal-meal-soup")
        }
        for (meal in listOf("BREAKFAST", "LUNCH", "DINNER")) {
            for ((source, label) in listOf("personal" to R.string.personal_add_recipe, "saved" to R.string.saved_add_recipe)) {
                compose.waitUntilAtLeastOneExists(hasTestTag("open-meal-plan"), 10_000)
                compose.onNodeWithTag("open-meal-plan").performClick()
                compose.onNodeWithTag("meal-plan-day-0").performClick()
                openPicker(meal)
                compose.onNodeWithTag("meal-source-$source").performClick()
                compose.waitUntilAtLeastOneExists(hasTestTag("empty-state-illustration"), 10_000)
                compose.onNodeWithTag("empty-state-illustration").assertIsDisplayed()
                val personalSource = source == "personal"
                compose.onNodeWithTag("empty-state-title").assertIsDisplayed().assertTextEquals(
                    compose.activity.getString(if (personalSource) R.string.personal_empty else R.string.saved_empty))
                compose.onNodeWithTag("empty-state-message").assertIsDisplayed().assertTextEquals(
                    compose.activity.getString(if (personalSource) R.string.personal_empty_help else R.string.saved_empty_hint))
                compose.onNodeWithTag("recipe-search").assertDoesNotExist()
                compose.onNodeWithTag("meal-add-recipe").assertIsDisplayed().assertIsEnabled()
                    .assertTextContains(compose.activity.getString(label)).performClick()
                compose.waitUntil(10_000) {
                    runCatching { compose.onNodeWithTag("recipes-screen").assertIsDisplayed() }.isSuccess
                }
                compose.onNodeWithTag("recipes-screen").assertIsDisplayed()
            }
        }
    }

    @Test fun repeatsARecipeAcrossDaysAndRecalculatesAfterRemoval() {
        compose.onNodeWithTag("open-meal-plan").assertIsDisplayed().performClick()
        compose.onNodeWithTag("meal-plan-screen").assertIsDisplayed()
        compose.onNodeWithTag("meal-plan-day-0").performClick()
        openPicker("LUNCH")
        compose.onNodeWithTag("meal-source-personal").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("meal-pick-personal-meal-soup"), 10_000)
        compose.onNodeWithTag("meal-pick-demo-mushroom-pasta").assertDoesNotExist()
        compose.onNodeWithTag("recipe-search").performTextReplacement("mushroom")
        compose.hideKeyboard()
        compose.onNodeWithText("No matching personal recipes").assertIsDisplayed()
        compose.onNodeWithTag("meal-source-saved").performClick()
        compose.onNodeWithTag("recipe-search").assertTextContains("mushroom")
        chooseRecipe("demo-mushroom-pasta")

        compose.onNodeWithTag("meal-plan-day-1").performClick()
        openPicker("DINNER")
        compose.onNodeWithTag("meal-source-saved").performClick()
        compose.onNodeWithTag("meal-pick-demo-lemon-chicken").assertDoesNotExist()
        chooseRecipe("demo-mushroom-pasta")
        assertMushrooms("400 g")

        compose.onNodeWithTag("meal-plan-day-0").performClick()
        compose.onNodeWithTag("meal-remove-LUNCH").performClick()
        compose.onNodeWithTag("meal-plan-confirm").performClick()
        assertMushrooms("200 g")

        compose.onNodeWithTag("meal-plan-day-1").performClick()
        compose.onNodeWithTag("meal-change-DINNER").performClick()
        compose.onNodeWithTag("meal-source-personal").performClick()
        compose.onNodeWithTag("recipe-search").performTextReplacement("Garden tomato soup")
        compose.hideKeyboard()
        chooseRecipe("personal-meal-soup")
        compose.onNodeWithText("Sunday tomato soup").assertIsDisplayed()
        compose.scrollToNode("meal-plan-screen", hasTestTag("meal-plan-groceries"))
        compose.onNodeWithTag("meal-plan-groceries").performClick()
        compose.scrollToNode("meal-groceries-screen", hasTestTag("meal-grocery-tomato"))
        compose.onNodeWithTag("meal-grocery-mushroom").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()

        compose.onNodeWithTag("meal-plan-next-week").performClick()
        compose.scrollToNode("meal-plan-screen", hasTestTag("meal-plan-groceries"))
        compose.onNodeWithTag("meal-plan-groceries").performClick()
        compose.onNodeWithTag("meal-grocery-tomato").assertDoesNotExist()
    }

    @Test fun recommendedRecipesCanBeScheduledFromThePicker() {
        compose.onNodeWithTag("open-meal-plan").performClick()
        openPicker("BREAKFAST")
        compose.onNodeWithTag("meal-source-recommended").assertIsSelected()
        chooseRecipe("demo-egg-toast")
        compose.onNodeWithTag("meal-change-BREAKFAST").assertIsDisplayed()
    }

    @Test fun recipeDetailSchedulesIntoTheSelectedMeal() {
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("loading-state").fetchSemanticsNodes().isEmpty() }
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        compose.scrollToNode("recipe-detail-screen", hasTestTag("recipe-schedule"))
        compose.onNodeWithTag("recipe-schedule").performClick()
        compose.onNodeWithTag("schedule-BREAKFAST").performClick()
        compose.onNodeWithTag("meal-plan-confirm").performClick()
        compose.onNodeWithTag("meal-change-BREAKFAST").assertIsDisplayed()
    }
}
