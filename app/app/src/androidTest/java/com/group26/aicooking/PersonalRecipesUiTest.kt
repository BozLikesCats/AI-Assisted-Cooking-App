package com.group26.aicooking

import android.graphics.Bitmap
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.ai.*
import com.group26.aicooking.ui.preparation.ChecklistGeneration
import com.group26.aicooking.ui.preparation.ChecklistGroup
import com.group26.aicooking.ui.preparation.PreparationChecklistViewModel
import androidx.lifecycle.ViewModelProvider
import com.group26.aicooking.ui.cooking.CookingViewModel
import com.group26.aicooking.ui.personal.PersonalRecipesViewModel
import com.group26.aicooking.ui.preferences.systemRegion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.awaitCancellation
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersonalRecipesUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var dependencies: AppDependencies
    private val checklistCalls = AtomicInteger()
    private var originalAppLocales: LocaleListCompat? = null
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            previous = AppDependencyProvider.current()
            dependencies = AppDependencies.fixed(checklist = {
                if (checklistCalls.incrementAndGet() == 1) awaitCancellation()
                val source = listOf(PreparationSourceReference("cut", "Dice three onions."))
                PreparationChecklistDraft(listOf(
                    PreparationSuggestion(PreparationTaskGroup.PREPARATION, PreparationAction.MEASURE,
                        "Measure three onions.", listOf("ingredient:0"), source, textZh = "量出三个洋葱。"),
                    PreparationSuggestion(PreparationTaskGroup.EQUIPMENT, PreparationAction.READY_TOOL,
                        "Set out a cutting board.", emptyList(), source, textZh = "准备一块砧板。"),
                    PreparationSuggestion(PreparationTaskGroup.PREPARATION, PreparationAction.CUT,
                        "Dice the onions carefully before cooking.", listOf("ingredient:0"), source,
                        textZh = "烹饪前把洋葱仔细切丁。")))
            })
            AppDependencyProvider.installForTests(dependencies)
        }
        override fun after() { AppDependencyProvider.installForTests(previous) }
    }).around(compose)

    @After fun restoreLanguage() {
        originalAppLocales?.let { locales -> compose.runOnIdle { AppCompatDelegate.setApplicationLocales(locales) } }
    }

    private fun capture(name: String) {
        val runId = InstrumentationRegistry.getArguments().getString("runId") ?: return
        require(runId.matches(Regex("[A-Za-z0-9_-]+")))
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.waitForIdle(300, 3_000)
        val file = File(instrumentation.targetContext.filesDir, "screenshots/$runId/preparation-$name.png")
        file.parentFile!!.mkdirs()
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val configuration = compose.activity.resources.configuration
        File(file.parentFile, "preparation-$name.json").writeText(JSONObject().put("runId", runId).put("frame", "real-route")
            .put("screenWidthDp", configuration.screenWidthDp).put("screenHeightDp", configuration.screenHeightDp)
            .put("fontScale", configuration.fontScale).put("language", configuration.locales[0].toLanguageTag()).toString())
    }

    private fun rows(): List<PersonalRecipe> = runBlocking {
        dependencies.createPersonalRepository(compose.activity).observeAll().first()
    }
    private fun editName(name: String) {
        compose.scrollToNode("personal-recipe-editor", hasTestTag("personal-name"))
        compose.onNodeWithTag("personal-name").performTextReplacement(name)
        compose.hideKeyboard()
    }
    private fun clickDetail(text: String) {
        compose.scrollToNode("recipe-detail-screen", hasText(text) and hasClickAction())
        compose.onNode(hasText(text) and hasClickAction()).performClick()
    }
    private fun saveAndWait(count: Int) {
        compose.onNodeWithTag("personal-save").assertIsDisplayed().assertIsEnabled().performClick()
        try { compose.waitUntil(5_000) { rows().size == count } }
        catch (e: AssertionError) {
            val state = ViewModelProvider(compose.activity)[PersonalRecipesViewModel::class.java].state.value
            throw AssertionError("Saved rows=${rows().map { it.recipe.title }}; editor=${state.editor?.title}, busy=${state.busy}, error=${state.error}", e)
        }
    }
    private fun openMyRecipes() {
        repeat(5) {
            if (compose.onAllNodesWithTag("nav-personal").fetchSemanticsNodes().isNotEmpty()) return@repeat
            compose.onNodeWithContentDescription("Back").performClick()
            compose.waitForIdle()
        }
        compose.onNodeWithTag("nav-personal").performClick()
        compose.onNodeWithTag("personal-recipes-screen").assertExists()
    }

    @Test fun cuisineRecommendationsRankSavedAndPersonalRecipes() {
        val favorites = dependencies.createFavoriteRepository(compose.activity)
        val personal = dependencies.createPersonalRepository(compose.activity)
        val preferences = dependencies.createPreferencesRepository(compose.activity)
        val savedPreferences = UserPreferences(cuisines = setOf("Egyptian"))
        fun recipe(id: String, cuisine: String) = Recipe(id, "Recipe $id", cuisine = cuisine,
            steps = listOf(Step("cook", "Cook until done.")))

        runBlocking {
            listOf("French", "French", " japanese ", "British", "Spanish", "Thai").forEachIndexed { index, cuisine ->
                favorites.save(recipe("favorite-$index", cuisine), null)
            }
            listOf("Japanese", "Japanese", "Greek").forEachIndexed { index, cuisine ->
                val original = recipe("original-$index", cuisine)
                val edited = original.copy(id = "personal-ranking-$index", title = "My recipe $index",
                    cuisine = cuisine.takeUnless { it == "Greek" }.orEmpty(),
                    steps = listOf(Step("cook", "Simmer on low heat."))).asPersonalContent()
                personal.save(PersonalRecipe(edited, SavedRecipe(original, 0)), create = true)
            }
            preferences.save(savedPreferences)
        }

        compose.onNodeWithTag("nav-preferences").performClick()
        compose.scrollToNode("preferences-screen", hasTestTag("cuisine-search"))
        val cuisineLabels = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
            .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text }
            .filter { it in PreferenceOptions.cuisines }
        val localCuisine = systemRegion(compose.activity)?.let(PreferenceOptions::cuisineForRegion)
        val historyOrder = listOf("Japanese", "French", "British", "Greek", "Spanish", "Thai")
        val recommendations = (listOfNotNull(localCuisine) + historyOrder).distinct().take(5)
        assertEquals((recommendations + "Egyptian").distinct(), cuisineLabels)
        compose.onNodeWithText("Japanese").assertIsOff()
        compose.onNodeWithText("Egyptian").assertIsOn()
        assertEquals(savedPreferences, runBlocking { preferences.get() })

        compose.onNodeWithTag("cuisine-search").performTextInput("Thai")
        compose.onNode(hasText("Thai") and SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState)).assertIsOff()
    }

    @Test fun createCopyRenameConflictSearchAndDeleteKeepOriginalSeparate() {
        openMyRecipes()
        compose.onNodeWithTag("empty-state").assertIsDisplayed()
        compose.onNodeWithTag("recipe-search").assertDoesNotExist()
        compose.onNodeWithTag("personal-add-recipe").assertIsDisplayed().assertTextContains("Add a recipe").performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("loading-state").fetchSemanticsNodes().isEmpty() }
        compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-demo-tomato-soup"))
        compose.openRecipeDetails("recipe-card-demo-tomato-soup")
        clickDetail("Create my version")
        editName("My soup A")
        compose.onNodeWithTag("personal-save").performClick()
        compose.scrollToNode("personal-recipe-editor", hasTestTag("personal-error"))
        compose.onNodeWithTag("personal-error").assertTextContains("Make at least one recipe change", substring = true)
        assertTrue(rows().isEmpty())
        compose.scrollToNode("personal-recipe-editor", hasTestTag("edit-soup-1"))
        compose.onNodeWithTag("edit-soup-1").performClick()
        compose.scrollToNode("personal-recipe-editor", hasTestTag("instruction-soup-1"))
        compose.onNodeWithTag("instruction-soup-1").performTextReplacement("Soften two onions slowly.")
        compose.hideKeyboard()
        compose.activityRule.scenario.recreate()
        editName("My soup A")
        saveAndWait(1)
        val first = rows().single()
        assertEquals("Soften two onions slowly.", first.recipe.steps.first().instruction)
        assertEquals("Garden tomato soup", first.original.recipe.title)
        assertTrue(runBlocking { dependencies.createFavoriteRepository(compose.activity).observeAll().first().isEmpty() })

        clickDetail("Save as a new recipe")
        editName("My soup B")
        saveAndWait(2)
        val second = rows().single { it.id != first.id }
        assertEquals("My soup B", second.recipe.title)
        assertEquals(first.original, second.original)
        openMyRecipes()
        compose.onNodeWithTag("recipe-category-filter").assertDoesNotExist()
        compose.onNodeWithTag("recipe-search").performTextReplacement("no matching dish")
        compose.hideKeyboard()
        compose.onNodeWithText("No matching personal recipes").assertExists()
        compose.onNodeWithTag("recipe-search").assertIsDisplayed()
        compose.onNodeWithTag("personal-add-recipe").assertIsDisplayed()
        compose.onNodeWithTag("recipe-search").performTextReplacement("My soup A")
        compose.hideKeyboard()
        compose.scrollToNode("personal-recipes-screen", hasTestTag("recipe-card-${first.id}"))
        compose.openRecipeDetails("recipe-card-${first.id}")
        clickDetail("Rename")
        editName("  my  SOUP b  ")
        assertEquals("my soup b", com.group26.aicooking.domain.model.normalizedPersonalName("  my  SOUP b  "))
        compose.onNodeWithTag("personal-save").performClick()
        assertEquals("Rename must preserve both saved recipes", setOf("My soup A", "My soup B"), rows().map { it.recipe.title }.toSet())
        compose.scrollToNode("personal-recipe-editor", hasTestTag("personal-error"))
        compose.onNodeWithTag("personal-error").assertTextContains("already exists", substring = true)
        compose.scrollToNode("personal-recipe-editor", hasTestTag("personal-name"))
        compose.onNodeWithTag("personal-name").assertTextContains("  my  SOUP b  ")
        assertEquals(setOf("My soup A", "My soup B"), rows().map { it.recipe.title }.toSet())
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Discard changes").performClick()
        clickDetail("Delete personal recipe")
        compose.onNodeWithTag("personal-delete-name").assertTextEquals("My soup A")
        compose.onNodeWithTag("personal-delete-confirm").assertTextEquals("Delete").performClick()
        compose.waitUntil(5_000) { rows().size == 1 }
        assertEquals(second.id, rows().single().id)
        assertTrue(runBlocking { dependencies.createFavoriteRepository(compose.activity).observeAll().first().isEmpty() })
    }

    @Test fun myRecipesCanCancelOrDeleteASpecificRecipeFromTheList() {
        val original = Recipe("delete-list-original", "Chicken casserole", ingredients = listOf(Ingredient("Tortilla", "1")),
            steps = listOf(Step("layer", "Arrange the tortillas.")), rawInstructions = "Arrange the tortillas.")
        fun personalVersion(id: String, title: String, amount: String) = PersonalRecipe(
            original.copy(id = id, title = title, ingredients = listOf(Ingredient("Tortilla", amount, "tortilla"))).asPersonalContent(),
            SavedRecipe(original, 0))
        val target = personalVersion("personal-delete-target", "Chicken Enchilada Casserole", "2")
        val other = personalVersion("personal-delete-other", "Weekend casserole", "3")
        val personal = dependencies.createPersonalRepository(compose.activity)
        val favorites = dependencies.createFavoriteRepository(compose.activity)
        runBlocking {
            personal.save(target, true)
            personal.save(other, true)
            favorites.save(original, null)
        }

        openMyRecipes()
        compose.onNodeWithTag("recipe-search").performTextReplacement(original.title)
        compose.hideKeyboard()
        val deleteTag = "personal-delete-${target.id}"
        compose.scrollToNode("personal-recipes-screen", hasTestTag(deleteTag))
        val delete = compose.onNodeWithTag(deleteTag).assertContentDescriptionEquals("Delete ${target.recipe.title}")
        delete.performTouchInput { click(center) }
        compose.onNodeWithTag("personal-delete-dialog").assertIsDisplayed()
        compose.onNodeWithText("Delete this recipe?").assertIsDisplayed()
        compose.onNodeWithTag("personal-delete-name").assertTextEquals(target.recipe.title)
        val cancel = compose.onNodeWithTag("personal-delete-cancel").assertTextEquals("Cancel")
        val confirm = compose.onNodeWithTag("personal-delete-confirm").assertTextEquals("Delete")
        val cancelBounds = cancel.getUnclippedBoundsInRoot()
        val confirmBounds = confirm.getUnclippedBoundsInRoot()
        assertTrue(cancelBounds.right <= confirmBounds.left)
        assertEquals((cancelBounds.right - cancelBounds.left).value, (confirmBounds.right - confirmBounds.left).value, .5f)
        capture("personal-delete-dialog")
        cancel.performClick()
        assertEquals(setOf(target.id, other.id), rows().map { it.id }.toSet())

        delete.performClick()
        confirm.performClick()
        compose.waitUntil(5_000) { rows().map { it.id } == listOf(other.id) }
        compose.onNodeWithTag("recipe-card-${target.id}").assertDoesNotExist()
        compose.scrollToNode("personal-recipes-screen", hasTestTag("recipe-card-${other.id}"))
        compose.onNodeWithTag("recipe-card-${other.id}").assertIsDisplayed()
        compose.onNodeWithTag("recipe-search").assertTextContains(original.title)
        assertEquals(original, runBlocking { favorites.getById(original.id)?.recipe })
    }

    @Test fun preparationSuggestionsFilterRoutineMeasuringAndKeepPriority() {
        val original = Recipe("soup", "Original soup", ingredients = listOf(Ingredient("Onion", "1")),
            steps = listOf(Step("cut", "Cut one onion.")), rawInstructions = "Cut one onion.")
        val saved = PersonalRecipe(original.copy(id = "personal-suggestions", title = "My prep soup",
            ingredients = listOf(Ingredient("Onion", "3", "onion")),
            steps = listOf(Step("cut", "Dice three onions."))).asPersonalContent(), SavedRecipe(original, 0))
        runBlocking { dependencies.createPersonalRepository(compose.activity).save(saved, true) }
        openMyRecipes()
        compose.scrollToNode("personal-recipes-screen", hasTestTag("recipe-card-${saved.id}"))
        compose.openRecipeDetails("recipe-card-${saved.id}")
        compose.onNodeWithTag("start-cooking").performClick()
        val preparation = ViewModelProvider(compose.activity)[PreparationChecklistViewModel::class.java]

        fun generate() {
            compose.onNodeWithTag("preparation-ai-open").performClick()
            compose.scrollToNode("preparation-suggestions-list", hasTestTag("preparation-generate"))
            compose.onNodeWithTag("preparation-generate").performClick()
        }
        generate()
        compose.waitUntil(5_000) { preparation.state.value.generation == ChecklistGeneration.GENERATING }
        compose.onNodeWithTag("preparation-ai-close").performClick()
        generate()
        compose.waitUntil(5_000) { preparation.state.value.pendingSuggestions?.size == 2 }
        val suggestions = checkNotNull(preparation.state.value.pendingSuggestions)
        assertEquals(listOf(ChecklistGroup.EQUIPMENT, ChecklistGroup.PREPARATION), suggestions.map { it.group })
        compose.onNodeWithText("Measure three onions.").assertDoesNotExist()
        compose.scrollToNode("preparation-suggestions-list", hasText("Set out a cutting board."))
        compose.onNodeWithText("Set out a cutting board.").assertIsDisplayed()
        compose.onNodeWithTag("preparation-apply-suggestions").assertIsEnabled().performClick()
        compose.onNodeWithTag("preparation-ai-sheet").assertDoesNotExist()
        assertEquals(suggestions, preparation.state.value.items.filter { it.originalSuggestion != null })
    }

    @Test fun personalRecipeFeedsPreparationShoppingAndIndependentCookingSnapshot() {
        InstrumentationRegistry.getArguments().getString("preparationUiLanguage")?.let { language ->
            originalAppLocales = AppCompatDelegate.getApplicationLocales()
            compose.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language)) }
            compose.waitUntil(10_000) { compose.activity.resources.configuration.locales[0].language == language.substringBefore('-') }
        }
        val quantity = "3 medium onions (about 450 g), peeled"
        val original = Recipe("soup", "Original soup", ingredients = listOf(Ingredient("Onion", "1")),
            steps = listOf(Step("cut", "Cut one onion.")), rawInstructions = "Cut one onion.")
        val saved = PersonalRecipe(original.copy(id = "personal-integration", title = "My cooking soup with caramelized onions and fresh garden herbs",
            ingredients = listOf(Ingredient("Onion", quantity, "onion")),
            steps = listOf(Step("cut", "Dice three onions."))).asPersonalContent(), SavedRecipe(original, 0))
        val repository = dependencies.createPersonalRepository(compose.activity)
        runBlocking { repository.save(saved, true) }
        openMyRecipes()
        compose.scrollToNode("personal-recipes-screen", hasTestTag("recipe-card-${saved.id}"))
        compose.openRecipeDetails("recipe-card-${saved.id}")
        compose.onNodeWithTag("start-cooking").performClick()
        compose.onNodeWithTag("review-screen").assertDoesNotExist()
        compose.onNodeWithTag("preparation-screen").assertExists()
        val preparation = ViewModelProvider(compose.activity)[PreparationChecklistViewModel::class.java]
        compose.onNodeWithTag("preparation-ai-open").performClick()
        capture("ai-initial")
        compose.scrollToNode("preparation-suggestions-list", hasTestTag("preparation-generate"))
        compose.onNodeWithTag("preparation-generate").performClick()
        compose.waitUntil(5_000) { preparation.state.value.generation == ChecklistGeneration.GENERATING }
        capture("ai-loading")
        compose.onNodeWithTag("preparation-ai-close").performClick()
        assertEquals(ChecklistGeneration.CANCELLED, preparation.state.value.generation)
        compose.onNodeWithTag("preparation-ai-open").performClick()
        capture("ai-cancelled")
        compose.scrollToNode("preparation-suggestions-list", hasTestTag("preparation-generate"))
        compose.onNodeWithTag("preparation-generate").performClick()
        compose.waitUntil(5_000) { preparation.state.value.pendingSuggestions?.size == 2 }
        assertEquals(2, checklistCalls.get())
        val suggestions = checkNotNull(preparation.state.value.pendingSuggestions)
        val taskId = suggestions.single { it.group == ChecklistGroup.PREPARATION }.id
        val equipmentId = suggestions.single { it.group == ChecklistGroup.EQUIPMENT }.id
        assertEquals(equipmentId, suggestions.first().id)
        compose.onNodeWithText("Measure three onions.").assertDoesNotExist()
        capture("ai-ready")
        compose.scrollToNode("preparation-suggestions-list", hasTestTag("preparation-source-$taskId"))
        compose.onNodeWithTag("preparation-source-content-$taskId").assertDoesNotExist()
        compose.onNodeWithTag("preparation-source-$taskId").performClick()
        compose.onNodeWithTag("preparation-source-content-$taskId").assertExists()
        val sourceQuotes = compose.onAllNodes(hasAnyAncestor(hasTestTag("preparation-source-content-$taskId")) and
            hasText("Dice three onions.", substring = true))
        sourceQuotes.assertCountEquals(1)
        sourceQuotes[0].assertIsDisplayed()
        capture("ai-source")
        compose.onNodeWithTag("preparation-source-$taskId").performClick()
        compose.onNodeWithTag("preparation-source-content-$taskId").assertDoesNotExist()
        compose.scrollToNode("preparation-suggestions-list", hasTestTag("preparation-edit-$taskId"))
        compose.onNodeWithTag("preparation-edit-$taskId").performClick()
        compose.onNodeWithTag("preparation-task-text").performTextReplacement("Dice the onions carefully.")
        compose.onNodeWithTag("preparation-save").assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { it() }
        assertEquals("Dice the onions carefully.", preparation.state.value.pendingSuggestions?.single { it.id == taskId }?.text)
        compose.scrollToNode("preparation-suggestions-list", hasTestTag("preparation-delete-$equipmentId"))
        compose.onNodeWithTag("preparation-delete-$equipmentId").performClick()
        val addOne = compose.activity.resources.getQuantityString(R.plurals.preparation_add_suggestions, 1, 1)
        compose.onNodeWithTag("preparation-apply-suggestions").assertIsEnabled().assertTextContains(addOne).performClick()
        compose.onNodeWithTag("preparation-ai-sheet").assertDoesNotExist()
        assertTrue(preparation.state.value.items.any { it.id == taskId && it.edited && !it.checked })
        assertEquals("Dice three onions.", preparation.state.value.snapshot?.recipe?.steps?.single()?.instruction)
        compose.scrollToNode("preparation-screen", hasTestTag("preparation-check-ingredient:0"))
        compose.onNodeWithText(quantity).assertExists()
        val preparationCheck = compose.onNodeWithTag("preparation-check-ingredient:0")
        preparationCheck.assertIsOff().performClick()
        preparationCheck.assertIsOn().performClick()
        compose.onNodeWithTag("preparation-add").performClick()
        compose.onNodeWithTag("preparation-task-editor").assertIsDisplayed()
        compose.onNodeWithTag("preparation-save").performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.preparation_task_length_error)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("preparation-task-group-EQUIPMENT").performScrollTo().assertIsNotSelected().performClick().assertIsSelected()
        val taskText = "Set out a bowl temporarily"
        compose.onNodeWithTag("preparation-task-text").performScrollTo().performTextInput(taskText)
        compose.onNodeWithTag("preparation-task-count", useUnmergedTree = true).assertTextEquals("${taskText.length} / 200")
        compose.onNodeWithTag("preparation-save").assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("preparation-task-editor").assertDoesNotExist()
        val equipmentHeading = compose.activity.getString(R.string.preparation_group_count,
            compose.activity.getString(R.string.preparation_group_equipment), 1)
        compose.scrollToNode("preparation-screen", hasContentDescription(equipmentHeading))
        compose.onNodeWithContentDescription(equipmentHeading).assertIsDisplayed()
        compose.scrollToNode("preparation-screen", hasTestTag("preparation-add-missing"))
        compose.onNodeWithTag("preparation-add-missing").performClick()
        val entry = shoppingEntries(saved.recipe).single()
        compose.onNodeWithTag("preparation-shopping-add-selected").assertIsNotEnabled()
        capture("shopping-initial")
        compose.scrollToNode("preparation-shopping-picker", hasTestTag("preparation-shopping-pick-${entry.id}"))
        compose.onNodeWithTag("preparation-shopping-pick-${entry.id}").performClick()
        compose.onNodeWithTag("preparation-shopping-pick-${entry.id}").assertIsOn()
        capture("shopping-selected")
        compose.onNodeWithTag("preparation-shopping-cancel").performClick()
        assertTrue(runBlocking { dependencies.createShoppingRepository(compose.activity).observe().first().isEmpty() })
        compose.onNodeWithTag("preparation-add-missing").performClick()
        compose.scrollToNode("preparation-shopping-picker", hasTestTag("preparation-shopping-pick-${entry.id}"))
        compose.onNodeWithTag("preparation-shopping-pick-${entry.id}").performClick()
        compose.onNodeWithTag("preparation-shopping-add-selected").performClick()
        compose.waitUntil(5_000) { runBlocking {
            dependencies.createShoppingRepository(compose.activity).observe().first().isNotEmpty()
        } }
        val shopping = runBlocking { dependencies.createShoppingRepository(compose.activity).observe().first() }
        assertEquals(quantity, shopping.single().entries.single().amount)
        assertEquals(saved.id, shopping.single().entries.single().recipeId)
        compose.waitUntil(5_000) { compose.onAllNodesWithText("View shopping").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("View shopping").performClick()
        val shoppingCheck = "shopping-check-${shopping.single().key}"
        compose.scrollToNode("shopping-screen", hasTestTag(shoppingCheck))
        compose.onNodeWithTag(shoppingCheck).assertIsOff().performClick()
        compose.waitUntil(5_000) { runBlocking {
            dependencies.createShoppingRepository(compose.activity).observe().first().single().purchased
        } }
        compose.scrollToNode("shopping-screen", hasTestTag(shoppingCheck))
        compose.onNodeWithTag(shoppingCheck).assertIsOn()
        compose.scrollToNode("shopping-screen", hasTestTag("shopping-progress"))
        compose.onNodeWithTag("shopping-progress").assertTextEquals(compose.activity.getString(R.string.shopping_progress, 1, 1))
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.action_back)).performClick()
        assertEquals(saved, runBlocking { repository.get(saved.id) })
        compose.scrollToNode("preparation-screen", hasTestTag("preparation-add-missing"))
        compose.onNodeWithTag("preparation-add-missing").performClick()
        compose.scrollToNode("preparation-shopping-picker", hasTestTag("preparation-shopping-pick-${entry.id}"))
        compose.onNodeWithTag("preparation-shopping-pick-${entry.id}").assertIsNotEnabled()
        compose.onNodeWithTag("preparation-shopping-add-selected").assertIsNotEnabled()
        compose.onNodeWithText(compose.activity.getString(R.string.preparation_already_in_shopping)).assertIsDisplayed()
        capture("shopping-existing")
        compose.onNodeWithTag("preparation-shopping-cancel").performClick()
        compose.onNodeWithTag("preparation-start").performClick()
        compose.onNodeWithTag("preparation-start-dialog").assertIsDisplayed()
        capture("start-confirmation")
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.ui_checklist_items_are_not_marked_ready, 3)).assertIsDisplayed()
        val titleLayout = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(compose.activity.getString(R.string.preparation_start_now_title), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleLayout) }
        assertEquals(1, titleLayout.single().lineCount)
        assertFalse(titleLayout.single().hasVisualOverflow)
        compose.onNodeWithTag("preparation-keep-preparing").performClick()
        compose.onNodeWithTag("preparation-start-dialog").assertDoesNotExist()
        compose.onNodeWithTag("preparation-start").performClick()
        compose.onNodeWithTag("preparation-start-close").performClick()
        compose.onNodeWithTag("preparation-start-dialog").assertDoesNotExist()
        compose.startFromPreparationIfPresent()
        compose.scrollToNode("cooking-screen", hasTestTag("step-instruction"))
        compose.onNodeWithTag("step-instruction").assertTextEquals("Dice three onions.")
        val cooking = ViewModelProvider(compose.activity)[CookingViewModel::class.java]
        val snapshotId = cooking.state.value.previewId
        runBlocking {
            repository.save(saved.copy(recipe = saved.recipe.copy(title = "Renamed", steps = listOf(Step("cut", "Different instruction.")))), false)
            repository.remove(saved.id)
        }
        compose.onNodeWithTag("step-instruction").assertTextEquals("Dice three onions.")
        assertEquals(snapshotId, cooking.state.value.previewId)
        assertEquals("1", cooking.state.value.preview!!.originalRecipe!!.ingredients.single().amount)
    }
}
