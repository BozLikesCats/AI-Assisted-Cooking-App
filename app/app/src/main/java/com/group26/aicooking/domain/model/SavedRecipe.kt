package com.group26.aicooking.domain.model

data class SavedRecipe(
    val recipe: Recipe,
    val savedAtEpochMillis: Long,
    val source: RecipeSourceMetadata? = null,
)

/** The original source identity, independent of editable steps or a cooking session. */
@kotlinx.serialization.Serializable
data class RecipeSourceMetadata(
    val kind: String,
    val version: String,
    val sourceUrl: String?,
    val publicationUrl: String?,
    val rawText: String,
    val rawTags: String? = null,
)
