package com.group26.aicooking.data.local

import com.group26.aicooking.domain.model.PersonalRecipe
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object PersonalRecipeCodec {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    @Serializable private data class Payload(val schemaVersion: Int = 1, val recipeSnapshotJson: String,
        val originalSnapshotJson: String, val contentVersion: String, val createdAt: Long, val updatedAt: Long)
    fun encode(value: PersonalRecipe): String {
        value.validate()
        return json.encodeToString(Payload(recipeSnapshotJson = RecipeSnapshotCodec.encode(value.recipe),
            originalSnapshotJson = RecipeSnapshotCodec.encode(value.original.recipe, value.original.source),
            contentVersion = value.contentVersion, createdAt = value.createdAt, updatedAt = value.updatedAt))
            .also { require(it.toByteArray().size <= 524288) { "RECIPE_TOO_LARGE" } }
    }
    fun decode(text: String): PersonalRecipe {
        val data = json.decodeFromString<Payload>(text)
        require(data.schemaVersion == 1)
        return PersonalRecipe(RecipeSnapshotCodec.decode(data.recipeSnapshotJson),
            RecipeSnapshotCodec.decodeSaved(data.originalSnapshotJson, 0), data.contentVersion, data.createdAt, data.updatedAt)
            .also { it.validate() }
    }
}

