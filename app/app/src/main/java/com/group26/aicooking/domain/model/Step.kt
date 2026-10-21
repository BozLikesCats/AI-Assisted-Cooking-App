package com.group26.aicooking.domain.model

data class Step(
    val id: String,
    val instruction: String,
    val explanation: String = "",
    val timerSeconds: Int? = null,
    val startCondition: String? = null,
)
