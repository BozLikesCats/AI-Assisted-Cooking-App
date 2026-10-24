package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.Ingredient
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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

    @Test
    fun `detail JSON becomes a recipe while preserving source text and unknown cooking data`() {
        val rawText = "  STEP 1\r\nPrepare the vegetables.\r\n\r\nBake for 15 minutes.\r\n"
        val dto = MealDetailDto(
            id = " 52772 ",
            name = " Sample casserole ",
            alternateName = " Alternate title ",
            category = " Chicken ",
            cuisine = " Japanese ",
            country = " Japan ",
            instructions = rawText,
            imageUrl = " https://example.com/meal.jpg ",
            tags = " Meat, Casserole, ,Meat, ",
            youtubeUrl = " https://example.com/video ",
            ingredient1 = " chicken ",
            measure1 = " 2 pieces ",
            sourceUrl = " https://example.com/recipe ",
            imageSourceUrl = " https://example.com/image-source ",
            creativeCommonsConfirmed = " Yes ",
            dateModified = " 2026-10-21 10:00:00 ",
        )
        val responseJson = Json.encodeToString(
            MealDetailResponseDto.serializer(), MealDetailResponseDto(listOf(dto)),
        )
        val recipe = Json.decodeFromString<MealDetailResponseDto>(responseJson).toRecipes().single()

        assertEquals("52772", recipe.id)
        assertEquals("Sample casserole", recipe.title)
        assertEquals("Alternate title", recipe.alternateTitle)
        assertEquals("Chicken", recipe.category)
        assertEquals("Japanese", recipe.cuisine)
        assertEquals("Japan", recipe.country)
        assertEquals("https://example.com/meal.jpg", recipe.imageUrl)
        assertEquals(listOf("Meat", "Casserole"), recipe.tags)
        assertEquals(rawText, recipe.rawInstructions)
        assertEquals(listOf(Ingredient("chicken", "2 pieces")), recipe.ingredients)
        assertEquals("https://example.com/video", recipe.youtubeUrl)
        assertEquals("https://example.com/recipe", recipe.sourceUrl)
        assertEquals("https://example.com/image-source", recipe.imageSourceUrl)
        assertEquals("Yes", recipe.creativeCommonsConfirmed)
        assertEquals("2026-10-21 10:00:00", recipe.dateModified)
        assertNull(recipe.minutes)
        assertEquals(1, recipe.steps.size)
        assertEquals("52772-paragraph-1", recipe.steps.single().id)
        assertEquals("Prepare the vegetables.\nBake for 15 minutes.", recipe.steps.single().instruction)
        assertNull(recipe.steps.single().timerSeconds)
        assertEquals("", recipe.description)
    }

    @Test
    fun `missing optional values remain unknown instead of invented defaults`() {
        val recipe = MealDetailDto(
            id = "1", name = "Minimal meal", category = "  ", cuisine = "",
            alternateName = " ", country = " ", imageUrl = " ", youtubeUrl = "",
            sourceUrl = " ", imageSourceUrl = "", creativeCommonsConfirmed = " ",
            dateModified = " ", tags = ", ,",
        ).toRecipe()

        assertEquals("", recipe.category)
        assertEquals("", recipe.cuisine)
        assertNull(recipe.country)
        assertNull(recipe.alternateTitle)
        assertNull(recipe.imageUrl)
        assertNull(recipe.youtubeUrl)
        assertNull(recipe.sourceUrl)
        assertNull(recipe.imageSourceUrl)
        assertNull(recipe.creativeCommonsConfirmed)
        assertNull(recipe.dateModified)
        assertNull(recipe.rawInstructions)
        assertNull(recipe.minutes)
        assertTrue(recipe.ingredients.isEmpty())
        assertTrue(recipe.tags.isEmpty())
        assertTrue(recipe.steps.isEmpty())
    }

    @Test
    fun `no search matches becomes an empty recipe list`() {
        assertTrue(Json.decodeFromString<MealDetailResponseDto>("{\"meals\":null}").toRecipes().isEmpty())
        assertTrue(MealDetailResponseDto(emptyList()).toRecipes().isEmpty())
    }

    @Test
    fun `ingredient slots preserve order and duplicates without shifting measures across gaps`() {
        val ingredients = MealDetailDto(
            id = "1", name = "Sparse ingredients",
            ingredient1 = " Tomato ", measure1 = "2",
            ingredient2 = " ", measure2 = "discard this orphan amount",
            ingredient10 = "Salt", measure10 = " to taste ",
            ingredient19 = "Tomato", measure19 = null,
            ingredient20 = "Basil", measure20 = " 6 leaves ",
        ).toIngredients()

        assertEquals(
            listOf(Ingredient("Tomato", "2"), Ingredient("Salt", "to taste"),
                Ingredient("Tomato", ""), Ingredient("Basil", "6 leaves")),
            ingredients,
        )
    }

    @Test
    fun `ingredient directory keeps its ID and image without guessing a recipe amount`() {
        val ingredient = IngredientDto(
            id = " 1 ", name = " Chicken ", description = " Ingredient description ",
            imageUrl = " https://example.com/chicken.png ", type = " ",
        ).toIngredient()

        assertEquals("1", ingredient.id)
        assertEquals("Chicken", ingredient.name)
        assertEquals("", ingredient.amount)
        assertEquals("Ingredient description", ingredient.description)
        assertEquals("https://example.com/chicken.png", ingredient.imageUrl)
        assertNull(ingredient.type)
    }

    @Test
    fun `blank identity is rejected before a recipe or ingredient reaches the UI`() {
        assertThrows(IllegalArgumentException::class.java) { MealDetailDto(" ", "Meal").toRecipe() }
        assertThrows(IllegalArgumentException::class.java) { MealDetailDto("1", " ").toRecipe() }
        assertThrows(IllegalArgumentException::class.java) { IngredientDto(" ", "Salt").toIngredient() }
        assertThrows(IllegalArgumentException::class.java) { IngredientDto("1", " ").toIngredient() }
    }
}
