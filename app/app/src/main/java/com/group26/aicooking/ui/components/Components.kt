package com.group26.aicooking.ui.components

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.R
import coil3.compose.AsyncImage
import kotlin.math.cos
import kotlin.math.sin

val LocalActionFooterHeight = staticCompositionLocalOf<MutableIntState?> { null }

/** Keep feedback above persistent actions, including when text size changes. */
@Composable
fun ActionFooter(content: @Composable () -> Unit) {
    val height = LocalActionFooterHeight.current
    DisposableEffect(height) { onDispose { height?.intValue = 0 } }
    Surface(Modifier.fillMaxWidth().onSizeChanged { height?.intValue = it.height }, shadowElevation = 6.dp, content = content)
}

@Composable
fun ScreenList(tag: String, state: LazyListState = rememberLazyListState(), bottomPadding: Dp = 20.dp,
    footer: @Composable () -> Unit = {}, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = modifier.widthIn(max = 760.dp).fillMaxWidth().testTag(tag),
                state = state,
                contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                content = content,
            )
        }
        footer()
    }
}

@Composable
fun AiAssistantButton(description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FloatingActionButton(onClick, modifier.size(56.dp), shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primaryContainer) {
        Image(painterResource(R.drawable.ic_cooking), description, Modifier.fillMaxSize().clip(CircleShape))
    }
}

@Composable
fun TonalToolButton(label: String, onClick: () -> Unit, icon: @Composable () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    FilledTonalButton(onClick, modifier.heightIn(min = 56.dp), enabled = enabled,
        shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .55f),
            contentColor = MaterialTheme.colorScheme.primary,
            disabledContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .25f),
            disabledContentColor = MaterialTheme.colorScheme.primary.copy(alpha = .38f))) {
        icon()
        Spacer(Modifier.width(8.dp))
        Text(label, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun PageHeading(eyebrow: String, title: String, description: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(eyebrow.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(appLabel(title), style = MaterialTheme.typography.headlineLarge)
        description?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun DemoBanner(text: String = "Sample data") {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
        Text(appLabel(text), modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
        Text(appLabel(text), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PrimaryAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    minHeight: androidx.compose.ui.unit.Dp = 48.dp) {
    val colors = MaterialTheme.colorScheme
    Button(onClick, modifier.fillMaxWidth().heightIn(min = minHeight), enabled = enabled, shape = RoundedCornerShape(16.dp),
        colors = primaryActionColors(),
        border = BorderStroke(1.dp, if (enabled) colors.outline else colors.outlineVariant),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)) { Text(label) }
}

@Composable
internal fun primaryActionColors(): ButtonColors {
    val colors = MaterialTheme.colorScheme
    return ButtonDefaults.buttonColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)
}

@Composable
fun SecondaryAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) { Text(label) }
}

@Composable
fun LoadingState(message: String = "Loading sample recipes…") {
    Column(Modifier.fillMaxWidth().padding(32.dp).testTag("loading-state"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(32.dp))
        Text(message)
    }
}

@Composable
fun EmptyState(title: String, message: String) {
    Surface(Modifier.fillMaxWidth().testTag("empty-state"), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(appLabel(title), style = MaterialTheme.typography.titleMedium)
            Text(appLabel(message), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun CollectionScreen(tag: String, title: String, isEmpty: Boolean, emptyIcon: ImageVector,
    emptyTitle: String, emptyMessage: String, footer: @Composable () -> Unit,
    emptyAction: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit = {}) {
    ScreenList(tag, footer = footer) {
        item { CollectionHeading(title) }
        if (isEmpty) item { IllustratedEmptyState(emptyIcon, emptyTitle, emptyMessage, emptyAction) }
        else content()
    }
}

@Composable
internal fun CollectionHeading(title: String) {
    Text(title, Modifier.testTag("collection-heading").semantics { heading() },
        style = MaterialTheme.typography.headlineLarge)
}

@Composable
internal fun IllustratedEmptyState(icon: ImageVector, title: String? = null, message: String? = null,
    action: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("empty-state"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.testTag("empty-state-illustration")) { IllustrationStamp(icon) }
        if (title != null) Text(title, Modifier.testTag("empty-state-title"),
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif), textAlign = TextAlign.Center)
        if (message != null) Text(message, Modifier.testTag("empty-state-message"), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        action()
    }
}

@Composable
internal fun IllustrationStamp(icon: ImageVector) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(66.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(52.dp).graphicsLayer {
            rotationZ = -12f
            translationX = -3.dp.toPx()
        }.background(colors.primary.copy(alpha = .14f), RoundedCornerShape(14.dp)))
        Surface(Modifier.size(52.dp).graphicsLayer { rotationZ = 8f }, shape = RoundedCornerShape(14.dp),
            color = colors.surface, shadowElevation = 3.dp, border = BorderStroke(1.dp, colors.outlineVariant)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(28.dp), tint = colors.primary)
            }
        }
    }
}

@Composable
fun ErrorState(title: String = "Recipes could not be loaded", message: String = "Try again to reload the sample collection.",
    recoveryLabel: String = "Try again", onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("error-state"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        EmptyState(title, message)
        PrimaryAction(recoveryLabel, onRetry)
    }
}

/** Original vector-like artwork drawn in Compose; no downloaded photos or external assets. */
@Composable
fun RecipeArtwork(recipe: Recipe, modifier: Modifier = Modifier) {
    val soup = recipe.id.contains("soup")
    val pasta = recipe.id.contains("pasta")
    val toast = recipe.id.contains("toast")
    val background = if (soup) Color(0xFFF4E4D5) else if (pasta) Color(0xFFE8E5D8) else Color(0xFFE4EDD9)
    val description = stringResource(R.string.detail_recipe_illustration, recipeTitle(recipe))
    Canvas(modifier.clip(RoundedCornerShape(20.dp)).background(background)
        .semantics { contentDescription = description }) {
        val radius = size.minDimension * .37f
        val center = Offset(size.width * .52f, size.height * .52f)
        drawCircle(Color(0x19000000), radius * 1.16f, center + Offset(5f, 9f))
        drawCircle(Color(0xFFFAFAF4), radius * 1.14f, center)
        drawCircle(Color(0xFFDBDED3), radius * 1.03f, center, style = Stroke(radius * .015f))
        drawCircle(if (soup) Color(0xFFD76B45) else if (pasta) Color(0xFFDABC7E) else Color(0xFFD8B77A), radius * .9f, center)
        repeat(9) { index ->
            val angle = index * 2.4
            val distance = radius * (0.22f + (index % 3) * .2f)
            val point = center + Offset(cos(angle).toFloat() * distance, sin(angle).toFloat() * distance)
            drawOval(if (index % 2 == 0) Color(0xFF47744D) else Color(0xFF709058),
                topLeft = point - Offset(radius * .13f, radius * .07f),
                size = androidx.compose.ui.geometry.Size(radius * .28f, radius * .14f))
        }
        if (toast) {
            drawCircle(Color(0xFFFAF7E9), radius * .43f, center)
            drawCircle(Color(0xFFE2AE37), radius * .21f, center)
        } else if (!soup) {
            repeat(4) { index ->
                val point = center + Offset((index - 1.5f) * radius * .3f, radius * .18f)
                drawCircle(if (pasta) Color(0xFF8D7356) else Color(0xFFEEE0B5), radius * .14f, point)
            }
        }
    }
}

@Composable
fun RecipeImage(recipe: Recipe, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop,
    onImageSize: (Size) -> Unit = {}) {
    if (recipe.id.startsWith("demo-")) RecipeArtwork(recipe, modifier)
    else {
        var imageState by remember(recipe.imageUrl) { mutableIntStateOf(R.string.detail_loading_image) }
        val status = stringResource(imageState)
        AsyncImage(model = recipe.imageUrl, contentDescription = recipeTitle(recipe),
        modifier = modifier.clip(RoundedCornerShape(20.dp)).testTag("recipe-image-${recipe.id}")
            .semantics { stateDescription = status }, contentScale = contentScale,
        onSuccess = {
            imageState = R.string.detail_image_loaded
            onImageSize(Size(it.result.image.width.toFloat(), it.result.image.height.toFloat()))
        }, onError = { imageState = R.string.detail_image_load_failed },
        placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
        error = painterResource(R.drawable.ic_cooking), fallback = painterResource(R.drawable.ic_cooking))
    }
}

@Composable
fun RecipeCard(recipe: Recipe, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val title = recipeTitle(recipe)
    val openLabel = stringResource(R.string.browse_open_recipe, title)
    ElevatedCard(onClick, modifier.fillMaxWidth().testTag("recipe-card-${recipe.id}")
        .semantics { onClick(label = openLabel, action = null) },
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ExpandableRecipeImage(recipe, Modifier.fillMaxWidth().height(156.dp))
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("${catalogLabel(recipe.category).uppercase()}  ·  ${localRecipeTime(recipe)}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(title, Modifier.testTag("recipe-card-title-${recipe.id}"), style = MaterialTheme.typography.titleLarge)
                Text(catalogLabel(recipe.cuisine), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun ConfirmationDialog(title: String, description: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss,
        modifier = Modifier.safeDrawingPadding().imePadding(),
        properties = androidx.compose.ui.window.DialogProperties(decorFitsSystemWindows = false),
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(appLabel(title), style = MaterialTheme.typography.headlineSmall)
                Text(description)
            }
        },
        confirmButton = { TextButton(onConfirm) { Text(confirmLabel, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.personal_cancel)) } })
}
