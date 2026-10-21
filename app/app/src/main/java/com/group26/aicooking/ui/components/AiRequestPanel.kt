package com.group26.aicooking.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.group26.aicooking.ai.AiTaskState

@Composable
fun AiRequestPanel(state: AiTaskState, onCancel: () -> Unit, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.running) {
            Text("Waiting for AI…", Modifier.testTag("ai-waiting"))
            SecondaryAction("Cancel AI request", onCancel)
        }
        state.error?.let {
            Text(it, Modifier.testTag("ai-error"))
            state.failedInput?.let { input -> Text("Previous question: $input") }
        }
        if (state.canRetry) SecondaryAction("Retry this request once", onRetry, Modifier.testTag("ai-retry"))
    }
}
