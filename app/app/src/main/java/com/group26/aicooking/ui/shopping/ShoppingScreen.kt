package com.group26.aicooking.ui.shopping

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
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
    var collapsedSections by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // Keep ingredients as individual lazy rows; spacing belongs to recipe boundaries.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxWidth().testTag("shopping-screen"),
            contentPadding = PaddingValues(20.dp)) {
            item { Text("Shopping list", Modifier.padding(bottom = 20.dp), style = MaterialTheme.typography.headlineMedium) }
            if (state.status == ContentStatus.LOADING) item { LoadingState("Loading shopping list…") }
            else if (state.status == ContentStatus.ERROR) item { ErrorState("Shopping list could not be loaded", onRetry = model::load) }
            else {
                item { PrimaryAction("Add item", { model.openEditor() }, Modifier.padding(bottom = 12.dp).testTag("shopping-add"), enabled = state.canChange) }
                if (state.items.isEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        EmptyState("Your shopping list is empty", "Add ingredients from a recipe, or add an item here.")
                        SecondaryAction("Browse recipes", onBrowse)
                    }
                }
                else {
                    item {
                        val share = shoppingShareText(state.items)
                        Column {
                            SecondaryAction("Share list", {
                                try { context.startActivity(Intent.createChooser(shoppingShareIntent(share), "Share shopping list")) }
                                catch (_: Exception) { model.notice("No app could open the share panel.") }
                            }, Modifier.testTag("shopping-share"), enabled = share.isNotEmpty() && state.canChange)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton({ deletion = ShoppingChange.ClearPurchased }, enabled = state.canChange && state.items.any { it.purchased }) { Text("Clear purchased") }
                                TextButton({ deletion = ShoppingChange.ClearAll }, enabled = state.canChange) { Text("Clear all") }
                            }
                        }
                    }
                    listOf(false, true).forEach { purchased ->
                        val items = state.items.filter { it.purchased == purchased }
                        item { Text("${if (purchased) "Purchased" else "To buy"} (${items.size})",
                            Modifier.padding(top = 24.dp, bottom = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge) }
                        shoppingSections(items).forEachIndexed { index, section ->
                            val sectionKey = "$purchased:${section.id}"
                            val expanded = sectionKey !in collapsedSections
                            item(key = "section:$sectionKey") {
                                ShoppingSectionHeader(section, purchased, expanded, Modifier.padding(top = if (index == 0) 0.dp else 24.dp)) {
                                    collapsedSections = if (expanded) collapsedSections + sectionKey else collapsedSections - sectionKey
                                }
                            }
                            if (expanded) section.items.forEachIndexed { itemIndex, item -> item(key = item.key) {
                                ShoppingIngredientRow(item, state.canChange,
                                    { model.change(ShoppingChange.Purchased(item.key, it)) }, model::openEditor,
                                    { model.change(ShoppingChange.DeleteEntry(it)) }, { deletion = ShoppingChange.DeleteGroup(item.key) })
                                if (itemIndex < section.items.lastIndex) HorizontalDivider(Modifier.padding(start = 48.dp))
                            } }
                        }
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
private fun ShoppingSectionHeader(section: ShoppingSection, purchased: Boolean, expanded: Boolean,
    modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val shared = section.id == "shared"
    val accent = if (shared) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    Surface(onClick = onToggle, modifier = modifier.fillMaxWidth()
        .testTag("shopping-section-$purchased-${section.id}").semantics {
            heading()
            stateDescription = if (expanded) "Expanded" else "Collapsed"
            role = Role.Button
        }, color = if (shared) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(section.title, style = MaterialTheme.typography.titleMedium, color = accent)
                Text("${section.items.size} ${if (section.items.size == 1) "ingredient" else "ingredients"}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (shared) Text("Amounts combined across recipes", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null, modifier = Modifier.padding(end = 12.dp), tint = accent)
        }
    }
}

@Composable
private fun ShoppingIngredientRow(item: ShoppingItem, enabled: Boolean, onPurchased: (Boolean) -> Unit,
    onEdit: (ShoppingEntry) -> Unit, onDelete: (String) -> Unit, onDeleteGroup: () -> Unit) {
    var expanded by rememberSaveable(item.key) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("shopping-item-${item.key}").padding(vertical = 8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stackAmount = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.3f
            val amountWidth = maxWidth * 0.4f
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Checkbox(item.purchased, onPurchased, Modifier.testTag("shopping-check-${item.key}").semantics {
                    contentDescription = "${item.name}, purchased"
                }, enabled = enabled)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.name, style = MaterialTheme.typography.bodyLarge)
                    if (stackAmount) Text("Needed: ${item.amountSummary}", Modifier.testTag("shopping-total-${item.key}"),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!stackAmount) Text("Needed: ${item.amountSummary}",
                    Modifier.padding(start = 12.dp, end = 4.dp).widthIn(max = amountWidth).testTag("shopping-total-${item.key}"),
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.padding(start = 48.dp, end = 4.dp)) {
            TextButton({ expanded = !expanded }, Modifier.testTag("shopping-expand-${item.key}").semantics {
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)) {
                Text(if (expanded) "Hide details" else "Edit / details")
            }
            if (expanded) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item.entries.forEach { entry ->
                    HorizontalDivider()
                    Text("${entry.sourceLabel} — ${entry.amountLabel}${if (entry.edited) " · Edited" else ""}")
                    if (entry.recipeId != null) Text("Original: ${entry.originalName} — ${entry.originalAmount.ifBlank { "Amount not specified" }}",
                        style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton({ onEdit(entry) }, Modifier.testTag("shopping-edit-${entry.id}"), enabled = enabled) { Text("Edit") }
                        TextButton({ onDelete(entry.id) }, enabled = enabled) { Text("Remove requirement") }
                    }
                }
                TextButton(onDeleteGroup, enabled = enabled) { Text("Remove ingredient") }
            }
        }
    }
}
