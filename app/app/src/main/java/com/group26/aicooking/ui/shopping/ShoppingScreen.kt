package com.group26.aicooking.ui.shopping

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.recipe.ContentStatus

fun shoppingShareIntent(text: String): Intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, text)
}

@Composable
fun ShoppingScreen(state: ShoppingUiState, model: ShoppingListViewModel, onBrowse: () -> Unit) {
    val context = LocalContext.current
    var deletion by remember { mutableStateOf<ShoppingChange?>(null) }
    ScreenList("shopping-screen") {
        item { Text("Shopping list", style = MaterialTheme.typography.headlineMedium) }
        if (state.status == ContentStatus.LOADING) item { LoadingState("Loading shopping list…") }
        else if (state.status == ContentStatus.ERROR) item { ErrorState("Shopping list could not be loaded", onRetry = model::load) }
        else {
            item { PrimaryAction("Add item", { model.openEditor() }, Modifier.testTag("shopping-add"), enabled = state.canChange) }
            if (state.items.isEmpty()) item {
                EmptyState("Your shopping list is empty", "Add ingredients from a recipe, or add an item here.")
                SecondaryAction("Browse recipes", onBrowse)
            }
            else {
                item {
                    val share = shoppingShareText(state.items)
                    SecondaryAction("Share list", {
                        try { context.startActivity(Intent.createChooser(shoppingShareIntent(share), "Share shopping list")) }
                        catch (_: Exception) { model.notice("No app could open the share panel.") }
                    }, Modifier.testTag("shopping-share"), enabled = share.isNotEmpty() && state.canChange)
                    TextButton({ deletion = ShoppingChange.ClearPurchased }, enabled = state.canChange && state.items.any { it.purchased }) { Text("Clear purchased") }
                    TextButton({ deletion = ShoppingChange.ClearAll }, enabled = state.canChange) { Text("Clear all") }
                }
                listOf(false, true).forEach { purchased ->
                    val items = state.items.filter { it.purchased == purchased }
                    item { Text("${if (purchased) "Purchased" else "To buy"} (${items.size})", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
                    shoppingSections(items).forEach { section ->
                        item(key = "section:$purchased:${section.id}") {
                            Text(section.title, Modifier.testTag("shopping-section-$purchased-${section.id}").semantics { heading() },
                                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        section.items.forEach { item -> item(key = item.key) {
                            ShoppingGroupCard(item, state.canChange,
                                { model.change(ShoppingChange.Purchased(item.key, it)) }, model::openEditor,
                                { model.change(ShoppingChange.DeleteEntry(it)) }, { deletion = ShoppingChange.DeleteGroup(item.key) })
                        } }
                    }
                }
            }
        }
    }
    deletion?.let { command ->
        val title = when (command) {
            ShoppingChange.ClearAll -> "Clear the entire shopping list?"
            ShoppingChange.ClearPurchased -> "Remove purchased items?"
            else -> "Remove this ingredient and all its requirements?"
        }
        AlertDialog(onDismissRequest = { deletion = null }, title = { Text(title) },
            confirmButton = { TextButton({ model.change(command); deletion = null }, enabled = state.canChange) { Text("Remove") } },
            dismissButton = { TextButton({ deletion = null }) { Text("Cancel") } })
    }
    state.editor?.let { editor ->
        AlertDialog(onDismissRequest = model::closeEditor, title = { Text(if (editor.isNew) "Add item" else "Edit requirement") },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!editor.isNew) Text(editor.entry.sourceLabel)
                OutlinedTextField(editor.name, model::editName, Modifier.fillMaxWidth().testTag("shopping-name"),
                    label = { Text("Ingredient") }, enabled = !state.busy, singleLine = true)
                OutlinedTextField(editor.amount, model::editAmount, Modifier.fillMaxWidth().testTag("shopping-amount"),
                    label = { Text("Amount (optional)") }, enabled = !state.busy)
                state.editorError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            } },
            confirmButton = { TextButton(model::saveEditor, Modifier.testTag("shopping-save"), enabled = state.canChange) { Text(if (state.busy) "Saving…" else "Save") } },
            dismissButton = { TextButton(model::closeEditor, enabled = !state.busy) { Text("Cancel") } })
    }
}

@Composable
private fun ShoppingGroupCard(item: ShoppingItem, enabled: Boolean, onPurchased: (Boolean) -> Unit,
    onEdit: (ShoppingEntry) -> Unit, onDelete: (String) -> Unit, onDeleteGroup: () -> Unit) {
    var expanded by rememberSaveable(item.key) { mutableStateOf(false) }
    Surface(Modifier.testTag("shopping-item-${item.key}"), shape = MaterialTheme.shapes.large, tonalElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(item.purchased, onPurchased, Modifier.testTag("shopping-check-${item.key}").semantics {
                    contentDescription = "${item.name}, purchased"
                }, enabled = enabled)
                Text(item.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            }
            Text("Needed: ${item.amountSummary}", Modifier.testTag("shopping-total-${item.key}"))
            if (item.entries.size > 1) Text("From: ${item.entries.map { it.sourceLabel }.distinct().joinToString()}",
                style = MaterialTheme.typography.bodySmall)
            TextButton({ expanded = !expanded }, Modifier.testTag("shopping-expand-${item.key}")) {
                Text(if (expanded) "Hide details" else "Edit / details")
            }
            if (expanded) {
                item.entries.forEach { entry ->
                    HorizontalDivider()
                    Text("${entry.sourceLabel} — ${entry.amountLabel}${if (entry.edited) " · Edited" else ""}")
                    if (entry.recipeId != null) Text("Original: ${entry.originalName} — ${entry.originalAmount.ifBlank { "Amount not specified" }}",
                        style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton({ onEdit(entry) }, Modifier.testTag("shopping-edit-${entry.id}"), enabled = enabled) { Text("Edit") }
                        TextButton({ onDelete(entry.id) }, enabled = enabled) { Text("Remove requirement") }
                    }
                }
                TextButton(onDeleteGroup, enabled = enabled) { Text("Remove ingredient") }
            }
        }
    }
}
