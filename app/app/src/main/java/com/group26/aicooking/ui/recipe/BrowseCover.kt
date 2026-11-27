package com.group26.aicooking.ui.recipe

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.group26.aicooking.ui.components.recipeTitle
import com.group26.aicooking.ui.startup.StartupRecommendationKind
import com.group26.aicooking.ui.startup.StartupRecommendationState
import com.group26.aicooking.ui.startup.StartupRecommendationStatus

private val CoverLabel = GenericShape { size, _ ->
    val cut = size.height * .22f
    moveTo(0f, 0f)
    lineTo(size.width - cut, 0f)
    lineTo(size.width, size.height / 2)
    lineTo(size.width - cut, size.height)
    lineTo(0f, size.height)
    close()
}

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
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val layers by animateFloatAsState(if (pressed) 1f else 0f, label = "Cover depth")
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Column(Modifier.padding(start = 16.dp, top = 10.dp, end = 12.dp, bottom = 12.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val artworkSize = (maxWidth * .5f).coerceAtMost(230.dp)
                if (LocalDensity.current.fontScale > 1.3f || artworkSize < 108.dp) {
                    Column(Modifier.fillMaxWidth()) {
                        CoverDetails(label, recipe, Modifier.fillMaxWidth())
                        if (recipe != null) CoverArtwork(recipe, artworkSize.coerceAtLeast(92.dp), layers,
                            Modifier.align(Alignment.CenterHorizontally))
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        CoverDetails(label, recipe, Modifier.weight(1f))
                        CoverArtwork(recipe, artworkSize, layers)
                    }
                }
            }
            reasons()
            if (onOpen != null || onRecommend != null) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (onOpen != null) Button(onOpen, Modifier.heightIn(min = 48.dp).testTag(actionTag),
                        interactionSource = press, shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
                        Text(action, Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                    }
                    if (onRecommend != null) BrowseRecommendationButton(onRecommend, canRecommend, recipe != null)
                    if (favorite != null) Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface) { favorite() }
                    if (onDismiss != null) IconButton(onDismiss, Modifier.size(48.dp).testTag("startup-recommendation-close")) {
                        Icon(Icons.Default.Close, stringResource(R.string.startup_close_suggestion), tint = MaterialTheme.colorScheme.onPrimaryContainer)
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
private fun CoverDetails(label: String, recipe: Recipe?, modifier: Modifier) {
    Column(modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = CoverLabel, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
            Text(label, Modifier.padding(start = 9.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
        Text(recipe?.let { recipeTitle(it) } ?: stringResource(R.string.browse_ingredients_shortcut_title),
            Modifier.testTag("browse-cover-title").semantics { heading() },
            style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 27.sp, lineHeight = 29.sp),
            maxLines = if (LocalDensity.current.fontScale > 1.3f) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
        if (recipe != null) {
            AnimatedContent(recipe, transitionSpec = {
                (fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 6 }) togetherWith fadeOut(tween(100))
            }, label = "Cover recipe facts") { displayedRecipe ->
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    val cuisine = catalogLabel(displayedRecipe.cuisine)
                    if (cuisine.isNotBlank()) CoverFact(R.drawable.ic_cover_cuisine, cuisine,
                        stringResource(R.string.startup_cuisine, cuisine), MaterialTheme.colorScheme.primary)
                    CoverFact(R.drawable.ic_cover_time,
                        localRecipeTimeValue(displayedRecipe) ?: localRecipeTime(displayedRecipe),
                        localRecipeTime(displayedRecipe), MaterialTheme.colorScheme.tertiary)
                }
            }
        }
    }
}

@Composable
private fun CoverFact(icon: Int, value: String, description: String, accent: Color) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth().clearAndSetSemantics { text = AnnotatedString(description) },
        shape = RoundedCornerShape(topStart = 5.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 14.dp),
        color = colors.surface, contentColor = colors.onPrimaryContainer,
        border = BorderStroke(1.dp, colors.surface), shadowElevation = 2.dp) {
        Row(Modifier.background(Brush.horizontalGradient(listOf(colors.surface, colors.surfaceContainerLow)))
            .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(25.dp).background(accent.copy(alpha = .1f), CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), null, Modifier.size(16.dp), tint = accent)
            }
            Text(value, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun CoverArtwork(recipe: Recipe?, size: Dp, layers: Float, modifier: Modifier = Modifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.browse_cover_collage), null, Modifier.fillMaxSize()
            .graphicsLayer { rotationZ = -3f * layers; translationX = 3.dp.toPx() * layers })
        if (recipe != null) {
            Box(Modifier.size(size * .68f).offset(x = 5.dp, y = 6.dp)
                .graphicsLayer { scaleX = 1f + .04f * layers; scaleY = scaleX; translationY = -3.dp.toPx() * layers }) {
                Surface(Modifier.matchParentSize().shadow(8.dp, CircleShape), shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
                    ExpandableRecipeImage(recipe, Modifier.fillMaxSize().padding(3.dp), shape = CircleShape)
                }
                Surface(Modifier.align(Alignment.BottomEnd).offset((-2).dp, (-2).dp).size(24.dp),
                    shape = CircleShape, color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                    Icon(Icons.Default.Search, null, Modifier.padding(4.dp))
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
    modifier: Modifier = Modifier) {
    val foreground = MaterialTheme.colorScheme.primary
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp).testTag("browse-recommend-another"), enabled = enabled,
        shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        border = BorderStroke(1.dp, foreground.copy(alpha = if (enabled) .7f else .3f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = foreground, disabledContentColor = foreground.copy(alpha = .55f))) {
        Text(stringResource(if (hasRecommendation) R.string.browse_another_pick else R.string.browse_get_recommendation))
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
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)) {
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
            when {
                state.status == StartupRecommendationStatus.READY && recipe != null -> BrowseCover(
                    label = recommendationLabel(state.kind), recipe = recipe, action = stringResource(R.string.action_view_recipe),
                    actionTag = "browse-recommendation-sheet-open", onOpen = { onOpen(recipe) },
                    onRecommend = onRecommend,
                    reasons = { com.group26.aicooking.ui.components.StartupRecommendationReasons(state) },
                )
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
