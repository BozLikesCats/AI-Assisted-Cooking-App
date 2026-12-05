package com.group26.aicooking.ui.cooking

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.group26.aicooking.R
import com.group26.aicooking.ui.components.RecipeConfirmationDialog
import kotlinx.coroutines.flow.map

@Composable
internal fun CookingSessionReplacementDialog(
    cooking: CookingViewModel, activePreviewId: String, cancelHint: String,
    onReplace: () -> Unit, onCancel: () -> Unit,
) {
    fun willCancelTimer(state: CookingUiState) = state.previewId == activePreviewId && state.hasActiveTimer
    val cancelsTimer by remember(cooking, activePreviewId) { cooking.state.map(::willCancelTimer) }
        .collectAsStateWithLifecycle(initialValue = willCancelTimer(cooking.state.value))
    val colors = MaterialTheme.colorScheme

    RecipeConfirmationDialog(
        title = stringResource(R.string.review_replace_session_title), icon = painterResource(R.drawable.ic_swap_horizontal),
        confirmLabel = stringResource(R.string.review_replace_start), accent = colors.tertiary, tag = "cooking-replacement",
        onConfirm = onReplace, onDismiss = onCancel,
        titleStyle = MaterialTheme.typography.headlineMedium.copy(
            fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium,
        ),
    ) {
        Text(stringResource(R.string.review_replace_session_intro), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.outlineVariant)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ReplacementConsequence(rememberVectorPainter(Icons.Outlined.Refresh),
                    stringResource(R.string.review_replace_progress))
                if (cancelsTimer) ReplacementConsequence(painterResource(R.drawable.ic_cover_time),
                    stringResource(R.string.review_replace_timer), Modifier.testTag("cooking-replacement-timer"))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(cancelHint, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun ReplacementConsequence(icon: Painter, label: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.tertiary)
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
