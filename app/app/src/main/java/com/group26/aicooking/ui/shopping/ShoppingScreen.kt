package com.group26.aicooking.ui.shopping

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.recipe.RecipePrimaryAction

fun shoppingShareIntent(text: String): Intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, text)
}

@Composable
fun ShoppingScreen(state: ShoppingUiState, model: ShoppingListViewModel, onBrowse: () -> Unit) {
    val context = LocalContext.current
    var deletion by remember { mutableStateOf<ShoppingChange?>(null) }
    var collapsedSections by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            // Individual lazy rows keep long lists usable and preserve each ingredient's identity.
            LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxWidth().testTag("shopping-screen"),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 28.dp)) {
                item(key = "shopping-heading") {
                    Text(stringResource(R.string.shopping_title), Modifier.padding(bottom = 20.dp).semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Serif,
                            fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold))
                }
                if (state.status == ContentStatus.LOADING) item { LoadingState(stringResource(R.string.shopping_loading)) }
                else if (state.status == ContentStatus.ERROR) item { ErrorState(stringResource(R.string.shopping_load_failed), onRetry = model::load) }
                else {
                    if (state.items.isEmpty()) item {
                        ShoppingEmptyState(onBrowse)
                    }
                    else {
                        item(key = "shopping-overview") {
                            ShoppingOverview(state.items.count { it.purchased }, state.items.size)
                        }
                        listOf(false, true).forEach { purchased ->
                            val items = state.items.filter { it.purchased == purchased }
                            if (purchased && items.isEmpty()) return@forEach
                            item(key = "purchase-heading:$purchased") { ShoppingPurchaseHeading(purchased, items.size) }
                            if (items.isEmpty()) item(key = "shopping-complete") {
                                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Check, null, tint = colors.primary)
                                    Text(stringResource(R.string.shopping_all_purchased), style = MaterialTheme.typography.bodyLarge,
                                        color = colors.onSurfaceVariant)
                                }
                            }
                            shoppingSections(items).forEachIndexed { index, section ->
                                val sectionKey = "$purchased:${section.id}"
                                val expanded = sectionKey !in collapsedSections
                                item(key = "section:$sectionKey") {
                                    ShoppingSectionHeader(section, purchased, expanded, Modifier.padding(top = if (index == 0) 0.dp else 22.dp)) {
                                        collapsedSections = if (expanded) collapsedSections + sectionKey else collapsedSections - sectionKey
                                    }
                                }
                                if (expanded) section.items.forEach { item -> item(key = item.key) {
                                    ShoppingIngredientRow(item, state.canChange,
                                        { model.change(ShoppingChange.Purchased(item.key, it)) }, model::openEditor,
                                        { model.change(ShoppingChange.DeleteEntry(it)) }, { deletion = ShoppingChange.DeleteGroup(item.key) },
                                        Modifier.animateItem().padding(top = 10.dp))
                                } }
                            }
                        }
                        item(key = "shopping-cleanup") {
                            Column(Modifier.fillMaxWidth().padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HorizontalDivider(color = colors.outlineVariant.copy(alpha = .65f))
                                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton({ deletion = ShoppingChange.ClearPurchased }, Modifier.testTag("shopping-clear-purchased"),
                                        enabled = state.canChange && state.items.any { it.purchased }) {
                                        Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.shopping_clear_purchased))
                                    }
                                    TextButton({ deletion = ShoppingChange.ClearAll }, Modifier.testTag("shopping-clear-all"),
                                        enabled = state.canChange, colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) {
                                        Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.shopping_clear_all))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (state.status == ContentStatus.READY) {
            val share = shoppingShareForDisplay(state.items)
            val shareTitle = stringResource(R.string.shopping_share_title)
            ActionFooter {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    BoxWithConstraints(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (maxWidth < 320.dp || LocalDensity.current.fontScale > 1.3f) 1 else 2,
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            RecipePrimaryAction(stringResource(R.string.shopping_add_item), { model.openEditor() },
                                Modifier.weight(1f).testTag("shopping-add"), enabled = state.canChange)
                            if (state.items.isNotEmpty()) OutlinedButton({
                                try { context.startActivity(Intent.createChooser(shoppingShareIntent(share), shareTitle)) }
                                catch (_: Exception) { model.notice("No app could open the share panel.") }
                            }, Modifier.weight(1f).heightIn(min = 58.dp).testTag("shopping-share"),
                                enabled = share.isNotEmpty() && state.canChange, shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)) {
                                Icon(Icons.Default.Share, null, Modifier.size(19.dp))
                                Spacer(Modifier.width(9.dp))
                                Text(stringResource(R.string.shopping_share), textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
    }
    deletion?.let { command ->
        ShoppingDialog(stringResource(when (command) {
            ShoppingChange.ClearAll -> R.string.shopping_clear_all_confirm
            ShoppingChange.ClearPurchased -> R.string.shopping_clear_purchased_confirm
            else -> R.string.shopping_remove_ingredient_confirm
        }), { deletion = null }, state.canChange, "shopping-delete-dialog", actions = { compact ->
            ShoppingDialogActions(stringResource(R.string.personal_remove), { model.change(command); deletion = null },
                { deletion = null }, state.canChange, compact, "shopping-delete-confirm", destructive = true)
        }) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Delete, null, Modifier.size(40.dp).background(colors.errorContainer, RoundedCornerShape(12.dp)).padding(8.dp),
                    tint = colors.error)
                val count = when (command) {
                    ShoppingChange.ClearAll -> state.items.size
                    ShoppingChange.ClearPurchased -> state.items.count { it.purchased }
                    else -> 1
                }
                Text(pluralStringResource(R.plurals.shopping_ingredient_count, count, count), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    state.editor?.let { editor ->
        val focus = LocalFocusManager.current
        ShoppingDialog(stringResource(if (editor.isNew) R.string.shopping_add_item else R.string.shopping_edit_requirement),
            model::closeEditor, !state.busy, "shopping-editor", actions = { compact ->
                ShoppingDialogActions(stringResource(if (state.busy) R.string.action_saving else R.string.action_save),
                    { focus.clearFocus(); model.saveEditor() }, model::closeEditor, state.canChange, compact, "shopping-save",
                    cancelEnabled = !state.busy)
            }) {
            if (!editor.isNew) Surface(shape = RoundedCornerShape(12.dp), color = colors.primaryContainer.copy(alpha = .45f)) {
                Text(shoppingSource(editor.entry), Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            val shownName = if (editor.name == editor.entry.name) shoppingEntryName(editor.entry) else editor.name
            val shownAmount = if (editor.amount == editor.entry.amount) shoppingEntryAmount(editor.entry) else editor.amount
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (maxWidth >= 540.dp) 2 else 1,
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    OutlinedTextField(shownName, model::editName, Modifier.weight(1f).testTag("shopping-name"),
                        label = { Text(stringResource(R.string.shopping_ingredient)) }, enabled = !state.busy, maxLines = 3,
                        shape = RoundedCornerShape(16.dp), isError = state.editorError != null,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }))
                    OutlinedTextField(shownAmount, model::editAmount, Modifier.weight(1f).testTag("shopping-amount"),
                        label = { Text(stringResource(R.string.shopping_amount_optional)) }, enabled = !state.busy, maxLines = 4,
                        shape = RoundedCornerShape(16.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }))
                }
            }
            state.editorError?.let { Text(appLabel(it), color = colors.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("shopping-editor-error").semantics { liveRegion = LiveRegionMode.Polite }) }
        }
    }
}

@Composable
private fun ShoppingOverview(purchased: Int, total: Int) {
    val colors = MaterialTheme.colorScheme
    val progress by animateFloatAsState(purchased.toFloat() / total, label = "Shopping progress")
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 8.dp, topEnd = 26.dp, bottomEnd = 26.dp, bottomStart = 26.dp),
        color = colors.primaryContainer, shadowElevation = 2.dp, border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .7f))) {
        Column(Modifier.background(Brush.linearGradient(listOf(colors.surface, colors.primaryContainer)))
            .padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(stringResource(R.string.shopping_progress, purchased, total),
                    Modifier.weight(1f).testTag("shopping-progress").semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif,
                        fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold), color = colors.onSurface)
                if (LocalDensity.current.fontScale <= 1.3f) ShoppingStamp(purchased == total)
            }
            LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth().height(7.dp),
                color = colors.primary, trackColor = colors.primary.copy(alpha = .12f))
        }
    }
}

@Composable
private fun ShoppingStamp(complete: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(66.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(52.dp).graphicsLayer { rotationZ = -12f; translationX = -3.dp.toPx() }
            .background(colors.primary.copy(alpha = .14f), RoundedCornerShape(14.dp)))
        Surface(Modifier.size(52.dp).graphicsLayer { rotationZ = 8f }, shape = RoundedCornerShape(14.dp),
            color = colors.surface, shadowElevation = 3.dp, border = BorderStroke(1.dp, colors.outlineVariant)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(if (complete) Icons.Default.Check else Icons.Default.ShoppingCart, null, Modifier.size(28.dp), tint = colors.primary)
            }
        }
    }
}

@Composable
private fun ShoppingPurchaseHeading(purchased: Boolean, count: Int) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(if (purchased) R.string.shopping_purchased else R.string.shopping_to_buy), Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif, fontSize = 26.sp, lineHeight = 32.sp),
            color = if (purchased) colors.onSurfaceVariant else colors.onSurface)
        Surface(shape = CircleShape, color = if (purchased) colors.surfaceVariant else colors.primaryContainer) {
            Text(count.toString(), Modifier.padding(horizontal = 11.dp, vertical = 5.dp), style = MaterialTheme.typography.labelLarge, color = colors.primary)
        }
        HorizontalDivider(Modifier.weight(1f), color = colors.outlineVariant.copy(alpha = .6f))
    }
}

@Composable
private fun ShoppingEmptyState(onBrowse: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp).testTag("empty-state"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        ShoppingStamp()
        Text(stringResource(R.string.shopping_empty), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif),
            textAlign = TextAlign.Center)
        Text(stringResource(R.string.shopping_empty_hint), style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        OutlinedButton(onBrowse, Modifier.heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colors.outlineVariant)) { Text(stringResource(R.string.personal_browse)) }
    }
}

@Composable
private fun ShoppingDialog(title: String, onDismiss: () -> Unit, dismissEnabled: Boolean, tag: String,
    actions: @Composable (Boolean) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxWidth().imePadding().systemBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center) {
            val compact = maxHeight < 480.dp && maxWidth >= 600.dp
            Surface(Modifier.widthIn(max = if (compact) 720.dp else 520.dp).fillMaxWidth().testTag(tag).semantics { paneTitle = title },
                shape = RoundedCornerShape(topStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp, bottomStart = 28.dp),
                color = colors.surface, shadowElevation = 12.dp, border = BorderStroke(1.dp, colors.outlineVariant)) {
                Column(Modifier.padding(if (compact) 12.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(title, Modifier.weight(1f).semantics { heading() },
                            style = (if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall)
                                .copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold))
                        if (compact) actions(true)
                        else IconButton(onDismiss, Modifier.size(48.dp), enabled = dismissEnabled) {
                            Icon(Icons.Default.Close, stringResource(R.string.action_close), Modifier.size(21.dp), tint = colors.primary)
                        }
                    }
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp), content = content)
                    if (!compact) {
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = .65f))
                        actions(false)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShoppingDialogActions(label: String, onConfirm: () -> Unit, onCancel: () -> Unit, enabled: Boolean,
    compact: Boolean, tag: String, destructive: Boolean = false, cancelEnabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    FlowRow(maxItemsInEachRow = if (compact) 2 else 1, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!compact && !destructive) RecipePrimaryAction(label, onConfirm, Modifier.testTag(tag), enabled = enabled, centerLabel = true)
        else Button(onConfirm, Modifier.then(if (compact) Modifier else Modifier.fillMaxWidth())
            .heightIn(min = if (compact) 48.dp else 58.dp).testTag(tag), enabled = enabled,
            shape = RoundedCornerShape(if (compact) 12.dp else 18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (destructive) colors.error else colors.primary,
                contentColor = if (destructive) colors.onError else colors.onPrimary)) { Text(label) }
        TextButton(onCancel, Modifier.then(if (compact) Modifier else Modifier.fillMaxWidth()).heightIn(min = 48.dp), enabled = cancelEnabled) {
            Text(stringResource(R.string.personal_cancel))
        }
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
    val colors = MaterialTheme.colorScheme
    val shared = section.id == "shared"
    val accent = if (purchased) colors.onSurfaceVariant else colors.primary
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "Shopping source chevron")
    val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
    Surface(onClick = onToggle, modifier = modifier.fillMaxWidth()
        .testTag("shopping-section-$purchased-${section.id}").semantics {
            heading()
            stateDescription = expansion
            role = Role.Button
        }, shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp),
        color = if (purchased) colors.surfaceVariant.copy(alpha = .5f) else colors.primaryContainer.copy(alpha = .5f)) {
        Row(Modifier.padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(shoppingSectionTitle(section), style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif,
                    fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold), color = accent)
                Text(pluralStringResource(R.plurals.shopping_ingredient_count, section.items.size, section.items.size),
                    style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                if (shared) Text(stringResource(R.string.shopping_amounts_combined), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            Box(Modifier.size(36.dp).background(colors.surface.copy(alpha = .8f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(21.dp).graphicsLayer { rotationZ = rotation }, tint = accent)
            }
        }
    }
}

@Composable
private fun ShoppingIngredientRow(item: ShoppingItem, enabled: Boolean, onPurchased: (Boolean) -> Unit,
    onEdit: (ShoppingEntry) -> Unit, onDelete: (String) -> Unit, onDeleteGroup: () -> Unit, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(item.key) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val rowColor by animateColorAsState(if (item.purchased) colors.surfaceContainerLow else colors.surface,
        label = "Shopping item background")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .985f else 1f, label = "Shopping ingredient press")
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "Shopping ingredient chevron")
    val purchaseState = stringResource(if (item.purchased) R.string.shopping_purchased else R.string.shopping_to_buy)
    val amount = catalogLabel(item.amountSummary)
    Surface(modifier.fillMaxWidth().testTag("shopping-item-${item.key}")
        .graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp),
        color = rowColor, contentColor = colors.onSurface, shadowElevation = if (item.purchased) 0.dp else 1.dp,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = if (item.purchased) .5f else .8f))) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).testTag("shopping-check-${item.key}")
                .toggleable(item.purchased, interactionSource = interaction, indication = LocalIndication.current,
                    enabled = enabled, role = Role.Checkbox, onValueChange = onPurchased)
                .semantics { stateDescription = purchaseState }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(34.dp).background(if (item.purchased) colors.primaryContainer else colors.surfaceVariant.copy(alpha = .6f),
                    RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                    ChecklistCheckbox(item.purchased, enabled)
                }
                BoxWithConstraints(Modifier.weight(1f)) {
                    val amountWidth = maxWidth * .46f
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(shoppingEntryName(item.entries.first()), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp), fontWeight = FontWeight.Medium,
                            color = if (item.purchased) colors.onSurfaceVariant else colors.onSurface,
                            textDecoration = if (item.purchased) TextDecoration.LineThrough else TextDecoration.None)
                        Text(amount, Modifier.widthIn(max = amountWidth).testTag("shopping-total-${item.key}")
                            .background(if (item.purchased) colors.surfaceVariant.copy(alpha = .5f) else colors.primaryContainer.copy(alpha = .5f),
                                RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif, fontSize = 17.sp, lineHeight = 22.sp),
                            textAlign = TextAlign.End, color = colors.primary)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = colors.outlineVariant.copy(alpha = .4f))
            val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
            TextButton({ expanded = !expanded }, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("shopping-expand-${item.key}").semantics {
                stateDescription = expansion
            }, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                Icon(Icons.Default.Edit, null, Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (expanded) R.string.shopping_hide_details else R.string.shopping_edit_details),
                    Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(20.dp).graphicsLayer { rotationZ = rotation })
            }
            AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item.entries.forEach { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .5f))
                            Text(stringResource(R.string.shopping_entry_summary, shoppingSource(entry),
                                shoppingEntryAmount(entry).ifBlank { stringResource(R.string.shopping_amount_unspecified) },
                                if (entry.edited) " · " + stringResource(R.string.shopping_edited_suffix).trim().removePrefix("· ") else ""),
                                style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
                            if (entry.recipeId != null) Text(stringResource(R.string.shopping_original_entry, entry.originalName,
                                entry.originalAmount.ifBlank { stringResource(R.string.shopping_amount_unspecified) }),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton({ onEdit(entry) }, Modifier.testTag("shopping-edit-${entry.id}"), enabled = enabled,
                                    shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, colors.outlineVariant)) {
                                    Text(stringResource(R.string.action_edit))
                                }
                                TextButton({ onDelete(entry.id) }, Modifier.testTag("shopping-remove-${entry.id}"), enabled = enabled) {
                                    Text(stringResource(R.string.shopping_remove_requirement))
                                }
                            }
                        }
                    }
                    TextButton(onDeleteGroup, Modifier.testTag("shopping-remove-ingredient-${item.key}"), enabled = enabled,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) {
                        Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.shopping_remove_ingredient))
                    }
                }
            }
        }
    }
}
