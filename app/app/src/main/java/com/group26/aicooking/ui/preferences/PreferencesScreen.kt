package com.group26.aicooking.ui.preferences

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.group26.aicooking.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreferencesScreen(state: PreferencesUiState, onEvent: (PreferencesEvent) -> Unit) {
    ScreenList("preferences-screen") {
        item { DemoBanner() }
        item { PageHeading("Make it yours", "Your kitchen,\nyour preferences.", "Set the things that matter when choosing a meal.") }
        item { Notice("Choices are kept in memory for this session. Personalized recommendations and permanent storage are coming later.") }
        item {
            PreferenceSection("Time on your hands", "Choose one") {
                listOf("Any time", "Under 10 min", "10–30 min", "30–60 min", "Over 1 hour").forEach {
                    PreferenceOption(it, state.draft.time == it) { onEvent(PreferencesEvent.SelectTime(it)) }
                }
            }
        }
        item {
            PreferenceSection("Flavors you enjoy", "Choose any") {
                listOf("Sweet", "Salty", "Sour", "Spicy").forEach {
                    PreferenceOption(it, it in state.draft.flavors) { onEvent(PreferencesEvent.Toggle(PreferenceGroup.FLAVOR, it)) }
                }
            }
        }
        item {
            PreferenceSection("Dietary preferences", "Preferences, not dietary certification") {
                listOf("Vegetarian", "Halal-friendly", "High protein", "Low calorie").forEach {
                    PreferenceOption(it, it in state.draft.diets) { onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIET, it)) }
                }
            }
        }
        item {
            PreferenceSection("Cuisines to explore", "Choose any") {
                listOf("Italian", "Indian", "Chinese", "Mediterranean", "British").forEach {
                    PreferenceOption(it, it in state.draft.cuisines) { onEvent(PreferencesEvent.Toggle(PreferenceGroup.CUISINE, it)) }
                }
            }
        }
        item { PrimaryAction("Save preferences", { onEvent(PreferencesEvent.Save) }) }
        item { SecondaryAction("Clear selections", { onEvent(PreferencesEvent.Reset) }) }
        state.message?.let { item { Notice(it) } }
        if (state.hasChanges) item { Text("You have unsaved changes.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreferenceSection(title: String, description: String, content: @Composable FlowRowScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
    }
}
