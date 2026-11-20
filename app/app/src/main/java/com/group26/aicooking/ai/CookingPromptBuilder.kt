package com.group26.aicooking.ai

import com.group26.aicooking.domain.model.CookingSessionMemory
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.model.Timer
import com.group26.aicooking.domain.model.TimerStatus
import kotlinx.serialization.json.*

object CookingPromptBuilder {
    fun build(question: String, recipe: Recipe, rawText: String, stepIndex: Int, timer: Timer?,
        memory: CookingSessionMemory, withMemory: Boolean, withActions: Boolean = false): JsonObject {
        val step = recipe.steps[stepIndex]
        return buildJsonObject {
            put("question", question)
            put("title", recipe.title)
            put("rawText", rawText)
            put("currentInstruction", step.instruction)
            put("timerStatus", when (timer?.status) {
                null -> "WAITING"; TimerStatus.RUNNING -> "ACTIVE"
                TimerStatus.PAUSED -> "PAUSED"; TimerStatus.FINISHED -> "FINISHED"; TimerStatus.CANCELLED -> "CANCELLED"
            })
            put("timerIsDemonstration", false)
            put("timerRemainingSeconds", timer?.remainingSeconds?.let(::JsonPrimitive) ?: JsonNull)
            put("startCondition", (step.startCondition ?: if (timer != null) "Started at the user's request." else null)
                ?.let(::JsonPrimitive) ?: JsonNull)
            put("timerSeconds", (timer?.durationSeconds ?: step.timerSeconds)?.let(::JsonPrimitive) ?: JsonNull)
            if (withActions) {
                put("currentStepId", step.id)
                putJsonArray("allowedActions") {
                    when (timer?.status) {
                        TimerStatus.RUNNING -> { add("PAUSE_TIMER"); add("CANCEL_TIMER") }
                        TimerStatus.PAUSED -> { add("RESUME_TIMER"); add("CANCEL_TIMER") }
                        else -> add("START_TIMER")
                    }
                    if (stepIndex > 0) add("PREVIOUS_STEP")
                    add(if (stepIndex == recipe.steps.lastIndex) "FINISH_COOKING" else "NEXT_STEP")
                    add("GO_TO_STEP")
                    add("RESTART_RECIPE")
                    add("END_COOKING")
                }
            }
            putJsonArray("ingredients") { recipe.ingredients.forEach {
                add(buildJsonObject { put("name", it.name); put("amount", it.amount) })
            } }
            putJsonArray("steps") { recipe.steps.forEach {
                add(buildJsonObject { put("id", it.id); put("instruction", it.instruction) })
            } }
            putJsonArray("history") { memory.recentTurns().forEach {
                add(buildJsonObject { put("role", it.role); put("text", it.text) })
            } }
            if (withMemory) {
                put("currentStepNumber", stepIndex + 1)
                putJsonArray("userNotes") { memory.importantNotes().forEach {
                    add(buildJsonObject { put("quote", it.quote); put("stepId", it.stepId) })
                } }
                putJsonArray("earlierUserTurns") { memory.earlierUserTurns().forEach {
                    add(buildJsonObject { put("text", it.text); put("stepId", it.stepId) })
                } }
                putJsonArray("recentActions") { memory.recentActions().forEach {
                    add(buildJsonObject { put("type", it.type); put("stepId", it.stepId) })
                } }
            }
        }
    }
}
