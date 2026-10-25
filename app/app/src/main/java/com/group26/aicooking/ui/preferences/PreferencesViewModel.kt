package com.group26.aicooking.ui.preferences

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.data.local.LocalDataDao
import com.group26.aicooking.data.local.PreferenceRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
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
    val persistent: Boolean = false,
    val loading: Boolean = false,
    val loadFailed: Boolean = false,
    val saving: Boolean = false,
) {
    val hasChanges get() = draft != saved
}

enum class PreferenceGroup { FLAVOR, DIET, CUISINE }
sealed interface PreferencesEvent {
    data class SelectTime(val value: String) : PreferencesEvent
    data class Toggle(val group: PreferenceGroup, val value: String) : PreferencesEvent
    data object Save : PreferencesEvent
    data object Reset : PreferencesEvent
    data object Retry : PreferencesEvent
}

class PreferencesViewModel(private val storage: LocalDataDao? = null) : ViewModel() {
    private val mutableState = MutableStateFlow(PreferencesUiState(persistent = storage != null, loading = storage != null))
    val state = mutableState.asStateFlow()

    init { if (storage != null) load() }

    private fun load() {
        mutableState.update { it.copy(loading = true, loadFailed = false, message = null) }
        viewModelScope.launch {
            try {
                val record = storage?.preferences() ?: PreferenceRecord()
                val values = PreferenceValues(record.time, record.flavors, record.diets, record.cuisines)
                mutableState.update { it.copy(draft = values, saved = values, loading = false) }
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                mutableState.update { it.copy(loading = false, loadFailed = true,
                    message = "Could not read saved preferences. Retry before making changes.") }
            }
        }
    }

    private fun save() {
        if (state.value.saving) return
        val values = state.value.draft
        if (storage == null) {
            mutableState.update { it.copy(saved = values,
                message = "Saved for this app session. Permanent storage is not connected yet.") }
            return
        }
        mutableState.update { it.copy(saving = true, message = null) }
        viewModelScope.launch {
            try {
                storage.savePreferences(PreferenceRecord(time = values.time, flavors = values.flavors,
                    diets = values.diets, cuisines = values.cuisines))
                // Edits made during the write remain a separate unsaved draft.
                mutableState.update { it.copy(saved = values, saving = false, message = "Preferences saved on this device.") }
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                mutableState.update { it.copy(saving = false, message = "Could not save preferences. Your changes are kept; try again.") }
            }
        }
    }

    fun onEvent(event: PreferencesEvent) {
        if (event == PreferencesEvent.Retry) { if (!state.value.loading && state.value.loadFailed) load(); return }
        if (state.value.loading || state.value.loadFailed) return
        if (event == PreferencesEvent.Save) { save(); return }
        mutableState.update { state ->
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
                PreferencesEvent.Save, PreferencesEvent.Retry -> state
                PreferencesEvent.Reset -> state.copy(draft = PreferenceValues(), message = "Selections cleared. Tap Save preferences to apply.")
            }
        }
    }
}
