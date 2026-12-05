package com.group26.aicooking.ui.recipe

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.components.ExpandableRecipeImage
import com.group26.aicooking.ui.components.appLabel
import com.group26.aicooking.ui.components.catalogLabel
import com.group26.aicooking.ui.components.localRecipeTime
import com.group26.aicooking.ui.components.localRecipeTimeValue
import com.group26.aicooking.ui.components.primaryActionColors
import com.group26.aicooking.ui.components.recipeTitle
import com.group26.aicooking.ui.startup.StartupRecommendationKind
import com.group26.aicooking.ui.startup.StartupRecommendationState
import com.group26.aicooking.ui.startup.StartupRecommendationStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BrowseCover(
    label: String,
    modifier: Modifier = Modifier,
    recipe: Recipe? = null,
    action: String = "",
    actionTag: String = "",
    onOpen: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    favorite: (@Composable () -> Unit)? = null,
    onRecommend: (() -> Unit)? = null,
    canRecommend: Boolean = true,
    reasons: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val pressedDepth by animateFloatAsState(if (pressed) 1f else 0f, label = "Cover press")
    val entrance = remember(recipe?.id) { Animatable(if (recipe == null) 1f else 0f) }
    LaunchedEffect(entrance) { entrance.animateTo(1f, tween(240)) }
    val horizontalPadding = if (recipe != null) 12.dp else 16.dp
    val topPadding = if (recipe != null) 6.dp else 8.dp
    val previewIngredients = remember(recipe?.ingredients) {
        recipe?.ingredients.orEmpty().filter { it.name.isNotBlank() }.take(3)
    }
    var ingredientsExpanded by rememberSaveable(recipe?.id) { mutableStateOf(false) }
    val ingredientPreview: @Composable () -> Unit = {
        if (previewIngredients.isNotEmpty()) CoverIngredientPreview(
            previewIngredients, recipe?.id?.startsWith("themealdb-") == true, ingredientsExpanded,
            onToggle = { ingredientsExpanded = !ingredientsExpanded },
        )
    }

    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        color = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(start = horizontalPadding, top = topPadding, end = horizontalPadding, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                if (recipe == null) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                        color = colors.tertiary, fontWeight = FontWeight.SemiBold, letterSpacing = .65.sp)
                } else {
                    Box(Modifier.weight(1f)) {
                        Surface(shape = RoundedCornerShape(12.dp), color = colors.surface.copy(alpha = .66f),
                            contentColor = colors.tertiary) {
                            Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(5.dp).background(colors.tertiary, CircleShape))
                                Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = .2.sp)
                            }
                        }
                    }
                }
                if (onDismiss != null) IconButton(onDismiss, Modifier.size(48.dp).testTag("startup-recommendation-close")) {
                    Box(Modifier.size(36.dp).background(colors.onPrimaryContainer.copy(alpha = .06f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, stringResource(R.string.startup_close_suggestion), Modifier.size(20.dp))
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val minimumSideBySideWidth = if (recipe != null) 252.dp else 228.dp
                val stacked = maxWidth < minimumSideBySideWidth || LocalDensity.current.fontScale > 1.3f
                val artworkSize = if (stacked) (maxWidth * .66f).coerceAtMost(206.dp)
                    else (maxWidth * .53f).coerceAtMost(230.dp)
                if (stacked) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        CoverDetails(recipe, Modifier.fillMaxWidth(), { entrance.value }, ingredientPreview)
                        if (recipe != null) CoverArtwork(recipe, artworkSize, { entrance.value }, { pressedDepth })
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = if (recipe != null) Alignment.Top else Alignment.CenterVertically) {
                        CoverDetails(recipe, Modifier.weight(1f), { entrance.value }, ingredientPreview)
                        CoverArtwork(recipe, artworkSize, { entrance.value }, { pressedDepth })
                    }
                }
            }
            CoverIngredientAmounts(previewIngredients, ingredientsExpanded && previewIngredients.isNotEmpty())
            reasons()
            if (onOpen != null || onRecommend != null) {
                HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 8.dp),
                    color = colors.onPrimaryContainer.copy(alpha = .18f))
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (onOpen != null) Button(onOpen, Modifier.weight(1f).heightIn(min = 52.dp).testTag(actionTag),
                        interactionSource = press, shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.tertiary, contentColor = colors.inverseOnSurface)) {
                        Text(action, Modifier.weight(1f, fill = false), fontSize = 15.sp)
                        Spacer(Modifier.width(5.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp))
                    }
                    if (onRecommend != null) BrowseRecommendationButton(onRecommend, canRecommend, recipe != null,
                        quiet = recipe != null)
                    if (favorite != null) Surface(shape = CircleShape, color = Color.Transparent,
                        border = BorderStroke(1.dp, colors.onPrimaryContainer.copy(alpha = .3f))) {
                        favorite()
                    }
                }
            }
        }
    }
}

@Composable
internal fun BrowseResumeCooking(recipe: Recipe, onResume: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onResume, Modifier.fillMaxWidth().testTag("browse-resume-open"), shape = RoundedCornerShape(18.dp),
        color = colors.surface, contentColor = colors.onSurface, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ExpandableRecipeImage(recipe, Modifier.size(52.dp), shape = RoundedCornerShape(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(R.string.browse_continue_cooking), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                Text(recipeTitle(recipe), style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(20.dp), tint = colors.primary)
        }
    }
}

@Composable
private fun CoverDetails(recipe: Recipe?, modifier: Modifier, progress: () -> Float, ingredientPreview: @Composable () -> Unit) {
    val topPadding = if (recipe != null) 5.dp else 8.dp
    Column(modifier.padding(top = topPadding, bottom = 8.dp).graphicsLayer {
        val remaining = 1f - progress()
        alpha = 1f - .24f * remaining
        translationY = 5.dp.toPx() * remaining
    }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(recipe?.let { recipeTitle(it) } ?: stringResource(R.string.browse_ingredients_shortcut_title),
            Modifier.testTag("browse-cover-title").semantics { heading() },
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.SemiBold, fontSize = if (recipe != null) 32.sp else 29.sp,
                lineHeight = if (recipe != null) 34.sp else 30.sp, letterSpacing = (-.55).sp),
            maxLines = if (LocalDensity.current.fontScale > 1.3f) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
        if (recipe != null) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val cuisine = catalogLabel(recipe.cuisine)
                val timeDescription = localRecipeTime(recipe)
                if (cuisine.isNotBlank()) CoverFact(R.drawable.ic_cover_cuisine, cuisine,
                    stringResource(R.string.startup_cuisine, cuisine))
                CoverFact(R.drawable.ic_cover_time, localRecipeTimeValue(recipe) ?: timeDescription, timeDescription)
            }
            ingredientPreview()
        }
    }
}

@Composable
private fun CoverFact(icon: Int, value: String, description: String) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.clearAndSetSemantics { text = AnnotatedString(description) },
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(17.dp), tint = colors.tertiary)
        Text(value, style = MaterialTheme.typography.labelLarge, fontSize = 16.sp, lineHeight = 22.sp,
            color = colors.onPrimaryContainer)
    }
}

@Composable
private fun CoverArtwork(recipe: Recipe?, size: Dp, progress: () -> Float, pressedDepth: () -> Float) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.browse_cover_collage), null, Modifier.fillMaxSize()
            .graphicsLayer {
                val remaining = 1f - progress()
                val pressed = pressedDepth()
                rotationZ = 3f * (remaining - pressed)
                translationX = (3.dp * (pressed - remaining)).toPx()
            })
        if (recipe != null) {
            val photoSize = size * .72f
            Surface(Modifier.size(photoSize).offset(x = 5.dp, y = 6.dp).graphicsLayer {
                val remaining = 1f - progress()
                val pressed = pressedDepth()
                alpha = 1f - .32f * remaining
                translationX = (12.dp * remaining).toPx()
                translationY = (-3.dp * pressed).toPx()
                scaleX = 1f - .05f * remaining + .04f * pressed
                scaleY = scaleX
            }.shadow(8.dp, CircleShape), shape = CircleShape, color = colors.surface) {
                ExpandableRecipeImage(recipe, Modifier.fillMaxSize().padding(3.dp), shape = CircleShape) {
                    val inset = photoSize * -.13f
                    Box(Modifier.align(Alignment.BottomEnd).offset(inset, inset).size(24.dp)
                        .background(colors.surface, CircleShape).testTag("browse-recipe-zoom"),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Search, null, Modifier.size(15.dp), tint = colors.onPrimaryContainer)
                    }
                }
            }
        } else {
            Image(painterResource(R.drawable.ic_startup_chef_hat), null,
                Modifier.size(size * .52f).offset(x = 5.dp, y = 6.dp))
        }
    }
}

@Composable
internal fun BrowseRecommendationButton(onClick: () -> Unit, enabled: Boolean, hasRecommendation: Boolean,
    modifier: Modifier = Modifier, quiet: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val foreground = if (quiet) colors.onPrimaryContainer else colors.primary
    OutlinedButton(onClick, modifier.heightIn(min = if (quiet) 52.dp else 48.dp).testTag("browse-recommend-another"), enabled = enabled,
        shape = if (quiet) CircleShape else RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        border = if (quiet) null else BorderStroke(1.dp, foreground.copy(alpha = if (enabled) .7f else .3f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = foreground, disabledContentColor = foreground.copy(alpha = .55f))) {
        if (quiet) {
            Icon(Icons.Default.Refresh, null, Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(stringResource(if (hasRecommendation) R.string.browse_another_pick else R.string.browse_get_recommendation),
            style = MaterialTheme.typography.labelLarge, fontSize = if (quiet) 15.sp else 14.sp)
    }
}

@Composable
internal fun BrowseIngredientsAction(onClick: () -> Unit, modifier: Modifier) {
    FilledTonalButton(onClick, modifier.heightIn(min = 52.dp).testTag("home-ingredients"),
        shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
        Icon(painterResource(R.drawable.ic_ingredient_carrot), null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.browse_find_by_ingredients), style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BrowseNoRecommendation(onAdjust: () -> Unit, onDismiss: () -> Unit, onRecommend: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().testTag("startup-no-matches"), shape = RoundedCornerShape(24.dp),
        color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .7f))) {
        Column(Modifier.background(Brush.verticalGradient(listOf(colors.surfaceContainerHigh, colors.surface)))
            .padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(Modifier.size(64.dp), shape = RoundedCornerShape(20.dp), color = colors.primaryContainer,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .5f))) {
                    Image(painterResource(R.drawable.ic_startup_chef_hat), null, Modifier.padding(8.dp))
                }
                Text(stringResource(R.string.startup_no_matches_title), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 28.sp))
            }
            Text(stringResource(R.string.startup_no_matches_message), style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onAdjust, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("startup-adjust-preferences"),
                    shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    colors = primaryActionColors()) {
                    Text(stringResource(R.string.startup_adjust_preferences), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(10.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(20.dp))
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (onRecommend != null) BrowseRecommendationButton(onRecommend, enabled = true, hasRecommendation = false)
                    TextButton(onDismiss, Modifier.heightIn(min = 48.dp).testTag("startup-skip")) {
                        Text(stringResource(R.string.startup_skip), color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun recommendationLabel(kind: StartupRecommendationKind): String = if (kind == StartupRecommendationKind.GENERAL)
    stringResource(R.string.browse_cover_today) else appLabel(kind.title)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseRecommendationSheet(
    state: StartupRecommendationState,
    onClose: () -> Unit,
    onRecommend: () -> Unit,
    onOpen: (Recipe) -> Unit,
    onAdjust: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
            .testTag("browse-recommendation-sheet"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.browse_recommendation_title), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                IconButton(onClose, Modifier.testTag("browse-recommendation-sheet-close")) {
                    Icon(Icons.Default.Close, stringResource(R.string.action_close))
                }
            }
            val recipe = state.recipe
            val loading = state.status == StartupRecommendationStatus.LOADING
            when {
                recipe != null && (state.status == StartupRecommendationStatus.READY || loading) -> Box {
                    BrowseCover(label = recommendationLabel(state.kind), recipe = recipe,
                        action = stringResource(R.string.action_view_recipe), actionTag = "browse-recommendation-sheet-open",
                        onOpen = { onOpen(recipe) }, onRecommend = onRecommend, canRecommend = !loading,
                        reasons = { com.group26.aicooking.ui.components.StartupRecommendationReasons(state) })
                    if (loading) {
                        val loadingDescription = stringResource(R.string.browse_recommendation_loading)
                        LinearProgressIndicator(Modifier.align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp, vertical = 4.dp).fillMaxWidth().semantics {
                                stateDescription = loadingDescription
                                liveRegion = LiveRegionMode.Polite
                            })
                    }
                }
                else -> {
                    val message = when (state.status) {
                        StartupRecommendationStatus.NO_ALTERNATIVE -> R.string.browse_no_alternative_recommendation
                        StartupRecommendationStatus.NO_MATCH -> R.string.startup_no_matches_message
                        StartupRecommendationStatus.FAILED -> R.string.browse_recommendation_failed
                        else -> R.string.browse_recommendation_loading
                    }
                    Text(stringResource(message), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyLarge)
                    when (state.status) {
                        StartupRecommendationStatus.NO_MATCH, StartupRecommendationStatus.NO_ALTERNATIVE ->
                            TextButton(onAdjust) { Text(stringResource(R.string.startup_adjust_preferences)) }
                        StartupRecommendationStatus.FAILED -> BrowseRecommendationButton(onRecommend, true, recipe != null)
                        else -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
