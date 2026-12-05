package com.group26.aicooking.ui.components

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.group26.aicooking.domain.model.Recipe
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun ExpandableRecipeImage(recipe: Recipe, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(20.dp),
    overlay: @Composable BoxScope.() -> Unit = {}) {
    var open by remember(recipe.id) { mutableStateOf(false) }
    val openLabel = stringResource(R.string.detail_view_image, recipeTitle(recipe))
    Box(modifier.clip(shape)
        .clickable(role = Role.Button, onClickLabel = openLabel) { open = true }
        .testTag("recipe-image-button-${recipe.id}")) {
        RecipeImage(recipe, Modifier.matchParentSize())
        overlay()
    }
    if (open) RecipeImageViewer(recipe) { open = false }
}

@Composable
private fun RecipeImageViewer(recipe: Recipe, onClose: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(Size.Zero) }
    var imageSize by remember { mutableStateOf(Size.Zero) }

    fun transform(newScale: Float, newOffset: Offset) {
        scale = newScale.coerceIn(1f, 5f)
        val fitted = if (imageSize.width > 0 && imageSize.height > 0) {
            imageSize * min(viewport.width / imageSize.width, viewport.height / imageSize.height)
        } else viewport
        val maxX = ((fitted.width * scale - viewport.width) / 2).coerceAtLeast(0f)
        val maxY = ((fitted.height * scale - viewport.height) / 2).coerceAtLeast(0f)
        offset = Offset(newOffset.x.coerceIn(-maxX, maxX), newOffset.y.coerceIn(-maxY, maxY))
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().testTag("recipe-image-viewer-${recipe.id}")) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(recipeTitle(recipe), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    IconButton(onClose, Modifier.size(48.dp).testTag("recipe-image-close")) {
                        Icon(Icons.Default.Close, stringResource(R.string.detail_close_image))
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()
                    .onSizeChanged { viewport = Size(it.width.toFloat(), it.height.toFloat()); transform(scale, offset) }
                    .testTag("recipe-image-viewport")
                    .semantics { stateDescription = "${(scale * 100).roundToInt()}%" }
                    .pointerInput(Unit) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val next = (scale * zoom).coerceIn(1f, 5f)
                            val anchor = centroid - Offset(viewport.width / 2, viewport.height / 2)
                            transform(next, (offset - anchor) * (next / scale) + anchor + pan)
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { position ->
                            val next = if (scale > 1f) 1f else 2f
                            val anchor = position - Offset(viewport.width / 2, viewport.height / 2)
                            transform(next, (offset - anchor) * (next / scale) + anchor)
                        })
                    }) {
                    RecipeImage(recipe, Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale; scaleY = scale
                        translationX = offset.x; translationY = offset.y
                    }, contentScale = ContentScale.Fit, onImageSize = { imageSize = it; transform(scale, offset) })
                }
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    val zoomOutDescription = stringResource(R.string.detail_zoom_out)
                    IconButton({ transform(scale / 1.5f, offset / 1.5f) }, enabled = scale > 1f,
                        modifier = Modifier.size(48.dp).testTag("recipe-image-zoom-out")
                            .semantics { contentDescription = zoomOutDescription }) {
                        Text("−", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge)
                    }
                    Text("${(scale * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                    IconButton({ transform(scale * 1.5f, offset * 1.5f) }, enabled = scale < 5f,
                        modifier = Modifier.size(48.dp).testTag("recipe-image-zoom-in")) {
                        Icon(Icons.Default.Add, stringResource(R.string.detail_zoom_in))
                    }
                    TextButton({ transform(1f, Offset.Zero) }, Modifier.testTag("recipe-image-fit")) { Text(stringResource(R.string.detail_fit_image)) }
                }
            }
        }
    }
}
