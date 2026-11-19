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
import com.group26.aicooking.domain.model.timeLabel

@Composable
internal fun chineseUi(): Boolean = LocalConfiguration.current.locales[0]?.language == "zh"

@Composable
internal fun catalogLabel(value: String): String =
    if (chineseUi() && value.isNotBlank()) CatalogTranslations.label(value) else value

@Composable
internal fun recipeTitle(recipe: Recipe): String =
    if (recipe.id.startsWith("themealdb-")) catalogLabel(recipe.title) else recipe.title

@Composable
internal fun localRecipeTime(recipe: Recipe): String = when {
    !chineseUi() -> recipe.timeLabel()
    !recipe.support.stale && recipe.minutes != null && recipe.minutes > 0 -> stringResource(R.string.browse_minutes, recipe.minutes)
    !recipe.support.stale && recipe.support.estimatedTime in PreferenceOptions.times.drop(1) ->
        stringResource(R.string.browse_estimated_time, appLabel(recipe.support.estimatedTime.orEmpty()))
    else -> stringResource(R.string.browse_time_unknown)
}

@Composable
internal fun stepInstruction(step: Step, recipeId: String): String =
    if (chineseUi()) step.instructionZh ?: CatalogTranslations.instruction(recipeId, step.instruction) else step.instruction

@Composable
internal fun stepCondition(step: Step): String? =
    if (chineseUi()) step.startConditionZh ?: step.startCondition else step.startCondition

@Composable
internal fun shoppingEntryName(entry: ShoppingEntry): String =
    if (entry.recipeId?.startsWith("themealdb-") == true && entry.name == entry.originalName) catalogLabel(entry.name) else entry.name

@Composable
internal fun shoppingEntryAmount(entry: ShoppingEntry): String =
    if (entry.recipeId?.startsWith("themealdb-") == true && entry.amount == entry.originalAmount) catalogLabel(entry.amount) else entry.amount
