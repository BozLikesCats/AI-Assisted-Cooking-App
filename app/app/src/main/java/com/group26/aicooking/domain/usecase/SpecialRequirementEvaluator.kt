package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.SpecialRequirement

internal object SpecialRequirementEvaluator {
    private val animalFlesh = setOf(
        IngredientGroup.LAND_MEAT, IngredientGroup.FISH, IngredientGroup.SHELLFISH,
        IngredientGroup.ANIMAL_PRODUCT,
    )

    fun evaluate(recipe: Recipe, requirements: Set<SpecialRequirement>): RecipeDetailStatus {
        if (requirements.isEmpty()) return RecipeDetailStatus.MATCH
        val names = recipe.ingredients.map { it.name }.filter(String::isNotBlank)
        if (names.isEmpty()) return RecipeDetailStatus.UNVERIFIED
        val ingredients = names.map(IngredientClassifier::classify)
        var unverified = false
        for (requirement in requirements) {
            when (evaluateOne(ingredients, requirement)) {
                RecipeDetailStatus.EXCLUDED -> return RecipeDetailStatus.EXCLUDED
                RecipeDetailStatus.UNVERIFIED -> unverified = true
                RecipeDetailStatus.MATCH -> Unit
            }
        }
        return if (unverified) RecipeDetailStatus.UNVERIFIED else RecipeDetailStatus.MATCH
    }

    private fun evaluateOne(
        ingredients: List<IngredientClassification>,
        requirement: SpecialRequirement,
    ): RecipeDetailStatus = when (requirement) {
        SpecialRequirement.VEGETARIAN -> absent(ingredients, animalFlesh)
        SpecialRequirement.VEGAN -> absent(
            ingredients, animalFlesh + setOf(
                IngredientGroup.EGG, IngredientGroup.DAIRY, IngredientGroup.HONEY,
            ),
        )
        SpecialRequirement.PESCATARIAN -> absent(
            ingredients, setOf(IngredientGroup.LAND_MEAT, IngredientGroup.ANIMAL_PRODUCT),
        )
        SpecialRequirement.HALAL_FRIENDLY -> absent(
            ingredients, setOf(IngredientGroup.PORK, IngredientGroup.BLOOD, IngredientGroup.ALCOHOL),
        )
        SpecialRequirement.KOSHER_FRIENDLY -> kosherFriendly(ingredients)
        SpecialRequirement.JAIN_DIET -> absent(
            ingredients, animalFlesh + setOf(IngredientGroup.EGG, IngredientGroup.ROOT_VEGETABLE),
        )
        SpecialRequirement.DAIRY_FREE -> absent(ingredients, setOf(IngredientGroup.DAIRY))
        SpecialRequirement.NO_ADDED_SUGAR -> absent(ingredients, setOf(IngredientGroup.ADDED_SUGAR))
        SpecialRequirement.HAS_PROTEIN_SOURCE -> proteinSource(ingredients)
        SpecialRequirement.NO_PROCESSED_MEAT -> absent(
            ingredients, setOf(IngredientGroup.PROCESSED_MEAT),
        )
        SpecialRequirement.ALCOHOL_FREE -> absent(ingredients, setOf(IngredientGroup.ALCOHOL))
    }

    private fun absent(
        ingredients: List<IngredientClassification>,
        prohibited: Set<IngredientGroup>,
    ): RecipeDetailStatus = when {
        ingredients.any { it.groups.any(prohibited::contains) } -> RecipeDetailStatus.EXCLUDED
        ingredients.any { !it.recognized || it.uncertainGroups.any(prohibited::contains) } -> RecipeDetailStatus.UNVERIFIED
        else -> RecipeDetailStatus.MATCH
    }

    private fun proteinSource(ingredients: List<IngredientClassification>): RecipeDetailStatus = when {
        ingredients.any { IngredientGroup.PROTEIN_SOURCE in it.groups } -> RecipeDetailStatus.MATCH
        ingredients.any { !it.recognized || IngredientGroup.PROTEIN_SOURCE in it.uncertainGroups } ->
            RecipeDetailStatus.UNVERIFIED
        else -> RecipeDetailStatus.EXCLUDED
    }

    private fun kosherFriendly(ingredients: List<IngredientClassification>): RecipeDetailStatus {
        val prohibited = setOf(
            IngredientGroup.PORK, IngredientGroup.SHELLFISH, IngredientGroup.NON_KOSHER_FISH,
            IngredientGroup.BLOOD,
        )
        if (ingredients.any { it.groups.any(prohibited::contains) }) return RecipeDetailStatus.EXCLUDED
        val groups = ingredients.flatMapTo(mutableSetOf()) { it.groups }
        if (IngredientGroup.LAND_MEAT in groups &&
            (IngredientGroup.DAIRY in groups || IngredientGroup.FISH in groups)) {
            return RecipeDetailStatus.EXCLUDED
        }
        if (ingredients.any { it.uncertainGroups.any(prohibited::contains) }) {
            return RecipeDetailStatus.UNVERIFIED
        }
        if (ingredients.any { IngredientGroup.KOSHER_FISH in it.uncertainGroups }) {
            return RecipeDetailStatus.UNVERIFIED
        }
        if (IngredientGroup.ALCOHOL in groups) return RecipeDetailStatus.UNVERIFIED
        if (IngredientGroup.LAND_MEAT in groups && ingredients.any {
                IngredientGroup.DAIRY in it.uncertainGroups || IngredientGroup.FISH in it.uncertainGroups
            }) {
            return RecipeDetailStatus.UNVERIFIED
        }
        if (IngredientGroup.DAIRY in groups && ingredients.any {
                IngredientGroup.LAND_MEAT in it.uncertainGroups
            }) {
            return RecipeDetailStatus.UNVERIFIED
        }
        return if (ingredients.any { !it.recognized }) RecipeDetailStatus.UNVERIFIED else RecipeDetailStatus.MATCH
    }
}
