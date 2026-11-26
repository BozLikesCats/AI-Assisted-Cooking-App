package com.group26.aicooking.ui.whatcanicook

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.SavedIngredientSearch
import com.group26.aicooking.ui.components.catalogLabel
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IngredientUseAndExclusionFields(ingredients: List<String>, draft: IngredientCandidateDraft,
    onEvent: (IngredientsEvent) -> Unit) {
    val available = (ingredients + draft.items.map { it.name } + draft.priorityIngredients)
        .filter { it.isNotBlank() }.distinctBy(::searchIngredientKey)
    val priorityKeys = draft.priorityIngredients.map(::searchIngredientKey).toSet()
    val exclusionKeys = draft.excludedIngredients.map(::searchIngredientKey).toSet()
    val addExclusion = { onEvent(IngredientsEvent.AddExclusion(draft.id)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.ingredients_priority_heading), style = MaterialTheme.typography.titleMedium)
        if (available.isEmpty()) Text(stringResource(R.string.ingredients_priority_empty), style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            available.forEach { name ->
                val key = searchIngredientKey(name)
                FilterChip(key in priorityKeys, { onEvent(IngredientsEvent.TogglePriority(draft.id, name)) },
                    label = { Text(catalogLabel(name)) }, modifier = Modifier.testTag("priority-ingredient-$key"))
            }
        }
        draft.discovery?.priorityIngredients.orEmpty().filter { searchIngredientKey(it.name) in priorityKeys }.forEach {
            Text(stringResource(R.string.ingredients_condition_source, catalogLabel(it.name), it.quote),
                style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(R.string.ingredients_exclusion_heading), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(draft.exclusionInput, { onEvent(IngredientsEvent.ExclusionInput(draft.id, it)) },
            Modifier.fillMaxWidth().testTag("excluded-ingredient-input"), singleLine = true,
            label = { Text(stringResource(R.string.ingredients_exclusion_input)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (draft.exclusionInput.isNotBlank()) addExclusion() }))
        TextButton(addExclusion, Modifier.testTag("add-excluded-ingredient"), enabled = draft.exclusionInput.isNotBlank()) {
            Text(stringResource(R.string.ingredients_add_exclusion))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            draft.excludedIngredients.forEach { name ->
                val label = catalogLabel(name)
                InputChip(true, { onEvent(IngredientsEvent.RemoveExclusion(draft.id, name)) }, label = { Text(label) },
                    trailingIcon = { Icon(Icons.Default.Close, stringResource(R.string.ingredients_remove_exclusion, label)) },
                    modifier = Modifier.testTag("excluded-ingredient-${searchIngredientKey(name)}"))
            }
        }
        draft.discovery?.excludedIngredients.orEmpty().filter { searchIngredientKey(it.name) in exclusionKeys }.forEach {
            Text(stringResource(R.string.ingredients_condition_source, catalogLabel(it.name), it.quote),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchAdjustmentSuggestions(minutes: Int?, clearCuisine: Boolean, onEvent: (IngredientsEvent) -> Unit) {
    Text(stringResource(R.string.ingredients_few_results_suggestions))
    FlowRow {
        if (minutes != null) TextButton({ onEvent(IngredientsEvent.ApplyTimeSuggestion(minutes)) },
            Modifier.testTag("suggest-ingredient-time")) {
            Text(stringResource(R.string.ingredients_suggest_time, minutes))
        }
        if (clearCuisine) TextButton({ onEvent(IngredientsEvent.ApplyCuisineSuggestion) },
            Modifier.testTag("suggest-ingredient-cuisine")) {
            Text(stringResource(R.string.ingredients_suggest_cuisine))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchTemplatesDialog(templates: List<SavedIngredientSearch>, conditions: IngredientSearchConditions,
    onSave: (SavedIngredientSearch, Boolean) -> Unit, onDelete: (String) -> Unit,
    onLoad: (SavedIngredientSearch) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<SavedIngredientSearch?>(null) }
    var deleting by remember { mutableStateOf<SavedIngredientSearch?>(null) }
    val newName = name
    val toDelete = deleting
    when {
        newName != null -> AlertDialog(
            onDismissRequest = { name = null },
            title = { Text(stringResource(if (editing == null) R.string.ingredients_save_search_template else R.string.ingredients_rename_search_template)) },
            text = { OutlinedTextField(newName, { if (it.length <= 60) name = it },
                Modifier.fillMaxWidth().testTag("search-template-name"), singleLine = true,
                label = { Text(stringResource(R.string.ingredients_search_template_name)) }) },
            confirmButton = {
                TextButton({
                    val previous = editing
                    val template = previous?.copy(name = newName.trim()) ?: SavedIngredientSearch(
                        UUID.randomUUID().toString(), newName.trim(), conditions.minutes, conditions.inclusive,
                        conditions.cuisine, conditions.flavors, conditions.excludedIngredients)
                    onSave(template, previous == null)
                    name = null
                }, Modifier.testTag("confirm-search-template"), enabled = newName.isNotBlank() &&
                    (editing != null || conditions.canSaveTemplate)) { Text(stringResource(R.string.ingredients_template_save)) }
            },
            dismissButton = { TextButton({ name = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
        toDelete != null -> AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.ingredients_delete_search_template)) },
            text = { Text(toDelete.name) },
            confirmButton = {
                TextButton({ onDelete(toDelete.id); deleting = null }, Modifier.testTag("confirm-template-delete")) {
                    Text(stringResource(R.string.ingredients_template_delete))
                }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.ingredients_search_templates)) },
            text = {
                Column {
                    if (conditions.canSaveTemplate) TextButton({ editing = null; name = "" }, Modifier.testTag("save-search-template")) {
                        Text(stringResource(R.string.ingredients_save_search_template))
                    }
                    if (templates.isEmpty()) Text(stringResource(R.string.ingredients_search_templates_empty))
                    else LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(templates, key = { it.id }) { template ->
                            Column {
                                Text(template.name, style = MaterialTheme.typography.titleSmall)
                                FlowRow {
                                    TextButton({ onLoad(template) }, Modifier.testTag("load-search-template-${template.id}")) {
                                        Text(stringResource(R.string.ingredients_template_load))
                                    }
                                    TextButton({ editing = template; name = template.name }) {
                                        Text(stringResource(R.string.ingredients_template_rename))
                                    }
                                    if (conditions.canSaveTemplate) TextButton({
                                        onSave(template.copy(minutes = conditions.minutes, inclusive = conditions.inclusive,
                                            cuisine = conditions.cuisine, flavors = conditions.flavors,
                                            excludedIngredients = conditions.excludedIngredients), false)
                                    }) { Text(stringResource(R.string.ingredients_template_update)) }
                                    TextButton({ deleting = template }) { Text(stringResource(R.string.ingredients_template_delete)) }
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.ingredients_template_done)) } },
        )
    }
}
