package com.group26.aicooking.data.remote.themealdb

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MealDetailResponseDto(
    val meals: List<MealDetailDto>? = null,
)

@Serializable
data class MealDetailDto(
    @SerialName("idMeal") val id: String,
    @SerialName("strMeal") val name: String,
    @SerialName("strMealAlternate") val alternateName: String? = null,
    @SerialName("strCategory") val category: String? = null,
    @SerialName("strArea") val cuisine: String? = null,
    @SerialName("strCountry") val country: String? = null,
    @SerialName("strInstructions") val instructions: String? = null,
    @SerialName("strMealThumb") val imageUrl: String? = null,
    @SerialName("strTags") val tags: String? = null,
    @SerialName("strYoutube") val youtubeUrl: String? = null,
    @SerialName("strIngredient1") val ingredient1: String? = null,
    @SerialName("strIngredient2") val ingredient2: String? = null,
    @SerialName("strIngredient3") val ingredient3: String? = null,
    @SerialName("strIngredient4") val ingredient4: String? = null,
    @SerialName("strIngredient5") val ingredient5: String? = null,
    @SerialName("strIngredient6") val ingredient6: String? = null,
    @SerialName("strIngredient7") val ingredient7: String? = null,
    @SerialName("strIngredient8") val ingredient8: String? = null,
    @SerialName("strIngredient9") val ingredient9: String? = null,
    @SerialName("strIngredient10") val ingredient10: String? = null,
    @SerialName("strIngredient11") val ingredient11: String? = null,
    @SerialName("strIngredient12") val ingredient12: String? = null,
    @SerialName("strIngredient13") val ingredient13: String? = null,
    @SerialName("strIngredient14") val ingredient14: String? = null,
    @SerialName("strIngredient15") val ingredient15: String? = null,
    @SerialName("strIngredient16") val ingredient16: String? = null,
    @SerialName("strIngredient17") val ingredient17: String? = null,
    @SerialName("strIngredient18") val ingredient18: String? = null,
    @SerialName("strIngredient19") val ingredient19: String? = null,
    @SerialName("strIngredient20") val ingredient20: String? = null,
    @SerialName("strMeasure1") val measure1: String? = null,
    @SerialName("strMeasure2") val measure2: String? = null,
    @SerialName("strMeasure3") val measure3: String? = null,
    @SerialName("strMeasure4") val measure4: String? = null,
    @SerialName("strMeasure5") val measure5: String? = null,
    @SerialName("strMeasure6") val measure6: String? = null,
    @SerialName("strMeasure7") val measure7: String? = null,
    @SerialName("strMeasure8") val measure8: String? = null,
    @SerialName("strMeasure9") val measure9: String? = null,
    @SerialName("strMeasure10") val measure10: String? = null,
    @SerialName("strMeasure11") val measure11: String? = null,
    @SerialName("strMeasure12") val measure12: String? = null,
    @SerialName("strMeasure13") val measure13: String? = null,
    @SerialName("strMeasure14") val measure14: String? = null,
    @SerialName("strMeasure15") val measure15: String? = null,
    @SerialName("strMeasure16") val measure16: String? = null,
    @SerialName("strMeasure17") val measure17: String? = null,
    @SerialName("strMeasure18") val measure18: String? = null,
    @SerialName("strMeasure19") val measure19: String? = null,
    @SerialName("strMeasure20") val measure20: String? = null,
    @SerialName("strSource") val sourceUrl: String? = null,
    @SerialName("strImageSource") val imageSourceUrl: String? = null,
    @SerialName("strCreativeCommonsConfirmed") val creativeCommonsConfirmed: String? = null,
    @SerialName("dateModified") val dateModified: String? = null,
)

@Serializable
data class MealPreviewResponseDto(
    val meals: List<MealPreviewDto>? = null,
)

/** The compact meal shape returned by filter.php, not a complete recipe. */
@Serializable
data class MealPreviewDto(
    @SerialName("idMeal") val id: String,
    @SerialName("strMeal") val name: String,
    @SerialName("strMealThumb") val imageUrl: String? = null,
    @SerialName("strCategory") val category: String? = null,
    @SerialName("strArea") val cuisine: String? = null,
    @SerialName("strCountry") val country: String? = null,
)

@Serializable
data class CategoryResponseDto(
    val categories: List<CategoryDto>? = null,
)

@Serializable
data class CategoryDto(
    @SerialName("idCategory") val id: String,
    @SerialName("strCategory") val name: String,
    @SerialName("strCategoryThumb") val imageUrl: String? = null,
    @SerialName("strCategoryDescription") val description: String? = null,
)

@Serializable
data class CategoryListResponseDto(
    val meals: List<CategoryNameDto>? = null,
)

@Serializable
data class CategoryNameDto(
    @SerialName("strCategory") val name: String,
)

@Serializable
data class AreaListResponseDto(
    val meals: List<AreaDto>? = null,
)

@Serializable
data class AreaDto(
    @SerialName("strArea") val name: String,
)

@Serializable
data class IngredientListResponseDto(
    val meals: List<IngredientDto>? = null,
)

@Serializable
data class IngredientDto(
    @SerialName("idIngredient") val id: String,
    @SerialName("strIngredient") val name: String,
    @SerialName("strDescription") val description: String? = null,
    @SerialName("strThumb") val imageUrl: String? = null,
    @SerialName("strType") val type: String? = null,
)
