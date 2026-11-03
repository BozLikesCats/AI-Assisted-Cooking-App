package com.group26.aicooking

import com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository
import com.group26.aicooking.data.local.RecipeSnapshotCodec
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.usecase.RecipeDetailStatus
import com.group26.aicooking.domain.usecase.checkRecipePreferences
import com.group26.aicooking.ui.preferences.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RecipeDifficultyTest {
    @get:Rule val main = MainDispatcherRule()
    private fun recipe(text: String, count: Int = 4) = Recipe("test", "Test dish", minutes = 20,
        rawInstructions = text, ingredients = List(count) { Ingredient("Ingredient $it") })

    @Test fun estimatesDistinguishSkillsWithoutTreatingLongWaitsOrReadyMadePastryAsHard() {
        assertEquals(RecipeDifficulty.BEGINNER, recipe("Spread yogurt on toast. Serve.").difficulty())
        assertEquals(RecipeDifficulty.EASY, recipe("Marinate overnight. Roast for two hours. Serve.", 7).difficulty())
        assertEquals(RecipeDifficulty.BEGINNER, recipe("Unroll ready-made puff pastry. Fill with cheese. Bake.").difficulty())
        assertEquals(RecipeDifficulty.MEDIUM, recipe("Add vegetables. Stir the stew. ".repeat(12), 15).difficulty())
        assertEquals(RecipeDifficulty.MEDIUM, recipe("Mix the dough. Knead until smooth. Bake.").difficulty())
        assertEquals(RecipeDifficulty.HARD, recipe("Temper the chocolate. Coat the filling.").difficulty())
        assertEquals(RecipeDifficulty.HARD, recipe("Make puff pastry. Fill and bake.").difficulty())
    }

    @Test fun difficultyIsAnExactAnyOfFilterCombinedWithTimeAndMissingDetailsNeverPass() {
        val easy = recipe("Roast until ready.", 7)
        val choices = UserPreferences(difficulties = setOf("Beginner", "Easy"))
        assertEquals(RecipeDetailStatus.MATCH, checkRecipePreferences(easy, choices).first)
        assertEquals(RecipeDetailStatus.EXCLUDED, checkRecipePreferences(easy, choices.copy(time = "Under 10 min")).first)
        assertEquals(RecipeDetailStatus.EXCLUDED, checkRecipePreferences(easy, choices.copy(difficulties = setOf("Hard"))).first)
        assertEquals(RecipeDetailStatus.MATCH, checkRecipePreferences(easy, UserPreferences()).first)
        assertEquals(RecipeDetailStatus.UNVERIFIED, checkRecipePreferences(null, choices).first)
        assertEquals(RecipeDetailStatus.UNVERIFIED, checkRecipePreferences(easy, choices.copy(difficulties = setOf("Expert"))).first)
    }

    @Test fun newSnapshotsKeepDifficultyAndOldSnapshotsUseTheirOwnInstructions() {
        val original = recipe("Mix and serve.").copy(support = RecipeSupport(estimatedDifficulty = RecipeDifficulty.HARD))
        assertEquals(original, RecipeSnapshotCodec.decode(RecipeSnapshotCodec.encode(original)))
        val old = RecipeSnapshotCodec.decode("""{"id":"old","title":"Old bread","steps":[{"id":"1","instruction":"Knead the dough. Bake."}]}""")
        assertEquals(RecipeDifficulty.MEDIUM, old.difficulty())
        assertEquals(RecipeDifficulty.BEGINNER, original.copy(support = original.support.copy(status = SupplementStatus.STALE)).difficulty())
    }

    @Test fun difficultyDraftRequiresSaveSupportsDiscardAndRestoresWithOtherPreferences() = runTest {
        val initial = UserPreferences(time = "10–30 min", cuisines = setOf("Italian"))
        val store = InMemoryUserPreferencesRepository(initial)
        val vm = PreferencesViewModel(store)
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIFFICULTY, "Beginner"))
        assertTrue(vm.state.value.hasChanges)
        assertEquals(initial, store.get())
        vm.onEvent(PreferencesEvent.DiscardChanges)
        assertFalse(vm.state.value.hasChanges)
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIFFICULTY, "Easy"))
        vm.onEvent(PreferencesEvent.Toggle(PreferenceGroup.DIFFICULTY, "Medium"))
        vm.onEvent(PreferencesEvent.Save)
        val expected = initial.copy(difficulties = setOf("Easy", "Medium"))
        assertEquals(expected, store.get())
        assertEquals(expected.toPreferenceValues(), PreferencesViewModel(store).state.value.draft)
        vm.onEvent(PreferencesEvent.Reset)
        assertTrue(vm.state.value.draft.difficulties.isEmpty())
        assertEquals(expected, store.get())
    }
}
