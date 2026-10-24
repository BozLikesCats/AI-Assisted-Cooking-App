package com.group26.aicooking.domain.usecase

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IngredientNameMatcherTest {
    @Test fun matchesPluralAndDescriptiveNamesFromMealDbRecipes() {
        assertTrue(IngredientNameMatcher.matches("Oyster Mushrooms", "mushroom"))
        assertTrue(IngredientNameMatcher.matches("chicken breasts", "chicken breast"))
        assertTrue(IngredientNameMatcher.matches("ground ginger", "ginger"))
        assertTrue(IngredientNameMatcher.matches("Tomatoes", "tomato"))
        assertTrue(IngredientNameMatcher.matches("Chilli Powder", "chili"))
        assertTrue(IngredientNameMatcher.matches("Milk powder", "milk"))
    }

    @Test fun avoidsUnrelatedWordsAndPlantAlternatives() {
        assertFalse(IngredientNameMatcher.matches("Eggplant", "egg"))
        assertFalse(IngredientNameMatcher.matches("Chamomile", "ham"))
        assertFalse(IngredientNameMatcher.matches("Oyster Mushrooms", "oyster"))
        assertFalse(IngredientNameMatcher.matches("Coconut milk", "milk"))
        assertFalse(IngredientNameMatcher.matches("Peanut butter", "butter"))
        assertFalse(IngredientNameMatcher.matches("Vegan cheese", "cheese"))
        assertFalse(IngredientNameMatcher.matches("Tomato", ""))
    }

    @Test fun moreSpecificExclusionDoesNotRemoveAllVariants() {
        assertTrue(IngredientNameMatcher.matches("Oyster Mushrooms", "oyster mushroom"))
        assertFalse(IngredientNameMatcher.matches("Button Mushrooms", "oyster mushroom"))
    }
}
