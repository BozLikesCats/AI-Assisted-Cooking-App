package com.group26.aicooking.ui.startup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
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

@Composable
internal fun CookingLaunch(playAnimation: Boolean, content: @Composable (launching: Boolean) -> Unit) {
    var launching by remember { mutableStateOf(playAnimation) }
    Box(Modifier.fillMaxSize()) {
        // Keep the app composed so its normal loading effects run during the animation.
        Box(if (launching) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier) {
            content(launching)
        }
        if (launching) ChefLaunchAnimation { launching = false }
    }
}

@Composable
private fun ChefLaunchAnimation(onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = 1_600, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = Modifier.fillMaxSize()
            .background(colorResource(R.color.ic_launcher_background))
            .pointerInput(Unit) { detectTapGestures {} }
            .testTag("launch-animation"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.safeDrawingPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                Modifier.size(148.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painterResource(R.drawable.ic_startup_chef_hat), contentDescription = null,
                    modifier = Modifier.size(108.dp).graphicsLayer {
                        val remaining = 1f - progress.value
                        translationX = -92.dp.toPx() * remaining
                        translationY = 42.dp.toPx() * remaining
                        rotationZ = -52f * remaining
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
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Cursive, fontSize = 24.sp, lineHeight = 28.sp),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
