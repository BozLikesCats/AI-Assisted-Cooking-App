package com.group26.aicooking.ui.cooking

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.group26.aicooking.ui.components.*

@Composable
fun CookingScreen(state: CookingUiState, onEvent: (CookingEvent) -> Unit) {
    ScreenList("cooking-screen") {
        item { DemoBanner() }
        val recipe = state.recipe
        val step = state.step
        if (recipe == null || step == null) item { EmptyState("Choose a recipe first", "Open a recipe and tap Start cooking.") }
        else if (state.completed) {
            item { PageHeading("Nicely done", "Your cooking\nwalkthrough is complete.", recipe.title) }
            item { Notice("You have reached the end of this UI demonstration.") }
            item { PrimaryAction("Restart walkthrough", { onEvent(CookingEvent.Restart) }) }
        } else {
            item { PageHeading("Cooking together", recipe.title) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Step ${state.stepIndex + 1} of ${recipe.steps.size}", Modifier.testTag("step-counter"), style = MaterialTheme.typography.labelLarge)
                    LinearProgressIndicator(progress = { (state.stepIndex + 1f) / recipe.steps.size }, modifier = Modifier.fillMaxWidth())
                }
            }
            item { StepCard(step.instruction) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryAction("Explain step", { onEvent(CookingEvent.Explain) }, Modifier.weight(1f))
                    SecondaryAction("Repeat instruction", { onEvent(CookingEvent.Repeat) }, Modifier.weight(1f))
                }
            }
            if (step.timerSeconds != null) item {
                TimerStatusCard(step.timerSeconds, when (state.timer) {
                    TimerPreview.WAITING -> "Waiting for your confirmation"
                    TimerPreview.ACTIVE -> "Demo active · no countdown is running"
                    TimerPreview.FINISHED -> "Demo complete · step unchanged"
                }) {
                    when (state.timer) {
                        TimerPreview.WAITING -> SecondaryAction("Confirm timer condition", { onEvent(CookingEvent.StartTimer) })
                        TimerPreview.ACTIVE -> SecondaryAction("Preview timer ending", { onEvent(CookingEvent.PreviewTimerEnd) })
                        TimerPreview.FINISHED -> Text("Confirm the step when you are ready to continue.")
                    }
                }
            }
            item {
                PrimaryAction(if (state.isLastStep) "Finish cooking" else "Complete step", { onEvent(CookingEvent.Next) }, Modifier.testTag("complete-step"))
            }
            if (state.stepIndex > 0) item { SecondaryAction("Previous step", { onEvent(CookingEvent.Previous) }) }
            item { Text("A little guidance", style = MaterialTheme.typography.titleLarge) }
            if (state.messages.isEmpty()) item { Notice("AI and speech are not connected yet. Explain and Repeat show preset guidance for the current step.") }
            state.messages.forEachIndexed { index, message -> item(key = "message-$index") {
                ChatBubble(message.text, message.fromUser)
            } }
            item {
                OutlinedTextField(state.question, { onEvent(CookingEvent.Question(it)) }, Modifier.fillMaxWidth().testTag("cooking-question"),
                    label = { Text("Ask about this step") }, minLines = 2, maxLines = 4, shape = MaterialTheme.shapes.medium)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryAction("Use voice", { onEvent(CookingEvent.Voice) }, Modifier.weight(1f))
                    PrimaryAction("Send", { onEvent(CookingEvent.Send) }, Modifier.weight(1f), enabled = state.question.isNotBlank())
                }
            }
            state.notice?.let { item { Notice(it) } }
        }
    }

    state.pending?.let { action ->
        val startingTimer = action == PendingCookingAction.START_TIMER
        val title = when (action) {
            PendingCookingAction.NEXT -> "Have you completed this step?"
            PendingCookingAction.PREVIOUS -> "Return to the previous step?"
            PendingCookingAction.START_TIMER -> "Is the starting condition met?"
            PendingCookingAction.FINISH -> "Have you finished the final step?"
        }
        val description = if (startingTimer) state.step?.startCondition.orEmpty() + " This will only preview the timer state."
            else if (state.timer == TimerPreview.ACTIVE) "Continuing will cancel the active demo timer."
            else "Your step changes only after you confirm."
        ConfirmationDialog(title, description, if (startingTimer) "Yes, preview timer" else "Confirm",
            { onEvent(CookingEvent.Confirm) }, { onEvent(CookingEvent.Dismiss) })
    }
}
