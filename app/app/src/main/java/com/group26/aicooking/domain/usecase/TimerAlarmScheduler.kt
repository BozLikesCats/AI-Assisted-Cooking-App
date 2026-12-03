package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.Timer

enum class TimerAlarmResult { SCHEDULED, ALARM_PERMISSION_REQUIRED, NOTIFICATION_PERMISSION_REQUIRED }

interface TimerAlarmScheduler {
    fun readiness(): TimerAlarmResult
    fun schedule(timer: Timer): TimerAlarmResult
    fun cancel()
    fun wasDelivered(timerId: String): Boolean
}

object NoOpTimerAlarmScheduler : TimerAlarmScheduler {
    override fun readiness() = TimerAlarmResult.SCHEDULED
    override fun schedule(timer: Timer) = TimerAlarmResult.SCHEDULED
    override fun cancel() = Unit
    override fun wasDelivered(timerId: String) = false
}
