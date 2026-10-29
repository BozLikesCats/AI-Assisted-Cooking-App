package com.group26.aicooking.data.demo

import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.RecipePreview
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.usecase.IngredientNameMatcher

/** Original, fixed UI fixtures. No API call, nutritional claim or real cooking validation. */
class DemoRecipeDataSource : RecipeDataSource {
    override suspend fun getRecipes(query: String, category: String) = recipes
    override suspend fun getCategories() = recipes.map { it.category }.distinct().sorted()
    override suspend fun listAreas() = recipes.map { it.cuisine }.distinct().sorted()
    override suspend fun findByName(name: String) = recipes.filter { it.title.contains(name.trim(), ignoreCase = true) }.map(::preview)
    override suspend fun findByCategory(category: String) = recipes.filter { it.category == category.trim() }.map(::preview)
    override suspend fun findByArea(area: String) = recipes.filter { it.cuisine == area.trim() }.map(::preview)
    override suspend fun findByIngredient(ingredient: String) = recipes.filter { recipe ->
        recipe.ingredients.any { IngredientNameMatcher.matches(it.name, ingredient) }
    }.map(::preview)
    private fun preview(recipe: Recipe) = RecipePreview(recipe.id, recipe.title, recipe.imageUrl, recipe.category, recipe.cuisine)

    companion object {
        val recipes = listOf(
            Recipe("demo-tomato-soup", "Garden tomato soup", "Vegetarian", "Italian", 25,
                "A comforting bowl with ripe tomatoes, garlic and a little fresh basil.",
                listOf(Ingredient("tomato", "4, chopped"), Ingredient("onion", "1 small"),
                    Ingredient("garlic", "2 cloves"), Ingredient("vegetable stock", "500 ml")),
                listOf(
                    Step("soup-1", "Soften the onion and garlic in a pan.", "Preset explanation: stir gently until the onion becomes soft and translucent."),
                    Step("soup-2", "Add the tomatoes and stock. Bring to a gentle simmer.", "Preset explanation: a simmer has small, gentle bubbles rather than a rolling boil.", 300, "The soup has reached a gentle simmer."),
                    Step("soup-3", "Turn off the heat, blend carefully and serve.", "Preset explanation: let the soup cool slightly and follow your blender's instructions."),
                )),
            Recipe("demo-lemon-chicken", "Lemon chicken bowl", "Chicken", "Mediterranean", 30,
                "A bright, simple bowl of lemon chicken, rice and fresh greens.",
                listOf(Ingredient("chicken", "2 portions"), Ingredient("lemon", "1"),
                    Ingredient("rice", "150 g"), Ingredient("spinach", "1 handful")),
                listOf(
                    Step("chicken-1", "Prepare the rice and slice the lemon.", "Preset explanation: follow the rice packet's cooking instructions."),
                    Step("chicken-2", "Cook the chicken thoroughly with lemon, then assemble the bowl.", "Preset explanation: verify safe doneness with a food thermometer; this fixture does not supply a validated chicken cooking time."),
                    Step("chicken-3", "Serve with rice and fresh greens.", "Preset explanation: divide the ingredients between the bowls."),
                )),
            Recipe("demo-mushroom-pasta", "Garlic mushroom pasta", "Vegetarian", "Italian", 20,
                "Golden mushrooms and garlic, tossed through a warm bowl of pasta.",
                listOf(Ingredient("mushroom", "200 g"), Ingredient("pasta", "180 g"),
                    Ingredient("garlic", "2 cloves"), Ingredient("olive oil", "1 tbsp")),
                listOf(
                    Step("pasta-1", "Cook the pasta according to the packet instructions.", "Preset explanation: the packet gives the appropriate timing for the pasta you use."),
                    Step("pasta-2", "Sauté the sliced mushrooms and garlic.", "Preset explanation: stir the mushrooms over medium heat until softened."),
                    Step("pasta-3", "Toss the pasta with the mushrooms and serve.", "Preset explanation: a splash of pasta water helps bring the ingredients together."),
                )),
            Recipe("demo-egg-toast", "Spinach & egg toast", "Breakfast", "British", 10,
                "A small, satisfying breakfast with crisp toast and wilted spinach.",
                listOf(Ingredient("egg", "2"), Ingredient("spinach", "1 handful"),
                    Ingredient("bread", "2 slices")),
                listOf(
                    Step("toast-1", "Toast the bread and wilt the spinach.", "Preset explanation: stir the spinach in a warm pan until it softens."),
                    Step("toast-2", "Cook the eggs, then place them on the toast.", "Preset explanation: cook the eggs to an appropriate safe doneness before serving."),
                )),
        )
    }
}
