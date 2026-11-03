package com.group26.aicooking.ui.preferences

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.ui.AppPage

@Composable
fun PreferencesPage(state: PreferencesUiState, onEvent: (PreferencesEvent) -> Unit,
    onBack: () -> Unit, onNavigate: (String) -> Unit,
    storageNotice: String = "Saved preferences are kept on this device.") {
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
        PreferencesScreen(state, onEvent, storageNotice)
    }
    if (showExitDialog) AlertDialog(
        modifier = Modifier.testTag("preferences-exit-dialog"),
        onDismissRequest = { if (!state.isSaving) { showExitDialog = false; leaveAfterSave = false } },
        title = { Text("Save your changes?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("You changed your preferences. Save them before leaving?")
                state.saveError?.let { Text(it, Modifier.testTag("preferences-exit-error")
                    .semantics { liveRegion = LiveRegionMode.Polite }) }
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button({ leaveAfterSave = true; onEvent(PreferencesEvent.Save) },
                    Modifier.fillMaxWidth().testTag("preferences-save-exit"),
                    enabled = state.canEdit && state.hasChanges) {
                    Text(if (state.isSaving) "Saving…" else "Save & leave")
                }
                OutlinedButton({
                    onEvent(PreferencesEvent.DiscardChanges)
                    showExitDialog = false
                    leaveAfterSave = false
                    onBack()
                }, Modifier.fillMaxWidth().testTag("preferences-discard-exit"), enabled = state.canEdit) {
                    Text("Leave without saving")
                }
                TextButton({ showExitDialog = false; leaveAfterSave = false },
                    Modifier.fillMaxWidth().testTag("preferences-keep-editing"), enabled = !state.isSaving) {
                    Text("Keep editing")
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
                EmptyState("Preferences could not be loaded", state.loadError.orEmpty())
                PrimaryAction("Try again", onRetry, Modifier.testTag("preferences-load-retry"))
            }
        } else item {
            Box(Modifier.testTag("preferences-loading").semantics { liveRegion = LiveRegionMode.Polite }) {
                LoadingState("Loading your preferences…")
            }
        }
    }
    }
}

@Composable
fun PreferencesScreen(state: PreferencesUiState, onEvent: (PreferencesEvent) -> Unit,
    storageNotice: String = "Saved preferences are kept on this device.") {
    if (state.loadStatus != PreferencesLoadStatus.READY) {
        PreferencesLoadingScreen(state) { onEvent(PreferencesEvent.RetryLoad) }
        return
    }
    var cuisineSearch by rememberSaveable { mutableStateOf("") }
    var showAllCuisines by rememberSaveable { mutableStateOf(false) }
    ScreenList("preferences-screen") {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MAKE IT YOURS", style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = MaterialTheme.colorScheme.primary)
                Text("Your kitchen, your way.", modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
                        fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.5).sp))
                Text("A few choices to make cooking feel more like you.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Info, null, Modifier.padding(top = 2.dp).size(16.dp),
                        tint = MaterialTheme.colorScheme.primary)
                Text("$storageNotice Saved choices apply to Browse on return and Ingredients on the next Find.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Time, flavor and difficulty estimates are included. Recipes with missing information are shown separately.",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(NUTRITION_RULES, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            PreferenceSection("Cooking time", "How much time do you have? Choose one.") {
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
            PreferenceSection("Cooking difficulty", "Choose any level. Leave empty for all levels. Difficulty is estimated.") {
                PreferenceGrid(PreferenceOptions.difficulties, selected = { it in state.draft.difficulties }, enabled = state.canEdit) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIFFICULTY, it))
                }
            }
        }
        item {
            PreferenceSection("Favorite flavors", "Match at least one selected taste. Estimates are included.") {
                PreferenceGrid(PreferenceOptions.flavors, selected = { it in state.draft.flavors }, enabled = state.canEdit) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.FLAVOR, it))
                }
            }
        }
        item {
            PreferenceSection("Dietary preferences", "Choose any · Not dietary certification.") {
                PreferenceGrid(PreferenceOptions.diets, selected = { it in state.draft.diets }, enabled = state.canEdit) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIET, it))
                }
            }
        }
        item {
            PreferenceSection("Go-to cuisines", "Stay with favorites or try something new.") {
                OutlinedTextField(cuisineSearch, { cuisineSearch = it }, Modifier.fillMaxWidth().testTag("cuisine-search"),
                    label = { Text("Search cuisines") }, singleLine = true, enabled = state.canEdit)
                val options = PreferenceOptions.cuisines.filter { cuisine ->
                    if (cuisineSearch.isNotBlank()) cuisine.contains(cuisineSearch.trim(), true)
                    else showAllCuisines || cuisine in PreferenceOptions.cuisines.take(5) || cuisine in state.draft.cuisines
                }
                PreferenceGrid(options, selected = { it in state.draft.cuisines }, enabled = state.canEdit) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.CUISINE, it))
                }
                if (options.isEmpty()) Text("No cuisines match your search.")
                if (cuisineSearch.isBlank()) TextButton({ showAllCuisines = !showAllCuisines }) {
                    Text(if (showAllCuisines) "Show fewer cuisines" else "Show all ${PreferenceOptions.cuisines.size} cuisines")
                }
            }
        }
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (state.hasChanges) "You have unsaved changes." else "No unsaved changes.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ onEvent(PreferencesEvent.Save) }, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("preferences-save"),
                    enabled = state.canEdit && state.hasChanges,
                    shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(16.dp)) {
                    Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.isSaving) "Saving…" else "Save preferences", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                TextButton({ onEvent(PreferencesEvent.Reset) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .testTag("preferences-clear"), enabled = state.canEdit) {
                    Text("Clear selections", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (state.isSaving) item { Notice("Saving…", Modifier.testTag("preferences-saving")
            .semantics { liveRegion = LiveRegionMode.Polite }) }
        state.saveError?.let { item { Notice(it, Modifier.testTag("preferences-save-error")
            .semantics { liveRegion = LiveRegionMode.Polite }) } }
        state.message?.let { item { Notice(it, Modifier.testTag("preferences-message")
            .semantics { liveRegion = LiveRegionMode.Polite }) } }
    }
}

@Composable
private fun PreferenceSection(title: String, description: String, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 24.sp))
                Text(description, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
        color = if (selected) colors.primary else colors.background,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant)) {
        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                color = if (selected) colors.onPrimary else colors.onSurface)
            if (singleChoice) {
                RadioButton(selected, onClick = null, modifier = Modifier.size(20.dp), enabled = enabled,
                    colors = RadioButtonDefaults.colors(selectedColor = colors.onPrimary, unselectedColor = colors.onSurfaceVariant))
            } else {
                Checkbox(selected, onCheckedChange = null, modifier = Modifier.size(20.dp), enabled = enabled,
                    colors = CheckboxDefaults.colors(checkedColor = colors.onPrimary,
                        checkmarkColor = colors.primary, uncheckedColor = colors.onSurfaceVariant))
            }
        }
    }
}
