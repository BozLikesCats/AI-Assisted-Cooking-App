package com.group26.aicooking.ui.recipe

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.PreferenceIssue
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.difficulty
import com.group26.aicooking.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectionRecipeCard(recipe: Recipe, issues: List<PreferenceIssue> = emptyList(), selectedFlavors: Set<String> = emptySet(),
    trailingAction: (@Composable () -> Unit)? = null, bottomContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit) {
    var preview by rememberSaveable(recipe.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val depth by animateFloatAsState(if (pressed) 1f else 0f, label = "Recipe card press")
    Card({ preview = true }, Modifier.fillMaxWidth().testTag("recipe-card-${recipe.id}")
        .graphicsLayer { scaleX = 1f - .012f * depth; scaleY = scaleX },
        shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, colors.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
        interactionSource = interaction) {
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
            CollectionRecipeAttributes(recipe) {
                Box(Modifier.size(30.dp).background(colors.surface, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(17.dp)
                        .graphicsLayer { translationX = 2.dp.toPx() * depth }, tint = colors.primary)
                }
            }
            if (issues.isNotEmpty()) Text(stringResource(R.string.browse_missing_information, issues.map { it.description() }.joinToString("; ")),
                Modifier.testTag("recipe-issues-${recipe.id}"), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            bottomContent?.invoke()
        }
    }
    if (preview) RecipePreviewSheet(recipe, issues, selectedFlavors,
        onDismiss = { preview = false }, onOpen = { preview = false; onClick() })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CollectionRecipeAttributes(recipe: Recipe, details: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val cuisine = catalogLabel(recipe.cuisine).takeIf(String::isNotBlank)
        ?: stringResource(R.string.detail_not_available)
    val time = localRecipeTimeValue(recipe) ?: stringResource(R.string.detail_not_available)
    val timeDescription = localRecipeTime(recipe)
    val difficulty = recipe.difficulty()
    val difficultyDescription = stringResource(R.string.recipe_card_difficulty, appLabel(difficulty.label))
    val cuisineDescription = stringResource(R.string.startup_cuisine, cuisine)
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .55f))) {
        Column(Modifier.background(Brush.linearGradient(listOf(colors.surfaceContainerLow, colors.surfaceContainerHigh)))
            .padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.weight(1f).clearAndSetSemantics { text = AnnotatedString(cuisineDescription) },
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_cover_cuisine), null, Modifier.size(18.dp), tint = colors.primary)
                    Text(cuisine, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium,
                        color = colors.onSurfaceVariant)
                }
                trailing()
            }
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .65f))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth < 250.dp || LocalDensity.current.fontScale > 1.3f) 1 else 2
                FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = columns,
                    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f).clearAndSetSemantics { text = AnnotatedString(timeDescription) },
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_cover_time), null, Modifier.size(16.dp), tint = colors.tertiary)
                            Text(stringResource(R.string.detail_cooking_time), style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant)
                        }
                        Text(time, style = MaterialTheme.typography.titleMedium, color = colors.onSurface,
                            fontWeight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f).testTag("recipe-card-difficulty")
                        .clearAndSetSemantics { text = AnnotatedString(difficultyDescription) },
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.Bottom) {
                                repeat(4) { level ->
                                    Box(Modifier.width(3.dp).height((5 + level * 3).dp)
                                        .background(colors.primary.copy(alpha = if (level <= difficulty.ordinal) 1f else .2f),
                                            RoundedCornerShape(1.dp)))
                                }
                            }
                            Text(stringResource(R.string.detail_difficulty), style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant)
                        }
                        DifficultyBadge(difficulty)
                    }
                }
            }
            if (details != null) {
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = .65f))
                details()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RecipePreviewSheet(recipe: Recipe, issues: List<PreferenceIssue>, selectedFlavors: Set<String>,
    onDismiss: () -> Unit, onOpen: () -> Unit) {
    var expanded by rememberSaveable(recipe.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, label = "Preview details chevron")
    val detailState = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background) {
        Column(Modifier.fillMaxWidth().heightIn(max = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .88f)
            .testTag("recipe-preview-sheet")) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_cooking), null,
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)))
                Text(stringResource(R.string.detail_recipe_information), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                    color = colors.primary)
                IconButton(onDismiss, Modifier.size(48.dp).background(colors.surfaceContainerHigh, CircleShape)
                    .testTag("recipe-preview-close")) {
                    Icon(Icons.Default.Close, stringResource(R.string.action_close), Modifier.size(20.dp), tint = colors.primary)
                }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .testTag("recipe-preview-content"), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                RecipeHeroImage(recipe)
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(recipeTitle(recipe), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Serif,
                            fontSize = 30.sp, lineHeight = 35.sp, fontWeight = FontWeight.SemiBold))
                    CollectionRecipeAttributes(recipe)
                }
                if (recipe.description.isNotBlank()) Text(appLabel(recipe.description), style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant)
                if (issues.isNotEmpty()) Notice(stringResource(R.string.browse_missing_information, issues.map { it.description() }.joinToString("; ")))
                RecipePreviewIngredients(recipe)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface({ expanded = !expanded }, Modifier.fillMaxWidth().testTag("recipe-preview-expand")
                        .semantics { stateDescription = detailState }, shape = RoundedCornerShape(18.dp),
                        color = if (expanded) colors.primaryContainer else colors.surface,
                        border = BorderStroke(1.dp, if (expanded) colors.primary.copy(alpha = .45f) else colors.outlineVariant)) {
                        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(32.dp).background(colors.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Info, null, Modifier.size(18.dp), tint = colors.primary)
                            }
                            Text(stringResource(R.string.recipe_preview_more), Modifier.weight(1f),
                                style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
                            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(22.dp)
                                .graphicsLayer { rotationZ = chevron }, tint = colors.primary)
                        }
                    }
                    AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            RecipeInformationCard(recipe, selectedFlavors, showOverview = false)
                            RecipeDataSources(recipe)
                            recipe.sourceUrl?.takeIf { it.startsWith("https://") }?.let { url ->
                                TextButton({ uriHandler.openUri(url) }, Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.detail_view_original_recipe), Modifier.weight(1f))
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            Surface(Modifier.fillMaxWidth(), color = colors.surface, shadowElevation = 8.dp) {
                RecipePrimaryAction(stringResource(R.string.action_view_recipe), onOpen,
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp).testTag("recipe-preview-open"))
            }
        }
    }
}

@Composable
internal fun RecipeHeroImage(recipe: Recipe) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 5.dp)) {
        val imageHeight = (maxWidth * .55f).coerceIn(160.dp, 240.dp)
        Box(Modifier.matchParentSize().offset(x = 4.dp, y = 5.dp).background(colors.secondaryContainer, shape))
        Surface(Modifier.fillMaxWidth(), shape = shape, color = colors.surface,
            border = BorderStroke(2.dp, colors.surface), shadowElevation = 3.dp) {
            Box {
                ExpandableRecipeImage(recipe, Modifier.fillMaxWidth().height(imageHeight), shape)
                if (recipe.category.isNotBlank()) Box(Modifier.align(Alignment.BottomStart).padding(12.dp)
                    .background(colors.surface, RoundedCornerShape(topStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp, bottomStart = 12.dp))) {
                    Text(catalogLabel(recipe.category), Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = colors.primary)
                }
                Box(Modifier.align(Alignment.BottomEnd).padding(12.dp).size(32.dp).background(colors.surface, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Search, null, Modifier.size(18.dp), tint = colors.primary)
                }
            }
        }
    }
}

@Composable
internal fun RecipeCollectionAddFooter(label: String, onAdd: () -> Unit, tag: String, enabled: Boolean = true) {
    ActionFooter {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            RecipePrimaryAction(label, onAdd,
                Modifier.widthIn(max = 760.dp).padding(horizontal = 20.dp, vertical = 12.dp).testTag(tag), enabled = enabled)
        }
    }
}

@Composable
internal fun RecipePrimaryAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    centerLabel: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val depth by animateFloatAsState(if (pressed) 1f else 0f, label = "Recipe primary action press")
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 58.dp)
        .graphicsLayer { scaleX = 1f - .01f * depth; scaleY = scaleX }, enabled = enabled,
        shape = RoundedCornerShape(18.dp), interactionSource = interaction,
        colors = primaryActionColors(),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 3.dp, pressedElevation = 0.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
        if (centerLabel) Spacer(Modifier.size(28.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
            textAlign = if (centerLabel) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start)
        Box(Modifier.size(28.dp).background(LocalContentColor.current.copy(alpha = .12f), CircleShape)
            .graphicsLayer { translationX = 3.dp.toPx() * depth }, contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipePreviewIngredients(recipe: Recipe) {
    val colors = MaterialTheme.colorScheme
    var showAll by rememberSaveable(recipe.id) { mutableStateOf(false) }
    val ingredients = remember(recipe.ingredients) { recipe.ingredients.map { it.name.trim() }.filter(String::isNotEmpty).distinct() }
    val expansionState = stringResource(if (showAll) R.string.detail_expanded else R.string.detail_collapsed)
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_ingredient_carrot), null, Modifier.size(23.dp), tint = colors.primary)
            Text(stringResource(R.string.detail_main_ingredients), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge)
            Text(pluralStringResource(R.plurals.detail_ingredient_count, ingredients.size, ingredients.size),
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
        if (ingredients.isEmpty()) Text(stringResource(R.string.detail_no_ingredients), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant)
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            ingredients.take(if (showAll) ingredients.size else 5).forEach { ingredient ->
                Surface(shape = RoundedCornerShape(topStart = 4.dp, topEnd = 13.dp, bottomEnd = 13.dp, bottomStart = 13.dp),
                    color = colors.surface, contentColor = colors.onSurface,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .7f))) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(5.dp).background(colors.tertiary.copy(alpha = .7f), CircleShape))
                        Text(catalogLabel(ingredient), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (ingredients.size > 5) OutlinedButton({ showAll = !showAll },
                Modifier.testTag("recipe-preview-ingredients-toggle").semantics { stateDescription = expansionState },
                shape = RoundedCornerShape(13.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                border = BorderStroke(1.dp, colors.primary.copy(alpha = .45f))) {
                Text(if (showAll) stringResource(R.string.detail_show_less)
                    else stringResource(R.string.recipe_preview_more_ingredients, ingredients.size - 5),
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
