package com.group26.aicooking.data.remote.themealdb

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TheMealDbDtosTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun fullMealJsonKeepsCookingFieldsAndIgnoresFutureFields() {
        val response = json.decodeFromString<MealDetailResponseDto>(FULL_MEAL_JSON)
        val meal = response.meals!!.single()

        assertEquals("52771", meal.id)
        assertEquals("Spicy Arrabiata Penne", meal.name)
        assertEquals("Vegetarian", meal.category)
        assertEquals("Italian", meal.cuisine)
        assertEquals("Pasta,Curry", meal.tags)
        assertEquals("https://example.com/video", meal.youtubeUrl)
        assertEquals("penne rigate", meal.ingredient1)
        assertEquals("1 pound", meal.measure1)
        assertEquals("https://example.com/source", meal.sourceUrl)
    }

    @Test
    fun noSearchResultIsRepresentedByNullMeals() {
        val response = json.decodeFromString<MealDetailResponseDto>("""{"meals":null}""")

        assertNull(response.meals)
    }

    @Test
    fun filterJsonDecodesCompactMealsRatherThanFullRecipes() {
        val response = json.decodeFromString<MealPreviewResponseDto>(FILTER_JSON)
        val meal = response.meals!!.single()

        assertEquals("52819", meal.id)
        assertEquals("Cajun spiced fish tacos", meal.name)
        assertEquals("https://example.com/fish.jpg", meal.imageUrl)
    }

    @Test
    fun categoryEndpointDecodesImageAndDescription() {
        val response = json.decodeFromString<CategoryResponseDto>(CATEGORY_JSON)
        val category = response.categories!!.single()

        assertEquals("1", category.id)
        assertEquals("Beef", category.name)
        assertEquals("Beef meals", category.description)
    }

    @Test
    fun listEndpointsUseTheirOwnItemShapes() {
        val categories = json.decodeFromString<CategoryListResponseDto>(
            """{"meals":[{"strCategory":"Seafood"}]}""",
        )
        val areas = json.decodeFromString<AreaListResponseDto>(
            """{"meals":[{"strArea":"Canadian"}]}""",
        )
        val ingredients = json.decodeFromString<IngredientListResponseDto>(
            """{"meals":[{"idIngredient":"1","strIngredient":"Chicken","strDescription":"Meat","strThumb":"https://example.com/chicken.png","strType":null}]}""",
        )

        assertEquals("Seafood", categories.meals!!.single().name)
        assertEquals("Canadian", areas.meals!!.single().name)
        assertEquals("Chicken", ingredients.meals!!.single().name)
        assertEquals("https://example.com/chicken.png", ingredients.meals!!.single().imageUrl)
        assertNull(ingredients.meals!!.single().type)
    }

    private companion object {
        val FULL_MEAL_JSON = """
            {
              "meals": [{
                "idMeal": "52771",
                "strMeal": "Spicy Arrabiata Penne",
                "strCategory": "Vegetarian",
                "strArea": "Italian",
                "strInstructions": "Boil the pasta.",
                "strMealThumb": "https://example.com/meal.jpg",
                "strTags": "Pasta,Curry",
                "strYoutube": "https://example.com/video",
                "strIngredient1": "penne rigate",
                "strMeasure1": "1 pound",
                "strSource": "https://example.com/source",
                "aFutureField": "must not break old clients"
              }]
            }
        """.trimIndent()

        val FILTER_JSON = """
            {"meals":[{
              "strMeal":"Cajun spiced fish tacos",
              "strMealThumb":"https://example.com/fish.jpg",
              "idMeal":"52819"
            }]}
        """.trimIndent()

        val CATEGORY_JSON = """
            {"categories":[{
              "idCategory":"1",
              "strCategory":"Beef",
              "strCategoryThumb":"https://example.com/beef.png",
              "strCategoryDescription":"Beef meals"
            }]}
        """.trimIndent()
    }
}
