package com.group26.aicooking.ui.shopping

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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
            item { Text(stringResource(R.string.shopping_title), Modifier.padding(bottom = 20.dp), style = MaterialTheme.typography.headlineMedium) }
            if (state.status == ContentStatus.LOADING) item { LoadingState(stringResource(R.string.shopping_loading)) }
            else if (state.status == ContentStatus.ERROR) item { ErrorState(stringResource(R.string.shopping_load_failed), onRetry = model::load) }
            else {
                item(key = "shopping-actions") {
                    val purchasedCount = state.items.count { it.purchased }
                    Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (state.items.isNotEmpty()) ChecklistProgress(stringResource(R.string.shopping_progress, purchasedCount, state.items.size),
                            purchasedCount, state.items.size, Modifier.testTag("shopping-progress").semantics { liveRegion = LiveRegionMode.Polite })
                        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryAction(stringResource(R.string.shopping_add_item), { model.openEditor() },
                                Modifier.weight(1f).testTag("shopping-add"), enabled = state.canChange)
                            if (state.items.isNotEmpty()) {
                                val share = shoppingShareForDisplay(state.items)
                                val shareTitle = stringResource(R.string.shopping_share_title)
                                SecondaryAction(stringResource(R.string.shopping_share), {
                                    try { context.startActivity(Intent.createChooser(shoppingShareIntent(share), shareTitle)) }
                                    catch (_: Exception) { model.notice("No app could open the share panel.") }
                                }, Modifier.weight(1f).testTag("shopping-share"), enabled = share.isNotEmpty() && state.canChange)
                            }
                        }
                    }
                }
                if (state.items.isEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        EmptyState(stringResource(R.string.shopping_empty), stringResource(R.string.shopping_empty_hint))
                        SecondaryAction(stringResource(R.string.personal_browse), onBrowse)
                    }
                }
                else {
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({ deletion = ShoppingChange.ClearPurchased }, enabled = state.canChange && state.items.any { it.purchased }) { Text(stringResource(R.string.shopping_clear_purchased)) }
                            TextButton({ deletion = ShoppingChange.ClearAll }, enabled = state.canChange) { Text(stringResource(R.string.shopping_clear_all)) }
                        }
                    }
                    listOf(false, true).forEach { purchased ->
                        val items = state.items.filter { it.purchased == purchased }
                        item { Text(stringResource(R.string.shopping_section_heading,
                            stringResource(if (purchased) R.string.shopping_purchased else R.string.shopping_to_buy), items.size),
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
        AlertDialog(onDismissRequest = { deletion = null }, title = { Text(appLabel(title)) },
            confirmButton = { TextButton({ model.change(command); deletion = null }, enabled = state.canChange) { Text(stringResource(R.string.personal_remove)) } },
            dismissButton = { TextButton({ deletion = null }) { Text(stringResource(R.string.personal_cancel)) } })
    }
    state.editor?.let { editor ->
        AlertDialog(onDismissRequest = model::closeEditor, title = { Text(stringResource(if (editor.isNew) R.string.shopping_add_item else R.string.shopping_edit_requirement)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!editor.isNew) Text(shoppingSource(editor.entry))
                val shownName = if (editor.name == editor.entry.name) shoppingEntryName(editor.entry) else editor.name
                val shownAmount = if (editor.amount == editor.entry.amount) shoppingEntryAmount(editor.entry) else editor.amount
                OutlinedTextField(shownName, model::editName, Modifier.fillMaxWidth().testTag("shopping-name"),
                    label = { Text(stringResource(R.string.personal_ingredient_name)) }, enabled = !state.busy, singleLine = true)
                OutlinedTextField(shownAmount, model::editAmount, Modifier.fillMaxWidth().testTag("shopping-amount"),
                    label = { Text(stringResource(R.string.personal_amount)) }, enabled = !state.busy)
                state.editorError?.let { Text(appLabel(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            } },
            confirmButton = { TextButton(model::saveEditor, Modifier.testTag("shopping-save"), enabled = state.canChange) { Text(stringResource(if (state.busy) R.string.action_saving else R.string.action_save)) } },
            dismissButton = { TextButton(model::closeEditor, enabled = !state.busy) { Text(stringResource(R.string.personal_cancel)) } })
    }
}

@Composable
private fun shoppingSource(entry: ShoppingEntry): String {
    val title = entry.recipeTitle ?: return stringResource(R.string.shopping_manual_entry)
    return if (entry.recipeId?.startsWith("themealdb-") == true) catalogLabel(title) else title
}

@Composable
private fun shoppingSectionTitle(section: ShoppingSection): String = when (section.id) {
    "shared" -> stringResource(R.string.shopping_shared_ingredients)
    "manual" -> stringResource(R.string.shopping_manual_items)
    else -> if (section.id.startsWith("recipe:themealdb-")) catalogLabel(section.title) else section.title
}

@Composable
private fun shoppingShareForDisplay(items: List<ShoppingItem>): String {
    if (!chineseUi()) return shoppingShareText(items)
    val sections = shoppingSections(items.filterNot { it.purchased })
    if (sections.isEmpty()) return ""
    val title = stringResource(R.string.shopping_title)
    return sections.map { section ->
        val heading = shoppingSectionTitle(section)
        val products = section.items.map { item ->
            val itemName = shoppingEntryName(item.entries.first())
            val summary = catalogLabel(item.amountSummary)
            val requirements = item.entries.map { entry ->
                val amount = shoppingEntryAmount(entry).ifBlank { stringResource(R.string.shopping_amount_unspecified) }
                "  ${shoppingSource(entry)} — $amount"
            }
            "$itemName — $summary\n" + requirements.joinToString("\n")
        }
        heading + "\n" + products.joinToString("\n")
    }.joinToString("\n\n", prefix = "$title\n\n")
}

@Composable
private fun ShoppingSectionHeader(section: ShoppingSection, purchased: Boolean, expanded: Boolean,
    modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val shared = section.id == "shared"
    val accent = if (shared) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
    Surface(onClick = onToggle, modifier = modifier.fillMaxWidth()
        .testTag("shopping-section-$purchased-${section.id}").semantics {
            heading()
            stateDescription = expansion
            role = Role.Button
        }, shape = MaterialTheme.shapes.medium,
        color = if (shared || purchased) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(shoppingSectionTitle(section), style = MaterialTheme.typography.titleMedium, color = accent)
                Text(pluralStringResource(R.plurals.shopping_ingredient_count, section.items.size, section.items.size),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (shared) Text(stringResource(R.string.shopping_amounts_combined), style = MaterialTheme.typography.bodySmall,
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
    val colors = MaterialTheme.colorScheme
    val rowColor by animateColorAsState(if (item.purchased) colors.surfaceVariant else colors.surface,
        label = "Shopping item background")
    val purchaseState = stringResource(if (item.purchased) R.string.shopping_purchased else R.string.shopping_to_buy)
    val amount = catalogLabel(item.amountSummary)
    val amountLabel = if (item.purchased) amount else stringResource(R.string.shopping_needed_amount, amount)
    Column(Modifier.fillMaxWidth().testTag("shopping-item-${item.key}").padding(vertical = 8.dp)) {
        Surface(shape = MaterialTheme.shapes.medium, color = rowColor, contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.outlineVariant)) {
            BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("shopping-check-${item.key}")
                .toggleable(item.purchased, enabled = enabled, role = Role.Checkbox, onValueChange = onPurchased)
                .semantics { stateDescription = purchaseState }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                val stackAmount = maxWidth < 288.dp || LocalDensity.current.fontScale > 1.3f
                val amountWidth = maxWidth * .4f
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChecklistCheckbox(item.purchased, enabled)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(shoppingEntryName(item.entries.first()), style = MaterialTheme.typography.bodyLarge)
                        if (stackAmount) Text(amountLabel, Modifier.testTag("shopping-total-${item.key}"),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    if (!stackAmount) Text(amountLabel, Modifier.widthIn(max = amountWidth).testTag("shopping-total-${item.key}"),
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, color = colors.onSurfaceVariant)
                }
            }
        }
        Column(Modifier.padding(start = 48.dp, end = 4.dp)) {
            val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
            TextButton({ expanded = !expanded }, Modifier.testTag("shopping-expand-${item.key}").semantics {
                stateDescription = expansion
            }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)) {
                Text(stringResource(if (expanded) R.string.shopping_hide_details else R.string.shopping_edit_details))
            }
            if (expanded) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item.entries.forEach { entry ->
                    HorizontalDivider()
                    Text(stringResource(R.string.shopping_entry_summary, shoppingSource(entry), shoppingEntryAmount(entry).ifBlank { stringResource(R.string.shopping_amount_unspecified) }, if (entry.edited) " · " + stringResource(R.string.shopping_edited_suffix).trim().removePrefix("· ") else ""))
                    if (entry.recipeId != null) Text(stringResource(R.string.shopping_original_entry, entry.originalName, entry.originalAmount.ifBlank { "Amount not specified" }),
                        style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton({ onEdit(entry) }, Modifier.testTag("shopping-edit-${entry.id}"), enabled = enabled) { Text(stringResource(R.string.action_edit)) }
                        TextButton({ onDelete(entry.id) }, enabled = enabled) { Text(stringResource(R.string.shopping_remove_requirement)) }
                    }
                }
                TextButton(onDeleteGroup, enabled = enabled) { Text(stringResource(R.string.shopping_remove_ingredient)) }
            }
        }
    }
}
