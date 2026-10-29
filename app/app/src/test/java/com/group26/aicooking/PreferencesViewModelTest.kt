package com.group26.aicooking

import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.model.SpecialRequirement
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.ui.preferences.*
import org.junit.Assert.*
import org.junit.Test

class PreferencesViewModelTest {
    private val initial = UserPreferences(
        time = "10–30 min",
        flavors = setOf("Sweet", "Spicy"),
        diets = setOf("Vegetarian"),
        cuisines = setOf("Indian", "Chinese"),
        defaultCategory = "Seafood",
        defaultArea = "Japanese",
        requiredIngredients = listOf("rice", "egg"),
        excludedIngredients = listOf("peanut"),
        specialRequirements = setOf(SpecialRequirement.ALCOHOL_FREE, SpecialRequirement.VEGAN),
    )

    @Test fun initialDomainPreferencesPopulateDraftWithoutUnsavedChanges() {
        val state = PreferencesViewModel(initial).state.value
        assertEquals(initial, state.saved)
        assertEquals(PreferenceValues("10–30 min", setOf("Sweet", "Spicy"),
            setOf("Vegetarian"), setOf("Indian", "Chinese")), state.draft)
        assertFalse(state.hasChanges)
    }

    @Test fun defaultViewModelRemainsAvailableToAndroidsNoArgumentFactory() {
        val vm = PreferencesViewModel::class.java.getConstructor().newInstance()
        assertEquals(UserPreferences(), vm.state.value.saved)
        assertEquals(PreferenceValues(), vm.state.value.draft)
        assertFalse(vm.state.value.hasChanges)
    }

    @Test fun saveMergesAllFourFieldsAndRepeatedSaveKeepsTheSameState() {
        val vm = PreferencesViewModel(initial)
        vm.onEvent(PreferencesEvent.SelectTime("Over 1 hour"))
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.FLAVOR, "Sour"))
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIET, "Low calorie"))
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.CUISINE, "Italian"))
        assertEquals(initial, vm.state.value.saved)
        assertTrue(vm.state.value.hasChanges)

        vm.onEvent(PreferencesEvent.Save)
        assertEquals(initial.copy(time = "Over 1 hour", flavors = setOf("Sweet", "Spicy", "Sour"),
            diets = setOf("Vegetarian", "Low calorie"), cuisines = setOf("Indian", "Chinese", "Italian")),
            vm.state.value.saved)
        assertFalse(vm.state.value.hasChanges)
        val savedState = vm.state.value
        vm.onEvent(PreferencesEvent.Save)
        assertEquals(savedState, vm.state.value)
    }

    @Test fun resetOnlyClearsDraftAndSavePreservesAllAdvancedFields() {
        val vm = PreferencesViewModel(initial)
        vm.onEvent(PreferencesEvent.Reset)
        assertEquals(PreferenceValues(), vm.state.value.draft)
        assertEquals(initial, vm.state.value.saved)
        assertTrue(vm.state.value.hasChanges)

        vm.onEvent(PreferencesEvent.Save)
        assertEquals(initial.copy(time = "Any time", flavors = emptySet(), diets = emptySet(),
            cuisines = emptySet()), vm.state.value.saved)
        assertFalse(vm.state.value.hasChanges)
        vm.onEvent(PreferencesEvent.Reset)
        assertFalse(vm.state.value.hasChanges)
    }

    @Test fun conversionsPreserveEveryOptionAndFieldsOutsideThePage() {
        for (time in PreferenceOptions.times) {
            val values = PreferenceValues(time, PreferenceOptions.flavors.toSet(),
                PreferenceOptions.diets.toSet(), PreferenceOptions.cuisines.toSet())
            val merged = values.mergeInto(initial)
            assertEquals(values, merged.toPreferenceValues())
            assertEquals(initial.copy(time = time, flavors = values.flavors,
                diets = values.diets, cuisines = values.cuisines), merged)
        }
        assertEquals(initial, initial.toPreferenceValues().mergeInto(initial))
    }

    @Test fun savingAndRemovingDietChoicesNeverPersistsDerivedRules() {
        val vm = PreferencesViewModel(initial)
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIET, "Halal-friendly"))
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIET, "High protein"))
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIET, "Low calorie"))
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.CUISINE, "Mediterranean"))
        vm.onEvent(PreferencesEvent.Save)
        assertEquals(setOf("Vegetarian", "Halal-friendly", "High protein", "Low calorie"), vm.state.value.saved.diets)
        assertEquals(setOf("Indian", "Chinese", "Mediterranean"), vm.state.value.saved.cuisines)
        assertEquals(initial.specialRequirements, vm.state.value.saved.specialRequirements)

        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIET, "Vegetarian"))
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIET, "Halal-friendly"))
        vm.onEvent(PreferencesEvent.Save)
        assertEquals(setOf("High protein", "Low calorie"), vm.state.value.saved.diets)
        assertEquals(initial.specialRequirements, vm.state.value.saved.specialRequirements)
    }

    @Test fun conversionDoesNotDiscardUnrecognizedStoredChoices() {
        val stored = initial.copy(time = "Imported time", flavors = setOf("Umami"),
            diets = setOf("Imported diet"), cuisines = setOf("Imported cuisine"))
        assertEquals(stored, stored.toPreferenceValues().mergeInto(stored))
    }
}
