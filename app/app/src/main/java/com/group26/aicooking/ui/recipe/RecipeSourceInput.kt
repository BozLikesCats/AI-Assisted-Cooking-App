package com.group26.aicooking.ui.recipe

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.data.remote.themealdb.MealDetailDto
import com.group26.aicooking.data.remote.themealdb.toIngredients
import com.group26.aicooking.ui.prototype.PrototypeRecipe
import com.group26.aicooking.ai.referenceText
import java.util.UUID

/** W6 handoff input, not a production repository or persisted PreparedRecipe. */
data class RecipeSourceInput(
    val recipe: Recipe,
    val kind: String,
    val version: String,
    val sourceUrl: String?,
    val publicationUrl: String?,
    val rawText: String,
    val sample: PrototypeRecipe? = null,
    val rawTags: String? = null,
) {
    val key: String = UUID.nameUUIDFromBytes("$kind|${recipe.id}|$version".toByteArray(Charsets.UTF_8)).toString()
    val referenceText get() = referenceText(rawText)
    val label get() = if (sample != null) "Local recipe sample" else "Fetched recipe snapshot · $kind"
    fun reviewSource(): PrototypeRecipe = sample?.copy(sourceKey = key) ?: PrototypeRecipe(recipe, version,
        "$label\n${sourceUrl.orEmpty()}", rawText, emptyMap(), sourceKey = key)

    companion object {
        fun sample(source: PrototypeRecipe) = RecipeSourceInput(source.recipe, "sample", source.version,
            null, null, source.rawText, source)
        fun fromMeal(dto: MealDetailDto, sourceVersion: String, sourceUrl: String): RecipeSourceInput {
            require(dto.id.isNotBlank() && !dto.instructions.isNullOrBlank() && sourceVersion.isNotBlank())
            return RecipeSourceInput(Recipe("themealdb-${dto.id}", dto.name, dto.category.orEmpty(),
                dto.cuisine.orEmpty(), null, "Fetched detail snapshot; total cooking time is unknown.", dto.toIngredients(), emptyList()),
                "TheMealDB", sourceVersion, sourceUrl, dto.sourceUrl, dto.instructions!!, rawTags = dto.tags)
        }
    }
}
