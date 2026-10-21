package com.group26.aicooking.data.remote.themealdb

import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface TheMealDbApi {
    @GET("search.php")
    suspend fun searchMealsByName(@Query("s") name: String): MealDetailResponseDto

    @GET("search.php")
    suspend fun listMealsByFirstLetter(@Query("f") firstLetter: String): MealDetailResponseDto

    @GET("lookup.php")
    suspend fun getMealDetails(@Query("i") mealId: String): MealDetailResponseDto

    @GET("random.php")
    suspend fun getRandomMeal(): MealDetailResponseDto

    @GET("categories.php")
    suspend fun getCategories(): CategoryResponseDto

    @GET("list.php?c=list")
    suspend fun listCategoryNames(): CategoryListResponseDto

    @GET("list.php?a=list")
    suspend fun listAreas(): AreaListResponseDto

    @GET("list.php?i=list")
    suspend fun listIngredients(): IngredientListResponseDto

    @GET("filter.php")
    suspend fun filterByMainIngredient(@Query("i") ingredient: String): MealPreviewResponseDto

    @GET("filter.php")
    suspend fun filterByCategory(@Query("c") category: String): MealPreviewResponseDto

    @GET("filter.php")
    suspend fun filterByArea(@Query("a") area: String): MealPreviewResponseDto
}

object TheMealDbServiceFactory {
    const val BASE_URL = "https://www.themealdb.com/api/json/v1/1/"

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun create(
        baseUrl: String = BASE_URL,
        client: OkHttpClient = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build(),
    ): TheMealDbApi = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(TheMealDbApi::class.java)
}
