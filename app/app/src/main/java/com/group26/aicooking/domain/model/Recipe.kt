package com.group26.aicooking.domain.model

data class Recipe(
    val id: String,
    val title: String,
    val category: String? = null,
    val cuisine: String? = null,
    val minutes: Int? = null,
    val description: String = "",
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<Step> = emptyList(),
    val alternateTitle: String? = null,
    val country: String? = null,
    val imageUrl: String? = null,
    val tags: List<String> = emptyList(),
    val rawInstructions: String? = null,
    val youtubeUrl: String? = null,
    val sourceUrl: String? = null,
    val imageSourceUrl: String? = null,
    // 保留服务返回的文本，不将其自动解释为已获得图片使用许可。
    val creativeCommonsConfirmed: String? = null,
    // 来源没有提供时区，暂时保留原始日期文本。
    val dateModified: String? = null,
)
