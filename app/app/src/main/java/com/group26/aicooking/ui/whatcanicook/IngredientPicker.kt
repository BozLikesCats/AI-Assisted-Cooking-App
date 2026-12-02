package com.group26.aicooking.ui.whatcanicook

import com.group26.aicooking.ui.components.catalogLabel
import com.group26.aicooking.ui.components.appLabel
import com.group26.aicooking.ui.components.primaryActionColors
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.ui.components.chineseUi

internal val ingredientChoices = linkedMapOf(
    "Vegetables" to listOf("tomato", "garlic", "onion", "carrot", "potato", "mushroom", "broccoli", "spinach",
        "cabbage", "green pepper", "cucumber", "zucchini", "eggplant", "celery", "leek", "sweet potato"),
    "Meat & seafood" to listOf("chicken", "beef", "pork", "lamb", "turkey", "bacon", "salmon", "tuna", "prawn", "cod"),
    "Eggs & dairy" to listOf("egg", "milk", "butter", "cream", "cheese", "yogurt", "parmesan", "mozzarella"),
    "Grains & beans" to listOf("rice", "pasta", "noodle", "bread", "flour", "oat", "quinoa", "lentil", "chickpea",
        "kidney bean", "black bean", "tofu"),
    "Fruit & nuts" to listOf("lemon", "lime", "apple", "banana", "orange", "avocado", "coconut", "almond", "walnut", "peanut"),
    "Herbs & seasonings" to listOf("salt", "black pepper", "olive oil", "vegetable oil", "soy sauce", "vinegar",
        "sugar", "honey", "ginger", "basil", "parsley", "coriander", "cumin", "paprika"),
)

internal val selectableIngredients = ingredientChoices.values.flatten()

@Composable
internal fun PantrySearchFields(
    selected: List<String>,
    preferences: UserPreferences,
    filters: PantryFilters,
    canFind: Boolean,
    onFind: () -> Unit,
    onFilters: (PantryFilters) -> Unit,
    onToggle: (String) -> Unit,
) {
    var openField by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val separator = if (chineseUi()) "、" else ", "
    fun open(field: String) {
        focus.clearFocus()
        openField = field
    }
    Column(Modifier.fillMaxWidth().testTag("pantry-search-fields"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PantryFieldRow(
            title = stringResource(R.string.ingredients_select),
            summary = selected.map { catalogLabel(it).replaceFirstChar { char -> char.uppercase() } }.joinToString(separator),
            modifier = Modifier.testTag("ingredient-picker-button"),
            onClick = { open("ingredients") },
            icon = { Icon(Icons.Default.Add, null, Modifier.size(20.dp)) },
        )
        PantryFilterGroup.entries.forEach { group ->
            val labels = group.selectedValues(preferences).sorted().map { pantryOptionLabel(group, it) }
            PantryFieldRow(stringResource(group.title), labels.joinToString(separator),
                Modifier.testTag("pantry-filter-group-${group.name}"), { open(group.name) },
                icon = { PantryFilterIcon(group) })
        }
        AnimatedVisibility(filters != PantryFilters()) {
            TextButton({ onFilters(PantryFilters()) }, Modifier.testTag("pantry-filter-restore")) {
                Text(stringResource(R.string.pantry_use_saved_preferences))
            }
        }
    }
    val field = openField
    if (field != null) key(field) {
        val group = PantryFilterGroup.entries.firstOrNull { it.name == field }
        val canFindHere = group != null && canFind
        val dialogTag = if (group == null) "ingredient-picker-dialog" else "pantry-filter-dialog"
        AlertDialog(
            onDismissRequest = { openField = null }, modifier = Modifier.testTag(dialogTag),
            shape = RoundedCornerShape(24.dp), containerColor = MaterialTheme.colorScheme.background,
            title = {
                Text(stringResource(group?.title ?: R.string.ingredients_select), style = MaterialTheme.typography.headlineMedium)
            },
            text = {
                if (group == null) IngredientChoices(selected, onToggle)
                else PantryFilterOptions(group, group.selectedValues(preferences)) { values ->
                    onFilters(group.withSelection(filters, values))
                }
            },
            confirmButton = {
                if (canFindHere) Button({ openField = null; onFind() },
                    Modifier.testTag("pantry-find-recipes"), colors = primaryActionColors()) {
                    Text(stringResource(R.string.ingredients_find_recipes))
                } else Button({ openField = null }, Modifier.testTag("ingredient-picker-done"),
                    colors = primaryActionColors()) { Text(stringResource(R.string.action_done)) }
            },
            dismissButton = if (canFindHere) { {
                TextButton({ openField = null }, Modifier.testTag("ingredient-picker-done")) {
                    Text(stringResource(R.string.action_done))
                }
            } } else null,
        )
    }
}

@Composable
private fun IngredientChoices(selected: List<String>, onToggle: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme
    val term = query.trim()
    val groups = ingredientChoices.mapValues { (_, names) ->
        names.filter { it.contains(term, ignoreCase = true) ||
            com.group26.aicooking.data.remote.themealdb.CatalogTranslations.label(it).contains(term) }
    }.filterValues { it.isNotEmpty() }
    val columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
    Column(Modifier.fillMaxWidth().heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("ingredient-picker-search"),
            label = { Text(stringResource(R.string.ingredients_search)) }, singleLine = true, shape = RoundedCornerShape(14.dp),
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = if (query.isNotEmpty()) { {
                IconButton({ query = "" }) { Icon(Icons.Default.Close, stringResource(R.string.ingredients_clear_search)) }
            } } else null)
        Text(stringResource(R.string.ui_selected, selected.size, MAX_INGREDIENTS), Modifier.testTag("ingredient-picker-count"),
            style = MaterialTheme.typography.bodyMedium, color = colors.primary)
        if (groups.isEmpty()) Text(stringResource(R.string.ingredients_no_picker_match),
            Modifier.testTag("ingredient-picker-empty"), style = MaterialTheme.typography.bodyMedium)
        else LazyColumn(Modifier.weight(1f, fill = false).testTag("ingredient-picker-list"),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { (group, names) ->
                item(key = group) {
                    Text(appLabel(group), Modifier.padding(top = 4.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall, color = colors.primary)
                }
                items(names.chunked(columns), key = { it.first() }) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { ingredient ->
                            val checked = ingredient in selected
                            FilterChip(checked, { onToggle(ingredient) },
                                enabled = checked || selected.size < MAX_INGREDIENTS,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("suggestion-$ingredient"),
                                label = { Text(catalogLabel(ingredient).replaceFirstChar { it.uppercase() },
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium) },
                                leadingIcon = if (checked) { { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) } } else null,
                                shape = RoundedCornerShape(14.dp),
                                colors = FilterChipDefaults.filterChipColors(containerColor = colors.surface,
                                    labelColor = colors.onSurface, selectedContainerColor = colors.primaryContainer,
                                    selectedLabelColor = colors.onPrimaryContainer, selectedLeadingIconColor = colors.onPrimaryContainer),
                                border = BorderStroke(1.dp, if (checked) colors.primary else colors.outlineVariant))
                        }
                        if (row.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
