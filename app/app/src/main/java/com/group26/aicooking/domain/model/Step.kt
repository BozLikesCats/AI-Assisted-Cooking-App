package com.group26.aicooking.domain.model

@kotlinx.serialization.Serializable
data class Step(
    val id: String,
    val instruction: String,
    val explanation: String = "",
    val timerSeconds: Int? = null,
    val startCondition: String? = null,
)
