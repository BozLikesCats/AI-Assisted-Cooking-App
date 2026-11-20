package com.group26.aicooking.domain.model

enum class TimerStatus { RUNNING, PAUSED, FINISHED, CANCELLED }

data class Timer(
    val timerId: String,
    val sessionId: String,
    val recipeId: String,
    val stepId: String,
    val durationSeconds: Int,
    val remainingSeconds: Int,
    val status: TimerStatus,
)
