package com.group26.aicooking.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.ShoppingCart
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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.voice.VoiceControls
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.cooking.*
import com.group26.aicooking.ui.preferences.*
import com.group26.aicooking.ui.prototype.*
import com.group26.aicooking.ui.recipe.*
import com.group26.aicooking.ui.review.*
import com.group26.aicooking.ui.preparation.*
import com.group26.aicooking.ui.saved.*
import com.group26.aicooking.ui.settings.SettingsScreen
import com.group26.aicooking.ui.whatcanicook.*
import com.group26.aicooking.ui.startup.*
import com.group26.aicooking.ui.shopping.*
import com.group26.aicooking.ui.personal.*
import com.group26.aicooking.domain.model.shoppingEntries

/** Shared real page frame; isolated layout fixtures must use the target route's frame too. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold(route: String, onBack: () -> Unit, onNavigate: (String) -> Unit,
    actions: @Composable RowScope.() -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    val root = route in setOf("recipes", "whatcanicook", "saved", "personal", "shopping")
    val windowSize = LocalWindowInfo.current.containerSize
    val compactCookingInput = route.startsWith("cooking") && windowSize.width > windowSize.height &&
        WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val appBarHeight = with(LocalDensity.current) { MaterialTheme.typography.titleMedium.lineHeight.toDp() * 2 + 16.dp }.coerceAtLeast(64.dp)
    val actionFooterHeight = remember(route) { mutableIntStateOf(0) }
    CompositionLocalProvider(LocalActionFooterHeight provides actionFooterHeight) {
    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(), containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { LocalFavoriteSnackbarHost.current?.let {
            SnackbarHost(it, Modifier.padding(bottom = with(LocalDensity.current) { actionFooterHeight.intValue.toDp() }))
        } },
        topBar = {
            if (!compactCookingInput) TopAppBar(title = { Text(when {
                root -> stringResource(R.string.app_name)
                route.startsWith("cooking") -> "Cooking guide"
                route.startsWith("review") -> "Recipe check"
                route.startsWith("preparation") -> "Preparation checklist"
                route.startsWith("shopping/") -> "Shopping list"
                route.startsWith("recipe/") -> "Recipe details"
                route.startsWith("personal") -> stringResource(R.string.personal_title)
                route == "preferences" -> "Preferences"
                route == "settings" -> "Settings"
                route == "account" -> stringResource(com.group26.aicooking.R.string.account_title)
                else -> "Prototype states"
            }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                expandedHeight = appBarHeight,
                navigationIcon = {
                    if (root) Image(painterResource(R.drawable.ic_cooking), null,
                        Modifier.padding(start = 20.dp, end = 4.dp).size(32.dp).clip(RoundedCornerShape(10.dp))
                            .testTag("app-brand-icon"))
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
                }; actions() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        },
        bottomBar = { if (root) Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                listOf(Triple("recipes", "Browse", Icons.Default.Search),
                    Triple("whatcanicook", "Ingredients", Icons.AutoMirrored.Filled.List),
                    Triple("saved", "Saved", Icons.Default.FavoriteBorder),
                    Triple("personal", stringResource(R.string.personal_title), Icons.Default.Person),
                    Triple("shopping", "Shopping", Icons.Default.ShoppingCart)).forEach { (destination, label, icon) ->
                    NavigationBarItem(route == destination, { onNavigate(destination) },
                        icon = { Icon(icon, null) }, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = if (route == destination) FontWeight.SemiBold else FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.testTag("nav-$destination"))
                }
            }
        } }, content = content,
    )
    }
}

@Composable
fun AppPage(route: String, onBack: () -> Unit, onNavigate: (String) -> Unit,
    actions: @Composable RowScope.() -> Unit = {}, content: @Composable () -> Unit) {
    AppScaffold(route, onBack, onNavigate, actions) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) { content() }
    }
}

@Composable
fun CookingApp(dependencies: AppDependencies, accountPage: (@Composable (Boolean) -> Unit)? = null) {
    val nav = rememberNavController()
    // Main-flow instances share the supplied account scope, outside navigation entries.
    val context = LocalContext.current.applicationContext
    val startup: StartupRecommendationViewModel = viewModel(factory = viewModelFactory {
        initializer { StartupRecommendationViewModel(dependencies.recipes,
            dependencies.startupRecommendationEnabled, dependencies.localTimeProvider) }
    })
    val preferences: PreferencesViewModel = viewModel(factory = viewModelFactory {
        initializer { PreferencesViewModel(dependencies.createPreferencesRepository(context)) }
    })
    val preferenceState by preferences.state.collectAsStateWithLifecycle()
    // No recipe ViewModel (and therefore no default query) exists before storage is read.
    if (preferenceState.loadStatus != PreferencesLoadStatus.READY) {
        PreferencesLoadingScreen(preferenceState) { preferences.onEvent(PreferencesEvent.RetryLoad) }
        return
    }
    val startupState by startup.state.collectAsStateWithLifecycle()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    LifecycleResumeEffect(startup, preferenceState.saved) {
        startup.load(preferenceState.saved)
        onPauseOrDispose { }
    }
    val recipes: RecipeViewModel = viewModel(factory = viewModelFactory {
        initializer { RecipeViewModel(dependencies.recipes, preferenceState.saved) }
    })
    val ingredients: IngredientsViewModel = viewModel(factory = viewModelFactory {
        initializer { IngredientsViewModel(dependencies.ai, dependencies.recipes, preferenceState.saved) }
    })
    val cooking: CookingViewModel = viewModel(factory = viewModelFactory { initializer { CookingViewModel(dependencies.ai) } })
    val review: RecipeReviewViewModel = viewModel(factory = viewModelFactory { initializer { RecipeReviewViewModel(dependencies.ai) } })
    val preparation: PreparationChecklistViewModel = viewModel(factory = viewModelFactory {
        initializer { PreparationChecklistViewModel(dependencies.ai, dependencies.modelSettings.state.value.revision) }
    })
    val checklistState by preparation.state.collectAsStateWithLifecycle()
    val favorites: FavoritesViewModel = viewModel(factory = viewModelFactory {
        initializer { FavoritesViewModel(dependencies.createFavoriteRepository(context)) }
    })
    val shopping: ShoppingListViewModel = viewModel(factory = viewModelFactory {
        initializer { ShoppingListViewModel(dependencies.createShoppingRepository(context)) }
    })
    val shoppingState by shopping.state.collectAsStateWithLifecycle()
    val favoriteState by favorites.state.collectAsStateWithLifecycle()
    val personal: PersonalRecipesViewModel = viewModel(factory = viewModelFactory {
        initializer { PersonalRecipesViewModel(dependencies.createPersonalRepository(context)) }
    })
    val personalState by personal.state.collectAsStateWithLifecycle()
    val savedDetail by favorites.detail.collectAsStateWithLifecycle()
    val favoriteControls: @Composable (Recipe) -> Unit = { recipe ->
        FavoriteButton(recipe.id, recipe.title, favoriteState) {
            favorites.toggle(recipe.id) { recipes.favoriteSource(recipe) }
        }
    }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(favoriteState.message?.id) {
        favoriteState.message?.let { message ->
            val result = snackbar.showSnackbar(message.text, message.actionLabel, withDismissAction = true,
                duration = if (message.actionLabel == null) SnackbarDuration.Short else SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) favorites.actOnMessage(message.id)
            else favorites.dismissMessage(message.id)
        }
    }
    LaunchedEffect(favoriteState.status) {
        if (favoriteState.status == ContentStatus.ERROR && snackbar.showSnackbar(
                "Saved recipes could not be loaded", "Retry", withDismissAction = true,
                duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) favorites.retryLoad()
    }
    val modelConfiguration by dependencies.modelSettings.state.collectAsStateWithLifecycle()
    LaunchedEffect(modelConfiguration.revision) {
        if (accountPage == null) {
            ingredients.onAiConfigurationChanged()
            cooking.onAiConfigurationChanged()
            review.onAiConfigurationChanged()
            preparation.onAiConfigurationChanged(modelConfiguration.revision)
        }
    }
    val recipeState by recipes.state.collectAsStateWithLifecycle()
    val recipeDetail by recipes.detail.collectAsStateWithLifecycle()
    LaunchedEffect(preferenceState.saved) {
        recipes.onPreferencesSaved(preferenceState.saved)
        ingredients.onPreferencesSaved(preferenceState.saved)
    }
    val ingredientState by ingredients.state.collectAsStateWithLifecycle()
    val destination by nav.currentBackStackEntryAsState()
    LaunchedEffect(destination) {
        val entry = destination ?: return@LaunchedEffect
        val route = entry.destination.route
        if (route != "whatcanicook" && route != "preferences" && entry.arguments?.getString("origin") != "ingredients")
            ingredients.leaveDiscovery()
    }
    val cookingState by cooking.state.collectAsStateWithLifecycle()
    val reviewState by review.state.collectAsStateWithLifecycle()
    LaunchedEffect(reviewState.pending?.previewId) { preparation.clearIfDifferent(reviewState.pending?.previewId) }
    val ingredientAi by ingredients.aiState.collectAsStateWithLifecycle()
    val preparationAi by review.aiState.collectAsStateWithLifecycle()
    var requestedDraft by remember { mutableStateOf<PrototypeRecipe?>(null) }
    var requestedPersonal by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun navigate(destination: String) {
        nav.navigate(destination) {
            if (destination in setOf("recipes", "whatcanicook", "saved", "personal", "shopping")) {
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
    fun reviewInput(key: String) = recipes.source(key) ?: favorites.source(key) ?: personal.source(key)
    fun openPersonal(input: com.group26.aicooking.ui.recipe.RecipeSourceInput, working: Recipe = input.recipe, copy: Boolean = false) {
        fun open(force: Boolean): Boolean {
            if (!personal.open(input, working, force)) return false
            if (copy) personal.copyAsNew()
            navigate("personal/edit")
            return true
        }
        if (!open(false)) requestedPersonal = { open(true); Unit }
    }
    fun openReview(target: PrototypeRecipe) {
        if (review.open(target)) navigate("review/${target.sourceKey}") else requestedDraft = target
    }
    LaunchedEffect(shoppingState.message?.id) {
        shoppingState.message?.let { message ->
            val fromPreparation = nav.currentDestination?.route == "preparation/{previewId}"
            val actionLabel = if (message.action == "View" && fromPreparation) "View shopping" else message.action
            val result = snackbar.showSnackbar(message.text, actionLabel, withDismissAction = true,
                duration = if (message.action == null) SnackbarDuration.Short else SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) when (message.action) {
                "View" -> {
                    val entry = nav.currentBackStackEntry
                    val id = entry?.arguments?.getString("previewId")
                    if (entry?.destination?.route == "preparation/{previewId}" && id != null)
                        nav.navigate("preparation/$id/shopping") { launchSingleTop = true }
                    else navigate("shopping")
                }
                "Retry" -> shopping.retryMessage(message.id)
            }
            shopping.dismissMessage(message.id)
        }
    }
    val showStartup = lifecycleState == Lifecycle.State.RESUMED &&
        startupState.status in setOf(StartupRecommendationStatus.READY, StartupRecommendationStatus.NO_MATCH)
    CompositionLocalProvider(LocalFavoriteSnackbarHost provides snackbar.takeUnless { showStartup }) {
        NavHost(nav, startDestination = "recipes", modifier = Modifier.fillMaxSize()) {
            composable("recipes") {
                LifecycleResumeEffect(Unit) {
                    recipes.onBrowseVisible(preferences.state.value.saved)
                    onPauseOrDispose { recipes.onBrowseHidden() }
                }
                AppPage("recipes", back, ::navigate) {
                RecipeScreen(recipeState, recipes::onEvent,
                    currentPreviewId = cookingState.previewId, onResume = { navigate("cooking/$it") },
                    onIngredients = { navigate("whatcanicook") },
                    onPreferences = { navigate("preferences") },
                    favoriteControls = favoriteControls,
                    onRecipe = { recipe -> navigate("recipe/${recipe.id}") })
                }
            }
            composable("preferences") { PreferencesPage(preferenceState, preferences::onEvent, back, ::navigate) }
            composable("whatcanicook") {
                AiPageOperations(ingredients::enterPage)
                AppPage("whatcanicook", back, ::navigate) {
                WhatCanICookScreen(ingredientState, ingredients::onEvent,
                    aiTask = ingredientAi, onCancelAi = ingredients::cancelAi, onRetryAi = ingredients::retryAi,
                    onDismissDiscovery = ingredients::dismissDiscovery,
                    voiceControls = { VoiceControls(dependencies, { "ingredients-${ingredients.state.value.inputRevision}" },
                        { ingredients.onEvent(IngredientsEvent.Description(it)) }, compact = true) },
                    onPreferences = { navigate("preferences") },
                    shoppingEnabled = shoppingState.canChange,
                    onAddMissing = { id ->
                        val entries = ingredients.shoppingEntriesFor(id)
                        if (entries == null) shopping.notice("Results changed. Find recipes again before adding ingredients.")
                        else shopping.add(entries)
                    }) { recipe -> navigate("recipe/${recipe.id}?origin=ingredients") }
                }
            }
            composable("saved") { AppPage("saved", back, ::navigate) {
                SavedScreen(favoriteState, { navigate("recipes") },
                    { navigate("recipe/$it?origin=saved") }, favorites::remove, favorites::retryLoad, favorites::search)
            } }
            composable("personal") { AppPage("personal", back, ::navigate) {
                PersonalRecipesScreen(personalState, personal, { navigate("recipes") }) { navigate("personal/detail/$it") }
            } }
            composable("personal/edit") {
                var leaveRequested by remember { mutableStateOf(false) }
                AppPage("personal/edit", { leaveRequested = true }, ::navigate) {
                    if (personalState.editor == null) ExpiredPreviewScreen { navigate("personal") }
                    else PersonalRecipeEditor(personalState, personal, leaveRequested, { leaveRequested = false }, back) { id ->
                        nav.navigate("personal/detail/$id") { popUpTo("personal/edit") { inclusive = true }; launchSingleTop = true }
                    }
                }
            }
            composable("personal/detail/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                val value = personalState.recipes.find { it.id == id }
                AppPage("personal/detail", back, ::navigate) {
                    when {
                        personalState.loading -> LoadingState(stringResource(R.string.personal_loading))
                        value == null -> ScreenList("personal-missing") {
                            item { Text(stringResource(R.string.personal_missing)) }
                            item { SecondaryAction(stringResource(R.string.personal_title), { navigate("personal") }) }
                        }
                        else -> PersonalRecipeDetail(value, personalState,
                            onEdit = { openPersonal(personal.reviewInput(value)) },
                            onCopy = { openPersonal(personal.reviewInput(value), copy = true) },
                            onDelete = { personal.remove(id) { navigate("personal") } },
                            onShopping = { shopping.addPersonal(shoppingEntries(value.recipe), replaceAll = true, recipeId = value.id) },
                            onReview = { openReview(personal.reviewInput(value).reviewSource()) })
                    }
                }
            }
            composable("shopping") { AppPage("shopping", back, ::navigate) {
                ShoppingScreen(shoppingState, shopping) { navigate("recipes") }
            } }
            composable("settings") { AppPage("settings", back, ::navigate) { SettingsScreen(dependencies = dependencies,
                onAccount = if (accountPage != null) ({ navigate("account") }) else null,
                onRegisterSource = recipes::registerSource) { navigate("prototype") } } }
            composable("account") { AppPage("account", back, ::navigate) {
                accountPage?.invoke(preferenceState.hasChanges || reviewState.dirty || personalState.editor?.dirty == true ||
                    checklistState.snapshot != null && !checklistState.started || cookingState.preview != null && !cookingState.completed)
            } }
            composable("prototype") { AppPage("prototype", back, ::navigate) { PrototypeGalleryScreen { navigate("sample/$it") } } }
            composable("sample/{scenario}") { stack -> PrototypeScenarioHost(stack.arguments?.getString("scenario").orEmpty(), back) }
            composable("recipe/{recipeId}?origin={origin}") { backStack ->
                val recipeId = backStack.arguments?.getString("recipeId").orEmpty()
                val fromIngredients = backStack.arguments?.getString("origin") == "ingredients"
                val fromSaved = backStack.arguments?.getString("origin") == "saved"
                fun loadDetail(retry: Boolean = false) {
                    if (fromSaved) favorites.loadDetail(recipeId, backStack.id, retry)
                    else recipes.loadDetail(recipeId, retry,
                        if (fromIngredients) ingredients.assessedDetail(recipeId) ?: AssessedRecipeDetail(null, emptyList()) else null)
                }
                LaunchedEffect(backStack.id, recipeId, fromIngredients, fromSaved) { loadDetail() }
                AiPageOperations(review::enterPage)
                val detail = (if (fromSaved) savedDetail else recipeDetail).takeIf { it.recipeId == recipeId }
                val input = detail?.source
                LaunchedEffect(input?.key) { review.activatePreparationSource(input) }
                AppPage("recipe/details", back, ::navigate, actions = {
                    if (detail?.status == ContentStatus.READY && input != null) {
                        FavoriteButton(recipeId, input.recipe.title, favoriteState) { favorites.toggle(input.recipe, input.metadata()) }
                        RecipeSourceMenu(input.reviewSource(), input.rawTags)
                    }
                }) {
                val prepared = reviewState.preparedCandidate?.takeIf {
                    input != null && it.sourceKey == input.key && it.version == input.version
                }
                var previewDraft by remember(prepared) { mutableStateOf(false) }
                var showPreparation by rememberSaveable(input?.key) { mutableStateOf(false) }
                if (fromSaved && detail?.status == ContentStatus.ERROR) {
                    ScreenList("saved-detail-error") {
                        item { ErrorState(detail.errorMessage ?: "Saved recipe could not be opened",
                            "Try again or return to your saved recipes.", onRetry = { loadDetail(retry = true) }) }
                        item { SecondaryAction("Back to saved recipes", { navigate("saved") }) }
                    }
                } else RecipeDetailScreen(input?.recipe, detail == null || detail.status == ContentStatus.LOADING, source = input?.reviewSource(),
                    loadFailed = detail?.status == ContentStatus.ERROR, onRetry = { loadDetail(retry = true) },
                    preferenceIssues = detail?.preferenceIssues.orEmpty(),
                    selectedFlavors = preferenceState.saved.flavors,
                    shoppingControls = { recipe ->
                        SecondaryAction("Add to shopping list", { shopping.add(shoppingEntries(recipe)) },
                            Modifier.testTag("detail-add-shopping"), enabled = shoppingState.canChange && recipe.ingredients.any { it.name.isNotBlank() })
                    },
                    preparationControls = {
                        if (input != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SecondaryAction(stringResource(R.string.personal_create), { openPersonal(input) })
                                if (review.canPrepare(input)) {
                                    TextButton({ showPreparation = !showPreparation }, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        .testTag("detail-preparation-toggle").semantics { stateDescription = if (showPreparation) "Expanded" else "Collapsed" },
                                        shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                                        Text("Optional: organize with AI", Modifier.weight(1f))
                                        Icon(if (showPreparation) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
                                    }
                                    if (showPreparation) {
                                        Text("Create a step-by-step draft from the original text, then check it before cooking.",
                                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        SecondaryAction("Organize steps with AI", { review.prepare(input) },
                                            Modifier.testTag("detail-organize-steps"), enabled = !preparationAi.running)
                                    }
                                    if (preparationAi.running || preparationAi.error != null)
                                        AiRequestPanel(preparationAi, review::cancelAi, review::retryAi)
                                    if (prepared != null) {
                                        Text("Organized steps are ready to review.",
                                            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary)
                                        SecondaryAction("Review organized draft", { previewDraft = true },
                                            Modifier.testTag("detail-review-organized-draft"))
                                    }
                                }
                            }
                        }
                    }) {
                    input?.let { openReview(it.reviewSource()) }
                }
                if (previewDraft && prepared != null) OrganizedRecipeDraftDialog(prepared, { previewDraft = false }) {
                    previewDraft = false
                    openReview(prepared)
                }
                }
            }
            composable("review/{recipeId}") { backStack ->
                AppPage("review/check", back, ::navigate, actions = {
                    reviewState.source?.takeIf { it.sourceKey == backStack.arguments?.getString("recipeId") }?.let {
                        RecipeSourceMenu(it, reviewInput(it.sourceKey)?.rawTags, showOriginalText = true)
                    }
                }) {
                if (reviewState.source?.sourceKey == backStack.arguments?.getString("recipeId")) {
                    ReviewFlow(review, cooking, onAccepted = { navigate("cooking/$it") }, sourceInput = reviewState.source?.sourceKey?.let(::reviewInput),
                        onSavePersonal = { snapshot ->
                            reviewState.source?.sourceKey?.let(::reviewInput)?.let { openPersonal(it, snapshot.recipe) }
                        },
                        onPreparationRequested = { snapshot ->
                            preparation.open(snapshot, checkNotNull(review.state.value.source).sourceKey, review.state.value.editRevision)
                            navigate("preparation/${snapshot.previewId}")
                        })
                } else ExpiredPreviewScreen(::recoverToBrowse)
                }
            }
            composable("preparation/{previewId}") { backStack ->
                AppPage("preparation/checklist", back, ::navigate) {
                    val id = backStack.arguments?.getString("previewId")
                    if (id != null && checklistState.previewId == id && reviewState.pending?.previewId == id && !checklistState.started)
                        PreparationChecklistRoute(preparation, review, cooking, shopping, onAccepted = { accepted ->
                            nav.navigate("cooking/$accepted") {
                                popUpTo("preparation/$accepted") { inclusive = true }
                                launchSingleTop = true
                            }
                        }, onSettings = if (accountPage == null) ({ navigate("settings") }) else null)
                    else ExpiredPreviewScreen(::recoverToBrowse)
                }
            }
            composable("preparation/{previewId}/shopping") { backStack ->
                AppPage("shopping/from-preparation", back, ::navigate) {
                    val id = backStack.arguments?.getString("previewId")
                    if (id != null && checklistState.previewId == id && reviewState.pending?.previewId == id && !checklistState.started)
                        ShoppingScreen(shoppingState, shopping) { navigate("recipes") }
                    else ExpiredPreviewScreen(::recoverToBrowse)
                }
            }
            composable("cooking/{previewId}") { backStack ->
                AppPage("cooking/preview", back, ::navigate) {
                val id = backStack.arguments?.getString("previewId")
                if (cookingState.previewId == id && id != null) LiveCookingRoute(cooking, dependencies, favoriteControls = {
                    cookingState.preview?.originalRecipe?.let { original ->
                        SecondaryAction(if (original.id in favoriteState.busyIds) "Saving…"
                            else if (cookingState.preview?.personal != null) stringResource(if (favoriteState.isFavorite(original.id)) R.string.personal_remove_original else R.string.personal_save_original)
                            else if (favoriteState.isFavorite(original.id)) "Remove from saved recipes" else "Save recipe",
                            { favorites.toggle(original, cookingState.preview?.originalSource) },
                            Modifier.testTag("completion-favorite"), enabled = favoriteState.canChange(original.id))
                    }
                })
                else ExpiredPreviewScreen(::recoverToBrowse)
                }
            }
        }
    }
    if (showStartup) {
        if (startupState.status == StartupRecommendationStatus.NO_MATCH) NoStartupMatchesDialog(
            onDismiss = { startup.dismiss() },
            onAdjust = { startup.dismiss(); navigate("preferences") })
        startupState.recipe?.let { recipe ->
            StartupRecommendationDialog(recipe, startupState.kind, { startup.dismiss() }, {
                startup.dismiss()?.let { navigate("recipe/${it.id}") }
            }, favoriteControls = { favoriteControls(recipe) }, snackbar = snackbar)
        }
    }
    requestedDraft?.let { target -> ConfirmationDialog("Discard the previous recipe draft?",
        "Opening a different recipe replaces the editable draft. Your accepted cooking demo is kept.", "Discard & open", {
            if (reviewInput(target.sourceKey) != null) {
                review.open(target, discardConfirmed = true)
                navigate("review/${target.sourceKey}")
            } else review.showNotice("The source is no longer available. Open it again from Browse.")
            requestedDraft = null
        }, { requestedDraft = null }) }
    requestedPersonal?.let { open -> ConfirmationDialog(stringResource(R.string.personal_replace_draft),
        stringResource(R.string.personal_replace_text), stringResource(R.string.personal_discard),
        { requestedPersonal = null; open() }, { requestedPersonal = null }) }
    if (shoppingState.replacement != null) ConfirmationDialog(stringResource(R.string.personal_shopping_update),
        stringResource(R.string.personal_shopping_message), stringResource(R.string.personal_update),
        shopping::confirmReplacement, shopping::dismissReplacement)
}

@Composable
fun ExpiredPreviewScreen(onBrowse: () -> Unit) {
    ScreenList("expired-preview") {
        item { EmptyState("This demo is no longer available", "In-memory drafts and demos cannot be restored after the process ends. Choose a recipe and check it again.") }
        item { PrimaryAction("Choose a recipe again", onBrowse) }
    }
}
