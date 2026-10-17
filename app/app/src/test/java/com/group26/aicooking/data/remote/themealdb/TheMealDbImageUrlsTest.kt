package com.group26.aicooking.data.remote.themealdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TheMealDbImageUrlsTest {
    @Test
    fun mealImageSizeIsAppendedToApiThumbnailUrl() {
        val result = mealImageUrl(
            "https://www.themealdb.com/images/media/meals/example.jpg",
            MealImageSize.MEDIUM,
        )

        assertEquals(
            "https://www.themealdb.com/images/media/meals/example.jpg/medium",
            result,
        )
    }

    @Test
    fun ingredientImageUsesUnderscoresAndRequestedSize() {
        val result = ingredientImageUrl(" Chicken Breast ", IngredientImageSize.SMALL)

        assertEquals(
            "https://www.themealdb.com/images/ingredients/Chicken_Breast-small.png",
            result,
        )
    }

    @Test
    fun blankImageInputProducesNoUrl() {
        assertNull(mealImageUrl("  ", MealImageSize.SMALL))
        assertNull(ingredientImageUrl("  "))
    }
}
