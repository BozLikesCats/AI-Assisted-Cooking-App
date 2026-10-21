package com.group26.aicooking.domain.usecase

import android.os.SystemClock
import com.group26.aicooking.domain.model.Timer
import com.group26.aicooking.domain.model.TimerStatus
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface TimerStartResult {
    data class Started(val timer: Timer) : TimerStartResult
    data class AlreadyRunning(val timer: Timer) : TimerStartResult
    data object ScopeInactive : TimerStartResult
}

/** Uses the caller's scope for countdowns and callbacks; does not schedule background alarms. */
class TimerManager(
    private val scope: CoroutineScope,
    private val nowMillis: () -> Long = SystemClock::elapsedRealtime,
) {
    private val lock = Any()
    private val mutableState = MutableStateFlow<Timer?>(null)
    val state = mutableState.asStateFlow()

    private var activeTimer: ActiveTimer? = null

    fun start(
        sessionId: String,
        recipeId: String,
        stepId: String,
        durationSeconds: Int,
        onFinished: suspend (Timer) -> Unit,
    ): TimerStartResult {
        require(sessionId.isNotBlank()) { "Session ID must not be blank." }
        require(recipeId.isNotBlank()) { "Recipe ID must not be blank." }
        require(stepId.isNotBlank()) { "Step ID must not be blank." }
        require(durationSeconds > 0) { "Duration must be positive." }

        val timer: Timer
        val job: Job
        synchronized(lock) {
            if (!scope.isActive) return TimerStartResult.ScopeInactive
            mutableState.value?.takeIf { it.status == TimerStatus.RUNNING }?.let {
                return TimerStartResult.AlreadyRunning(it)
            }

            val deadlineMillis = Math.addExact(nowMillis(), durationSeconds.toLong() * 1000L)
            timer = Timer(
                timerId = UUID.randomUUID().toString(),
                sessionId = sessionId,
                recipeId = recipeId,
                stepId = stepId,
                durationSeconds = durationSeconds,
                remainingSeconds = durationSeconds,
                status = TimerStatus.RUNNING,
            )
            // Install the timer before its coroutine can run.
            job = scope.launch(start = CoroutineStart.LAZY) {
                countDown(timer.timerId, onFinished)
            }
            val active = ActiveTimer(timer.timerId, deadlineMillis, job)
            activeTimer = active
            mutableState.value = timer
            job.invokeOnCompletion { handleJobCompletion(active) }
        }
        job.start()
        return TimerStartResult.Started(timer)
    }

    fun cancel(timerId: String): Boolean {
        val job: Job
        synchronized(lock) {
            val active = activeTimer ?: return false
            val timer = mutableState.value ?: return false
            if (active.timerId != timerId || timer.status != TimerStatus.RUNNING) return false

            job = active.job
            activeTimer = null
            mutableState.value = timer.copy(
                remainingSeconds = remainingSeconds(active.deadlineMillis),
                status = TimerStatus.CANCELLED,
            )
        }
        job.cancel()
        return true
    }

    private suspend fun countDown(timerId: String, onFinished: suspend (Timer) -> Unit) {
        while (true) {
            currentCoroutineContext().ensureActive()
            val remainingMillis: Long
            val snapshot: Timer
            synchronized(lock) {
                val active = activeTimer ?: return
                val timer = mutableState.value ?: return
                if (active.timerId != timerId || timer.status != TimerStatus.RUNNING) return

                remainingMillis = (active.deadlineMillis - nowMillis()).coerceAtLeast(0L)
                val finished = remainingMillis == 0L
                snapshot = timer.copy(
                    remainingSeconds = ((remainingMillis + 999L) / 1000L).toInt(),
                    status = if (finished) TimerStatus.FINISHED else TimerStatus.RUNNING,
                )
                if (finished) activeTimer = null
                mutableState.value = snapshot
            }

            if (snapshot.status == TimerStatus.FINISHED) {
                onFinished(snapshot)
                return
            }
            delay(minOf(1000L, remainingMillis))
        }
    }

    private fun handleJobCompletion(active: ActiveTimer) {
        synchronized(lock) {
            if (activeTimer !== active) return
            val timer = mutableState.value ?: return
            activeTimer = null
            mutableState.value = timer.copy(
                remainingSeconds = remainingSeconds(active.deadlineMillis),
                status = TimerStatus.CANCELLED,
            )
        }
    }

    private fun remainingSeconds(deadlineMillis: Long): Int =
        (((deadlineMillis - nowMillis()).coerceAtLeast(0L) + 999L) / 1000L).toInt()

    private data class ActiveTimer(val timerId: String, val deadlineMillis: Long, val job: Job)
}
