package com.group26.aicooking

import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.usecase.*
import com.group26.aicooking.ui.startup.selectStartupRecipe
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class RecommendationSignalsTest {
    private val signals = RecommendationSignals(setOf("saved"), mapOf("viewed" to 200, "older" to 100))
    private fun match(id: String, missing: List<String> = listOf("salt")) = MissingIngredientMatch(
        RecipePreview(id, id), missing, 2, 2 + missing.size, listOf("tomato", "egg"))

    @Test fun savedAndRecentlyViewedRecipesPrecedeIngredientEvidence() {
        val rows = listOf(match("none"), match("older"), match("viewed", listOf("salt", "oil")),
            match("saved", listOf("salt", "oil", "pepper")), match("available", emptyList()))
        val expected = listOf("saved", "viewed", "older", "available", "none")
        assertEquals(expected,
            rows.sortedWith(ingredientMatchOrderFor(emptySet(), signals)).map { it.recipe.id })
        val knownMatches = rows.filterNot { it.recipe.id == "saved" }.associateBy { it.recipe.id }
        assertEquals(expected, rows.map { it.recipe }
            .sortedWith(unverifiedIngredientOrder(knownMatches, emptySet(), signals)).map { it.id })
        assertEquals(0, ingredientMatchPriority(emptySet(), signals).compare(match("one"), match("two")))
    }

    @Test fun startupPersonalizationAppliesWithinTheTimePool() {
        fun recipe(id: String, category: String = "Vegetarian") = Recipe(id, id, category = category)
        val recipes = listOf(recipe("none"), recipe("viewed"), recipe("saved"))
        assertEquals("saved", selectStartupRecipe(recipes, LocalTime.NOON, Random(1), signals)?.id)
        assertEquals("viewed", selectStartupRecipe(recipes.take(2), LocalTime.NOON, Random(1), signals)?.id)
        assertEquals("breakfast", selectStartupRecipe(recipes + recipe("breakfast", "Breakfast"), LocalTime.of(8, 0), Random(1), signals)?.id)
        val feedback = signals.copy(lessRecommendedIds = setOf("saved", "breakfast"))
        assertEquals("viewed", selectStartupRecipe(recipes, LocalTime.NOON, Random(1), feedback)?.id)
        assertEquals("breakfast", selectStartupRecipe(recipes + recipe("breakfast", "Breakfast"),
            LocalTime.of(8, 0), Random(1), feedback)?.id)
    }

    @Test fun historyRanksHighestStageBeforeRecencyWithinEachStage() {
        val history = RecommendationSignals(
            favoriteIds = setOf("saved"),
            lastViewed = mapOf("viewed" to 900, "completed-old" to 950),
            cookingHistory = mapOf(
                "completed-old" to CookingHistory(lastStartedAt = 800, lastCompletedAt = 100),
                "completed-new" to CookingHistory(lastCompletedAt = 200),
                "started" to CookingHistory(lastStartedAt = 500),
            ),
        )
        assertEquals(RecipeHistoryStage.COMPLETED, history.historyStage("completed-old"))
        assertEquals(listOf("saved", "completed-new", "completed-old", "started", "viewed", "none"),
            listOf("none", "viewed", "completed-old", "completed-new", "started", "saved").sortedWith(history.order))
    }
}
