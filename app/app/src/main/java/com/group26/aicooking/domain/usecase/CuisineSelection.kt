package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.model.Recipe
import java.util.Locale

data class CuisineSelection(val applied: List<String>, val unsupported: List<String>)

fun Recipe.matchesCuisine(area: String): Boolean = cuisine.equals(area.trim(), true) ||
    (area.trim().equals("Mediterranean", true) &&
        (title + " " + tags.joinToString()).contains("Mediterranean", true))

/** Only explicit page options and exact source area values can establish cuisine coverage. */
fun resolveCuisines(selected: Set<String>, areas: List<String>): CuisineSelection {
    val supported = areas.map(String::trim).filter(String::isNotEmpty).sorted()
        .distinctBy { it.lowercase(Locale.ROOT) }
    require(supported.isNotEmpty()) { "Cuisine list is empty." }
    val matched = selected.sorted().associateWith { value ->
        if (PreferenceOptions.cuisines.none { it.equals(value.trim(), true) }) null
        else supported.firstOrNull { it.equals(value.trim(), true) }
    }
    return CuisineSelection(matched.values.filterNotNull().distinct().sorted(),
        matched.filterValues { it == null }.keys.toList())
}
