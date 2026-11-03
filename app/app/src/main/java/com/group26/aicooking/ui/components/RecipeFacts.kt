package com.group26.aicooking.ui.components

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

const val NUTRITION_RULES = "App rules per serving: High protein ≥20g; Low calorie ≤400 kcal. These are app filters, not dietary certification."

@Composable
fun DataCoverage(coverage: RecipeDataCoverage, checked: Int) {
    Text("Data in $checked checked recipes · Time ${coverage.time} · Nutrition ${coverage.nutrition} · Flavor ${coverage.flavor}",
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
        Text(if (values.isEmpty()) "Per-serving nutrition unavailable" else "Per serving: ${values.joinToString(" · ")}",
            Modifier.testTag("nutrition-${recipe.id}"), style = MaterialTheme.typography.bodySmall)
        if (values.isNotEmpty()) Text("Portion: ${nutrition!!.portionDescription} (${amount(nutrition.servings!!)} servings per recipe)",
            style = MaterialTheme.typography.bodySmall)
        if (support.dietaryTags.isNotEmpty()) Text("Dietary matches: ${support.dietaryTags.sorted().joinToString()}",
            style = MaterialTheme.typography.bodySmall)
        val estimatedFlavors = support.flavors.filterValues { it.estimated && it.usable }.keys
        if (!support.stale && estimatedFlavors.isNotEmpty()) Text("Estimated flavors: ${estimatedFlavors.sorted().joinToString()}",
            Modifier.testTag("estimated-flavors-${recipe.id}"), style = MaterialTheme.typography.bodySmall)
        if (selectedFlavors.isNotEmpty()) Text(if (matched.isEmpty()) "No matching flavor information."
            else "Flavor match: ${matched.sorted().joinToString()}", Modifier.testTag("flavor-${recipe.id}"), style = MaterialTheme.typography.bodySmall)
        if (support.stale) Text("Supplementary facts no longer match this recipe version.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun RecipeInformationCard(recipe: Recipe, selectedFlavors: Set<String> = emptySet()) {
    val colors = MaterialTheme.colorScheme
    val support = recipe.support
    val nutrition = support.nutrition.takeUnless { support.stale }
    val calories = nutrition?.takeIf { it.issueFor("Low calorie") == null }?.kcalPerServing
    val protein = nutrition?.takeIf { it.issueFor("High protein") == null }?.proteinGramsPerServing
    val time = recipe.timeLabel().takeUnless { it == "Total time unknown" }
    val flavors = support.flavors.filterValues { it.usable && !support.stale }.toSortedMap()
    val matched = support.matchedFlavors(selectedFlavors)
    val mainIngredients = recipe.ingredients.map { it.name.trim() }.filter(String::isNotEmpty)
        .distinctBy { it.lowercase(Locale.ROOT) }.take(5)
    Surface(Modifier.fillMaxWidth().testTag("recipe-information"), shape = RoundedCornerShape(24.dp),
        color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("Recipe information", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            BoxWithConstraints {
                val columns = if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f) 1 else 2
                FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = columns,
                    horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    InformationValue("Cooking time", time?.removePrefix("Estimated: "), "detail-time", Modifier.weight(1f))
                    InformationValue("Cuisine", recipe.cuisine.takeIf { it.isNotBlank() }, "detail-cuisine", Modifier.weight(1f))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Flavor", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        if (flavors.isEmpty()) Text("Not available", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            flavors.keys.forEach { flavor ->
                                Surface(shape = RoundedCornerShape(12.dp), color = colors.primaryContainer) {
                                    Text(flavor, Modifier.padding(horizontal = 10.dp, vertical = 8.dp).testTag("detail-flavor-$flavor"),
                                        style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer)
                                }
                            }
                        }
                        if (selectedFlavors.isNotEmpty()) Text(if (matched.isEmpty()) "No matching flavor information."
                            else "Matches: ${matched.sorted().joinToString()}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Difficulty (estimated)", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        DifficultyBadge(recipe.difficulty())
                    }
                }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Main ingredients", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Text(mainIngredients.takeIf { it.isNotEmpty() }?.joinToString(" · ") ?: "Not available",
                    Modifier.testTag("detail-main-ingredients"), style = MaterialTheme.typography.bodyLarge)
            }
            HorizontalDivider(color = colors.outlineVariant)
            Column(Modifier.testTag("nutrition-${recipe.id}"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Nutrition per serving", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                if (calories == null && protein == null) Text("Not available", Modifier.testTag("detail-nutrition-unavailable"),
                    style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                else {
                    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
                        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        InformationValue("Calories", calories?.let { "${amount(it)} kcal" }, "detail-calories", Modifier.weight(1f))
                        InformationValue("Protein", protein?.let { "${amount(it)} g" }, "detail-protein", Modifier.weight(1f))
                    }
                    Text("${nutrition!!.portionDescription} · ${amount(nutrition.servings!!)} servings per recipe",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            if (!support.stale && support.dietaryTags.isNotEmpty()) {
                HorizontalDivider(color = colors.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Dietary matches", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    Text(support.dietaryTags.sorted().joinToString(" · "), style = MaterialTheme.typography.bodyLarge, color = colors.primary)
                }
            }
            if (support.stale) Text("Supplementary facts no longer match this recipe version.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun DifficultyBadge(difficulty: RecipeDifficulty) {
    val (background, foreground) = when (difficulty) {
        RecipeDifficulty.BEGINNER -> Color(0xFFE2F3D5) to Color(0xFF295521)
        RecipeDifficulty.EASY -> Color(0xFF2E7D32) to Color.White
        RecipeDifficulty.MEDIUM -> Color(0xFFFFE082) to Color(0xFF5D4200)
        RecipeDifficulty.HARD -> Color(0xFFC62828) to Color.White
    }
    Surface(shape = RoundedCornerShape(12.dp), color = background, contentColor = foreground) {
        Text(difficulty.label, Modifier.padding(horizontal = 10.dp, vertical = 8.dp).testTag("detail-difficulty"),
            style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun InformationValue(label: String, value: String?, tag: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: "Not available", Modifier.testTag(tag), style = MaterialTheme.typography.titleMedium,
            color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun RecipeDataSources(recipe: Recipe) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val support = recipe.support
    val sources = buildList {
        support.timeSource?.let { add(it) }
        support.nutrition?.source?.let { add(it) }
        addAll(support.flavors.toSortedMap().values)
    }.filter { !support.stale && it.usable }.map { it.url }.distinct()
    if (sources.isEmpty()) return
    Surface(Modifier.fillMaxWidth().testTag("detail-data-sources"), shape = RoundedCornerShape(20.dp),
        color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            sources.forEach { url ->
                BoxWithConstraints {
                    val columns = if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.3f) 1 else 2
                    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = columns,
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f).align(Alignment.CenterVertically), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Recipe source", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(url.toUri().host?.removePrefix("www.") ?: url,
                                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        TextButton({ uriHandler.openUri(url) }, Modifier.align(Alignment.CenterVertically)
                            .testTag("detail-data-source-link")) { Text("View original recipe") }
                    }
                }
            }
        }
    }
}

private fun amount(value: Double): String = String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
