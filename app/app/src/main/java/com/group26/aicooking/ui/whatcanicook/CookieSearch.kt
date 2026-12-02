package com.group26.aicooking.ui.whatcanicook

import com.group26.aicooking.R
import com.group26.aicooking.ai.CookieSearchCriteria

internal enum class CookieAttribute(val label: Int, val wireName: String) {
    INGREDIENTS(R.string.nav_ingredients, "ingredients"),
    CUISINES(R.string.preferences_cuisines, "cuisines"),
    TIME(R.string.preferences_cooking_time, "time"),
    DIFFICULTY(R.string.detail_difficulty, "difficulties"),
    FLAVORS(R.string.preferences_flavors, "flavors"),
    DIET(R.string.preferences_dietary, "diets"),
}

internal fun CookieSearchCriteria.missingAttributes() = CookieAttribute.entries.filter { attribute ->
    when (attribute) {
        CookieAttribute.INGREDIENTS -> ingredients == null
        CookieAttribute.CUISINES -> cuisines == null
        CookieAttribute.TIME -> time == null
        CookieAttribute.DIFFICULTY -> difficulties == null
        CookieAttribute.FLAVORS -> flavors == null
        CookieAttribute.DIET -> diets == null
    }
}

internal fun CookieSearchCriteria.withPatch(patch: CookieSearchCriteria) = CookieSearchCriteria(
    ingredients = patch.ingredients ?: ingredients,
    cuisines = patch.cuisines ?: cuisines,
    time = patch.time ?: time,
    difficulties = patch.difficulties ?: difficulties,
    flavors = patch.flavors ?: flavors,
    diets = patch.diets ?: diets,
)

internal fun isCookieSearchCommand(text: String) = text.trim().trimEnd('.', '!', '。', '！').trim().lowercase() in setOf(
    "show", "search", "find recipes", "show recipes", "search now",
    "查菜", "直接查菜", "开始搜索", "直接搜索", "推荐菜品", "看看菜谱",
)
