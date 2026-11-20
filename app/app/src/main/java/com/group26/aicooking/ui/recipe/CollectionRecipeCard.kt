package com.group26.aicooking.ui.recipe

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.PreferenceIssue
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.difficulty
import com.group26.aicooking.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectionRecipeCard(recipe: Recipe, issues: List<PreferenceIssue> = emptyList(), selectedFlavors: Set<String> = emptySet(),
    trailingAction: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    var preview by rememberSaveable(recipe.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Card({ preview = true }, Modifier.fillMaxWidth().testTag("recipe-card-${recipe.id}"),
        shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, colors.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = colors.surface)) {
        Box(Modifier.fillMaxWidth().padding(8.dp)) {
            ExpandableRecipeImage(recipe, Modifier.fillMaxWidth().height(176.dp), shape = RoundedCornerShape(16.dp))
            if (recipe.category.isNotBlank()) Surface(Modifier.align(Alignment.TopStart).padding(10.dp),
                shape = RoundedCornerShape(topStart = 4.dp, topEnd = 12.dp, bottomEnd = 4.dp, bottomStart = 12.dp),
                color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                Text(catalogLabel(recipe.category), Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium)
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(recipeTitle(recipe), Modifier.weight(1f).testTag("recipe-card-title-${recipe.id}"),
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif),
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                trailingAction?.invoke()
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(localRecipeTime(recipe), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                DifficultyBadge(recipe.difficulty(), compact = true)
            }
            if (issues.isNotEmpty()) Text(stringResource(R.string.browse_missing_information, issues.map { it.description() }.joinToString("; ")),
                Modifier.testTag("recipe-issues-${recipe.id}"), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(catalogLabel(recipe.cuisine), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(20.dp), tint = colors.primary)
            }
        }
    }
    if (preview) RecipePreviewSheet(recipe, issues, selectedFlavors,
        onDismiss = { preview = false }, onOpen = { preview = false; onClick() })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RecipePreviewSheet(recipe: Recipe, issues: List<PreferenceIssue>, selectedFlavors: Set<String>,
    onDismiss: () -> Unit, onOpen: () -> Unit) {
    var expanded by rememberSaveable(recipe.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background) {
        Column(Modifier.fillMaxWidth().heightIn(max = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .88f)
            .testTag("recipe-preview-sheet")) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.detail_recipe_information), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant)
                IconButton(onDismiss, Modifier.testTag("recipe-preview-close")) { Icon(Icons.Default.Close, stringResource(R.string.action_close)) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .testTag("recipe-preview-content").animateContentSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ExpandableRecipeImage(recipe, Modifier.fillMaxWidth().height(196.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(recipeTitle(recipe), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Serif))
                    Text(listOf(catalogLabel(recipe.cuisine), localRecipeTime(recipe)).filter(String::isNotBlank).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    DifficultyBadge(recipe.difficulty(), compact = true)
                }
                if (recipe.description.isNotBlank()) Text(appLabel(recipe.description), style = MaterialTheme.typography.bodyLarge)
                if (issues.isNotEmpty()) Notice(stringResource(R.string.browse_missing_information, issues.map { it.description() }.joinToString("; ")))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.detail_main_ingredients), style = MaterialTheme.typography.titleMedium)
                    if (recipe.ingredients.isEmpty()) Text(stringResource(R.string.detail_no_ingredients), style = MaterialTheme.typography.bodyMedium)
                    else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        recipe.ingredients.map { it.name.trim() }.filter(String::isNotEmpty).distinct().take(5).forEach { ingredient ->
                            Surface(shape = RoundedCornerShape(8.dp), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                                Text(catalogLabel(ingredient), Modifier.padding(horizontal = 10.dp, vertical = 7.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                TextButton({ expanded = !expanded }, Modifier.testTag("recipe-preview-expand")) {
                    Text(stringResource(if (expanded) R.string.detail_show_less else R.string.recipe_preview_more))
                }
                if (expanded) {
                    RecipeInformationCard(recipe, selectedFlavors)
                    RecipeDataSources(recipe)
                    recipe.sourceUrl?.takeIf { it.startsWith("https://") }?.let { url ->
                        TextButton({ uriHandler.openUri(url) }) { Text(stringResource(R.string.detail_view_original_recipe)) }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            HorizontalDivider(color = colors.outlineVariant)
            PrimaryAction(stringResource(R.string.action_view_recipe), onOpen,
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp).testTag("recipe-preview-open"))
        }
    }
}
