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

    @Test fun startupTimeSelectionExcludesFavoritesAndDownrankedRecipesAndIgnoresHistory() {
        fun recipe(id: String, category: String = "Vegetarian") = Recipe(id, id, category = category)
        val breakfast = recipe("breakfast", "Breakfast")
        val saved = recipe("saved", "Breakfast")
        val downranked = recipe("downranked", "Breakfast")
        val exclusions = RecommendationSignals(favoriteIds = setOf(saved.id), lessRecommendedIds = setOf(downranked.id))
        val withHistory = exclusions.copy(lastViewed = mapOf("viewed" to 200L),
            cookingHistory = mapOf("viewed" to CookingHistory(lastCompletedAt = 300L)))
        val time = LocalTime.of(8, 0)
        val recipes = listOf(saved, downranked, recipe("viewed"), recipe("none"))
        assertEquals(breakfast, selectStartupRecipe(recipes + breakfast, time, Random(1), withHistory))
        val picksWithHistory = (0..19).map { selectStartupRecipe(recipes, time, Random(it), withHistory) }
        val picksWithoutHistory = (0..19).map { selectStartupRecipe(recipes, time, Random(it), exclusions) }
        assertEquals(picksWithoutHistory, picksWithHistory)
        assertEquals(setOf("viewed", "none"), picksWithHistory.map { it?.id }.toSet())
        assertNull(selectStartupRecipe(listOf(saved, downranked), time, Random(1), withHistory))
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
