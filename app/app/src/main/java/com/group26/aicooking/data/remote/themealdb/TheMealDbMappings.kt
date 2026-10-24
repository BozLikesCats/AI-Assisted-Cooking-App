package com.group26.aicooking.data.remote.themealdb

import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.usecase.RecipeStepParser

fun MealDetailDto.toRecipe(): Recipe {
    require(id.isNotBlank()) { "TheMealDB meal ID must not be blank." }
    require(name.isNotBlank()) { "TheMealDB meal name must not be blank." }

    return Recipe(
        id = id.trim(),
        title = name.trim(),
        category = category?.trim().orEmpty(),
        cuisine = cuisine?.trim().orEmpty(),
        ingredients = toIngredients(),
        steps = RecipeStepParser.parse(id.trim(), instructions),
        alternateTitle = alternateName.trimToNull(),
        country = country.trimToNull(),
        imageUrl = imageUrl.trimToNull(),
        tags = tags.orEmpty().split(',').map(String::trim).filter(String::isNotEmpty).distinct(),
        // Preserve source text for quote matching.
        rawInstructions = instructions,
        youtubeUrl = youtubeUrl.trimToNull(),
        sourceUrl = sourceUrl.trimToNull(),
        imageSourceUrl = imageSourceUrl.trimToNull(),
        creativeCommonsConfirmed = creativeCommonsConfirmed.trimToNull(),
        dateModified = dateModified.trimToNull(),
    )
}

fun MealDetailResponseDto.toRecipes(): List<Recipe> = meals.orEmpty().map { it.toRecipe() }

fun MealDetailDto.toIngredients(): List<Ingredient> {
    val names = listOf(
        ingredient1, ingredient2, ingredient3, ingredient4, ingredient5,
        ingredient6, ingredient7, ingredient8, ingredient9, ingredient10,
        ingredient11, ingredient12, ingredient13, ingredient14, ingredient15,
        ingredient16, ingredient17, ingredient18, ingredient19, ingredient20,
    )
    val measures = listOf(
        measure1, measure2, measure3, measure4, measure5,
        measure6, measure7, measure8, measure9, measure10,
        measure11, measure12, measure13, measure14, measure15,
        measure16, measure17, measure18, measure19, measure20,
    )

    return names.zip(measures).mapNotNull { (rawName, rawMeasure) ->
        val name = rawName?.trim().orEmpty()
        if (name.isEmpty()) {
            null
        } else {
            Ingredient(name = name, amount = rawMeasure?.trim().orEmpty())
        }
    }
}

fun IngredientDto.toIngredient(): Ingredient {
    require(id.isNotBlank()) { "TheMealDB ingredient ID must not be blank." }
    require(name.isNotBlank()) { "TheMealDB ingredient name must not be blank." }

    return Ingredient(
        id = id.trim(),
        name = name.trim(),
        imageUrl = imageUrl.trimToNull(),
        description = description.trimToNull(),
        type = type.trimToNull(),
    )
}

private fun String?.trimToNull(): String? = this?.trim()?.takeIf(String::isNotEmpty)
