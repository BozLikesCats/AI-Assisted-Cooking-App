package com.group26.aicooking.ui.preferences

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PreferenceValues(
    val time: String = PreferenceOptions.ANY_TIME,
    val flavors: Set<String> = emptySet(),
    val diets: Set<String> = emptySet(),
    val cuisines: Set<String> = emptySet(),
    val difficulties: Set<String> = emptySet(),
)

fun UserPreferences.toPreferenceValues() = PreferenceValues(
    time = time,
    flavors = flavors.toSet(),
    diets = diets.toSet(),
    cuisines = cuisines.toSet(),
    difficulties = difficulties.toSet(),
)

/** Merge only this page's fields. Query-derived dietary rules must not be saved here. */
fun PreferenceValues.mergeInto(base: UserPreferences) = base.copy(
    time = time,
    flavors = flavors.toSet(),
    diets = diets.toSet(),
    cuisines = cuisines.toSet(),
    difficulties = difficulties.toSet(),
)

enum class PreferencesLoadStatus { LOADING, READY, ERROR }

data class PreferencesUiState(
    val saved: UserPreferences = UserPreferences(),
    val draft: PreferenceValues = saved.toPreferenceValues(),
    val message: String? = null,
    val loadStatus: PreferencesLoadStatus = PreferencesLoadStatus.LOADING,
    val isSaving: Boolean = false,
    val loadError: String? = null,
    val saveError: String? = null,
) {
    val hasChanges get() = draft != saved.toPreferenceValues()
    val canEdit get() = loadStatus == PreferencesLoadStatus.READY && !isSaving
}

enum class PreferenceGroup { FLAVOR, DIET, CUISINE, DIFFICULTY }
sealed interface PreferencesEvent {
    data class SelectTime(val value: String) : PreferencesEvent
    data class Toggle(val group: PreferenceGroup, val value: String) : PreferencesEvent
    data object Save : PreferencesEvent
    data object DiscardChanges : PreferencesEvent
    data object Reset : PreferencesEvent
    data object RetryLoad : PreferencesEvent
}

class PreferencesViewModel(private val repository: UserPreferencesRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(PreferencesUiState())
    val state = mutableState.asStateFlow()
    private var loadJob: Job? = null
    private var observeJob: Job? = null

    init { load() }

    private fun load() {
        if (loadJob?.isActive == true || state.value.loadStatus == PreferencesLoadStatus.READY) return
        mutableState.update { it.copy(loadStatus = PreferencesLoadStatus.LOADING, loadError = null) }
        loadJob = viewModelScope.launch {
            try {
                val saved = repository.get()
                mutableState.value = PreferencesUiState(saved = saved, loadStatus = PreferencesLoadStatus.READY)
                observeJob?.cancel()
                observeJob = viewModelScope.launch {
                    try {
                        repository.observe().collect { remote ->
                            mutableState.update { current ->
                                if (remote == current.saved) current
                                else if (current.hasChanges || current.isSaving) current.copy(saved = remote,
                                    message = "Saved preferences changed. Your draft is kept; save to apply it.")
                                else current.copy(saved = remote, draft = remote.toPreferenceValues())
                            }
                        }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { mutableState.update { it.copy(message = "Preference updates could not be read. Reopen the app to retry.") } }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                mutableState.update { it.copy(loadStatus = PreferencesLoadStatus.ERROR,
                    loadError = "Your saved preferences have not been changed. Try again.") }
            }
        }
    }

    internal fun confirmSetup(onConfirmed: suspend () -> Unit) = save(onConfirmed)

    private fun save(onConfirmed: (suspend () -> Unit)? = null) {
        val current = state.value
        if (!current.canEdit || (!current.hasChanges && onConfirmed == null)) return
        val target = current.draft.mergeInto(current.saved)
        mutableState.value = current.copy(isSaving = true, message = null, saveError = null)
        viewModelScope.launch {
            try {
                repository.save(target)
                mutableState.update { it.copy(saved = target) }
                onConfirmed?.invoke()
                mutableState.update { it.copy(isSaving = false, message = "Preferences saved.") }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                mutableState.update { it.copy(isSaving = false,
                    saveError = "Preferences could not be saved. Your selections are kept. Try saving again.") }
            }
        }
    }

    fun saveSearchFlavors(flavors: Set<String>, onResult: (Boolean) -> Unit) {
        if (!state.value.canEdit || flavors.isEmpty() || !PreferenceOptions.flavors.containsAll(flavors)) {
            onResult(false)
            return
        }
        val selected = flavors.toSet()
        val keepDraft = state.value.hasChanges
        mutableState.update { it.copy(isSaving = true, saveError = null) }
        viewModelScope.launch {
            val succeeded = try {
                val target = repository.get().copy(flavors = selected)
                repository.save(target)
                mutableState.update { it.copy(saved = target,
                    draft = if (keepDraft) it.draft.copy(flavors = selected) else target.toPreferenceValues(), isSaving = false) }
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(isSaving = false,
                    saveError = "Preferences could not be saved. Your selections are kept. Try saving again.") }
                false
            }
            onResult(succeeded)
        }
    }

    fun onEvent(event: PreferencesEvent) {
        if (event == PreferencesEvent.RetryLoad) { load(); return }
        if (!state.value.canEdit) return
        if (event == PreferencesEvent.Save) { save(); return }
        mutableState.update { state ->
        when (event) {
            is PreferencesEvent.SelectTime -> state.copy(draft = state.draft.copy(time = event.value), message = null, saveError = null)
            is PreferencesEvent.Toggle -> {
                val draft = state.draft
                fun Set<String>.toggle() = if (event.value in this) this - event.value else this + event.value
                state.copy(draft = when (event.group) {
                    PreferenceGroup.FLAVOR -> draft.copy(flavors = draft.flavors.toggle())
                    PreferenceGroup.DIET -> draft.copy(diets = draft.diets.toggle())
                    PreferenceGroup.CUISINE -> draft.copy(cuisines = draft.cuisines.toggle())
                    PreferenceGroup.DIFFICULTY -> draft.copy(difficulties = draft.difficulties.toggle())
                }, message = null, saveError = null)
            }
            PreferencesEvent.Reset -> {
                val defaults = PreferenceValues()
                state.copy(draft = defaults, saveError = null,
                    message = "Selections cleared. Tap Save preferences to apply.".takeIf { defaults != state.saved.toPreferenceValues() })
            }
            PreferencesEvent.DiscardChanges -> state.copy(draft = state.saved.toPreferenceValues(),
                message = null, saveError = null)
            PreferencesEvent.Save, PreferencesEvent.RetryLoad -> state
        }
        }
    }
}
