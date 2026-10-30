package com.group26.aicooking.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import com.group26.aicooking.domain.model.*
import java.util.Locale

const val NUTRITION_RULES = "App rules per serving: High protein ≥20g; Low calorie ≤400 kcal. These are app filters, not dietary certification."

@Composable
fun DataCoverage(coverage: RecipeDataCoverage, checked: Int) {
    Text("Data in $checked checked recipes · Time ${coverage.time} · Nutrition ${coverage.nutrition} · Flavor ${coverage.flavor}",
        Modifier.testTag("data-coverage"), style = MaterialTheme.typography.bodySmall)
}

@Composable
fun RecipeFacts(recipe: Recipe, selectedFlavors: Set<String> = emptySet(), showSources: Boolean = false) {
    val support = recipe.support
    val nutrition = support.nutrition.takeUnless { support.stale }
    val values = buildList {
        if (nutrition?.issueFor("Low calorie") == null && nutrition != null)
            add("${amount(nutrition.kcalPerServing!!)} kcal")
        if (nutrition?.issueFor("High protein") == null && nutrition != null)
            add("${amount(nutrition.proteinGramsPerServing!!)}g protein")
    }
    val matched = support.matchedFlavors(selectedFlavors)
    val uriHandler = LocalUriHandler.current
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
        if (showSources) {
            Text(NUTRITION_RULES, style = MaterialTheme.typography.bodySmall)
            if (!support.stale) {
                val sources = (listOfNotNull(support.timeSource, nutrition?.source) + support.flavors.values).filter { it.usable }.distinct()
                for (source in sources) {
                    Text("${if (source.estimated) "Estimated" else "Checked"} ${source.checkedOn}. ${source.note}", style = MaterialTheme.typography.bodySmall)
                    TextButton({ uriHandler.openUri(source.url) }) { Text("Data source: ${source.url}") }
                }
            }
        }
    }
}

private fun amount(value: Double): String = String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
