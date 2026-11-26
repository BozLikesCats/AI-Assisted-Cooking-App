package com.group26.aicooking

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.group26.aicooking.ai.*
import com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.CookingApp
import com.group26.aicooking.ui.theme.CookingTheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import java.io.File
import java.util.Locale
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class TemporaryFlavorsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun englishDiscoveryEditsClearsAndExplicitlySavesTemporaryTastes() = exercise("en", "Save preferences", "Cancel")
    @Test fun chineseDiscoveryEditsClearsAndExplicitlySavesTemporaryTastes() = exercise("zh-CN", "保存偏好", "取消")

    @Suppress("DEPRECATION")
    private fun exercise(language: String, saveLabel: String, cancelLabel: String) {
        val chinese = language.startsWith("zh")
        val quote = if (chinese) "想吃辣一点" else "I want spicy food"
        val description = if (chinese) "有番茄，想吃辣一点。" else "I have tomato. I want spicy food."
        val fact = RecipeFactSource("https://example.com/recipe", "2026-11-26")
        val recipes = listOf("Sweet", "Spicy").map { flavor ->
            Recipe("flavor-$flavor", "$flavor tomato soup", cuisine = "Italian", minutes = 20,
                ingredients = listOf(Ingredient("Tomato"), Ingredient("Salt")),
                steps = listOf(Step("one", "Cook and serve.")), rawInstructions = "Cook and serve.",
                support = RecipeSupport(flavors = mapOf(flavor to fact), flavorAssessmentComplete = true))
        }
        val source = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String) = recipes
            override suspend fun findByIngredient(ingredient: String) = recipes.map { RecipePreview(it.id, it.title) }
        }
        val preferences = InMemoryUserPreferencesRepository()
        runBlocking { preferences.save(UserPreferences(flavors = setOf("Sweet"))) }
        val base = AppDependencies.fixed(recipes = source, preferences = preferences)
        val ai = object : AiGatewayClient by base.ai {
            override val ingredientPromptVersion = RECIPE_DISCOVERY_FLAVOR_PROMPT_VERSION + if (chinese) BILINGUAL_PROMPT_SUFFIX else ""
            override suspend fun extractIngredients(request: AiRequest): AiReply {
                val content = buildJsonObject {
                    putJsonArray("ingredients") { add(buildJsonObject {
                        put("name", if (chinese) "番茄" else "tomato")
                        put("quote", if (chinese) "有番茄" else "I have tomato")
                    }) }
                    put("timeLimit", JsonNull)
                    put("cuisine", JsonNull)
                    putJsonArray("unapplied") { }
                    putJsonArray("flavors") { add(buildJsonObject { put("name", "Spicy"); put("quote", quote) }) }
                }
                return AiReply(1, request.requestId, request.operation, request.promptVersion, request.context,
                    "fixed-model", "stop", content)
            }
        }
        val dependencies = AppDependencies(ai, base.modelSettings, false, base.createVoice, base.createCamera,
            source, { preferences }, base.createFavoriteRepository)
        var keyboard: SoftwareKeyboardController? = null
        val resources = compose.activity.resources
        val previousConfiguration = Configuration(resources.configuration)
        try {
            compose.runOnUiThread {
                val localized = Configuration(previousConfiguration).apply { setLocale(Locale.forLanguageTag(language)) }
                resources.updateConfiguration(localized, resources.displayMetrics)
                compose.activity.setContent {
                    keyboard = LocalSoftwareKeyboardController.current
                    CookingTheme { CookingApp(dependencies) }
                }
            }
            compose.onNodeWithTag("nav-whatcanicook").performClick()
            compose.onNodeWithTag("ingredient-discovery-open").performClick()
            scroll("ingredient-description")
            compose.onNodeWithTag("ingredient-description").performTextReplacement(description)
            compose.runOnIdle { keyboard?.hide() }
            scroll("extract-ingredients")
            compose.onNodeWithTag("extract-ingredients").performClick()
            scroll("temporary-flavor-Spicy")
            compose.onNodeWithTag("temporary-flavor-Spicy").assertIsSelected()
            scroll("temporary-flavor-source-Spicy")
            compose.onNodeWithTag("temporary-flavor-source-Spicy").assertTextContains(quote, substring = true)
            snapshot(language, "candidates")
            scroll("clear-draft-flavors")
            compose.onNodeWithTag("clear-draft-flavors").performClick()
            scroll("temporary-flavor-Spicy")
            compose.onNodeWithTag("temporary-flavor-Spicy").assertIsNotSelected().performClick()
            confirm()
            scroll("recommendation-reasons-flavor-Spicy")
            compose.onNodeWithTag("recommendation-reasons-flavor-Spicy").assertTextContains(
                if (chinese) "符合本次口味" else "Matches tastes for this search", substring = true)
            compose.onNodeWithTag("recommendation-reasons-flavor-Spicy").performScrollTo().assertIsDisplayed()
            snapshot(language, "results")
            assertEquals(setOf("Sweet"), runBlocking { preferences.get().flavors })

            scroll("clear-temporary-flavors")
            sheetNode("clear-temporary-flavors").performClick()
            scroll("recipe-card-flavor-Sweet")
            compose.onNodeWithTag("recipe-card-flavor-Sweet").assertIsDisplayed()
            assertEquals(setOf("Sweet"), runBlocking { preferences.get().flavors })
            scroll("edit-discovery-flavors")
            compose.onNodeWithTag("edit-discovery-flavors").performClick()
            scroll("temporary-flavor-Spicy")
            compose.onNodeWithTag("temporary-flavor-Spicy").performClick()
            confirm()
            scroll("save-temporary-flavors")
            sheetNode("save-temporary-flavors").performClick()
            compose.onNodeWithText(cancelLabel).performClick()
            assertEquals(setOf("Sweet"), runBlocking { preferences.get().flavors })
            sheetNode("save-temporary-flavors").performClick()
            compose.onNodeWithText(saveLabel).performClick()
            compose.waitUntil(10_000) { runBlocking { preferences.get().flavors } == setOf("Spicy") }
        } finally {
            compose.runOnIdle { resources.updateConfiguration(previousConfiguration, resources.displayMetrics) }
        }
    }

    private fun snapshot(language: String, stage: String) {
        compose.waitForIdle()
        val image = compose.onNodeWithTag("ingredient-discovery-sheet").captureToImage().asAndroidBitmap()
        val output = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "screenshots/temporary-flavors-$language-$stage.png").apply { parentFile!!.mkdirs() }
        output.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun sheetNode(tag: String) = compose.onNode(hasTestTag(tag) and hasAnyAncestor(hasTestTag("ingredient-discovery-sheet")))
    private fun scroll(tag: String) = compose.onNodeWithTag("ingredient-discovery-list").performScrollToNode(hasTestTag(tag))
    private fun confirm() {
        scroll("confirm-candidates")
        compose.onNodeWithTag("confirm-candidates").performClick()
    }
}
