package com.group26.aicooking.ui.preferences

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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.ui.components.*

@Composable
fun PreferencesScreen(state: PreferencesUiState, onEvent: (PreferencesEvent) -> Unit) {
    ScreenList("preferences-screen") {
        if (state.loading) {
            item { LoadingState("Loading your preferences…") }
            return@ScreenList
        }
        if (state.loadFailed) {
            item { ErrorState("Preferences could not be loaded", state.message.orEmpty(), onRetry = { onEvent(PreferencesEvent.Retry) }) }
            return@ScreenList
        }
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
                    Text(if (state.persistent) "Saved on this device · Recipe search is not personalized yet."
                        else "Session only · Recipe search is not personalized yet.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            PreferenceSection("Cooking time", "How much time do you have? Choose one.") {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreferenceTile("Any time", state.draft.time == "Any time", singleChoice = true) {
                        onEvent(PreferencesEvent.SelectTime("Any time"))
                    }
                    PreferenceGrid(listOf("Under 10 min", "10–30 min", "30–60 min", "Over 1 hour"),
                        selected = { state.draft.time == it }, singleChoice = true) {
                        onEvent(PreferencesEvent.SelectTime(it))
                    }
                }
            }
        }
        item {
            PreferenceSection("Favorite flavors", "Choose all the tastes you enjoy.") {
                PreferenceGrid(listOf("Sweet", "Salty", "Sour", "Spicy"), selected = { it in state.draft.flavors }) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.FLAVOR, it))
                }
            }
        }
        item {
            PreferenceSection("Dietary preferences", "Choose any · Not dietary certification.") {
                PreferenceGrid(listOf("Vegetarian", "Halal-friendly", "High protein", "Low calorie"), selected = { it in state.draft.diets }) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIET, it))
                }
            }
        }
        item {
            PreferenceSection("Go-to cuisines", "Stay with favorites or try something new.") {
                PreferenceGrid(listOf("Italian", "Indian", "Chinese", "Mediterranean", "British"), selected = { it in state.draft.cuisines }) {
                    onEvent(PreferencesEvent.Toggle(PreferenceGroup.CUISINE, it))
                }
            }
        }
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (state.hasChanges) "You have unsaved changes." else if (state.persistent) "Your preferences are saved on this device."
                    else "Preferences are kept for this app session.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ onEvent(PreferencesEvent.Save) }, Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    enabled = !state.saving, shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(16.dp)) {
                    Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.saving) "Saving…" else "Save preferences", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                TextButton({ onEvent(PreferencesEvent.Reset) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Clear selections", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        state.message?.let { item { Notice(it) } }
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
private fun PreferenceGrid(options: List<String>, selected: (String) -> Boolean, singleChoice: Boolean = false, onClick: (String) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints {
        // Keep full labels and touch targets usable on narrow screens and with larger text.
        val columns = if (maxWidth < 280.dp || fontScale > 1.2f) 1 else 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                    row.forEach { label ->
                        PreferenceTile(label, selected(label), Modifier.weight(1f).fillMaxHeight(), singleChoice) { onClick(label) }
                    }
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PreferenceTile(label: String, selected: Boolean, modifier: Modifier = Modifier, singleChoice: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val selection = if (singleChoice) Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
        else Modifier.toggleable(selected, role = Role.Checkbox, onValueChange = { onClick() })
    Surface(modifier.fillMaxWidth().clip(shape).then(selection), shape = shape,
        color = if (selected) colors.primary else colors.background,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant)) {
        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                color = if (selected) colors.onPrimary else colors.onSurface)
            if (singleChoice) {
                RadioButton(selected, onClick = null, modifier = Modifier.size(20.dp),
                    colors = RadioButtonDefaults.colors(selectedColor = colors.onPrimary, unselectedColor = colors.onSurfaceVariant))
            } else {
                Checkbox(selected, onCheckedChange = null, modifier = Modifier.size(20.dp),
                    colors = CheckboxDefaults.colors(checkedColor = colors.onPrimary,
                        checkmarkColor = colors.primary, uncheckedColor = colors.onSurfaceVariant))
            }
        }
    }
}
