package com.group26.aicooking.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.group26.aicooking.AppDependencies
import com.group26.aicooking.data.local.timer.AndroidTimerAlarmScheduler
import com.group26.aicooking.data.local.timer.TimerAlertPlayer
import com.group26.aicooking.domain.usecase.NoOpTimerAlarmScheduler
import com.group26.aicooking.R
import com.group26.aicooking.account.AccountAiStatus
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.MealSlot
import com.group26.aicooking.voice.VoiceControls
import com.group26.aicooking.voice.CookieGreetingSelector
import com.group26.aicooking.voice.appVoiceLanguage
import com.group26.aicooking.voice.rememberVoiceInput
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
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
import com.group26.aicooking.ui.planner.*
import com.group26.aicooking.domain.model.shoppingEntries
import java.time.LocalDate
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

private data class AppDestination(val route: String, val label: Int, val icon: ImageVector, val shortLabel: Int = label)

private val appDestinations = listOf(
    AppDestination("recipes", R.string.nav_browse, Icons.Default.Search),
    AppDestination("whatcanicook", R.string.nav_ingredients, Icons.AutoMirrored.Filled.List, R.string.nav_ingredients_short),
    AppDestination("saved", R.string.nav_saved, Icons.Default.FavoriteBorder),
    AppDestination("personal", R.string.personal_title, Icons.Default.Person),
    AppDestination("shopping", R.string.nav_shopping, Icons.Default.ShoppingCart, R.string.nav_shopping_short),
)

/** Shared real page frame; isolated layout fixtures must use the target route's frame too. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold(route: String, onBack: (() -> Unit)?, onNavigate: (String) -> Unit,
    actions: @Composable RowScope.() -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    val root = appDestinations.any { it.route == route }
    val windowSize = LocalWindowInfo.current.containerSize
    val compactCookingInput = route.startsWith("cooking") && windowSize.width > windowSize.height &&
        WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val appBarHeight = with(LocalDensity.current) { MaterialTheme.typography.titleMedium.lineHeight.toDp() * 2 + 16.dp }.coerceAtLeast(64.dp)
    val actionFooterHeight = remember(route) { mutableIntStateOf(0) }
    CompositionLocalProvider(LocalActionFooterHeight provides actionFooterHeight) {
    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(), containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { LocalFavoriteSnackbarHost.current?.let {
            LocalizedSnackbarHost(it, Modifier.padding(bottom = with(LocalDensity.current) { actionFooterHeight.intValue.toDp() }))
        } },
        topBar = {
            if (!compactCookingInput) TopAppBar(title = { Text(when {
                root -> stringResource(R.string.app_name)
                route.startsWith("cooking") -> stringResource(R.string.nav_cooking_guide)
                route.startsWith("review") -> stringResource(R.string.nav_recipe_check)
                route.startsWith("preparation") -> stringResource(R.string.preparation_checklist_title)
                route.startsWith("shopping/") -> stringResource(R.string.shopping_title)
                route == "planner" -> stringResource(R.string.planner_title)
                route == "planner/pick" -> stringResource(R.string.planner_choose)
                route == "planner/groceries" -> stringResource(R.string.planner_groceries)
                route.startsWith("recipe/") -> stringResource(R.string.nav_recipe_details)
                route.startsWith("personal") -> stringResource(R.string.personal_title)
                route == "preferences" -> stringResource(R.string.nav_preferences)
                route == "settings" -> stringResource(R.string.nav_settings)
                route == "account" -> stringResource(com.group26.aicooking.R.string.account_title)
                else -> stringResource(R.string.nav_prototype_states)
            }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                expandedHeight = appBarHeight,
                navigationIcon = {
                    if (root) Image(painterResource(R.drawable.ic_cooking), null,
                        Modifier.padding(start = 20.dp, end = 4.dp).size(32.dp).clip(RoundedCornerShape(10.dp))
                            .testTag("app-brand-icon"))
                    else if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                },
                actions = { if (root) {
                    val buttonColors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.primary)
                    FilledTonalIconButton({ onNavigate("planner/${LocalDate.now()}") }, Modifier.testTag("open-meal-plan"),
                        colors = buttonColors) { Icon(Icons.Default.DateRange, stringResource(R.string.planner_title)) }
                    FilledTonalIconButton({ onNavigate("preferences") }, Modifier.testTag("nav-preferences"),
                        colors = buttonColors) { Icon(painterResource(R.drawable.ic_filter), stringResource(R.string.nav_preferences)) }
                    FilledTonalIconButton({ onNavigate("settings") }, Modifier.testTag("nav-settings"),
                        colors = buttonColors) { Icon(Icons.Default.Settings, stringResource(R.string.nav_settings)) }
                    Spacer(Modifier.width(12.dp))
                }; actions() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        },
        bottomBar = { if (root) Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AppNavigationBar(route, onNavigate)
        } }, content = content,
    )
    }
}

@Composable
private fun AppNavigationBar(route: String, onNavigate: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableWidth = this.maxWidth
        val textAdjustedWidth = availableWidth / LocalDensity.current.fontScale
        val colors = MaterialTheme.colorScheme
        if (textAdjustedWidth < 235.dp) {
            Surface(color = colors.surface) {
                Column(Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets).selectableGroup()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        AppNavigationItems(appDestinations.take(3), route, onNavigate, compact = true)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        AppNavigationItems(appDestinations.drop(3), route, onNavigate, compact = false)
                    }
                }
            }
        } else {
            val wrapLabels = textAdjustedWidth < 380.dp
            val useShortLabels = availableWidth < 600.dp || wrapLabels
            NavigationBar(containerColor = colors.surface, tonalElevation = 0.dp) {
                AppNavigationItems(appDestinations, route, onNavigate, compact = useShortLabels,
                    labelLines = if (wrapLabels) 2 else 1)
            }
        }
    }
}

@Composable
private fun RowScope.AppNavigationItems(destinations: List<AppDestination>, route: String, onNavigate: (String) -> Unit,
    compact: Boolean, labelLines: Int = 1) {
    val colors = MaterialTheme.colorScheme
    val itemColors = NavigationBarItemDefaults.colors(
        indicatorColor = colors.primaryContainer,
        selectedIconColor = colors.onPrimaryContainer,
        selectedTextColor = colors.primary,
        unselectedIconColor = colors.onSurfaceVariant,
        unselectedTextColor = colors.onSurfaceVariant,
    )
    destinations.forEach { destination ->
        val label = stringResource(destination.label)
        val visibleLabel = if (compact) stringResource(destination.shortLabel) else label
        val selected = route == destination.route
        NavigationBarItem(selected, { onNavigate(destination.route) },
            icon = { Icon(destination.icon, null) }, label = {
                Text(visibleLabel, Modifier.clearAndSetSemantics { }, minLines = labelLines,
                    textAlign = TextAlign.Center,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
            }, colors = itemColors,
            modifier = Modifier.testTag("nav-${destination.route}").semantics { contentDescription = label })
    }
}

@Composable
fun AppPage(route: String, onBack: (() -> Unit)?, onNavigate: (String) -> Unit,
    actions: @Composable RowScope.() -> Unit = {}, content: @Composable () -> Unit) {
    AppScaffold(route, onBack, onNavigate, actions) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) { content() }
    }
}

@Composable
fun CookingApp(dependencies: AppDependencies, loadAiStatus: (suspend () -> AccountAiStatus)? = null,
    launching: Boolean = false,
    completePreferenceSetup: (suspend () -> Unit)? = null,
    accountPage: (@Composable (Boolean) -> Unit)? = null) {
    val nav = rememberNavController()
    val context = LocalContext.current.applicationContext
    val preferences: PreferencesViewModel = viewModel(factory = viewModelFactory {
        initializer { PreferencesViewModel(dependencies.createPreferencesRepository(context)) }
    })
    val preferenceState by preferences.state.collectAsStateWithLifecycle()
    if (completePreferenceSetup != null) {
        if (!launching) {
            val region = remember(context, LocalConfiguration.current) { systemRegion(context) }
            AppPage("preferences", onBack = null, onNavigate = {}) {
                PreferencesScreen(preferenceState, preferences::onEvent,
                    cuisineRecommendations = remember(region) { recommendedCuisines(emptyList(), emptyList(), region) },
                    onConfirmSetup = { preferences.confirmSetup(completePreferenceSetup) })
            }
        }
        return
    }
    // No recipe ViewModel (and therefore no default query) exists before storage is read.
    if (preferenceState.loadStatus != PreferencesLoadStatus.READY) {
        PreferencesLoadingScreen(preferenceState) { preferences.onEvent(PreferencesEvent.RetryLoad) }
        return
    }
    // Main-flow instances share the supplied account scope, outside navigation entries.
    val personalization: PersonalizationViewModel = viewModel(factory = viewModelFactory {
        initializer { PersonalizationViewModel(dependencies.createFavoriteRepository(context),
            dependencies.createBrowseHistoryRepository(context), dependencies.createSearchPersonalizationRepository(context)) }
    })
    val personalizationState by personalization.state.collectAsStateWithLifecycle()
    val startup: StartupRecommendationViewModel = viewModel(factory = viewModelFactory {
        initializer { StartupRecommendationViewModel(dependencies.recipes,
            dependencies.startupRecommendationEnabled, dependencies.localTimeProvider) }
    })
    val startupState by startup.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(startup, preferenceState.saved, personalizationState.copy(templates = emptyList())) {
        if (personalizationState.ready && !personalizationState.failed)
            startup.load(preferenceState.saved, personalizationState.signals)
        onPauseOrDispose { }
    }
    val recipes: RecipeViewModel = viewModel(factory = viewModelFactory {
        initializer { RecipeViewModel(dependencies.recipes, preferenceState.saved) }
    })
    val ingredients: IngredientsViewModel = viewModel(factory = viewModelFactory {
        initializer { IngredientsViewModel(dependencies.ai, dependencies.recipes, preferenceState.saved) }
    })
    LaunchedEffect(personalizationState.signals) { ingredients.onRecommendationSignals(personalizationState.signals) }
    val cooking: CookingViewModel = viewModel(factory = viewModelFactory {
        initializer { CookingViewModel(dependencies.ai, onHistory = personalization::recordCooking,
            alarmScheduler = if (dependencies.realDevices) AndroidTimerAlarmScheduler(context)
                else NoOpTimerAlarmScheduler) }
    })
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(cooking, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> cooking.onAppForegroundChanged(true)
                Lifecycle.Event.ON_STOP -> cooking.onAppForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        cooking.onAppForegroundChanged(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        onDispose { lifecycle.removeObserver(observer); cooking.onAppForegroundChanged(false) }
    }
    val timerAlert = remember(dependencies) {
        if (dependencies.realDevices) TimerAlertPlayer(context.applicationContext) else null
    }
    DisposableEffect(timerAlert) { onDispose { timerAlert?.close() } }
    LaunchedEffect(cooking, timerAlert) {
        cooking.foregroundAlerts.collect { timerAlert?.play() }
    }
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
    val mealPlan: MealPlanViewModel = viewModel(factory = viewModelFactory {
        initializer { MealPlanViewModel(dependencies.createMealPlanRepository(context)) }
    })
    val mealPlanState by mealPlan.state.collectAsStateWithLifecycle()
    val favoriteState by favorites.state.collectAsStateWithLifecycle()
    val personal: PersonalRecipesViewModel = viewModel(factory = viewModelFactory {
        initializer { PersonalRecipesViewModel(dependencies.createPersonalRepository(context)) }
    })
    val personalState by personal.state.collectAsStateWithLifecycle()
    val savedDetail by favorites.detail.collectAsStateWithLifecycle()
    val favoriteControls: @Composable (Recipe, Boolean) -> Unit = { recipe, animateSelection ->
        FavoriteButton(recipe.id, recipeTitle(recipe), favoriteState, animateSelection) {
            favorites.toggle(recipe.id) { recipes.favoriteSource(recipe) }
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val messageScope = rememberCoroutineScope()
    val saveSearchFailed = stringResource(R.string.ingredients_search_change_failed)
    fun saveSearchChange(write: suspend () -> Unit) {
        messageScope.launch {
            try {
                write()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbar.showSnackbar(saveSearchFailed)
            }
        }
    }
    val flavorsSavedMessage = stringResource(R.string.ingredients_flavors_saved)
    val flavorsSaveFailedMessage = stringResource(R.string.ingredients_flavors_save_failed)
    val personalizationError = stringResource(R.string.recommendation_data_failed)
    val personalizationRetry = stringResource(R.string.preferences_try_again)
    val cookingHistoryError = stringResource(R.string.recommendation_cooking_history_save_failed)
    val cookingWriteFailures by personalization.cookingWriteFailures.collectAsStateWithLifecycle(initialValue = 0)
    LaunchedEffect(cookingWriteFailures) {
        if (cookingWriteFailures > 0 &&
            snackbar.showSnackbar(cookingHistoryError, personalizationRetry) == SnackbarResult.ActionPerformed)
            personalization.retryCookingWrites()
    }
    LaunchedEffect(personalizationState.failed) {
        if (personalizationState.failed && snackbar.showSnackbar(personalizationError, personalizationRetry) == SnackbarResult.ActionPerformed)
            personalization.retry()
    }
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
    val cookieGreetings = remember { CookieGreetingSelector() }
    var requestedDraft by remember { mutableStateOf<(() -> Unit)?>(null) }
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
        // Tab restoration would restore the expired Preparation/Cooking stack again.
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
    val stepsNeedChanges = stringResource(R.string.detail_steps_need_changes)
    val editSteps = stringResource(R.string.review_edit_steps)
    val recipeUnavailable = stringResource(R.string.detail_unavailable)
    fun showPreparation(snapshot: ReviewedRecipePreview) {
        val draft = review.state.value
        val source = draft.source ?: return
        preparation.open(snapshot, source.sourceKey, draft.editRevision)
        navigate("preparation/${snapshot.previewId}")
    }
    fun openStepEditor(target: PrototypeRecipe, stepId: String? = null, discardConfirmed: Boolean = false) {
        if (!review.open(target, discardConfirmed)) {
            requestedDraft = { openStepEditor(target, stepId, discardConfirmed = true) }
            return
        }
        val route = "review/${target.sourceKey}"
        navigate(if (stepId == null) route else "$route?stepId=${Uri.encode(stepId)}")
    }
    fun openPreparation(target: PrototypeRecipe, discardConfirmed: Boolean = false) {
        val input = reviewInput(target.sourceKey)
        if (input == null) {
            messageScope.launch { snackbar.showSnackbar(recipeUnavailable) }
            return
        }
        if (!review.open(target, discardConfirmed)) {
            requestedDraft = { openPreparation(target, discardConfirmed = true) }
            return
        }
        review.state.value.acceptedId?.let { accepted ->
            if (cooking.state.value.previewId == accepted) navigate("cooking/$accepted")
            else messageScope.launch { snackbar.showSnackbar(recipeUnavailable) }
            return
        }
        val snapshot = review.beginSubmission(input)
        if (snapshot == null) {
            messageScope.launch {
                if (snackbar.showSnackbar(stepsNeedChanges, editSteps) == SnackbarResult.ActionPerformed)
                    openStepEditor(target)
            }
            return
        }
        showPreparation(snapshot)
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
    CompositionLocalProvider(LocalFavoriteSnackbarHost provides snackbar) {
        NavHost(nav, startDestination = "recipes", modifier = Modifier.fillMaxSize()) {
            composable("recipes") { entry ->
                LifecycleResumeEffect(Unit) {
                    recipes.onBrowseVisible(preferences.state.value.saved)
                    onPauseOrDispose { recipes.onBrowseHidden() }
                }
                AppPage("recipes", back, ::navigate) {
                val activeCooking = cookingState.takeUnless { it.completed }
                RecipeScreen(recipeState, recipes::onEvent,
                    recommendation = startupState, onDismissRecommendation = { startup.dismiss() },
                    onRecommend = {
                        if (personalizationState.ready && !personalizationState.failed)
                            startup.recommendAnother(preferences.state.value.saved, personalizationState.signals)
                        else personalization.retry()
                    },
                    allowStartupRecommendationSheet = destination == entry, launching = launching,
                    cookingRecipe = activeCooking?.recipe,
                    onResume = activeCooking?.previewId?.let { id -> { navigate("cooking/$id") } },
                    onIngredients = { navigate("whatcanicook") },
                    onPreferences = { navigate("preferences") },
                    favoriteControls = favoriteControls,
                    onRecipe = { recipe -> navigate("recipe/${recipe.id}") })
                }
            }
            composable("preferences") {
                val savedRecipes = favoriteState.recipes
                val personalRecipes = personalState.recipes
                val region = remember(context, LocalConfiguration.current) { systemRegion(context) }
                val cuisineRecommendations = remember(savedRecipes, personalRecipes, region) {
                    recommendedCuisines(savedRecipes, personalRecipes, region)
                }
                PreferencesPage(preferenceState, preferences::onEvent, back, ::navigate,
                    cuisineRecommendations = cuisineRecommendations)
            }
            composable("whatcanicook") {
                AiPageOperations(ingredients::enterPage)
                var greetingId by rememberSaveable { mutableStateOf<Int?>(null) }
                var introductionPending by rememberSaveable { mutableStateOf(false) }
                val inputLanguage = appVoiceLanguage()
                SideEffect { ingredients.setVoiceLanguage(inputLanguage.tag) }
                val greeting = greetingId?.let {
                    stringResource(R.string.cookie_greeting, stringResource(it)) + " " +
                        stringResource(if (ingredientState.cookieRecipeSearch)
                            R.string.cookie_search_intro else R.string.cookie_ingredients_question)
                }
                val ingredientVoice = rememberVoiceInput(dependencies,
                    { "ingredients-${ingredients.state.value.inputRevision}-${ingredients.aiState.value.running}" },
                    { text -> ingredients.onEvent(if (ingredients.state.value.discoveryEnabled) IngredientsEvent.VoiceDraft(text)
                        else IngredientsEvent.Description(text)) },
                    introduction = greeting.takeIf { introductionPending }, onIntroductionStarted = { introductionPending = false })
                AppPage("whatcanicook", back, ::navigate) {
                WhatCanICookScreen(ingredientState, ingredients::onEvent,
                    recipeDetail = { ingredients.assessedDetail(it)?.recipe },
                    aiTask = ingredientAi, onCancelAi = ingredients::cancelAi, onRetryAi = ingredients::retryAi,
                    onDismissDiscovery = { introductionPending = false; ingredientVoice.stop(); ingredients.dismissDiscovery() },
                    canSaveFlavors = preferenceState.canEdit,
                    templates = personalizationState.templates,
                    onSaveTemplate = { template, create -> saveSearchChange { personalization.saveTemplate(template, create) } },
                    onDeleteTemplate = { id -> saveSearchChange { personalization.deleteTemplate(id) } },
                    onRecipeFeedback = { id, value -> saveSearchChange { personalization.setLessRecommended(id, value) } },
                    onSaveFlavors = { selected ->
                        preferences.saveSearchFlavors(selected) { saved ->
                            messageScope.launch { snackbar.showSnackbar(if (saved) flavorsSavedMessage else flavorsSaveFailedMessage) }
                        }
                    },
                    greeting = greeting,
                    voiceInput = ingredientVoice,
                    onOpenAssistant = {
                        ingredientVoice.stop()
                        ingredients.startIngredientSession()
                        if (greetingId == null) {
                            greetingId = cookieGreetings.next(dependencies.localTimeProvider())
                            introductionPending = true
                        }
                    },
                    voiceControls = { VoiceControls(ingredientVoice, compact = true) },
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
                    RecordRecipeBrowse(personalization, entry.id,
                        value?.id?.takeUnless { personalState.loading }, destination == entry)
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
                            onReview = { openPreparation(personal.reviewInput(value).reviewSource()) },
                            schedule = { ScheduleRecipeButton(value.recipe, mealPlanState, mealPlan) { navigate("planner/$it") } })
                    }
                }
            }
            composable("shopping") {
                AppPage("shopping", back, ::navigate) {
                    ShoppingScreen(shoppingState, shopping) { navigate("recipes") }
                }
            }
            composable("planner/{date}") { entry ->
                val date = LocalDate.parse(requireNotNull(entry.arguments?.getString("date")))
                AppPage("planner", back, ::navigate) {
                    MealPlanScreen(date, mealPlanState, mealPlan,
                        onPick = { navigate("planner/pick/${it.id}") }, onGroceries = { navigate("planner/groceries/$it") })
                }
            }
            composable("planner/pick/{slot}") { entry ->
                val slot = MealSlot.parse(requireNotNull(entry.arguments?.getString("slot")))
                AppPage("planner/pick", back, ::navigate) {
                    MealRecipePicker(slot, favoriteState, personalState, mealPlanState, mealPlan,
                        catalog = dependencies.recipes, preferences = preferenceState.saved, signals = personalizationState.signals,
                        onRetrySaved = favorites::retryLoad, onRetryPersonal = personal::load,
                        onBrowse = ::recoverToBrowse, onSaved = back)
                }
            }
            composable("planner/groceries/{date}") { entry ->
                val date = LocalDate.parse(requireNotNull(entry.arguments?.getString("date")))
                AppPage("planner/groceries", back, ::navigate) { MealGroceriesScreen(date, mealPlanState, mealPlan::load) }
            }
            composable("settings") { AppPage("settings", back, ::navigate) { SettingsScreen(dependencies = dependencies,
                onAccount = if (accountPage != null) ({ navigate("account") }) else null,
                loadAiStatus = loadAiStatus,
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
                        if (fromIngredients) ingredients.assessedDetail(recipeId) ?: AssessedRecipeDetail(null, emptyList()) else null,
                        visitId = backStack.id)
                }
                LaunchedEffect(backStack.id, recipeId, fromIngredients, fromSaved) { loadDetail() }
                AiPageOperations(review::enterPage)
                val detail = (if (fromSaved) savedDetail else recipeDetail).takeIf { it.recipeId == recipeId }
                val input = detail?.source
                val eligibleSource = detail?.takeIf { it.status == ContentStatus.READY }?.source?.takeIf(review::canPrepare)
                LaunchedEffect(input?.key) { review.activatePreparationSource(input) }
                AppPage("recipe/details", back, ::navigate, actions = {
                    if (detail?.status == ContentStatus.READY && input != null) {
                        FavoriteButton(recipeId, recipeTitle(input.recipe), favoriteState) { favorites.toggle(input.recipe, input.metadata()) }
                        RecipeSourceMenu(input.reviewSource(), input.rawTags)
                    }
                }) {
                 var showOrganization by rememberSaveable(eligibleSource?.key) { mutableStateOf(false) }
                RecordRecipeBrowse(personalization, backStack.id,
                    input?.recipe?.id?.takeIf { detail.status == ContentStatus.READY && detail.visitId == backStack.id },
                    destination == backStack)
                if (fromSaved && detail?.status == ContentStatus.ERROR) {
                    ScreenList("saved-detail-error") {
                        item { ErrorState(detail.errorMessage ?: "Saved recipe could not be opened",
                            stringResource(R.string.detail_saved_retry_hint), onRetry = { loadDetail(retry = true) }) }
                        item { SecondaryAction(stringResource(R.string.detail_back_to_saved), { navigate("saved") }) }
                    }
                } else RecipeDetailScreen(input?.recipe, detail == null || detail.status == ContentStatus.LOADING, source = input?.reviewSource(),
                    loadFailed = detail?.status == ContentStatus.ERROR, onRetry = { loadDetail(retry = true) },
                    preferenceIssues = detail?.preferenceIssues.orEmpty(),
                    selectedFlavors = if (fromIngredients) ingredientState.rankingFlavors else preferenceState.saved.flavors,
                    shoppingControls = { recipe ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            TonalToolButton(stringResource(R.string.personal_add_shopping), { shopping.add(shoppingEntries(recipe)) },
                                { Icon(Icons.Default.ShoppingCart, null, Modifier.size(20.dp)) },
                                Modifier.fillMaxWidth().testTag("detail-add-shopping"),
                                enabled = shoppingState.canChange && recipe.ingredients.any { it.name.isNotBlank() })
                            ScheduleRecipeButton(recipe, mealPlanState, mealPlan) { navigate("planner/$it") }
                        }
                    },
                     onOpenOrganization = eligibleSource?.let { { showOrganization = true } },
                    onEditStep = input?.let { editInput -> { stepId: String? -> openStepEditor(editInput.reviewSource(), stepId) } },
                    preparationControls = {
                         if (input != null) TonalToolButton(stringResource(R.string.personal_create), { openPersonal(input) },
                             { Icon(Icons.Default.Edit, null, Modifier.size(20.dp)) }, Modifier.fillMaxWidth())
                    }) {
                    input?.let { openPreparation(it.reviewSource()) }
                }
                if (showOrganization && eligibleSource != null) RecipeOrganizationSheet(eligibleSource, review,
                    onDismiss = { showOrganization = false }, onEditStep = { target, stepId ->
                        showOrganization = false
                        openStepEditor(target, stepId)
                    }) {
                    showOrganization = false
                    openPreparation(it)
                }
                }
            }
            composable("review/{sourceKey}?stepId={stepId}", arguments = listOf(navArgument("stepId") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            })) { entry ->
                val source = reviewState.source?.takeIf { it.sourceKey == entry.arguments?.getString("sourceKey") }
                val input = source?.sourceKey?.let(::reviewInput)
                AppPage("review/check", back, ::navigate, actions = {
                    if (source != null) RecipeSourceMenu(source, input?.rawTags, showOriginalText = true)
                }) {
                    if (source != null) ReviewFlow(review, cooking, onAccepted = { navigate("cooking/$it") },
                        sourceInput = input, onPreparationRequested = ::showPreparation,
                        onSavePersonal = input?.let { original -> { snapshot -> openPersonal(original, snapshot.recipe) } },
                        initialStepId = entry.arguments?.getString("stepId"))
                    else ExpiredPreviewScreen(::recoverToBrowse)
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
                AppPage("cooking/preview", back, ::navigate, actions = {
                    if (cookingState.previewId == backStack.arguments?.getString("previewId")) CookingSourceMenu(cookingState)
                }) {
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
    requestedDraft?.let { open -> ConfirmationDialog(stringResource(R.string.ui_discard_the_previous_recipe_draft),
        stringResource(R.string.ui_opening_a_different_recipe_replaces_the_editable_dra), stringResource(R.string.ui_discard_open), {
            requestedDraft = null
            open()
        }, { requestedDraft = null }) }
    requestedPersonal?.let { open -> ConfirmationDialog(stringResource(R.string.personal_replace_draft),
        stringResource(R.string.personal_replace_text), stringResource(R.string.personal_discard),
        { requestedPersonal = null; open() }, { requestedPersonal = null }) }
    shoppingState.replacement?.let { replacement ->
        ConfirmationDialog(stringResource(R.string.personal_shopping_update),
            stringResource(if (replacement.replaceAll) R.string.personal_shopping_message else R.string.personal_shopping_selected_message),
            stringResource(R.string.personal_update), shopping::confirmReplacement, shopping::dismissReplacement)
    }
}

@Composable
fun ExpiredPreviewScreen(onBrowse: () -> Unit) {
    ScreenList("expired-preview") {
        item { EmptyState(stringResource(R.string.ui_this_demo_is_no_longer_available), stringResource(R.string.ui_in_memory_drafts_and_demos_cannot_be_restored_after)) }
        item { PrimaryAction(stringResource(R.string.ui_choose_a_recipe_again), onBrowse) }
    }
}
