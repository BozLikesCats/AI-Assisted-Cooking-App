package com.group26.aicooking.data.remote.themealdb

import org.junit.Assert.assertEquals
import org.junit.Test

class TheMealDbMappingsTest {
    @Test
    fun `ingredient mapping trims values and ignores empty slots`() {
        val meal = MealDetailDto(
            id = "52772",
            name = "Teriyaki Chicken Casserole",
            ingredient1 = " soy sauce ",
            ingredient2 = "",
            ingredient3 = "chicken breast",
            measure1 = " 3/4 cup ",
            measure2 = "unused",
            measure3 = null,
        )

        val ingredients = meal.toIngredients()

        assertEquals(2, ingredients.size)
        assertEquals("soy sauce", ingredients[0].name)
        assertEquals("3/4 cup", ingredients[0].amount)
        assertEquals("chicken breast", ingredients[1].name)
        assertEquals("", ingredients[1].amount)
    }
}
