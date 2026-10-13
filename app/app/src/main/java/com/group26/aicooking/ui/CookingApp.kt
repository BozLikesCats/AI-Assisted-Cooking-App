package com.group26.aicooking.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.home.HomeScreen
import com.group26.aicooking.ui.preferences.*
import com.group26.aicooking.ui.recipe.*
import com.group26.aicooking.ui.whatcanicook.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookingApp() {
    val nav = rememberNavController()
    // Activity-scoped ViewModels keep prototype choices during rotation and navigation.
    val recipes: RecipeViewModel = viewModel()
    val preferences: PreferencesViewModel = viewModel()
    val ingredients: IngredientsViewModel = viewModel()
    val cooking: CookingViewModel = viewModel()
    val recipeState by recipes.state.collectAsStateWithLifecycle()
    val preferenceState by preferences.state.collectAsStateWithLifecycle()
    val ingredientState by ingredients.state.collectAsStateWithLifecycle()
    val cookingState by cooking.state.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "home"
    val rootScreen = route in setOf("home", "recipes", "preferences")

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (rootScreen) "AI-assisted Cooking" else when {
                    route.startsWith("cooking") -> "Cooking guide"
                    route.startsWith("recipe/") -> "Recipe details"
                    else -> "Your ingredients"
                }, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    if (!rootScreen) IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (rootScreen) NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                listOf(Triple("home", "Home", Icons.Default.Home), Triple("recipes", "Recipes", Icons.Default.Search),
                    Triple("preferences", "Preferences", Icons.Default.Settings)).forEach { (destination, label, icon) ->
                    NavigationBarItem(selected = route == destination,
                        onClick = { nav.navigate(destination) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true } },
                        icon = { Icon(icon, contentDescription = null) }, label = { Text(label) }, modifier = Modifier.testTag("nav-$destination"))
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable("home") {
                HomeScreen(recipeState, { nav.navigate("recipes") }, { nav.navigate("whatcanicook") },
                    { nav.navigate("recipe/${it.id}") }, { recipes.onEvent(RecipeEvent.Retry) })
            }
            composable("recipes") {
                RecipeScreen(recipeState, recipes::onEvent) { nav.navigate("recipe/${it.id}") }
            }
            composable("preferences") { PreferencesScreen(preferenceState, preferences::onEvent) }
            composable("whatcanicook") {
                WhatCanICookScreen(ingredientState, recipeState.recipes, ingredients::onEvent) { nav.navigate("recipe/${it.id}") }
            }
            composable("recipe/{recipeId}") { backStack ->
                val recipe = recipeState.recipes.find { it.id == backStack.arguments?.getString("recipeId") }
                RecipeDetailScreen(recipe, recipeState.status == ContentStatus.LOADING) { selected ->
                    cooking.onEvent(CookingEvent.SelectRecipe(selected))
                    nav.navigate("cooking/${selected.id}")
                }
            }
            composable("cooking/{recipeId}") { backStack ->
                val id = backStack.arguments?.getString("recipeId")
                val recipe = recipeState.recipes.find { it.id == id }
                LaunchedEffect(recipe?.id) { recipe?.let { cooking.onEvent(CookingEvent.SelectRecipe(it)) } }
                CookingScreen(if (cookingState.recipe?.id == id) cookingState else CookingUiState(), cooking::onEvent)
            }
        }
    }
}
