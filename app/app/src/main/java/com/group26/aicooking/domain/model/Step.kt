package com.group26.aicooking.domain.model

data class Step(
    val id: String,
    val instruction: String,
    val explanation: String = "",
    val timerSeconds: Int? = null,
    val startCondition: String? = null,
    val instructionZh: String? = null,
    val startConditionZh: String? = null,
    val heatSetting: String? = null,
    val completionCue: String? = null,
    val aiTip: String? = null,
    val aiTipZh: String? = null,
) {
    // Existing snapshots fingerprint the source fields through Recipe.toString().
    // Display translations are outside that identity.
    override fun toString(): String = buildString {
        append("Step(id=$id, instruction=$instruction, explanation=$explanation, timerSeconds=$timerSeconds, startCondition=$startCondition")
        heatSetting?.let { append(", heatSetting=$it") }
        completionCue?.let { append(", completionCue=$it") }
        append(')')
    }
}
