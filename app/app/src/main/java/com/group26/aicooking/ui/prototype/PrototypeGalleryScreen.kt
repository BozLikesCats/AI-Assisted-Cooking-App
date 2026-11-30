package com.group26.aicooking.ui.prototype

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.group26.aicooking.ai.FixedAiGatewayClient
import androidx.navigation.compose.*
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.ui.AppPage
import com.group26.aicooking.ui.ExpiredPreviewScreen
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.preferences.*
import com.group26.aicooking.ui.recipe.*
import com.group26.aicooking.ui.review.*
import com.group26.aicooking.ui.saved.SavedScreen
import com.group26.aicooking.ui.settings.SettingsScreen
import com.group26.aicooking.ui.visual.*
import com.group26.aicooking.ui.whatcanicook.*

data class PrototypeScenario(val id: String, val title: String, val page: String, val recovery: String)
val prototypeScenarios = listOf(
    PrototypeScenario("review-normal", "Review: normal", "review", "Edit and confirm; Cooking uses your changes."),
    PrototypeScenario("review-range", "Review: duration range only", "review", "The reminder is blank; choose one or continue without a timer."),
    PrototypeScenario("review-estimated", "Review suggested or missing timing", "review", "Edit a value and retain its original evidence."),
    PrototypeScenario("review-empty", "Review: empty steps", "review", "Try confirming, then add a valid step to recover."),
    PrototypeScenario("review-handoff-failure", "Review: handoff fails once", "review", "Confirm once to fail; retry the same draft to recover."),
    PrototypeScenario("detail-preparation-failure", "Detail: preparation failed", "recipe", "Original text remains; review and add steps manually."),
    PrototypeScenario("detail-preparing", "Detail: preparing display", "recipe", "Original text remains readable; show the prepared sample to continue."),
    PrototypeScenario("detail-image-failure", "Detail: image unavailable", "recipe", "Restore the illustration or continue to Review."),
    PrototypeScenario("browse-failure", "Browse: loading error", "recipes", "Retry preserves the tomato search."),
    PrototypeScenario("visual-normal", "Visual: normal observation", "cooking", "Open and check; feedback never changes the step."),
    PrototypeScenario("visual-insufficient", "Visual: insufficient evidence", "cooking", "First check has insufficient evidence; check again to recover."),
    PrototypeScenario("visual-failure", "Visual: check failed", "cooking", "First check fails; retry without losing Cooking."),
    PrototypeScenario("visual-sampling", "Visual: sampling display", "cooking", "Pause, resume, then check a sample."),
    PrototypeScenario("visual-analyzing", "Visual: analyzing display", "cooking", "Pause, resume, then check a sample."),
    PrototypeScenario("visual-denied", "Visual: permission denied", "cooking", "Close and continue manually; no permission request."),
    PrototypeScenario("explanation-normal", "Recommendation: valid explanation", "whatcanicook", "The fixed explanation accompanies a selectable candidate."),
    PrototypeScenario("explanation-missing", "Recommendation: missing reason", "whatcanicook", "Rule explanation and candidates remain selectable."),
    PrototypeScenario("explanation-wrong-id", "Recommendation: wrong recipe ID", "whatcanicook", "Reject the unrelated explanation, preserve the candidate."),
    PrototypeScenario("explanation-old-version", "Recommendation: old version", "whatcanicook", "Reject stale explanation, preserve the candidate."),
    PrototypeScenario("explanation-fact-conflict", "Recommendation: fact conflict", "whatcanicook", "A manually reviewed conflicting reason falls back to the rule."),
    PrototypeScenario("explanation-unknown-certain", "Recommendation: unknown as certain", "whatcanicook", "A manually reviewed unsupported claim falls back to the rule."),
    PrototypeScenario("component-basics", "Components: basic states", "components", "Switch normal, disabled, loading, empty, error and long text."),
    PrototypeScenario("component-timers", "Components: timer states", "components", "Display pause/resume/cancel/expiry without running a clock."),
    PrototypeScenario("component-voice", "Components: voice states", "components", "Correct a sample transcript; preview speech/interruption and fallback."),
    PrototypeScenario("component-permissions", "Components: permission states", "components", "Camera, microphone, notifications and exact alarms are separate."),
)

@Composable
fun PrototypeGalleryScreen(onScenario: (String) -> Unit) {
    ScreenList("prototype-gallery") {
        item { DemoBanner() }
        item { PageHeading(stringResource(R.string.ui_independent_samples), stringResource(R.string.nav_prototype_states), stringResource(R.string.ui_each_scenario_has_separate_temporary_state_your_main)) }
        prototypeScenarios.forEach { scenario -> item(key = scenario.id) {
            Column {
                SecondaryAction(scenario.title, { onScenario(scenario.id) }, Modifier.testTag("scenario-${scenario.id}"))
                Text(scenario.recovery)
            }
        } }
    }
}

/** Scoped to the outer sample/{scenario} navigation entry, never to the Activity's main flow. */
@Composable
fun PrototypeScenarioHost(scenarioId: String, onExit: () -> Unit) {
    val scenario = prototypeScenarios.firstOrNull { it.id == scenarioId }
    if (scenario == null) { ExpiredPreviewScreen(onExit); return }
    val fixedAi = remember { FixedAiGatewayClient() }
    val review: RecipeReviewViewModel = viewModel(factory = viewModelFactory { initializer { RecipeReviewViewModel(fixedAi) } })
    val cooking: CookingViewModel = viewModel(factory = viewModelFactory { initializer { CookingViewModel(fixedAi) } })
    val visual: VisualPreviewViewModel = viewModel()
    val recipes: RecipeViewModel = viewModel(factory = viewModelFactory { initializer { RecipeViewModel(DemoRecipeDataSource()) } })
    val ingredients: IngredientsViewModel = viewModel(factory = viewModelFactory { initializer { IngredientsViewModel(fixedAi, DemoRecipeDataSource()) } })
    val preferences: PreferencesViewModel = viewModel(factory = viewModelFactory {
        initializer { PreferencesViewModel(com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository()) }
    })
    val cookingState by cooking.state.collectAsStateWithLifecycle()
    val reviewState by review.state.collectAsStateWithLifecycle()
    val recipeState by recipes.state.collectAsStateWithLifecycle()
    val ingredientState by ingredients.state.collectAsStateWithLifecycle()
    val preferenceState by preferences.state.collectAsStateWithLifecycle()
    val nav = rememberNavController()
    var seededVisual by rememberSaveable { mutableStateOf(false) }
    var imageUnavailable by rememberSaveable { mutableStateOf(scenarioId == "detail-image-failure") }
    var preparing by rememberSaveable { mutableStateOf(scenarioId == "detail-preparing") }
    var requestedRecipeId by rememberSaveable { mutableStateOf<String?>(null) }
    val source = remember(scenarioId) { when (scenarioId) {
        "review-range" -> PrototypeFixtures.rangeOnly
        "review-estimated" -> PrototypeFixtures.estimated
        "review-empty" -> PrototypeFixtures.empty
        "detail-preparation-failure" -> PrototypeFixtures.preparationFailure
        else -> PrototypeFixtures.normal
    } }
    val context = cookingState.visualContext()
    LaunchedEffect(context) {
        visual.bind(context)
        if (context != null && !seededVisual) {
            visual.sample(kind = when (scenarioId) {
                "visual-insufficient" -> ObservationKind.INSUFFICIENT
                "visual-failure" -> ObservationKind.FAILURE
                else -> ObservationKind.NORMAL
            }, phase = when (scenarioId) {
                "visual-sampling" -> VisualPhase.SAMPLING
                "visual-analyzing" -> VisualPhase.ANALYZING
                "visual-denied" -> VisualPhase.DENIED
                else -> VisualPhase.CLOSED
            })
            seededVisual = true
        }
    }
    fun navigate(route: String) { nav.navigate(route) { launchSingleTop = true } }
    val back: () -> Unit = { if (!nav.popBackStack()) onExit() }
    fun metadata(id: String) = if (id == source.recipe.id) source else PrototypeFixtures.recipe(DemoRecipeDataSource.recipes.first { it.id == id })
    fun openReview(id: String) {
        if (review.open(metadata(id))) navigate("review/$id") else requestedRecipeId = id
    }
    NavHost(nav, startDestination = "entry", modifier = Modifier.fillMaxSize().testTag("isolated-scenario")) {
        composable("entry") {
            LoadingState(stringResource(R.string.ui_opening_isolated_sample))
            LaunchedEffect(Unit) {
                review.open(source)
                if (scenario.page == "recipes") { recipes.onEvent(RecipeEvent.Search("tomato")); recipes.onEvent(RecipeEvent.PreviewError) }
                if (scenario.page == "whatcanicook") {
                    ingredients.onEvent(IngredientsEvent.AddSuggestion("tomato"))
                    ingredients.onEvent(IngredientsEvent.Find)
                }
                val initial = when (scenario.page) {
                    "review", "recipe" -> "${scenario.page}/${source.recipe.id}"
                    "cooking" -> {
                        val pending = checkNotNull(review.beginSubmission())
                        cooking.acceptPreview(pending); review.accepted(pending.previewId)
                        "cooking/${pending.previewId}"
                    }
                    else -> scenario.page
                }
                if (scenario.page == "cooking") {
                    nav.navigate("review/${source.recipe.id}") { popUpTo("entry") { inclusive = true } }
                    nav.navigate(initial)
                } else nav.navigate(initial) { popUpTo("entry") { inclusive = true } }
            }
        }
        composable("review/{id}") { stack -> AppPage("review/check", back, ::navigate, actions = {
            reviewState.source?.takeIf { it.recipe.id == stack.arguments?.getString("id") }?.let {
                RecipeSourceMenu(it, showOriginalText = true)
            }
        }) {
            if (reviewState.source?.recipe?.id == stack.arguments?.getString("id"))
                ReviewFlow(review, cooking, { navigate("cooking/$it") }, failFirstHandoff = scenarioId == "review-handoff-failure")
            else ExpiredPreviewScreen(onExit)
        } }
        composable("cooking/{id}") { stack -> AppPage("cooking/preview", back, ::navigate, actions = {
            if (cookingState.previewId == stack.arguments?.getString("id")) CookingSourceMenu(cookingState)
        }) {
            if (cookingState.previewId == stack.arguments?.getString("id") && cookingState.previewId != null) CookingRoute(cooking, visual)
            else ExpiredPreviewScreen(onExit)
        } }
        composable("recipe/{id}") { stack ->
            val id = stack.arguments?.getString("id")
            val recipe = DemoRecipeDataSource.recipes.find { it.id == id }
            AppPage("recipe/details", back, ::navigate, actions = {
                recipe?.let { RecipeSourceMenu(metadata(it.id)) }
            }) {
            RecipeDetailScreen(recipe, false, source = recipe?.let { metadata(it.id) }, imageUnavailable = imageUnavailable,
                onRetryImage = { imageUnavailable = false }, preparing = preparing, onFinishPreparing = { preparing = false },
                onStart = { openReview(it.id) })
        } }
        composable("recipes") { AppPage("recipes", back, ::navigate) {
            RecipeScreen(recipeState, recipes::onEvent, onIngredients = { navigate("whatcanicook") }) { navigate("recipe/${it.id}") }
        } }
        composable("whatcanicook") { AppPage("whatcanicook", back, ::navigate) {
            val candidate = DemoRecipeDataSource.recipes.first()
            val explanations = if (!scenarioId.startsWith("explanation-")) null else listOf(CandidateExplanation(
                if (scenarioId == "explanation-wrong-id") "unrelated-recipe" else candidate.id,
                if (scenarioId == "explanation-old-version") "old-version" else PrototypeFixtures.VERSION,
                when (scenarioId) {
                    "explanation-missing" -> ""
                    "explanation-fact-conflict" -> "The verified match is beef."
                    "explanation-unknown-certain" -> "Definitely meets every dietary preference."
                    else -> "The tomato ingredient matched this sample recipe."
                }, if (scenarioId in setOf("explanation-fact-conflict", "explanation-unknown-certain")) "Invalid claim marked by fixture review; not automated semantic verification." else null))
            WhatCanICookScreen(ingredientState, ingredients::onEvent, explanations, onPreferences = { navigate("preferences") }) { navigate("recipe/${it.id}") }
        } }
        composable("preferences") {
            PreferencesPage(preferenceState, preferences::onEvent, back, ::navigate, "Sample only: preferences stay in memory.")
        }
        composable("saved") { AppPage("saved", back, ::navigate) {
            var query by rememberSaveable { mutableStateOf("") }
            SavedScreen(com.group26.aicooking.ui.saved.FavoritesUiState(status = ContentStatus.READY, query = query),
                { navigate("recipes") }, {}, {}, {}, { query = it })
        } }
        composable("settings") { AppPage("settings", back, ::navigate) { SettingsScreen(onPrototypeStates = onExit) } }
        composable("components") { AppPage("prototype", back, ::navigate) { PrototypeComponentsScreen(scenarioId) } }
    }
    requestedRecipeId?.let { id -> ConfirmationDialog(stringResource(R.string.ui_discard_this_sample_draft), stringResource(R.string.ui_the_current_sample_cooking_snapshot_is_kept), stringResource(R.string.ui_discard_open), {
        review.open(metadata(id), discardConfirmed = true); requestedRecipeId = null; navigate("review/$id")
    }, { requestedRecipeId = null }) }
}
