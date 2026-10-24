package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.SpecialRequirement
import org.junit.Assert.assertEquals
import org.junit.Test

class SpecialRequirementEvaluatorTest {
    private fun recipe(vararg names: String) = Recipe(
        id = "1", title = "Test recipe", ingredients = names.map(::Ingredient),
    )

    @Test fun checksEveryRequirementAgainstExplicitIngredients() {
        data class Case(
            val requirement: SpecialRequirement,
            val expected: RecipeDetailStatus,
            val ingredients: List<String>,
        )
        val cases = listOf(
            Case(SpecialRequirement.VEGETARIAN, RecipeDetailStatus.MATCH, listOf("Egg", "Cheese")),
            Case(SpecialRequirement.VEGETARIAN, RecipeDetailStatus.EXCLUDED, listOf("Chicken stock")),
            Case(SpecialRequirement.VEGAN, RecipeDetailStatus.MATCH, listOf("Tofu", "Coconut milk")),
            Case(SpecialRequirement.VEGAN, RecipeDetailStatus.EXCLUDED, listOf("Honey")),
            Case(SpecialRequirement.PESCATARIAN, RecipeDetailStatus.MATCH, listOf("Salmon")),
            Case(SpecialRequirement.PESCATARIAN, RecipeDetailStatus.EXCLUDED, listOf("Beef")),
            Case(SpecialRequirement.HALAL_FRIENDLY, RecipeDetailStatus.MATCH, listOf("Chicken")),
            Case(SpecialRequirement.HALAL_FRIENDLY, RecipeDetailStatus.EXCLUDED, listOf("Pork belly")),
            Case(SpecialRequirement.KOSHER_FRIENDLY, RecipeDetailStatus.MATCH, listOf("Salmon")),
            Case(SpecialRequirement.KOSHER_FRIENDLY, RecipeDetailStatus.EXCLUDED, listOf("Shrimp")),
            Case(SpecialRequirement.KOSHER_FRIENDLY, RecipeDetailStatus.EXCLUDED, listOf("Black Pudding")),
            Case(SpecialRequirement.JAIN_DIET, RecipeDetailStatus.MATCH, listOf("Milk", "Tomato")),
            Case(SpecialRequirement.JAIN_DIET, RecipeDetailStatus.EXCLUDED, listOf("Potato")),
            Case(SpecialRequirement.DAIRY_FREE, RecipeDetailStatus.MATCH, listOf("Coconut milk")),
            Case(SpecialRequirement.DAIRY_FREE, RecipeDetailStatus.EXCLUDED, listOf("Butter")),
            Case(SpecialRequirement.NO_ADDED_SUGAR, RecipeDetailStatus.MATCH, listOf("Apple")),
            Case(SpecialRequirement.NO_ADDED_SUGAR, RecipeDetailStatus.EXCLUDED, listOf("Honey")),
            Case(SpecialRequirement.NO_ADDED_SUGAR, RecipeDetailStatus.EXCLUDED, listOf("Sweetened Condensed Milk")),
            Case(SpecialRequirement.HAS_PROTEIN_SOURCE, RecipeDetailStatus.MATCH, listOf("Tofu")),
            Case(SpecialRequirement.HAS_PROTEIN_SOURCE, RecipeDetailStatus.EXCLUDED, listOf("Tomato")),
            Case(SpecialRequirement.NO_PROCESSED_MEAT, RecipeDetailStatus.MATCH, listOf("Vegan sausage")),
            Case(SpecialRequirement.NO_PROCESSED_MEAT, RecipeDetailStatus.EXCLUDED, listOf("Turkey bacon")),
            Case(SpecialRequirement.NO_PROCESSED_MEAT, RecipeDetailStatus.EXCLUDED, listOf("Bacon lardon")),
            Case(SpecialRequirement.ALCOHOL_FREE, RecipeDetailStatus.MATCH, listOf("Wine vinegar")),
            Case(SpecialRequirement.ALCOHOL_FREE, RecipeDetailStatus.EXCLUDED, listOf("Cooking wine")),
        )

        for (case in cases) {
            assertEquals(
                "${case.requirement}: ${case.ingredients}", case.expected,
                SpecialRequirementEvaluator.evaluate(
                    recipe(*case.ingredients.toTypedArray()), setOf(case.requirement),
                ),
            )
        }
    }

    @Test fun ambiguousIngredientsRemainUnverified() {
        val cases = listOf(
            SpecialRequirement.VEGETARIAN to "Stock",
            SpecialRequirement.VEGAN to "Sauce",
            SpecialRequirement.HALAL_FRIENDLY to "Gelatin",
            SpecialRequirement.HALAL_FRIENDLY to "Sausage",
            SpecialRequirement.KOSHER_FRIENDLY to "Fish",
            SpecialRequirement.JAIN_DIET to "Sauce",
            SpecialRequirement.DAIRY_FREE to "Sauce",
            SpecialRequirement.DAIRY_FREE to "Protein powder",
            SpecialRequirement.NO_ADDED_SUGAR to "Chocolate",
            SpecialRequirement.ALCOHOL_FREE to "Ginger beer",
            SpecialRequirement.ALCOHOL_FREE to "Vanilla extract",
        )
        for ((requirement, ingredient) in cases) {
            assertEquals(
                "$requirement: $ingredient", RecipeDetailStatus.UNVERIFIED,
                SpecialRequirementEvaluator.evaluate(recipe(ingredient), setOf(requirement)),
            )
        }
        assertEquals(
            RecipeDetailStatus.UNVERIFIED,
            SpecialRequirementEvaluator.evaluate(recipe(), setOf(SpecialRequirement.HAS_PROTEIN_SOURCE)),
        )
        assertEquals(
            RecipeDetailStatus.EXCLUDED,
            SpecialRequirementEvaluator.evaluate(recipe("Almond milk and butter"), setOf(SpecialRequirement.DAIRY_FREE)),
        )
        assertEquals(
            RecipeDetailStatus.EXCLUDED,
            SpecialRequirementEvaluator.evaluate(recipe("Wine vinegar and beer"), setOf(SpecialRequirement.ALCOHOL_FREE)),
        )
    }

    @Test fun checksKosherCombinationsAndExplicitViolationsBeforeUnknowns() {
        val requirements = setOf(SpecialRequirement.KOSHER_FRIENDLY)
        assertEquals(
            RecipeDetailStatus.EXCLUDED,
            SpecialRequirementEvaluator.evaluate(recipe("Beef", "Cheese"), requirements),
        )
        assertEquals(
            RecipeDetailStatus.EXCLUDED,
            SpecialRequirementEvaluator.evaluate(recipe("Chicken", "Salmon"), requirements),
        )
        assertEquals(
            RecipeDetailStatus.UNVERIFIED,
            SpecialRequirementEvaluator.evaluate(recipe("Gelatin", "Tomato"), requirements),
        )
        assertEquals(
            RecipeDetailStatus.EXCLUDED,
            SpecialRequirementEvaluator.evaluate(
                recipe("Pork", "Sauce"), setOf(
                    SpecialRequirement.HALAL_FRIENDLY, SpecialRequirement.NO_ADDED_SUGAR,
                ),
            ),
        )
    }

    @Test fun wholeWordsAndPlantAlternativesAvoidFalsePositives() {
        val cases = listOf(
            SpecialRequirement.KOSHER_FRIENDLY to "Chamomile tea",
            SpecialRequirement.VEGAN to "Eggplant",
            SpecialRequirement.DAIRY_FREE to "Peanut butter",
            SpecialRequirement.DAIRY_FREE to "Butter beans",
            SpecialRequirement.ALCOHOL_FREE to "Apple cider vinegar",
            SpecialRequirement.NO_ADDED_SUGAR to "Sugar snap peas",
            SpecialRequirement.VEGAN to "Oyster Mushrooms",
            SpecialRequirement.HALAL_FRIENDLY to "Turkey bacon",
        )
        for ((requirement, ingredient) in cases) {
            assertEquals(
                "$requirement: $ingredient", RecipeDetailStatus.MATCH,
                SpecialRequirementEvaluator.evaluate(recipe(ingredient), setOf(requirement)),
            )
        }
    }
}
