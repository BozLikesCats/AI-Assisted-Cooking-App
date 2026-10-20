package com.group26.aicooking.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.preferences.*
import com.group26.aicooking.ui.prototype.*
import com.group26.aicooking.ui.recipe.*
import com.group26.aicooking.ui.review.*
import com.group26.aicooking.ui.saved.SavedScreen
import com.group26.aicooking.ui.settings.SettingsScreen
import com.group26.aicooking.ui.whatcanicook.*
import com.group26.aicooking.ui.visual.VisualPreviewViewModel

/** Shared real page frame; isolated layout fixtures must use the target route's frame too. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold(route: String, onBack: () -> Unit, onNavigate: (String) -> Unit, content: @Composable (PaddingValues) -> Unit) {
    val root = route in setOf("recipes", "whatcanicook", "saved")
    val appBarHeight = with(LocalDensity.current) { MaterialTheme.typography.titleMedium.lineHeight.toDp() * 2 + 16.dp }.coerceAtLeast(64.dp)
    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(), containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(title = { Text(when {
                root -> "AI-assisted Cooking"
                route.startsWith("cooking") -> "Cooking guide"
                route.startsWith("review") -> "Recipe check"
                route.startsWith("recipe/") -> "Recipe details"
                route == "preferences" -> "Preferences"
                route == "settings" -> "Settings"
                else -> "Prototype states"
            }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                expandedHeight = appBarHeight,
                navigationIcon = { if (!root) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { if (root) {
                    IconButton({ onNavigate("preferences") }, Modifier.testTag("nav-preferences")) { Icon(Icons.Default.Person, "Preferences") }
                    IconButton({ onNavigate("settings") }, Modifier.testTag("nav-settings")) { Icon(Icons.Default.Settings, "Settings") }
                } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        },
        bottomBar = { if (root) NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
            listOf(Triple("recipes", "Browse", Icons.Default.Search),
                Triple("whatcanicook", "What can I cook", Icons.AutoMirrored.Filled.List),
                Triple("saved", "Saved", Icons.Default.FavoriteBorder)).forEach { (destination, label, icon) ->
                NavigationBarItem(route == destination, { onNavigate(destination) },
                    icon = { Icon(icon, null) }, label = { Text(label) }, modifier = Modifier.testTag("nav-$destination"))
            }
        } }, content = content,
    )
}

@Composable
fun AppPage(route: String, onBack: () -> Unit, onNavigate: (String) -> Unit, content: @Composable () -> Unit) {
    AppScaffold(route, onBack, onNavigate) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) { content() }
    }
}

@Composable
fun CookingApp() {
    val nav = rememberNavController()
    // These main-flow instances are Activity-owned, outside all navigation entries.
    val recipes: RecipeViewModel = viewModel()
    val preferences: PreferencesViewModel = viewModel()
    val ingredients: IngredientsViewModel = viewModel()
    val cooking: CookingViewModel = viewModel()
    val review: RecipeReviewViewModel = viewModel()
    val visual: VisualPreviewViewModel = viewModel()
    val recipeState by recipes.state.collectAsStateWithLifecycle()
    val preferenceState by preferences.state.collectAsStateWithLifecycle()
    val ingredientState by ingredients.state.collectAsStateWithLifecycle()
    val cookingState by cooking.state.collectAsStateWithLifecycle()
    val reviewState by review.state.collectAsStateWithLifecycle()
    BindVisualContext(cookingState, visual)
    var requestedRecipeId by rememberSaveable { mutableStateOf<String?>(null) }
    fun navigate(destination: String) {
        nav.navigate(destination) {
            if (destination in setOf("recipes", "whatcanicook", "saved")) {
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                restoreState = true
            }
            launchSingleTop = true
        }
    }
    fun recoverToBrowse() {
        // Tab restoration would restore the expired Review/Cooking stack again.
        nav.navigate("recipes") {
            popUpTo(nav.graph.findStartDestination().id) { inclusive = true }
            launchSingleTop = true
        }
    }
    val back: () -> Unit = { nav.popBackStack() }
        NavHost(nav, startDestination = "recipes", modifier = Modifier.fillMaxSize()) {
            composable("recipes") {
                AppPage("recipes", back, ::navigate) {
                RecipeScreen(recipeState, recipes::onEvent,
                    preferenceSummary = "Session preferences: ${preferenceState.saved.time}. Sample search is not personalized.",
                    currentPreviewId = cookingState.previewId, onResume = { navigate("cooking/$it") },
                    onRecipe = { navigate("recipe/${it.id}") })
                }
            }
            composable("preferences") { AppPage("preferences", back, ::navigate) { PreferencesScreen(preferenceState, preferences::onEvent) } }
            composable("whatcanicook") {
                AppPage("whatcanicook", back, ::navigate) {
                WhatCanICookScreen(ingredientState, recipeState.recipes, ingredients::onEvent) { navigate("recipe/${it.id}") }
                }
            }
            composable("saved") { AppPage("saved", back, ::navigate) { SavedScreen { navigate("recipes") } } }
            composable("settings") { AppPage("settings", back, ::navigate) { SettingsScreen { navigate("prototype") } } }
            composable("prototype") { AppPage("prototype", back, ::navigate) { PrototypeGalleryScreen { navigate("sample/$it") } } }
            composable("sample/{scenario}") { stack -> PrototypeScenarioHost(stack.arguments?.getString("scenario").orEmpty(), back) }
            composable("recipe/{recipeId}") { backStack ->
                AppPage("recipe/details", back, ::navigate) {
                val recipe = recipeState.recipes.find { it.id == backStack.arguments?.getString("recipeId") }
                RecipeDetailScreen(recipe, recipeState.status == ContentStatus.LOADING) { selected ->
                    if (review.open(PrototypeFixtures.recipe(selected))) navigate("review/${selected.id}")
                    else requestedRecipeId = selected.id
                }
                }
            }
            composable("review/{recipeId}") { backStack ->
                AppPage("review/check", back, ::navigate) {
                if (reviewState.source?.recipe?.id == backStack.arguments?.getString("recipeId")) {
                    ReviewFlow(review, cooking, onAccepted = { navigate("cooking/$it") })
                } else ExpiredPreviewScreen(::recoverToBrowse)
                }
            }
            composable("cooking/{previewId}") { backStack ->
                AppPage("cooking/preview", back, ::navigate) {
                val id = backStack.arguments?.getString("previewId")
                if (cookingState.previewId == id && id != null) CookingRoute(cooking, visual)
                else ExpiredPreviewScreen(::recoverToBrowse)
                }
            }
        }
    requestedRecipeId?.let { id -> ConfirmationDialog("Discard the previous recipe draft?",
        "Opening a different recipe replaces the editable draft. Your accepted cooking demo is kept.", "Discard & open", {
            recipeState.recipes.find { it.id == id }?.let {
                review.open(PrototypeFixtures.recipe(it), discardConfirmed = true)
                navigate("review/$id")
            }
            requestedRecipeId = null
        }, { requestedRecipeId = null }) }
}

@Composable
fun ExpiredPreviewScreen(onBrowse: () -> Unit) {
    ScreenList("expired-preview") {
        item { EmptyState("This demo is no longer available", "In-memory drafts and demos cannot be restored after the process ends. Choose a recipe and check it again.") }
        item { PrimaryAction("Choose a recipe again", onBrowse) }
    }
}
