package com.group26.aicooking

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository
import com.group26.aicooking.data.remote.themealdb.*
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.recipe.RecipeEvent
import com.group26.aicooking.ui.recipe.RecipeViewModel
import com.group26.aicooking.ui.whatcanicook.IngredientsViewModel
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Same twenty source snapshots as JVM tests; real adapter/navigation, terminal HTTP interceptor. */
@RunWith(AndroidJUnit4::class)
class RecipeCoverageUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val preferences = UserPreferences(time = "10–30 min", diets = setOf("High protein"), flavors = setOf("Spicy"))
    private val lookups = AtomicInteger()
    private var changedId: String? = null
    private lateinit var client: OkHttpClient
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            previous = AppDependencyProvider.current()
            val fixture = InstrumentationRegistry.getInstrumentation().context.assets.open("themealdb/verified-recipes.json")
                .bufferedReader().use { it.readText() }
            val rows = Json.parseToJsonElement(fixture).jsonObject.getValue("meals").jsonArray
            client = OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url
                val endpoint = url.encodedPath.substringAfterLast('/')
                if (endpoint == "lookup.php") lookups.incrementAndGet()
                val selected = when (endpoint) {
                    "lookup.php" -> rows.filter { it.jsonObject.getValue("idMeal").jsonPrimitive.content == url.queryParameter("i") }
                    "filter.php" -> rows.filter { value ->
                        val row = value.jsonObject
                        val ingredient = url.queryParameter("i")?.replace('_', ' ')
                        if (ingredient != null) (1..20).any { row["strIngredient$it"]?.jsonPrimitive?.content.equals(ingredient, true) }
                        else row["strArea"]?.jsonPrimitive?.content == url.queryParameter("a")
                    }
                    "search.php" -> rows.filter { it.jsonObject.getValue("strMeal").jsonPrimitive.content.contains(url.queryParameter("s").orEmpty(), true) }
                    "list.php" -> emptyList()
                    else -> error("Unexpected fixture request: $endpoint")
                }
                val body = buildJsonObject { put("meals", JsonArray(selected.map { value ->
                    // Images are presentation-only and not requested by an offline device check.
                    val row = value.jsonObject + ("strMealThumb" to JsonNull)
                    JsonObject(if (row["idMeal"]?.jsonPrimitive?.content != changedId) row else row +
                        ("strInstructions" to JsonPrimitive(row.getValue("strInstructions").jsonPrimitive.content + " Changed.")))
                })) }
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Offline fixture")
                    .body(body.toString().toResponseBody("application/json".toMediaType())).build()
            }.build()
            val source = TheMealDbRecipeDataSource(TheMealDbServiceFactory.create(client = client))
            AppDependencyProvider.installForTests(AppDependencies.fixed(source, InMemoryUserPreferencesRepository(preferences)))
        }
        override fun after() {
            AppDependencyProvider.installForTests(previous)
            client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
        }
    }).around(compose)

    private fun browse() = ViewModelProvider(compose.activity)[RecipeViewModel::class.java]
    private fun ingredients() = ViewModelProvider(compose.activity)[IngredientsViewModel::class.java]
    private fun waitForBrowse() {
        compose.waitUntil(30_000) { browse().state.value.status == ContentStatus.READY }
        compose.waitForIdle()
    }
    private fun find() {
        compose.scrollToNode("ingredients-screen", hasTestTag("find-ingredient-recipes"))
        compose.onNodeWithTag("find-ingredient-recipes").performClick()
        compose.waitUntil(30_000) { ingredients().state.value.let { !it.loading && it.results != null } }
        compose.waitForIdle()
    }
    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val runId = checkNotNull(InstrumentationRegistry.getArguments().getString("runId"))
        require(runId.matches(Regex("[A-Za-z0-9_-]+")))
        val target = File(instrumentation.targetContext.filesDir, "screenshots/$runId/$name.png")
        target.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun browseUsesNewFactsAndPublisherFlavorWithoutChangingOriginalInstructions() {
        waitForBrowse()
        compose.runOnIdle {
            val state = browse().state.value
            assertEquals(listOf("themealdb-52837"), state.recipes.map { it.id })
            assertEquals(RecipeDataCoverage(17, 8, 5), state.dataCoverage)
        }
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-themealdb-52837"))
        compose.onNodeWithTag("nutrition-themealdb-52837", useUnmergedTree = true).assertTextEquals("Per serving: 510 kcal · 28g protein")
        compose.onNodeWithTag("flavor-themealdb-52837", useUnmergedTree = true).assertTextEquals("Flavor match: Spicy")
        capture("stage2-browse-new-facts")
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-themealdb-52837"))
        compose.onNodeWithTag("recipe-card-themealdb-52837").openRecipeDetails()
        compose.onNodeWithTag("detail-data-sources").assertDoesNotExist()
        compose.openRecipeSource()
        compose.onAllNodesWithTag("detail-data-source-link").assertCountEquals(1)
        compose.onNodeWithText("View original recipe").assertIsDisplayed()
    }

    @Test fun pantryKeepsIngredientOrderAndRechecksSavedTimeWithoutMoreLookups() {
        waitForBrowse(); compose.onNodeWithTag("nav-whatcanicook").performClick()
        for (name in listOf("butter", "olive oil")) {
            compose.scrollToNode("ingredients-screen", hasTestTag("ingredient-input"))
            compose.onNodeWithTag("ingredient-input").performTextReplacement(name)
            compose.onNodeWithTag("add-ingredient").performClick()
        }
        find()
        compose.runOnIdle { assertEquals(listOf("themealdb-52837"), ingredients().state.value.results!!.map { it.recipe.id }) }
        compose.runOnIdle { assertEquals(6, ingredients().state.value.unverifiedIngredientMatches["themealdb-52835"]!!.missingIngredientCount) }
        compose.scrollToNode("ingredients-screen", hasTestTag("missing-ingredients-themealdb-52835"))
        compose.onNodeWithTag("missing-ingredients-themealdb-52835").assertIsDisplayed().assertTextContains("6").performClick()
        compose.scrollToNode("ingredients-screen", hasTestTag("missing-list-themealdb-52835"))
        compose.onNodeWithTag("missing-list-themealdb-52835").assertTextEquals(
            *ingredients().state.value.unverifiedIngredientMatches["themealdb-52835"]!!.missingIngredients.toTypedArray())
        capture("stage2-pantry-new-facts")
        val before = lookups.get()
        compose.onNodeWithTag("nav-preferences").performClick()
        compose.scrollToNode("preferences-screen", hasText("Under 10 min")); compose.onNodeWithText("Under 10 min").performClick()
        compose.scrollToNode("preferences-screen", hasTestTag("preferences-save")); compose.onNodeWithTag("preferences-save").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle { assertNull(ingredients().state.value.results) }
        find()
        compose.runOnIdle {
            assertTrue(ingredients().state.value.results!!.isEmpty())
            assertEquals(listOf("butter", "olive oil"), ingredients().state.value.ingredients)
            assertEquals(before, lookups.get())
        }
    }

    @Test fun changedSourceShowsUnverifiedFactsInsteadOfKeepingOldNutrition() {
        waitForBrowse(); changedId = "52837"
        compose.runOnIdle { browse().onEvent(RecipeEvent.Refresh) }
        waitForBrowse()
        compose.runOnIdle {
            assertTrue(browse().state.value.recipes.isEmpty())
            assertTrue(browse().state.value.unverified.any { it.id == "themealdb-52837" })
        }
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-themealdb-52837"))
        compose.onNodeWithTag("nutrition-themealdb-52837", useUnmergedTree = true).assertTextEquals("Per-serving nutrition unavailable")
        capture("stage2-stale-source")
        compose.onNodeWithTag("recipe-card-themealdb-52837").openRecipeDetails()
        compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-time"))
        compose.onNodeWithTag("detail-time").assertTextEquals("Not available")
        compose.onNodeWithTag("detail-flavor-Spicy").assertDoesNotExist()
        compose.scrollToNode("recipe-detail-screen", hasTestTag("detail-nutrition-unavailable"))
        compose.onNodeWithTag("detail-nutrition-unavailable").assertIsDisplayed()
        compose.onNodeWithTag("detail-data-sources").assertDoesNotExist()
        compose.onNodeWithTag("detail-estimate-note").assertDoesNotExist()
        compose.openRecipeSource()
        compose.onNodeWithTag("detail-source").assertExists()
        compose.onAllNodesWithTag("detail-data-source-link").assertCountEquals(0)
    }
}
