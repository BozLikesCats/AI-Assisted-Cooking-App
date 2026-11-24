package com.group26.aicooking.domain.model

import com.group26.aicooking.domain.usecase.normalizeIngredientName
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class Meal { BREAKFAST, LUNCH, DINNER }

data class MealSlot(val date: LocalDate, val meal: Meal) {
    init { require(date.year in 1..9999) }

    val id get() = "$date:${meal.name}"

    companion object {
        fun parse(id: String): MealSlot {
            val (date, meal) = id.split(':', limit = 2)
            return MealSlot(LocalDate.parse(date), Meal.valueOf(meal)).also { require(it.id == id) }
        }
    }
}

fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

fun Recipe.canPlanMeal(): Boolean = id.isNotBlank() && title.isNotBlank() && ingredients.any { it.name.isNotBlank() }

data class WeeklyIngredient(val key: String, val name: String, val amounts: List<String>)

fun weeklyIngredients(meals: Map<MealSlot, Recipe>, date: LocalDate): List<WeeklyIngredient> {
    val start = weekStart(date)
    val end = start.plusWeeks(1)
    return meals.entries.asSequence()
        .filter { (slot, _) -> slot.date >= start && slot.date < end }
        .sortedWith(compareBy({ it.key.date }, { it.key.meal }))
        .flatMap { (_, recipe) -> recipe.ingredients.asSequence() }
        .filter { it.name.isNotBlank() }
        .groupBy { normalizeIngredientName(it.name) }
        .map { (key, ingredients) -> WeeklyIngredient(key, ingredients.first().name.trim(), ingredients.map { it.amount }) }
        .sortedBy { it.key }
}
