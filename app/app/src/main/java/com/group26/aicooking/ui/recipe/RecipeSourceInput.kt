package com.group26.aicooking.ui.recipe

import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.data.remote.themealdb.MealDetailDto
import com.group26.aicooking.data.remote.themealdb.toIngredients
import com.group26.aicooking.ui.prototype.PrototypeRecipe
import com.group26.aicooking.ui.prototype.OriginalStep
import com.group26.aicooking.ai.referenceText
import java.util.UUID

/** W6 handoff input, not a production repository or persisted PreparedRecipe. */
@kotlinx.serialization.Serializable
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
    val key: String get() = UUID.nameUUIDFromBytes("$kind|${recipe.id}|$version".toByteArray(Charsets.UTF_8)).toString()
    val referenceText get() = referenceText(rawText)
    val label get() = if (sample != null) "Local recipe sample" else "Fetched recipe snapshot · $kind"
    fun reviewSource(): PrototypeRecipe {
        sample?.let { return it.copy(sourceKey = key) }
        val paragraphs = recipeInstructionParagraphs(rawText)
        return PrototypeRecipe(recipe, version, "$label\n${sourceUrl.orEmpty()}", rawText,
            recipe.steps.mapIndexed { index, step ->
                val paragraph = paragraphs.getOrNull(index)?.takeIf { it.text == step.instruction }
                step.id to OriginalStep(step, sourceLocation = paragraph?.let {
                    val firstLine = it.id.removePrefix("p").toInt()
                    val lastLine = firstLine + it.text.count { char -> char == '\n' }
                    if (firstLine == lastLine) "Source line $firstLine · ${it.id}"
                    else "Source lines $firstLine–$lastLine · ${it.id}"
                } ?: "Source step ${index + 1}", originalQuote = step.instruction)
            }.toMap(), sourceKey = key, preparationLabel = "Original recipe text")
    }

    companion object {
        fun fromRecipe(recipe: Recipe): RecipeSourceInput {
            val rawText = requireNotNull(recipe.rawInstructions).also { require(it.isNotBlank()) }
            val version = UUID.nameUUIDFromBytes(recipe.toString().toByteArray(Charsets.UTF_8)).toString()
            // Remove formatting-only numbering; retain source wording without inferring timers or advice.
            val steps = recipeInstructionParagraphs(rawText).mapIndexed { index, paragraph ->
                Step("${recipe.id}-paragraph-${index + 1}", paragraph.text)
            }
            return RecipeSourceInput(recipe.copy(steps = steps), "TheMealDB", version,
                "https://www.themealdb.com/api/json/v1/1/lookup.php?i=${recipe.id.removePrefix("themealdb-")}",
                recipe.sourceUrl, rawText, rawTags = recipe.tags.joinToString(","))
        }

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
