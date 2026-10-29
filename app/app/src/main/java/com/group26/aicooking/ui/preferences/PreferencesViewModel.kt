package com.group26.aicooking.ui.preferences

import androidx.lifecycle.ViewModel
import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.model.UserPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

fun UserPreferences.unappliedDescriptions() = buildList {
    val unknownFlavors = flavors - PreferenceOptions.flavors.toSet()
    if (unknownFlavors.isNotEmpty()) add("Unrecognized flavors (not ranked): ${unknownFlavors.sorted().joinToString()}")
    defaultCategory?.takeIf(String::isNotBlank)?.let { add("Saved category: $it") }
    defaultArea?.takeIf(String::isNotBlank)?.let { add("Saved region: $it") }
    if (requiredIngredients.isNotEmpty()) add("Required ingredients: ${requiredIngredients.joinToString()}")
    if (excludedIngredients.isNotEmpty()) add("Excluded ingredients: ${excludedIngredients.joinToString()}")
    if (specialRequirements.isNotEmpty()) add("Other dietary choices: " +
        specialRequirements.sortedBy { it.name }.joinToString { it.name.lowercase(Locale.ROOT).replace('_', ' ') })
}

data class PreferenceValues(
    val time: String = PreferenceOptions.ANY_TIME,
    val flavors: Set<String> = emptySet(),
    val diets: Set<String> = emptySet(),
    val cuisines: Set<String> = emptySet(),
)

fun UserPreferences.toPreferenceValues() = PreferenceValues(
    time = time,
    flavors = flavors.toSet(),
    diets = diets.toSet(),
    cuisines = cuisines.toSet(),
)

/** Merge only this page's fields. Query-derived dietary rules must not be saved here. */
fun PreferenceValues.mergeInto(base: UserPreferences) = base.copy(
    time = time,
    flavors = flavors.toSet(),
    diets = diets.toSet(),
    cuisines = cuisines.toSet(),
)

data class PreferencesUiState(
    val saved: UserPreferences = UserPreferences(),
    val draft: PreferenceValues = saved.toPreferenceValues(),
    val message: String? = null,
) {
    val hasChanges get() = draft != saved.toPreferenceValues()
}

enum class PreferenceGroup { FLAVOR, DIET, CUISINE }
sealed interface PreferencesEvent {
    data class SelectTime(val value: String) : PreferencesEvent
    data class Toggle(val group: PreferenceGroup, val value: String) : PreferencesEvent
    data object Save : PreferencesEvent
    data object Reset : PreferencesEvent
}

class PreferencesViewModel(initialPreferences: UserPreferences = UserPreferences()) : ViewModel() {
    private val mutableState = MutableStateFlow(PreferencesUiState(saved = initialPreferences))
    val state = mutableState.asStateFlow()

    fun onEvent(event: PreferencesEvent) = mutableState.update { state ->
        when (event) {
            is PreferencesEvent.SelectTime -> state.copy(draft = state.draft.copy(time = event.value), message = null)
            is PreferencesEvent.Toggle -> {
                val draft = state.draft
                fun Set<String>.toggle() = if (event.value in this) this - event.value else this + event.value
                state.copy(draft = when (event.group) {
                    PreferenceGroup.FLAVOR -> draft.copy(flavors = draft.flavors.toggle())
                    PreferenceGroup.DIET -> draft.copy(diets = draft.diets.toggle())
                    PreferenceGroup.CUISINE -> draft.copy(cuisines = draft.cuisines.toggle())
                }, message = null)
            }
            PreferencesEvent.Save -> state.copy(saved = state.draft.mergeInto(state.saved),
                message = "Saved for this app session. Permanent storage is not connected yet.")
            PreferencesEvent.Reset -> state.copy(draft = PreferenceValues(), message = "Selections cleared. Tap Save preferences to apply.")
        }
    }
}
