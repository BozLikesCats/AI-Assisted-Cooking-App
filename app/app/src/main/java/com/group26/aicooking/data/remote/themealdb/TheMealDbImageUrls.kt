package com.group26.aicooking.data.remote.themealdb

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class MealImageSize(val pathSuffix: String) {
    SMALL("small"),
    MEDIUM("medium"),
    LARGE("large"),
}

enum class IngredientImageSize(val fileSuffix: String) {
    ORIGINAL(""),
    SMALL("-small"),
    MEDIUM("-medium"),
    LARGE("-large"),
}

fun mealImageUrl(imageUrl: String?, size: MealImageSize): String? = imageUrl
    ?.trim()
    ?.takeIf(String::isNotEmpty)
    ?.trimEnd('/')
    ?.let { "$it/${size.pathSuffix}" }

fun ingredientImageUrl(
    ingredientName: String,
    size: IngredientImageSize = IngredientImageSize.ORIGINAL,
): String? {
    val normalizedName = ingredientName.trim()
    if (normalizedName.isEmpty()) return null

    val encodedName = URLEncoder.encode(normalizedName, StandardCharsets.UTF_8.name())
        .replace("+", "_")
    return "https://www.themealdb.com/images/ingredients/$encodedName${size.fileSuffix}.png"
}
