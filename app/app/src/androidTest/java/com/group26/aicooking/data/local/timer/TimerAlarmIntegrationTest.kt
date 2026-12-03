package com.group26.aicooking.data.local.timer

import android.app.AlarmManager
import android.app.NotificationManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.domain.model.Timer
import com.group26.aicooking.domain.model.TimerStatus
import com.group26.aicooking.domain.usecase.TimerAlarmResult
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimerAlarmIntegrationTest {
    @Test fun scheduledTimerPostsAudibleNotification() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val alarms = context.getSystemService(AlarmManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        assumeTrue(alarms.canScheduleExactAlarms() && notifications.areNotificationsEnabled())
        val scheduler = AndroidTimerAlarmScheduler(context)
        val timer = Timer(UUID.randomUUID().toString(), "session", "recipe", "step", 2, 2, TimerStatus.RUNNING)
        try {
            assertEquals(TimerAlarmResult.SCHEDULED, scheduler.schedule(timer))
            val sound = checkNotNull(notifications.getNotificationChannel(AndroidTimerAlarmScheduler.CHANNEL_ID).sound)
            context.contentResolver.openInputStream(sound).use { input ->
                assertTrue(input != null && input.read() >= 0)
            }
            val deadline = SystemClock.elapsedRealtime() + 10_000L
            while (SystemClock.elapsedRealtime() < deadline && !hasNotification(notifications, timer.timerId)) Thread.sleep(100)
            assertTrue(hasNotification(notifications, timer.timerId))
        } finally {
            scheduler.cancel()
            notifications.cancel(TimerAlarmReceiver.NOTIFICATION_ID)
        }
    }

    @Test fun cancelledTimerDoesNotNotify() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val alarms = context.getSystemService(AlarmManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        assumeTrue(alarms.canScheduleExactAlarms() && notifications.areNotificationsEnabled())
        val scheduler = AndroidTimerAlarmScheduler(context)
        val timer = Timer(UUID.randomUUID().toString(), "session", "recipe", "step", 2, 2, TimerStatus.RUNNING)
        try {
            assertEquals(TimerAlarmResult.SCHEDULED, scheduler.schedule(timer))
            scheduler.cancel()
            Thread.sleep(3000)
            assertTrue(!hasNotification(notifications, timer.timerId))
        } finally {
            scheduler.cancel()
            notifications.cancel(TimerAlarmReceiver.NOTIFICATION_ID)
        }
    }

    @Test fun consecutiveShortTimersEachNotify() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val alarms = context.getSystemService(AlarmManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        assumeTrue(alarms.canScheduleExactAlarms() && notifications.areNotificationsEnabled())
        val scheduler = AndroidTimerAlarmScheduler(context)
        val first = Timer(UUID.randomUUID().toString(), "session", "recipe", "step", 2, 2, TimerStatus.RUNNING)
        val second = first.copy(timerId = UUID.randomUUID().toString())
        try {
            assertEquals(TimerAlarmResult.SCHEDULED, scheduler.schedule(first))
            assertTrue(awaitNotification(notifications, first.timerId))
            assertEquals(TimerAlarmResult.SCHEDULED, scheduler.schedule(second))
            assertTrue(awaitNotification(notifications, second.timerId))
            assertEquals(1, notifications.activeNotifications.count {
                it.notification.channelId == AndroidTimerAlarmScheduler.CHANNEL_ID
            })
        } finally {
            scheduler.cancel()
            notifications.cancel(TimerAlarmReceiver.NOTIFICATION_ID)
        }
    }

    private fun hasNotification(notifications: NotificationManager, timerId: String): Boolean =
        notifications.activeNotifications.any { it.id == TimerAlarmReceiver.NOTIFICATION_ID &&
            it.notification.extras.getString(TimerAlarmReceiver.TIMER_ID) == timerId }

    private fun awaitNotification(notifications: NotificationManager, timerId: String): Boolean {
        val deadline = SystemClock.elapsedRealtime() + 8_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (hasNotification(notifications, timerId)) return true
            Thread.sleep(100)
        }
        return false
    }
}
