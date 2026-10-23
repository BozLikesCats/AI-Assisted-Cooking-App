package com.group26.aicooking.domain.usecase

import com.group26.aicooking.domain.model.Timer
import com.group26.aicooking.domain.model.TimerStatus
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimerManagerTest {
    @Test
    fun `refresh catches up without moving the deadline or delivering completion twice`() = runTest {
        var elapsed = 0L
        var completed = 0
        val manager = TimerManager(backgroundScope) { elapsed }
        val timer = (manager.start("s", "r", "step", 5) { completed++ } as TimerStartResult.Started).timer
        runCurrent()
        elapsed = 2500
        manager.refresh(); runCurrent()
        assertEquals(3, manager.state.value!!.remainingSeconds)
        assertEquals(timer.timerId, manager.state.value!!.timerId)
        elapsed = 8000
        manager.refresh(); runCurrent()
        manager.refresh(); runCurrent()
        assertEquals(TimerStatus.FINISHED, manager.state.value!!.status)
        assertEquals(1, completed)
    }

    @Test
    fun `start exposes the timer identity and initial remaining time`() = runTest {
        val manager = TimerManager(backgroundScope) { testScheduler.currentTime }
        assertNull(manager.state.value)

        val result = manager.start("session-1", "recipe-1", "step-2", 5) {}
        assertTrue(result is TimerStartResult.Started)
        val timer = (result as TimerStartResult.Started).timer

        assertEquals(timer, manager.state.value)
        assertTrue(timer.timerId.isNotBlank())
        assertEquals("session-1", timer.sessionId)
        assertEquals("recipe-1", timer.recipeId)
        assertEquals("step-2", timer.stepId)
        assertEquals(5, timer.durationSeconds)
        assertEquals(5, timer.remainingSeconds)
        assertEquals(TimerStatus.RUNNING, timer.status)
    }

    @Test
    fun `completion fires once at the deadline with a finished snapshot`() = runTest {
        val manager = TimerManager(backgroundScope) { testScheduler.currentTime }
        val completed = mutableListOf<Timer>()
        manager.start("session", "recipe", "step", 3) {
            assertEquals(TimerStatus.FINISHED, manager.state.value!!.status)
            completed += it
        }
        runCurrent()

        advanceTimeBy(2000)
        runCurrent()
        assertEquals(1, manager.state.value!!.remainingSeconds)
        assertTrue(completed.isEmpty())

        advanceTimeBy(999)
        runCurrent()
        assertTrue(completed.isEmpty())

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(manager.state.value), completed)
        assertEquals(0, completed.single().remainingSeconds)
        assertEquals(3, completed.single().durationSeconds)
        assertEquals(TimerStatus.FINISHED, completed.single().status)

        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(1, completed.size)
        assertFalse(manager.cancel(completed.single().timerId))
    }

    @Test
    fun `a delayed tick catches up using elapsed time and rounds partial seconds up`() = runTest {
        var extraElapsedMillis = 0L
        val manager = TimerManager(backgroundScope) { testScheduler.currentTime + extraElapsedMillis }
        var completions = 0
        manager.start("session", "recipe", "step", 10) { completions++ }
        runCurrent()

        extraElapsedMillis = 8500L
        advanceTimeBy(1000)
        runCurrent()
        assertEquals(1, manager.state.value!!.remainingSeconds)
        assertEquals(0, completions)

        advanceTimeBy(499)
        runCurrent()
        assertEquals(0, completions)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, completions)
        assertEquals(TimerStatus.FINISHED, manager.state.value!!.status)
    }

    @Test
    fun `another start reports the active timer without replacing or restarting it`() = runTest {
        val manager = TimerManager(backgroundScope) { testScheduler.currentTime }
        var originalCompletions = 0
        var rejectedCompletions = 0
        val first = manager.start("session", "recipe", "step-1", 3) { originalCompletions++ }
            as TimerStartResult.Started
        runCurrent()
        advanceTimeBy(1000)
        runCurrent()

        val second = manager.start("other-session", "other-recipe", "step-2", 20) { rejectedCompletions++ }
        assertTrue(second is TimerStartResult.AlreadyRunning)
        assertEquals(first.timer.timerId, (second as TimerStartResult.AlreadyRunning).timer.timerId)
        assertEquals(2, second.timer.remainingSeconds)

        advanceTimeBy(2000)
        runCurrent()
        assertEquals(1, originalCompletions)
        assertEquals(0, rejectedCompletions)
    }

    @Test
    fun `cancel freezes remaining time and never calls completion`() = runTest {
        var extraElapsedMillis = 0L
        val manager = TimerManager(backgroundScope) { testScheduler.currentTime + extraElapsedMillis }
        var completions = 0
        val timer = (manager.start("session", "recipe", "step", 10) { completions++ }
            as TimerStartResult.Started).timer
        runCurrent()
        advanceTimeBy(1500)
        extraElapsedMillis = 3000L

        assertFalse(manager.cancel("unrelated-timer"))
        assertTrue(manager.cancel(timer.timerId))
        assertEquals(TimerStatus.CANCELLED, manager.state.value!!.status)
        assertEquals(6, manager.state.value!!.remainingSeconds)
        assertFalse(manager.cancel(timer.timerId))

        advanceTimeBy(20_000)
        runCurrent()
        assertEquals(0, completions)
        assertEquals(6, manager.state.value!!.remainingSeconds)
    }

    @Test
    fun `a cancelled timer cannot finish or cancel its replacement`() = runTest {
        val manager = TimerManager(backgroundScope) { testScheduler.currentTime }
        val completed = mutableListOf<String>()
        val old = (manager.start("session", "recipe", "step-1", 1) { completed += it.timerId }
            as TimerStartResult.Started).timer
        assertTrue(manager.cancel(old.timerId))

        val replacement = (manager.start("session", "recipe", "step-2", 2) { completed += it.timerId }
            as TimerStartResult.Started).timer
        assertNotEquals(old.timerId, replacement.timerId)
        assertFalse(manager.cancel(old.timerId))
        runCurrent()
        advanceTimeBy(1000)
        runCurrent()
        assertEquals(replacement.timerId, manager.state.value!!.timerId)
        assertEquals(TimerStatus.RUNNING, manager.state.value!!.status)
        assertTrue(completed.isEmpty())

        advanceTimeBy(1000)
        runCurrent()
        assertEquals(listOf(replacement.timerId), completed)
    }

    @Test
    fun `completion can suspend and start another timer without corrupting its state`() = runTest {
        val manager = TimerManager(backgroundScope) { testScheduler.currentTime }
        val completed = mutableListOf<Timer>()
        var firstCallbackReturned = false
        manager.start("session", "recipe", "step-1", 1) { finished ->
            completed += finished
            assertTrue(manager.start("session", "recipe", "step-2", 1) { completed += it }
                is TimerStartResult.Started)
            delay(5000)
            firstCallbackReturned = true
        }
        runCurrent()
        advanceTimeBy(1000)
        runCurrent()
        assertEquals("step-2", manager.state.value!!.stepId)
        assertEquals(TimerStatus.RUNNING, manager.state.value!!.status)

        advanceTimeBy(1000)
        runCurrent()
        assertEquals(listOf("step-1", "step-2"), completed.map { it.stepId })
        assertTrue(completed.all { it.status == TimerStatus.FINISHED && it.remainingSeconds == 0 })
        assertFalse(firstCallbackReturned)

        advanceTimeBy(4000)
        runCurrent()
        assertTrue(firstCallbackReturned)
        assertEquals("step-2", manager.state.value!!.stepId)
        assertEquals(TimerStatus.FINISHED, manager.state.value!!.status)
    }

    @Test
    fun `scope cancellation cancels even a countdown that has not started running`() = runTest {
        val ownerJob = Job(backgroundScope.coroutineContext[Job])
        val ownerScope = CoroutineScope(backgroundScope.coroutineContext + ownerJob)
        val manager = TimerManager(ownerScope) { testScheduler.currentTime }
        var completions = 0
        manager.start("session", "recipe", "step", 1) { completions++ }

        ownerScope.cancel()
        runCurrent()
        assertEquals(TimerStatus.CANCELLED, manager.state.value!!.status)
        advanceTimeBy(2000)
        runCurrent()
        assertEquals(0, completions)
        assertEquals(TimerStartResult.ScopeInactive, manager.start("s", "r", "step", 1) {})
    }

    @Test
    fun `an inactive scope does not accept a timer`() = runTest {
        val ownerJob = Job().apply { cancel() }
        val ownerScope = CoroutineScope(backgroundScope.coroutineContext + ownerJob)
        val manager = TimerManager(ownerScope) { testScheduler.currentTime }

        assertEquals(TimerStartResult.ScopeInactive, manager.start("s", "r", "step", 1) {})
        assertNull(manager.state.value)
    }

    @Test
    fun `invalid inputs leave the manager available for a valid timer`() = runTest {
        val manager = TimerManager(backgroundScope) { testScheduler.currentTime }

        assertThrows(IllegalArgumentException::class.java) { manager.start(" ", "r", "step", 1) {} }
        assertThrows(IllegalArgumentException::class.java) { manager.start("s", " ", "step", 1) {} }
        assertThrows(IllegalArgumentException::class.java) { manager.start("s", "r", " ", 1) {} }
        assertThrows(IllegalArgumentException::class.java) { manager.start("s", "r", "step", 0) {} }
        assertThrows(IllegalArgumentException::class.java) { manager.start("s", "r", "step", -1) {} }
        assertNull(manager.state.value)
        assertTrue(manager.start("s", "r", "step", 1) {} is TimerStartResult.Started)
    }

    @Test
    fun `large durations do not overflow when converted to milliseconds`() = runTest {
        val manager = TimerManager(backgroundScope) { testScheduler.currentTime }
        val result = manager.start("s", "r", "step", Int.MAX_VALUE) {} as TimerStartResult.Started
        runCurrent()

        assertEquals(Int.MAX_VALUE, manager.state.value!!.remainingSeconds)
        assertEquals(TimerStatus.RUNNING, manager.state.value!!.status)
        assertTrue(manager.cancel(result.timer.timerId))
    }

    @Test
    fun `a failing callback does not undo completion or cause redelivery`() = runTest {
        val failures = mutableListOf<Throwable>()
        val ownerScope = CoroutineScope(backgroundScope.coroutineContext +
            SupervisorJob(backgroundScope.coroutineContext[Job]) +
            CoroutineExceptionHandler { _, failure -> failures += failure })
        val manager = TimerManager(ownerScope) { testScheduler.currentTime }
        var attempts = 0
        val failure = IllegalStateException("Notification handler failed")
        manager.start("session", "recipe", "step", 1) {
            attempts++
            throw failure
        }
        runCurrent()
        advanceTimeBy(1000)
        runCurrent()

        assertEquals(TimerStatus.FINISHED, manager.state.value!!.status)
        assertEquals(listOf(failure), failures)
        advanceTimeBy(2000)
        runCurrent()
        assertEquals(1, attempts)
        assertTrue(manager.start("s", "r", "next", 1) {} is TimerStartResult.Started)
        ownerScope.cancel()
    }
}
