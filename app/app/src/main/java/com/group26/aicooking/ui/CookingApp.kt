package com.group26.aicooking.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.R
import com.group26.aicooking.voice.VoiceControls
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.preferences.*
import com.group26.aicooking.ui.prototype.*
import com.group26.aicooking.ui.recipe.*
import com.group26.aicooking.ui.review.*
import com.group26.aicooking.ui.saved.*
import com.group26.aicooking.data.local.SavedRecipeSnapshot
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
                root -> "AI Cooking"
                route.startsWith("cooking") -> "Cooking guide"
                route.startsWith("review") -> "Recipe check"
                route.startsWith("recipe/") -> "Recipe details"
                route == "preferences" -> "Preferences"
                route == "settings" -> "Settings"
                else -> "Prototype states"
            }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                expandedHeight = appBarHeight,
                navigationIcon = {
                    if (root) Image(painterResource(R.drawable.ic_cooking), null,
                        Modifier.padding(start = 20.dp, end = 4.dp).size(32.dp).clip(RoundedCornerShape(10.dp)))
                    else IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = { if (root) {
                    FilledTonalIconButton({ onNavigate("preferences") }, Modifier.testTag("nav-preferences"),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.primary)) { Icon(Icons.Default.Person, "Preferences") }
                    FilledTonalIconButton({ onNavigate("settings") }, Modifier.testTag("nav-settings"),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.primary)) { Icon(Icons.Default.Settings, "Settings") }
                    Spacer(Modifier.width(12.dp))
                } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        },
        bottomBar = { if (root) Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                listOf(Triple("recipes", "Browse", Icons.Default.Search),
                    Triple("whatcanicook", "Ingredients", Icons.AutoMirrored.Filled.List),
                    Triple("saved", "Saved", Icons.Default.FavoriteBorder)).forEach { (destination, label, icon) ->
                    NavigationBarItem(route == destination, { onNavigate(destination) },
                        icon = { Icon(icon, null) }, label = { Text(label,
                            fontWeight = if (route == destination) FontWeight.SemiBold else FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.testTag("nav-$destination"))
                }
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
fun CookingApp(dependencies: AppDependencies) {
    val nav = rememberNavController()
    val context = LocalContext.current.applicationContext
    val storage = remember(dependencies, context) { dependencies.localDatabase?.invoke(context)?.localData() }
    // These main-flow instances are Activity-owned, outside all navigation entries.
    val recipes: RecipeViewModel = viewModel(factory = viewModelFactory { initializer { RecipeViewModel(dependencies.recipes) } })
    val preferences: PreferencesViewModel = viewModel(factory = viewModelFactory { initializer { PreferencesViewModel(storage) } })
    val saved: SavedRecipesViewModel = viewModel(factory = viewModelFactory { initializer { SavedRecipesViewModel(storage) } })
    val ingredients: IngredientsViewModel = viewModel(factory = viewModelFactory { initializer { IngredientsViewModel(dependencies.ai) } })
    val cooking: CookingViewModel = viewModel(factory = viewModelFactory { initializer { CookingViewModel(dependencies.ai) } })
    val review: RecipeReviewViewModel = viewModel(factory = viewModelFactory { initializer { RecipeReviewViewModel(dependencies.ai) } })
    val recipeState by recipes.state.collectAsStateWithLifecycle()
    val recipeDetail by recipes.detail.collectAsStateWithLifecycle()
    val preferenceState by preferences.state.collectAsStateWithLifecycle()
    val savedState by saved.state.collectAsStateWithLifecycle()
    val ingredientState by ingredients.state.collectAsStateWithLifecycle()
    val cookingState by cooking.state.collectAsStateWithLifecycle()
    val reviewState by review.state.collectAsStateWithLifecycle()
    val ingredientAi by ingredients.aiState.collectAsStateWithLifecycle()
    val preparationAi by review.aiState.collectAsStateWithLifecycle()
    var requestedDraft by remember { mutableStateOf<PrototypeRecipe?>(null) }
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
    fun openReview(target: PrototypeRecipe) {
        if (review.open(target)) navigate("review/${target.sourceKey}") else requestedDraft = target
    }
        NavHost(nav, startDestination = "recipes", modifier = Modifier.fillMaxSize()) {
            composable("recipes") {
                AppPage("recipes", back, ::navigate) {
                RecipeScreen(recipeState, recipes::onEvent,
                    currentPreviewId = cookingState.previewId, onResume = { navigate("cooking/$it") },
                    onIngredients = { navigate("whatcanicook") },
                    onRecipe = { recipe -> navigate("recipe/${recipe.id}") })
                }
            }
            composable("preferences") { AppPage("preferences", back, ::navigate) { PreferencesScreen(preferenceState, preferences::onEvent) } }
            composable("whatcanicook") {
                AiPageOperations(ingredients::enterPage)
                AppPage("whatcanicook", back, ::navigate) {
                WhatCanICookScreen(ingredientState, recipeState.loadedRecipes, ingredients::onEvent,
                    aiTask = ingredientAi, onCancelAi = ingredients::cancelAi, onRetryAi = ingredients::retryAi,
                    voiceControls = { VoiceControls(dependencies, { "ingredients-${ingredients.state.value.inputRevision}" },
                        { ingredients.onEvent(IngredientsEvent.Description(it)) }, compact = true) }) { recipe -> navigate("recipe/${recipe.id}") }
                }
            }
            composable("saved") { AppPage("saved", back, ::navigate) {
                SavedScreen(savedState, saved.persistent, { navigate("saved-recipe/${android.net.Uri.encode(it.record.recipeId)}") },
                    saved::remove, saved::reload) { navigate("recipes") }
            } }
            composable("saved-recipe/{recipeId}") { stack ->
                val id = stack.arguments?.getString("recipeId").orEmpty()
                val snapshot = savedState.recipes.firstOrNull { it.record.recipeId == id }?.snapshot
                AppPage("recipe/details", back, ::navigate) {
                    if (savedState.loadFailed) ErrorState("Saved recipes could not be loaded", "Retry reading the saved copy.", onRetry = saved::reload)
                    else RecipeDetailScreen(snapshot?.source?.recipe, savedState.loading, source = snapshot?.reviewSource(),
                        rawSourceTags = snapshot?.source?.rawTags,
                        savedControls = { if (snapshot != null) {
                            Notice(if (snapshot.reviewed != null) "Saved on this device. Review & start opens your saved edits."
                                else "Saved on this device. Recipe text is available without a connection.")
                            SaveRecipeControls(savedState, id, snapshot.source.recipe.title, { saved.save(snapshot) }, saved::remove)
                        } }) {
                        snapshot?.let { recipes.registerSource(it.source); openReview(it.reviewSource()) }
                    }
                }
            }
            composable("settings") { AppPage("settings", back, ::navigate) { SettingsScreen(dependencies = dependencies, onRegisterSource = recipes::registerSource) { navigate("prototype") } } }
            composable("prototype") { AppPage("prototype", back, ::navigate) { PrototypeGalleryScreen { navigate("sample/$it") } } }
            composable("sample/{scenario}") { stack -> PrototypeScenarioHost(stack.arguments?.getString("scenario").orEmpty(), back) }
            composable("recipe/{recipeId}") { backStack ->
                val recipeId = backStack.arguments?.getString("recipeId").orEmpty()
                LaunchedEffect(recipeId) { recipes.loadDetail(recipeId) }
                AiPageOperations(review::enterPage)
                AppPage("recipe/details", back, ::navigate) {
                val detail = recipeDetail.takeIf { it.recipeId == recipeId }
                val input = detail?.source
                val prepared = reviewState.preparedCandidate?.takeIf { it.sourceKey == input?.key }
                var showPreparation by rememberSaveable(input?.key) { mutableStateOf(false) }
                RecipeDetailScreen(input?.recipe, detail == null || detail.status == ContentStatus.LOADING, source = input?.reviewSource(),
                    loadFailed = detail?.status == ContentStatus.ERROR, onRetry = { recipes.loadDetail(recipeId, retry = true) },
                    rawSourceTags = input?.rawTags,
                    savedControls = if (!saved.persistent) null else ({ if (input != null) {
                        SaveRecipeControls(savedState, input.recipe.id, input.recipe.title,
                            { saved.save(SavedRecipeSnapshot(input)) }, saved::remove)
                    } }),
                    preparationControls = {
                        if (input != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton({ showPreparation = !showPreparation }, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .testTag("detail-preparation-toggle").semantics { stateDescription = if (showPreparation) "Expanded" else "Collapsed" },
                                    shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text("Optional: organize with AI", Modifier.weight(1f))
                                    Icon(if (showPreparation) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
                                }
                                if (showPreparation) {
                                    Text("Create a step-by-step draft from the original text, then check it before cooking.",
                                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    SecondaryAction("Organize steps with AI", { review.prepare(input) }, enabled = !preparationAi.running)
                                }
                                if (preparationAi.running || preparationAi.error != null) AiRequestPanel(preparationAi, review::cancelAi, review::retryAi)
                                if (prepared != null) Text("Organized steps are ready to review.",
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }) {
                    input?.let { openReview(prepared ?: it.reviewSource()) }
                }
                }
            }
            composable("review/{recipeId}") { backStack ->
                AppPage("review/check", back, ::navigate) {
                if (reviewState.source?.sourceKey == backStack.arguments?.getString("recipeId")) {
                    ReviewFlow(review, cooking, onAccepted = { navigate("cooking/$it") }, sourceInput = reviewState.source?.sourceKey?.let(recipes::source))
                } else ExpiredPreviewScreen(::recoverToBrowse)
                }
            }
            composable("cooking/{previewId}") { backStack ->
                AppPage("cooking/preview", back, ::navigate) {
                val id = backStack.arguments?.getString("previewId")
                if (cookingState.previewId == id && id != null) LiveCookingRoute(cooking, dependencies,
                    savedControls = if (!saved.persistent) null else ({
                        cookingState.preview?.let { preview ->
                            recipes.sourceForVersion(preview.recipe.id, preview.sourceVersion)?.let { source ->
                                SaveRecipeControls(savedState, preview.recipe.id, preview.recipe.title,
                                    { saved.save(SavedRecipeSnapshot(source, preview)) }, saved::remove, allowUpdate = true)
                            }
                        }
                    }))
                else ExpiredPreviewScreen(::recoverToBrowse)
                }
            }
        }
    requestedDraft?.let { target -> ConfirmationDialog("Discard the previous recipe draft?",
        "Opening a different recipe replaces the editable draft. Your accepted cooking demo is kept.", "Discard & open", {
            if (recipes.source(target.sourceKey) != null) {
                review.open(target, discardConfirmed = true)
                navigate("review/${target.sourceKey}")
            } else review.showNotice("The source is no longer available. Open it again from Browse.")
            requestedDraft = null
        }, { requestedDraft = null }) }
}

@Composable
fun ExpiredPreviewScreen(onBrowse: () -> Unit) {
    ScreenList("expired-preview") {
        item { EmptyState("This demo is no longer available", "In-memory drafts and demos cannot be restored after the process ends. Choose a recipe and check it again.") }
        item { PrimaryAction("Choose a recipe again", onBrowse) }
    }
}
