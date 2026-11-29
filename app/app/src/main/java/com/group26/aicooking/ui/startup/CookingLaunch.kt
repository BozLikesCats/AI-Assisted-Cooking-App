package com.group26.aicooking.ui.startup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.R
import kotlin.math.abs

private const val START_PAUSE_MILLIS = 200
private const val HAT_DURATION_MILLIS = 1_800
private const val BEFORE_HIGHLIGHT_PAUSE_MILLIS = 200
private const val HIGHLIGHT_DURATION_MILLIS = 1_100
private const val END_PAUSE_MILLIS = 500

@Composable
internal fun CookingLaunch(playAnimation: Boolean, content: @Composable (launching: Boolean) -> Unit) {
    var launching by rememberSaveable { mutableStateOf(playAnimation) }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { launching }) {
        // Keep the app composed so its normal loading effects run during the animation.
        Box(if (launching) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier) {
            content(launching)
        }
        if (launching) {
            BackHandler { }
            ChefLaunchAnimation { launching = false }
        }
    }
}

@Composable
private fun ChefLaunchAnimation(onFinished: () -> Unit) {
    val elapsedMillis = remember { Animatable(0f) }
    val focus = remember { FocusRequester() }
    val highlightStartMillis = START_PAUSE_MILLIS + HAT_DURATION_MILLIS + BEFORE_HIGHLIGHT_PAUSE_MILLIS
    val durationMillis = highlightStartMillis + HIGHLIGHT_DURATION_MILLIS + END_PAUSE_MILLIS
    val background = colorResource(R.color.ic_launcher_background)
    LaunchedEffect(Unit) {
        focus.requestFocus()
        elapsedMillis.animateTo(durationMillis.toFloat(), tween(durationMillis = durationMillis, easing = LinearEasing))
        onFinished()
    }

    Box(
        modifier = Modifier.fillMaxSize()
            .background(background)
            .focusRequester(focus).focusable()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            }
            .testTag("launch-animation"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.safeDrawingPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier.size(148.dp).testTag("launch-hat")
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painterResource(R.drawable.ic_startup_chef_hat), contentDescription = null,
                    modifier = Modifier.size(108.dp).graphicsLayer {
                        val elapsed = elapsedMillis.value
                        val progress = (elapsed - START_PAUSE_MILLIS) / HAT_DURATION_MILLIS
                        val remaining = 1f - progress.coerceIn(0f, 1f)
                        val highlightProgress = ((elapsed - highlightStartMillis) / HIGHLIGHT_DURATION_MILLIS).coerceIn(0f, 1f)
                        // Two even left-right cycles, starting and ending at the center.
                        val phase = (highlightProgress * 2f + 0.25f) % 1f
                        val sway = 1f - 4f * abs(phase - 0.5f)
                        translationX = -92.dp.toPx() * remaining + 1.5.dp.toPx() * sway
                        translationY = 42.dp.toPx() * remaining
                        rotationZ = -52f * remaining + 2.5f * sway
                        scaleX = 1f - 0.22f * remaining
                        scaleY = scaleX
                        alpha = 1f - 0.6f * remaining
                    },
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.app_name),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.startup_tagline),
                    modifier = Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithCache {
                            val band = Size(size.width * 0.34f, size.height)
                            val transparent = background.copy(alpha = 0f)
                            val highlight = Brush.horizontalGradient(
                                colors = listOf(transparent, background.copy(alpha = 0.33f), transparent),
                                endX = band.width,
                            )
                            onDrawWithContent {
                                drawContent()
                                val progress = (elapsedMillis.value - highlightStartMillis) / HIGHLIGHT_DURATION_MILLIS
                                if (progress > 0f && progress < 1f) {
                                    val left = (size.width + band.width) * progress - band.width
                                    translate(left = left) {
                                        drawRect(highlight, size = band, blendMode = BlendMode.SrcAtop)
                                    }
                                }
                            }
                        },
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Cursive, fontSize = 24.sp, lineHeight = 28.sp),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
