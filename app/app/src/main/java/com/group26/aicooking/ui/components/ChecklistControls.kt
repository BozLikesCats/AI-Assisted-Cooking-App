package com.group26.aicooking.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

@Composable
internal fun ChecklistProgress(label: String, completed: Int, total: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val progress by animateFloatAsState(if (total == 0) 0f else completed.toFloat() / total, label = "Checklist progress")
    Surface(shape = MaterialTheme.shapes.medium, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, modifier, style = MaterialTheme.typography.labelLarge)
            LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(5.dp),
                color = colors.primary, trackColor = colors.outlineVariant)
        }
    }
}

/** The surrounding row owns the toggle and its accessibility action. */
@Composable
internal fun ChecklistCheckbox(checked: Boolean, enabled: Boolean) {
    val settled by animateFloatAsState(if (checked) 1f else .9f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "Checklist tick")
    Checkbox(checked, onCheckedChange = null, enabled = enabled,
        modifier = Modifier.graphicsLayer {
            scaleX = settled
            scaleY = settled
        })
}
