package com.group26.aicooking

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.ai.ExtractedIngredient
import com.group26.aicooking.domain.model.MissingIngredientMatch
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.SpecialRequirement
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.cooking.LiveCookingRoute
import com.group26.aicooking.ui.cooking.CookingSourceMenu
import com.group26.aicooking.ui.AppPage
import com.group26.aicooking.ui.components.ExpandableRecipeImage
import com.group26.aicooking.ui.components.RecipeSearchField
import com.group26.aicooking.ui.prototype.OriginalStep
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview
import com.group26.aicooking.ui.prototype.ReviewedStepSource
import com.group26.aicooking.ui.prototype.ValueOrigin
import com.group26.aicooking.ui.theme.CookingTheme
import com.group26.aicooking.ui.whatcanicook.IngredientCandidateDraft
import com.group26.aicooking.ui.whatcanicook.IngredientMessage
import com.group26.aicooking.ui.whatcanicook.IngredientSearchConditions
import com.group26.aicooking.ui.whatcanicook.IngredientSearchOrigin
import com.group26.aicooking.ui.whatcanicook.IngredientsEvent
import com.group26.aicooking.ui.whatcanicook.IngredientsUiState
import com.group26.aicooking.ui.whatcanicook.WhatCanICookScreen
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale

@Suppress("DEPRECATION")
class LocalizedCookingActionsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun englishShowsAndRunsIngredientAndCookingActions() = exerciseActions(Locale.ENGLISH,
        Labels("Confirm and find recipes", "Add to ingredients", "Done · next step", "Finish cooking", "Previous step",
            "Have you finished the final step?", "This will end the cooking session.",
            "Say yes or confirm to continue, or no or cancel to stay.",
            "Saved conditions: Cuisines: Italian; Time: 10–30 min; Dietary choices: Vegetarian; Flavor: Salty; Difficulty: Beginner",
            "This search · Italian · Under 30 min", "garlic", "Edit your search conditions or try a different description.",
            "Not applied to these results: Saved category: Vegetarian; Saved region: Italian; Required ingredients: garlic; Excluded ingredients: tomato; Other dietary choices: alcohol free, vegan",
            "Italian does not match your saved cuisines. Adjust or clear this search's conditions.",
            "Unknown cuisine is unavailable in the recipe catalogue. Adjust or clear this search's conditions.",
            "User set · User added · no original sentence"))

    @Test fun chineseShowsAndRunsIngredientAndCookingActions() = exerciseActions(Locale.SIMPLIFIED_CHINESE,
        Labels("确认并查找菜谱", "添加到食材列表", "完成，下一步", "完成烹饪", "上一步",
            "最后一步已经完成了吗？", "确认后将结束本次烹饪。", "说“确认”继续，说“取消”留在当前步骤。",
            "已保存的条件：菜系：意大利菜；耗时：10–30 分钟；饮食偏好：素食；口味：咸；难度：入门",
            "本次搜索 · 意大利菜 · 最多 30 分钟", "大蒜", "请修改本次搜索条件，或换一种描述再试。",
            "未应用于这些结果：已保存的类别：素食；已保存的地区：意大利菜；必须包含的食材：大蒜；排除的食材：番茄；其他饮食条件：不含酒精、纯素",
            "“意大利菜”与已保存的菜系偏好冲突。请修改或清除本次搜索条件。",
            "菜谱库暂不支持“Unknown cuisine”。请修改或清除本次搜索条件。",
            "用户设置 · 你添加的步骤 · 无原始文字"))

    private data class Labels(val findRecipes: String, val addIngredients: String, val completeStep: String,
        val finishCooking: String, val previousStep: String, val finalQuestion: String, val confirmationHint: String,
        val voiceConfirmationHint: String, val savedConditions: String, val temporaryConditions: String,
        val missingIngredient: String, val noMatches: String, val unapplied: String,
        val cuisineConflict: String, val cuisineUnavailable: String, val addedStepSource: String)

    private fun exerciseActions(locale: Locale, labels: Labels) {
        val dependencies = AppDependencies.fixed()
        val cooking = CookingViewModel(dependencies.ai)
        val discoveryEnabled = mutableStateOf(true)
        val discoveryResults = mutableStateOf<List<MissingIngredientMatch>?>(null)
        val ingredientMessage = mutableStateOf<IngredientMessage?>(null)
        val cookingVisible = mutableStateOf(false)
        val confirmed = mutableListOf<IngredientsEvent.ConfirmCandidates>()
        val draft = IngredientCandidateDraft("offline-ingredients", 0, 0, listOf(ExtractedIngredient("Tomato", "Tomato")))
        val conditions = IngredientSearchConditions(minutes = 30, inclusive = locale.language == "zh", cuisine = "Italian")
        val preferences = UserPreferences(time = "10–30 min", cuisines = setOf("Italian"), diets = setOf("Vegetarian"),
            flavors = setOf("Salty"), difficulties = setOf("Beginner"), defaultCategory = "Vegetarian", defaultArea = "Italian",
            requiredIngredients = listOf("garlic"), excludedIngredients = listOf("tomato"),
            specialRequirements = setOf(SpecialRequirement.ALCOHOL_FREE, SpecialRequirement.VEGAN))
        val match = MissingIngredientMatch(RecipePreview("offline-match", "Tomato soup"),
            listOf("garlic"), 1, 2, listOf("tomato"))
        val recipe = Recipe("offline-recipe", "Tomato soup", steps = listOf(
            Step("prepare", "Cut the tomato.", instructionZh = "切好番茄。"),
            Step("serve", "Serve the soup.", instructionZh = "盛出汤。")))
        val addedStep = ReviewedStepSource(null, ValueOrigin.USER_SET, ValueOrigin.ORIGINAL, ValueOrigin.ORIGINAL)
        val originalStep = ReviewedStepSource(
            OriginalStep(recipe.steps[1], "Source lines 7–8 · p7", originalQuote = "Serve the soup."),
            ValueOrigin.ORIGINAL, ValueOrigin.ORIGINAL, ValueOrigin.ORIGINAL)
        val preview = ReviewedRecipePreview("offline-preview", recipe, "Fixture", "1", "",
            mapOf("prepare" to addedStep, "serve" to originalStep))
        val previousConfiguration = Configuration(compose.activity.resources.configuration)

        try {
            applyConfiguration(Configuration(previousConfiguration).apply { setLocale(locale) })
            compose.waitUntil(10_000) {
                runCatching { compose.activity.resources.configuration.locales[0]?.language == locale.language }.getOrDefault(false)
            }
            compose.runOnUiThread {
                compose.activity.setContent {
                    CookingTheme {
                        if (cookingVisible.value) AppPage("cooking/preview", {}, {},
                            actions = { CookingSourceMenu(cooking.state.collectAsState().value) }) {
                            LiveCookingRoute(cooking, dependencies)
                        }
                        else key(discoveryEnabled.value) {
                            val results = discoveryResults.value
                            WhatCanICookScreen(IngredientsUiState(
                                candidates = draft.takeIf { results == null },
                                discoveryEnabled = discoveryEnabled.value,
                                searchConditions = conditions,
                                savedPreferences = preferences,
                                message = ingredientMessage.value,
                                searchOrigin = if (results == null) IngredientSearchOrigin.MANUAL else IngredientSearchOrigin.DISCOVERY,
                                appliedCuisines = listOf("Italian"),
                                results = results,
                            ), onEvent = { event ->
                                if (event is IngredientsEvent.ConfirmCandidates) {
                                    confirmed += event
                                    if (discoveryEnabled.value) discoveryResults.value = listOf(match)
                                }
                            }, onRecipe = {})
                        }
                    }
                }
            }

            compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-preferences"))
            compose.onNodeWithTag("ingredient-preferences").assertTextEquals(labels.savedConditions)
            compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-search-conditions"))
            compose.onNodeWithTag("ingredient-search-conditions").assertTextEquals(labels.temporaryConditions)
            compose.onNodeWithTag("ingredient-discovery-open").performClick()
            compose.scrollToNode("ingredient-discovery-list", hasTestTag("confirm-candidates"))
            compose.onNodeWithTag("confirm-candidates").assertTextEquals(labels.findRecipes).performClick()
            compose.scrollToNode("ingredient-discovery-list", hasTestTag("ingredient-discovery-conditions"))
            compose.onNodeWithTag("ingredient-discovery-conditions").assertTextEquals(labels.temporaryConditions)
            compose.scrollToNode("ingredient-discovery-list", hasText(labels.unapplied))
            compose.onNodeWithText(labels.unapplied).assertIsDisplayed()
            compose.scrollToNode("ingredient-discovery-list", hasTestTag("missing-ingredients-offline-match"))
            val chinese = locale.language == Locale.CHINESE.language
            compose.onNodeWithTag("available-ingredients-offline-match")
                .assertTextEquals(if (chinese) "已有 1 项" else "1 on hand")
            compose.onNodeWithTag("missing-ingredients-offline-match")
                .assertTextEquals(if (chinese) "缺 1 项" else "1 missing").performClick()
            compose.scrollToNode("ingredient-discovery-list", hasTestTag("missing-list-offline-match"))
            compose.onNodeWithTag("missing-list-offline-match").assertTextContains(labels.missingIngredient)
            compose.runOnIdle { discoveryResults.value = emptyList() }
            compose.scrollToNode("ingredient-discovery-list", hasText(labels.noMatches))
            compose.onNodeWithText(labels.noMatches).assertIsDisplayed()
            compose.runOnIdle { ingredientMessage.value = IngredientMessage.CuisineConflict("Italian", supportedByCatalogue = true) }
            compose.scrollToNode("ingredient-discovery-list", hasText(labels.cuisineConflict))
            compose.onNodeWithText(labels.cuisineConflict).assertIsDisplayed()
            compose.runOnIdle { ingredientMessage.value = IngredientMessage.CuisineConflict("Unknown cuisine", supportedByCatalogue = false) }
            compose.scrollToNode("ingredient-discovery-list", hasText(labels.cuisineUnavailable))
            compose.onNodeWithText(labels.cuisineUnavailable).assertIsDisplayed()
            compose.onNodeWithTag("ingredient-discovery-close").performClick()
            compose.runOnIdle {
                discoveryEnabled.value = false
                discoveryResults.value = null
                ingredientMessage.value = IngredientMessage.Resource(R.string.ingredients_preferences_changed)
            }
            val preferencesChanged = if (chinese)
                "偏好已修改，已添加的食材会保留。点击“查找菜谱”应用新偏好。"
            else "Preferences changed. Your ingredients are kept. Tap Find recipes to apply."
            compose.scrollToNode("ingredients-screen", hasText(preferencesChanged))
            compose.onNodeWithText(preferencesChanged).assertIsDisplayed()
            compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-assistant-toggle"))
            compose.onNodeWithTag("ingredient-assistant-toggle").performClick()
            compose.scrollToNode("ingredients-screen", hasTestTag("confirm-candidates"))
            compose.onNodeWithTag("confirm-candidates").assertTextEquals(labels.addIngredients).performClick()
            compose.runOnIdle {
                assertEquals(List(2) { IngredientsEvent.ConfirmCandidates(draft.id, draft.revision) }, confirmed)
                cooking.acceptPreview(preview)
                cookingVisible.value = true
            }

            compose.openCookingSource()
            compose.onNodeWithTag("cooking-source").assertTextEquals(labels.addedStepSource)
            compose.onNodeWithTag("cooking-source-close").performClick()
            compose.onNodeWithTag("complete-step").assertTextEquals(labels.completeStep).performClick()
            compose.onNodeWithTag("step-confirmation-footer").assertDoesNotExist()
            compose.onNodeWithTag("previous-step").assertTextEquals(labels.previousStep)
            compose.openCookingSource()
            compose.onNodeWithTag("cooking-source")
                .assertTextContains(if (chinese) "来源第 7–8 行 · p7" else "Source lines 7–8 · p7", substring = true)
            val originalQuote = if (chinese) "原文：“Serve the soup.”" else "From the original: “Serve the soup.”"
            compose.onNodeWithTag("cooking-source-content").performScrollToNode(hasText(originalQuote))
            compose.onNodeWithText(originalQuote).assertIsDisplayed()
            compose.onNodeWithTag("cooking-source-close").performClick()
            compose.onNodeWithTag("complete-step").assertTextEquals(labels.finishCooking).performClick()
            compose.onNodeWithText(labels.finalQuestion).assertIsDisplayed()
            compose.onNodeWithText(labels.confirmationHint).assertIsDisplayed()
            compose.onNodeWithText(labels.voiceConfirmationHint).assertIsDisplayed()
            compose.onNodeWithTag("cooking-confirm-action").assertTextEquals(labels.finishCooking).performClick()
            compose.runOnIdle { assertTrue(cooking.state.value.completed) }
        } finally {
            compose.runOnIdle { cooking.viewModelScope.cancel() }
            applyConfiguration(previousConfiguration)
        }
    }

    @Test fun chineseSearchAndImageControlsExposeLocalizedDescriptions() {
        val previousConfiguration = Configuration(compose.activity.resources.configuration)
        try {
            applyConfiguration(Configuration(previousConfiguration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) })
            compose.waitUntil(10_000) {
                runCatching { compose.activity.resources.configuration.locales[0]?.language == "zh" }.getOrDefault(false)
            }
            val recipe = Recipe("demo-test", "My soup")
            compose.runOnUiThread {
                compose.activity.setContent {
                    CookingTheme {
                        Column {
                            RecipeSearchField("", {})
                            ExpandableRecipeImage(recipe, Modifier.size(160.dp))
                        }
                    }
                }
            }
            compose.onNodeWithTag("recipe-search").assertContentDescriptionEquals("搜索食谱")
            compose.onNodeWithTag("recipe-image-button-demo-test").performClick()
            compose.onNodeWithTag("recipe-image-zoom-in").performClick()
            compose.onNodeWithTag("recipe-image-zoom-out").assertContentDescriptionEquals("缩小").performClick()
        } finally {
            applyConfiguration(previousConfiguration)
        }
    }

    private fun applyConfiguration(configuration: Configuration) {
        compose.runOnUiThread {
            val resources = compose.activity.resources
            resources.updateConfiguration(configuration, resources.displayMetrics)
        }
    }
}
