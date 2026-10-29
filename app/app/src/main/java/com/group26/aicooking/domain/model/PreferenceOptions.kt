package com.group26.aicooking.domain.model

/** Existing UI labels are also the stored values; keep them stable until a migration is planned. */
object PreferenceOptions {
    const val ANY_TIME = "Any time"
    val times = listOf(ANY_TIME, "Under 10 min", "10–30 min", "30–60 min", "Over 1 hour")
    val flavors = listOf("Sweet", "Salty", "Sour", "Spicy")
    val diets = listOf("Vegetarian", "Halal-friendly", "High protein", "Low calorie")
    val cuisines = listOf("Italian", "Indian", "Chinese", "Mediterranean", "British")
}
