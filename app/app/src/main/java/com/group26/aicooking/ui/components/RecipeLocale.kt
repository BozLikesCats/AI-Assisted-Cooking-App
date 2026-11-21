package com.group26.aicooking.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import com.group26.aicooking.data.remote.themealdb.CatalogTranslations
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.ShoppingEntry
import com.group26.aicooking.domain.model.Step
import com.group26.aicooking.domain.model.PreferenceOptions

@Composable
internal fun chineseUi(): Boolean = LocalConfiguration.current.locales[0]?.language == "zh"

@Composable
internal fun catalogLabel(value: String): String =
    if (chineseUi() && value.isNotBlank()) CatalogTranslations.label(value) else value

@Composable
internal fun recipeTitle(recipe: Recipe): String =
    if (recipe.id.startsWith("themealdb-")) catalogLabel(recipe.title) else recipe.title

private val sourceLinesLabel = Regex("""Source lines? (\d+)(?:–(\d+))? · (p\d+)""")
private val sourceStepLabel = Regex("""(Source step|Sample paragraph) (\d+)""")

@Composable
internal fun localSourceLocation(location: String): String {
    if (!chineseUi()) return location
    sourceLinesLabel.matchEntire(location)?.destructured?.let { (first, last, paragraphId) ->
        return if (last.isEmpty()) stringResource(R.string.detail_source_line, first.toInt(), paragraphId)
        else stringResource(R.string.detail_source_lines, first.toInt(), last.toInt(), paragraphId)
    }
    sourceStepLabel.matchEntire(location)?.destructured?.let { (label, number) ->
        val resId = if (label == "Source step") R.string.detail_source_step else R.string.detail_sample_paragraph
        return stringResource(resId, number.toInt())
    }
    return location
}

@Composable
internal fun localRecipeTimeValue(recipe: Recipe): String? = when {
    recipe.support.stale -> null
    recipe.minutes != null && recipe.minutes > 0 -> stringResource(R.string.browse_minutes, recipe.minutes)
    recipe.support.estimatedTime in PreferenceOptions.times.drop(1) -> appLabel(recipe.support.estimatedTime.orEmpty())
    else -> null
}

@Composable
internal fun localRecipeTime(recipe: Recipe): String =
    localRecipeTimeValue(recipe)?.let { stringResource(R.string.recipe_time_label, it) }
        ?: stringResource(R.string.browse_time_unknown)

@Composable
internal fun stepInstruction(step: Step, recipeId: String): String =
    if (chineseUi()) CatalogTranslations.instruction(recipeId, step) else step.instruction

@Composable
internal fun stepCondition(step: Step): String? =
    if (chineseUi()) step.startConditionZh ?: step.startCondition else step.startCondition

@Composable
internal fun shoppingEntryName(entry: ShoppingEntry): String =
    if (entry.recipeId?.startsWith("themealdb-") == true && entry.name == entry.originalName) catalogLabel(entry.name) else entry.name

@Composable
internal fun shoppingEntryAmount(entry: ShoppingEntry): String =
    if (entry.recipeId?.startsWith("themealdb-") == true && entry.amount == entry.originalAmount) catalogLabel(entry.amount) else entry.amount
