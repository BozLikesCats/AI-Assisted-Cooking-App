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

    @Test fun ingredientEvidencePrecedesSavedAndRecentlyViewedRecipes() {
        val rows = listOf(match("none"), match("older"), match("viewed"), match("saved"), match("available", emptyList()))
        assertEquals(listOf("available", "saved", "viewed", "older", "none"),
            rows.sortedWith(ingredientMatchOrderFor(emptySet(), signals)).map { it.recipe.id })
        assertTrue(ingredientMatchPriority(emptySet(), signals).compare(match("saved"), match("viewed")) < 0)
        assertEquals(0, ingredientMatchPriority(emptySet(), signals).compare(match("one"), match("two")))
    }

    @Test fun startupPersonalizationAppliesWithinTheTimePool() {
        fun recipe(id: String, category: String = "Vegetarian") = Recipe(id, id, category = category)
        val recipes = listOf(recipe("none"), recipe("viewed"), recipe("saved"))
        assertEquals("saved", selectStartupRecipe(recipes, LocalTime.NOON, Random(1), signals)?.id)
        assertEquals("viewed", selectStartupRecipe(recipes.take(2), LocalTime.NOON, Random(1), signals)?.id)
        assertEquals("breakfast", selectStartupRecipe(recipes + recipe("breakfast", "Breakfast"), LocalTime.of(8, 0), Random(1), signals)?.id)
    }
}
