package com.group26.aicooking.ui.preferences

import android.content.Context
import androidx.compose.ui.res.stringResource
import androidx.core.app.LocaleManagerCompat
import com.group26.aicooking.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.data.remote.themealdb.CatalogTranslations
import com.group26.aicooking.domain.model.PersonalRecipe
import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.model.SavedRecipe
import com.group26.aicooking.domain.model.SpecialRequirement
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.ui.AppPage

private const val RECOMMENDED_CUISINE_COUNT = 5
private val defaultCuisineRecommendations = PreferenceOptions.cuisines.take(RECOMMENDED_CUISINE_COUNT)

internal fun systemRegion(context: Context): String? {
    val locales = LocaleManagerCompat.getSystemLocales(context)
    return (0 until locales.size()).firstNotNullOfOrNull { index ->
        locales[index]?.country?.takeIf(String::isNotEmpty)
    }
}

internal fun recommendedCuisines(saved: List<SavedRecipe>, personal: List<PersonalRecipe>, region: String?): List<String> {
    val options = PreferenceOptions.cuisines
    val regionalCuisine = region?.let(PreferenceOptions::cuisineForRegion)
    fun canonical(cuisine: String) = CatalogTranslations.canonicalName(cuisine, options)

    val savedCuisines = saved.mapNotNull { canonical(it.recipe.cuisine) }
    val personalCuisines = personal.mapNotNull { canonical(it.recipe.cuisine) ?: canonical(it.original.recipe.cuisine) }
    val counts = (savedCuisines + personalCuisines).groupingBy { it }.eachCount()
    return options.sortedWith(compareByDescending<String> { it == regionalCuisine }
        .thenByDescending { counts[it] ?: 0 }).take(RECOMMENDED_CUISINE_COUNT)
}

@Composable
internal fun UserPreferences.unappliedDescription(): String? {
    val chinese = chineseUi()
    val listSeparator = if (chinese) "、" else ", "
    val unknownFlavors = flavors - PreferenceOptions.flavors.toSet()
    val descriptions = buildList {
        if (unknownFlavors.isNotEmpty()) add(stringResource(R.string.preferences_unrecognized_flavors, unknownFlavors.sorted().joinToString(listSeparator)))
        defaultCategory?.takeIf(String::isNotBlank)?.let { add(stringResource(R.string.preferences_saved_category, catalogLabel(it))) }
        defaultArea?.takeIf(String::isNotBlank)?.let { add(stringResource(R.string.preferences_saved_region, catalogLabel(it))) }
        if (requiredIngredients.isNotEmpty()) add(stringResource(R.string.preferences_required_ingredients,
            requiredIngredients.map { catalogLabel(it) }.joinToString(listSeparator)))
        if (excludedIngredients.isNotEmpty()) add(stringResource(R.string.preferences_excluded_ingredients,
            excludedIngredients.map { catalogLabel(it) }.joinToString(listSeparator)))
        if (specialRequirements.isNotEmpty()) add(stringResource(R.string.preferences_other_dietary_choices,
            specialRequirements.sortedBy { it.name }.map { stringResource(it.labelResource()) }.joinToString(listSeparator)))
    }
    return descriptions.takeIf { it.isNotEmpty() }?.joinToString(if (chinese) "；" else "; ")
}

private fun SpecialRequirement.labelResource(): Int = when (this) {
    SpecialRequirement.VEGETARIAN -> R.string.preferences_requirement_vegetarian
    SpecialRequirement.VEGAN -> R.string.preferences_requirement_vegan
    SpecialRequirement.PESCATARIAN -> R.string.preferences_requirement_pescatarian
    SpecialRequirement.HALAL_FRIENDLY -> R.string.preferences_requirement_halal_friendly
    SpecialRequirement.KOSHER_FRIENDLY -> R.string.preferences_requirement_kosher_friendly
    SpecialRequirement.JAIN_DIET -> R.string.preferences_requirement_jain_diet
    SpecialRequirement.DAIRY_FREE -> R.string.preferences_requirement_dairy_free
    SpecialRequirement.NO_ADDED_SUGAR -> R.string.preferences_requirement_no_added_sugar
    SpecialRequirement.HAS_PROTEIN_SOURCE -> R.string.preferences_requirement_has_protein_source
    SpecialRequirement.NO_PROCESSED_MEAT -> R.string.preferences_requirement_no_processed_meat
    SpecialRequirement.ALCOHOL_FREE -> R.string.preferences_requirement_alcohol_free
}

@Composable
fun PreferencesPage(state: PreferencesUiState, onEvent: (PreferencesEvent) -> Unit,
    onBack: () -> Unit, onNavigate: (String) -> Unit,
    storageNotice: String? = null, cuisineRecommendations: List<String> = defaultCuisineRecommendations) {
    var showExitDialog by rememberSaveable { mutableStateOf(false) }
    var leaveAfterSave by rememberSaveable { mutableStateOf(false) }
    val requestExit: () -> Unit = {
        if (!state.hasChanges && !state.isSaving) onBack()
        else {
            showExitDialog = true
            leaveAfterSave = state.isSaving
        }
    }
    BackHandler(onBack = requestExit)
    LaunchedEffect(leaveAfterSave, state.hasChanges, state.isSaving, state.saveError) {
        if (leaveAfterSave && !state.isSaving) {
            if (!state.hasChanges && state.saveError == null) {
                leaveAfterSave = false
                showExitDialog = false
                onBack()
            } else if (state.saveError != null) leaveAfterSave = false
        }
    }
    AppPage("preferences", requestExit, onNavigate) {
        PreferencesScreen(state, onEvent, storageNotice, cuisineRecommendations)
    }
    if (showExitDialog) AlertDialog(
        modifier = Modifier.testTag("preferences-exit-dialog"),
        onDismissRequest = { if (!state.isSaving) { showExitDialog = false; leaveAfterSave = false } },
        title = { Text(stringResource(R.string.preferences_save_changes_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.preferences_save_changes_message))
                state.saveError?.let { Text(appLabel(it), Modifier.testTag("preferences-exit-error")
                    .semantics { liveRegion = LiveRegionMode.Polite }) }
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button({ leaveAfterSave = true; onEvent(PreferencesEvent.Save) },
                    Modifier.fillMaxWidth().testTag("preferences-save-exit"),
                    enabled = state.canEdit && state.hasChanges, colors = primaryActionColors()) {
                    Text(stringResource(if (state.isSaving) R.string.action_saving else R.string.preferences_save_leave))
                }
                OutlinedButton({
                    onEvent(PreferencesEvent.DiscardChanges)
                    showExitDialog = false
                    leaveAfterSave = false
                    onBack()
                }, Modifier.fillMaxWidth().testTag("preferences-discard-exit"), enabled = state.canEdit) {
                    Text(stringResource(R.string.preferences_leave_without_saving))
                }
                TextButton({ showExitDialog = false; leaveAfterSave = false },
                    Modifier.fillMaxWidth().testTag("preferences-keep-editing"), enabled = !state.isSaving) {
                    Text(stringResource(R.string.personal_keep_editing))
                }
            }
        },
    )
}

@Composable
fun PreferencesLoadingScreen(state: PreferencesUiState, onRetry: () -> Unit) {
    // Startup has no AppScaffold; consume system bars here (nested pages already consume them).
    Box(Modifier.fillMaxSize().systemBarsPadding()) {
    ScreenList("preferences-startup") {
        if (state.loadStatus == PreferencesLoadStatus.ERROR) item {
            Column(Modifier.testTag("preferences-load-error").semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                EmptyState(stringResource(R.string.preferences_load_failed), state.loadError.orEmpty())
                PrimaryAction(stringResource(R.string.preferences_try_again), onRetry, Modifier.testTag("preferences-load-retry"))
            }
        } else item {
            Box(Modifier.testTag("preferences-loading").semantics { liveRegion = LiveRegionMode.Polite }) {
                LoadingState(stringResource(R.string.preferences_loading))
            }
        }
    }
    }
}

@Composable
fun PreferencesScreen(state: PreferencesUiState, onEvent: (PreferencesEvent) -> Unit,
    storageNotice: String? = null, cuisineRecommendations: List<String> = defaultCuisineRecommendations,
    onConfirmSetup: (() -> Unit)? = null) {
    if (state.loadStatus != PreferencesLoadStatus.READY) {
        PreferencesLoadingScreen(state) { onEvent(PreferencesEvent.RetryLoad) }
        return
    }
    val showSaveBar = onConfirmSetup != null || state.hasChanges || state.isSaving
    val feedback = remember { SnackbarHostState() }
    val notification = state.message.takeUnless { showSaveBar }
    var previousNotification by remember { mutableStateOf(notification) }
    LaunchedEffect(notification) {
        if (notification == previousNotification) return@LaunchedEffect
        previousNotification = notification
        notification?.let { feedback.showSnackbar(it) }
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PreferencesOptions(state, onEvent, storageNotice, cuisineRecommendations)
        }
        LocalizedSnackbarHost(feedback, Modifier.widthIn(max = 760.dp))
        if (showSaveBar) PreferencesSaveBar(state, confirmingSetup = onConfirmSetup != null,
            onSave = onConfirmSetup ?: { onEvent(PreferencesEvent.Save) })
    }
}

@Composable
private fun PreferencesOptions(state: PreferencesUiState, onEvent: (PreferencesEvent) -> Unit,
    storageNotice: String?, cuisineRecommendations: List<String>) {
    var cuisineSearch by rememberSaveable { mutableStateOf("") }
    var showAllCuisines by rememberSaveable { mutableStateOf(false) }
    ScreenList("preferences-screen") {
        storageNotice?.let { notice -> item { DemoBanner(notice) } }
        item {
            PreferenceSection("Cooking time") {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreferenceTile(PreferenceOptions.ANY_TIME, state.draft.time == PreferenceOptions.ANY_TIME,
                        singleChoice = true, enabled = state.canEdit) {
                        onEvent(PreferencesEvent.SelectTime(PreferenceOptions.ANY_TIME))
                    }
                    PreferenceGrid(PreferenceOptions.times.filterNot { it == PreferenceOptions.ANY_TIME },
                        selected = { state.draft.time == it }, singleChoice = true, enabled = state.canEdit) {
                        onEvent(PreferencesEvent.SelectTime(it))
                    }
                }
            }
        }
        item {
            PreferenceSection("Difficulty") {
                PreferenceGrid(PreferenceOptions.difficulties, selected = { it in state.draft.difficulties }, enabled = state.canEdit) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIFFICULTY, it))
                }
            }
        }
        item {
            PreferenceSection("Flavors") {
                PreferenceGrid(PreferenceOptions.flavors, selected = { it in state.draft.flavors }, enabled = state.canEdit) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.FLAVOR, it))
                }
            }
        }
        item {
            PreferenceSection("Dietary preferences") {
                PreferenceGrid(PreferenceOptions.diets, selected = { it in state.draft.diets }, enabled = state.canEdit) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIET, it))
                }
                if ("High protein" in state.draft.diets) Text(stringResource(R.string.preferences_high_protein_note),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if ("Low calorie" in state.draft.diets) Text(stringResource(R.string.preferences_low_calorie_note),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if ("Halal-friendly" in state.draft.diets) Text(stringResource(R.string.preferences_halal_note),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            PreferenceSection("Cuisines") {
                OutlinedTextField(cuisineSearch, { cuisineSearch = it }, Modifier.fillMaxWidth().testTag("cuisine-search"),
                    label = { Text(stringResource(R.string.preferences_search_cuisines)) }, singleLine = true, enabled = state.canEdit)
                val query = cuisineSearch.trim()
                val allCuisines = PreferenceOptions.cuisines
                val options = when {
                    query.isNotEmpty() -> allCuisines.filter { cuisine ->
                        cuisine.contains(query, ignoreCase = true) || CatalogTranslations.label(cuisine).contains(query)
                    }
                    showAllCuisines -> allCuisines
                    else -> (cuisineRecommendations + allCuisines.filter { it in state.draft.cuisines }).distinct()
                }
                PreferenceGrid(options, selected = { it in state.draft.cuisines }, enabled = state.canEdit) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.CUISINE, it))
                }
                if (options.isEmpty()) Text(stringResource(R.string.preferences_no_cuisine_match))
                if (cuisineSearch.isBlank()) TextButton({ showAllCuisines = !showAllCuisines }) {
                    Text(if (showAllCuisines) stringResource(R.string.preferences_show_fewer_cuisines)
                        else stringResource(R.string.preferences_show_all_cuisines, PreferenceOptions.cuisines.size))
                }
            }
        }
        item {
            TextButton({ onEvent(PreferencesEvent.Reset) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("preferences-clear"), enabled = state.canEdit) {
                Text(stringResource(R.string.preferences_clear), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PreferencesSaveBar(state: PreferencesUiState, confirmingSetup: Boolean, onSave: () -> Unit) {
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    ActionFooter {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!state.isSaving && (!confirmingSetup || state.saveError != null)) {
                    val message = state.saveError ?: state.message
                    Text(message?.let { appLabel(it) } ?: stringResource(R.string.preferences_unsaved_changes),
                        Modifier.testTag(if (state.saveError != null) "preferences-save-error" else "preferences-message")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                        color = if (state.saveError != null) colors.error else colors.onSurfaceVariant)
                }
                Button({ focus.clearFocus(); onSave() },
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("preferences-save")
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    enabled = state.canEdit && (confirmingSetup || state.hasChanges),
                    colors = primaryActionColors(),
                    shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(16.dp)) {
                    Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(when {
                        state.isSaving -> R.string.action_saving
                        confirmingSetup -> R.string.preferences_confirm_setup
                        else -> R.string.preferences_save
                    }),
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun PreferenceSection(title: String, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(appLabel(title), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp))
            content()
        }
    }
}

@Composable
private fun PreferenceGrid(options: List<String>, selected: (String) -> Boolean, singleChoice: Boolean = false,
    enabled: Boolean = true, onClick: (String) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints {
        // Keep full labels and touch targets usable on narrow screens and with larger text.
        val columns = if (maxWidth < 280.dp || fontScale > 1.2f) 1 else 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                    row.forEach { label ->
                        PreferenceTile(label, selected(label), Modifier.weight(1f).fillMaxHeight(), singleChoice, enabled) { onClick(label) }
                    }
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PreferenceTile(label: String, selected: Boolean, modifier: Modifier = Modifier, singleChoice: Boolean = false,
    enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val selection = if (singleChoice) Modifier.selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        else Modifier.toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
    Surface(modifier.fillMaxWidth().clip(shape).then(selection), shape = shape,
        color = if (selected) colors.primaryContainer else colors.background,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant)) {
        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(appLabel(catalogLabel(label)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                color = if (selected) colors.onPrimaryContainer else colors.onSurface)
            if (singleChoice) {
                RadioButton(selected, onClick = null, modifier = Modifier.size(20.dp), enabled = enabled,
                    colors = RadioButtonDefaults.colors(selectedColor = colors.primary, unselectedColor = colors.onSurfaceVariant))
            } else {
                Checkbox(selected, onCheckedChange = null, modifier = Modifier.size(20.dp), enabled = enabled,
                    colors = CheckboxDefaults.colors(checkedColor = colors.primary,
                        checkmarkColor = colors.onPrimary, uncheckedColor = colors.onSurfaceVariant))
            }
        }
    }
}
