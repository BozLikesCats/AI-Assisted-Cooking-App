package com.group26.aicooking.ui.components

import androidx.compose.ui.res.stringResource
import com.group26.aicooking.R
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
            Text(stringResource(R.string.review_ai_waiting), Modifier.testTag("ai-waiting"))
            SecondaryAction(stringResource(R.string.review_ai_cancel), onCancel)
        }
        state.error?.let {
            Text(appLabel(it), Modifier.testTag("ai-error"))
            state.failedInput?.let { input -> Text(stringResource(R.string.review_ai_previous_question, input)) }
        }
        if (state.canRetry) SecondaryAction(stringResource(R.string.review_ai_retry_once), onRetry, Modifier.testTag("ai-retry"))
    }
}
