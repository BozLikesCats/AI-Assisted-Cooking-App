package com.group26.aicooking.ui.components

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.group26.aicooking.domain.model.*
import java.util.Locale

@Composable
fun DataCoverage(coverage: RecipeDataCoverage, checked: Int) {
    Text(stringResource(R.string.ui_data_in_checked_recipes_time_nutrition_flavor, checked, coverage.time, coverage.nutrition, coverage.flavor),
        Modifier.testTag("data-coverage"), style = MaterialTheme.typography.bodySmall)
}

@Composable
fun RecipeFacts(recipe: Recipe, selectedFlavors: Set<String> = emptySet()) {
    val support = recipe.support
    val nutrition = support.nutrition.takeUnless { support.stale }
    val values = buildList {
        if (nutrition?.issueFor("Low calorie") == null && nutrition != null)
            add("${amount(nutrition.kcalPerServing!!)} kcal")
        if (nutrition?.issueFor("High protein") == null && nutrition != null)
            add("${amount(nutrition.proteinGramsPerServing!!)}g protein")
    }
    val matched = support.matchedFlavors(selectedFlavors)
    Column {
        Text(if (values.isEmpty()) stringResource(R.string.browse_nutrition_unavailable) else stringResource(R.string.browse_nutrition_per_serving, values.joinToString(" · ")),
            Modifier.testTag("nutrition-${recipe.id}"), style = MaterialTheme.typography.bodySmall)
        if (values.isNotEmpty()) Text(stringResource(R.string.browse_portion, nutrition!!.portionDescription, amount(nutrition.servings!!)),
            style = MaterialTheme.typography.bodySmall)
        if (support.dietaryTags.isNotEmpty()) Text(stringResource(R.string.browse_dietary_matches, support.dietaryTags.sorted().map { appLabel(it) }.joinToString()),
            style = MaterialTheme.typography.bodySmall)
        val estimatedFlavors = support.flavors.filterValues { it.estimated && it.usable }.keys
        if (!support.stale && estimatedFlavors.isNotEmpty()) Text(stringResource(R.string.browse_recipe_flavors, estimatedFlavors.sorted().map { appLabel(it) }.joinToString()),
            Modifier.testTag("estimated-flavors-${recipe.id}"), style = MaterialTheme.typography.bodySmall)
        if (selectedFlavors.isNotEmpty()) Text(if (matched.isEmpty()) stringResource(R.string.browse_no_matching_flavor)
            else stringResource(R.string.browse_flavor_match, matched.sorted().map { appLabel(it) }.joinToString()), Modifier.testTag("flavor-${recipe.id}"), style = MaterialTheme.typography.bodySmall)
        if (support.stale) Text(stringResource(R.string.browse_supplement_stale), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun RecipeInformationCard(recipe: Recipe, selectedFlavors: Set<String> = emptySet(), showOverview: Boolean = true,
    embedded: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val support = recipe.support
    val time = localRecipeTimeValue(recipe)
    val flavors = support.flavors.filterValues { it.usable && !support.stale }.toSortedMap()
    val matched = support.matchedFlavors(selectedFlavors)
    val mainIngredients = recipe.ingredients.map { it.name.trim() }.filter(String::isNotEmpty)
        .distinctBy { it.lowercase(Locale.ROOT) }.take(5)
    Surface(Modifier.fillMaxWidth().testTag("recipe-information"), shape = RoundedCornerShape(if (embedded) 0.dp else 24.dp),
        color = if (embedded) Color.Transparent else colors.surface,
        border = if (embedded) null else BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(if (embedded) 0.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (showOverview) Text(stringResource(R.string.detail_recipe_information), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge)
            BoxWithConstraints {
                val columns = if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f) 1 else 2
                FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = columns,
                    horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (showOverview) {
                        InformationValue(stringResource(R.string.detail_cooking_time), time, "detail-time", Modifier.weight(1f))
                        InformationValue(stringResource(R.string.detail_cuisine), catalogLabel(recipe.cuisine).takeIf { it.isNotBlank() }, "detail-cuisine", Modifier.weight(1f))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.detail_flavor),
                            style = when { embedded -> MaterialTheme.typography.labelMedium; showOverview -> MaterialTheme.typography.bodyMedium; else -> MaterialTheme.typography.titleMedium },
                            color = if (showOverview || embedded) colors.onSurfaceVariant else colors.onSurface)
                        if (flavors.isEmpty()) Text(stringResource(R.string.detail_not_available), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            flavors.keys.forEach { flavor ->
                                Surface(shape = RoundedCornerShape(12.dp), color = colors.primaryContainer) {
                                    Text(appLabel(flavor), Modifier.padding(horizontal = 10.dp, vertical = 8.dp).testTag("detail-flavor-$flavor"),
                                        style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer)
                                }
                            }
                        }
                        if (selectedFlavors.isNotEmpty()) Text(if (matched.isEmpty()) stringResource(R.string.browse_no_matching_flavor)
                            else if (chineseUi()) stringResource(R.string.browse_flavor_match, matched.sorted().map { appLabel(it) }.joinToString()) else "Matches: ${matched.sorted().joinToString()}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    if (showOverview) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.detail_difficulty), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        DifficultyBadge(recipe.difficulty())
                    }
                    if (embedded) RecipeNutritionInformation(recipe, showOverview, compact = true, modifier = Modifier.weight(1f))
                }
            }
            if (showOverview) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.detail_main_ingredients), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Text(mainIngredients.map { catalogLabel(it) }.takeIf { it.isNotEmpty() }?.joinToString(" · ") ?: stringResource(R.string.detail_not_available),
                    Modifier.testTag("detail-main-ingredients"), style = MaterialTheme.typography.bodyLarge)
            }
            if (!embedded) {
                HorizontalDivider(color = colors.outlineVariant)
                RecipeNutritionInformation(recipe, showOverview)
            }
            if (!support.stale && support.dietaryTags.isNotEmpty()) {
                HorizontalDivider(color = colors.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.detail_dietary_matches), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    Text(support.dietaryTags.sorted().joinToString(" · "), style = MaterialTheme.typography.bodyLarge, color = colors.primary)
                }
            }
            if (support.stale) Text(stringResource(R.string.browse_supplement_stale),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun RecipeNutritionInformation(recipe: Recipe, showOverview: Boolean, compact: Boolean = false,
    modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val nutrition = recipe.support.nutrition.takeUnless { recipe.support.stale }
    val calories = nutrition?.takeIf { it.issueFor("Low calorie") == null }?.kcalPerServing
    val protein = nutrition?.takeIf { it.issueFor("High protein") == null }?.proteinGramsPerServing
    Column(modifier.testTag("nutrition-${recipe.id}"), verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)) {
        Text(stringResource(R.string.detail_nutrition_per_serving),
            style = when { compact -> MaterialTheme.typography.labelMedium; showOverview -> MaterialTheme.typography.bodyLarge; else -> MaterialTheme.typography.titleMedium },
            fontWeight = if (compact) FontWeight.Medium else FontWeight.SemiBold,
            color = if (compact) colors.onSurfaceVariant else colors.onSurface)
        if (calories == null && protein == null) Text(stringResource(R.string.detail_not_available), Modifier.testTag("detail-nutrition-unavailable"),
            style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
        else {
            FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
                horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp)) {
                InformationValue(stringResource(R.string.detail_calories), calories?.let { "${amount(it)} kcal" }, "detail-calories", Modifier.weight(1f), compact)
                InformationValue(stringResource(R.string.detail_protein), protein?.let { "${amount(it)} g" }, "detail-protein", Modifier.weight(1f), compact)
            }
            Text(stringResource(R.string.detail_servings_per_recipe, nutrition!!.portionDescription, amount(nutrition.servings!!)),
                style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
fun DifficultyBadge(difficulty: RecipeDifficulty, compact: Boolean = false) {
    val (background, foreground) = when (difficulty) {
        RecipeDifficulty.BEGINNER -> Color(0xFFE2F3D5) to Color(0xFF295521)
        RecipeDifficulty.EASY -> Color(0xFF2E7D32) to Color.White
        RecipeDifficulty.MEDIUM -> Color(0xFFFFE082) to Color(0xFF5D4200)
        RecipeDifficulty.HARD -> Color(0xFFC62828) to Color.White
    }
    Surface(shape = RoundedCornerShape(12.dp), color = background, contentColor = foreground) {
        Text(if (compact) stringResource(R.string.recipe_card_difficulty, appLabel(difficulty.label)) else appLabel(difficulty.label),
            Modifier.padding(horizontal = 10.dp, vertical = if (compact) 5.dp else 8.dp)
                .testTag(if (compact) "recipe-card-difficulty" else "detail-difficulty"),
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun InformationValue(label: String, value: String?, tag: String, modifier: Modifier = Modifier, compact: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: stringResource(R.string.detail_not_available), Modifier.testTag(tag),
            style = if (compact) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
            color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun RecipeDataSources(recipe: Recipe, includeOriginal: Boolean = false, embedded: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val support = recipe.support
    val factSources = buildList {
        support.timeSource?.let { add(it) }
        support.nutrition?.source?.let { add(it) }
        addAll(support.flavors.toSortedMap().values)
    }.filter { !support.stale && it.usable }.map { it.url }.distinct()
    val sources = (factSources + listOfNotNull(recipe.sourceUrl?.takeIf { includeOriginal && it.startsWith("https://") })).distinct()
    if (sources.isEmpty()) return
    Surface(Modifier.fillMaxWidth().testTag("detail-data-sources"), shape = RoundedCornerShape(if (embedded) 0.dp else 20.dp),
        color = if (embedded) Color.Transparent else colors.surface,
        border = if (embedded) null else BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(if (embedded) 0.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(if (embedded) 8.dp else 12.dp)) {
            if (embedded) HorizontalDivider(color = colors.outlineVariant.copy(alpha = .65f))
            Text(stringResource(R.string.detail_recipe_source), Modifier.semantics { heading() },
                style = if (embedded) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium,
                color = if (embedded) colors.onSurfaceVariant else colors.onSurface)
            sources.forEach { url ->
                BoxWithConstraints {
                    val columns = if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f) 1 else 2
                    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = columns,
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f).align(Alignment.CenterVertically), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(url.toUri().host?.removePrefix("www.") ?: url,
                                style = if (embedded) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
                        }
                        TextButton({ uriHandler.openUri(url) }, Modifier.align(Alignment.CenterVertically)
                            .testTag("detail-data-source-link")) { Text(stringResource(R.string.personal_original)) }
                    }
                }
            }
        }
    }
}

private fun amount(value: Double): String = String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
