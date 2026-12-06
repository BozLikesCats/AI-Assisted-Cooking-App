package com.group26.aicooking.data.local

import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.domain.model.RecipeSupport
import com.group26.aicooking.domain.model.RecipeSourceMetadata
import com.group26.aicooking.domain.model.SavedRecipe
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object RecipeSnapshotCodec {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    fun encode(recipe: Recipe, source: RecipeSourceMetadata? = null): String =
        json.encodeToString(RecipeSnapshot.from(recipe).copy(source = source))

    fun decode(value: String): Recipe = json.decodeFromString<RecipeSnapshot>(value).toRecipe()

    fun decodeSaved(value: String, savedAtEpochMillis: Long): SavedRecipe =
        json.decodeFromString<RecipeSnapshot>(value).let { SavedRecipe(it.toRecipe(), savedAtEpochMillis, it.source) }
}

@Serializable
private data class RecipeSnapshot(
    val id: String,
    val title: String,
    val category: String = "",
    val cuisine: String = "",
    val minutes: Int? = null,
    val description: String = "",
    val ingredients: List<IngredientSnapshot> = emptyList(),
    val steps: List<StepSnapshot> = emptyList(),
    val alternateTitle: String? = null,
    val country: String? = null,
    val imageUrl: String? = null,
    val tags: List<String> = emptyList(),
    val rawInstructions: String? = null,
    val youtubeUrl: String? = null,
    val sourceUrl: String? = null,
    val imageSourceUrl: String? = null,
    val creativeCommonsConfirmed: String? = null,
    val dateModified: String? = null,
    val support: RecipeSupport = RecipeSupport(),
    val source: RecipeSourceMetadata? = null,
) {
    fun toRecipe() = Recipe(
        id = id,
        title = title,
        category = category,
        cuisine = cuisine,
        minutes = minutes,
        description = description,
        ingredients = ingredients.map(IngredientSnapshot::toIngredient),
        steps = steps.map(StepSnapshot::toStep),
        alternateTitle = alternateTitle,
        country = country,
        imageUrl = imageUrl,
        tags = tags,
        rawInstructions = rawInstructions,
        youtubeUrl = youtubeUrl,
        sourceUrl = sourceUrl,
        imageSourceUrl = imageSourceUrl,
        creativeCommonsConfirmed = creativeCommonsConfirmed,
        dateModified = dateModified,
        support = support,
    )

    companion object {
        fun from(recipe: Recipe) = RecipeSnapshot(
            id = recipe.id,
            title = recipe.title,
            category = recipe.category,
            cuisine = recipe.cuisine,
            minutes = recipe.minutes,
            description = recipe.description,
            ingredients = recipe.ingredients.map(IngredientSnapshot::from),
            steps = recipe.steps.map(StepSnapshot::from),
            alternateTitle = recipe.alternateTitle,
            country = recipe.country,
            imageUrl = recipe.imageUrl,
            tags = recipe.tags,
            rawInstructions = recipe.rawInstructions,
            youtubeUrl = recipe.youtubeUrl,
            sourceUrl = recipe.sourceUrl,
            imageSourceUrl = recipe.imageSourceUrl,
            creativeCommonsConfirmed = recipe.creativeCommonsConfirmed,
            dateModified = recipe.dateModified,
            support = recipe.support,
        )
    }
}

@Serializable
private data class IngredientSnapshot(
    val name: String,
    val amount: String = "",
    val id: String? = null,
    val imageUrl: String? = null,
    val description: String? = null,
    val type: String? = null,
) {
    fun toIngredient() = Ingredient(name, amount, id, imageUrl, description, type)

    companion object {
        fun from(ingredient: Ingredient) = IngredientSnapshot(ingredient.name, ingredient.amount,
            ingredient.id, ingredient.imageUrl, ingredient.description, ingredient.type)
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class StepSnapshot(
    val id: String,
    val instruction: String,
    val explanation: String = "",
    val timerSeconds: Int? = null,
    val startCondition: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val instructionZh: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val startConditionZh: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val heatSetting: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val completionCue: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val aiTip: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val aiTipZh: String? = null,
) {
    fun toStep() = Step(id, instruction, explanation, timerSeconds, startCondition, instructionZh, startConditionZh,
        heatSetting, completionCue, aiTip, aiTipZh)

    companion object {
        fun from(step: Step) = StepSnapshot(step.id, step.instruction, step.explanation,
            step.timerSeconds, step.startCondition, step.instructionZh, step.startConditionZh, step.heatSetting, step.completionCue,
            step.aiTip, step.aiTipZh)
    }
}
