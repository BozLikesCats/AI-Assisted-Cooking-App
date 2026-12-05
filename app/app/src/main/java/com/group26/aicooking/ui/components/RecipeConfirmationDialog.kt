package com.group26.aicooking.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.group26.aicooking.R

@Composable
internal fun RecipeConfirmationDialog(
    title: String, icon: Painter, confirmLabel: String, accent: Color, tag: String,
    onConfirm: () -> Unit, onDismiss: () -> Unit,
    titleStyle: TextStyle = MaterialTheme.typography.headlineMedium.copy(
        fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold,
    ),
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val appearance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appearance.animateTo(1f, tween(160)) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(Modifier.widthIn(max = 394.dp).fillMaxWidth().testTag("$tag-dialog").graphicsLayer {
            alpha = .75f + .25f * appearance.value
            scaleX = .98f + .02f * appearance.value
            scaleY = scaleX
        }, shape = RoundedCornerShape(24.dp), color = colors.surfaceContainer, contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.outlineVariant), shadowElevation = 6.dp) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(icon, null, Modifier.size(18.dp), tint = accent)
                    Text(title, Modifier.weight(1f).semantics { heading() }, style = titleStyle)
                }
                Spacer(Modifier.height(16.dp))
                content()
                Spacer(Modifier.height(22.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val shape = RoundedCornerShape(13.dp)
                    val padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    OutlinedButton(onDismiss, Modifier.weight(1f).heightIn(min = 48.dp).testTag("$tag-cancel"),
                        shape = shape, contentPadding = padding, border = BorderStroke(1.dp, colors.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surfaceContainerHigh,
                            contentColor = colors.onTertiaryContainer)) {
                        Text(stringResource(R.string.action_cancel), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    }
                    Button(onConfirm, Modifier.weight(1f).heightIn(min = 48.dp).testTag("$tag-confirm"),
                        shape = shape, contentPadding = padding,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = colors.surface)) {
                        Text(confirmLabel, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
