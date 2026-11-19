package com.group26.aicooking.domain.model

data class Step(
    val id: String,
    val instruction: String,
    val explanation: String = "",
    val timerSeconds: Int? = null,
    val startCondition: String? = null,
    val instructionZh: String? = null,
    val startConditionZh: String? = null,
) {
    // Existing snapshots fingerprint the source fields through Recipe.toString().
    // Display translations are outside that identity.
    override fun toString(): String =
        "Step(id=$id, instruction=$instruction, explanation=$explanation, timerSeconds=$timerSeconds, startCondition=$startCondition)"
}
