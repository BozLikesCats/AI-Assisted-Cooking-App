package com.group26.aicooking.ui.preferences

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PreferenceValues(
    val time: String = "Any time",
    val flavors: Set<String> = emptySet(),
    val diets: Set<String> = emptySet(),
    val cuisines: Set<String> = emptySet(),
)

data class PreferencesUiState(
    val draft: PreferenceValues = PreferenceValues(),
    val saved: PreferenceValues = PreferenceValues(),
    val message: String? = null,
) {
    val hasChanges get() = draft != saved
}

enum class PreferenceGroup { FLAVOR, DIET, CUISINE }
sealed interface PreferencesEvent {
    data class SelectTime(val value: String) : PreferencesEvent
    data class Toggle(val group: PreferenceGroup, val value: String) : PreferencesEvent
    data object Save : PreferencesEvent
    data object Reset : PreferencesEvent
}

class PreferencesViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(PreferencesUiState())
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
            PreferencesEvent.Save -> state.copy(saved = state.draft,
                message = "Saved for this app session. Permanent storage is not connected yet.")
            PreferencesEvent.Reset -> state.copy(draft = PreferenceValues(), message = "Selections cleared. Tap Save preferences to apply.")
        }
    }
}
