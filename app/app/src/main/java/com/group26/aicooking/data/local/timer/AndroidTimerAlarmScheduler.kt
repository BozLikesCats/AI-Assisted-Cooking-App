package com.group26.aicooking.data.local.timer

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import com.group26.aicooking.MainActivity
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.Timer
import com.group26.aicooking.domain.usecase.TimerAlarmResult
import com.group26.aicooking.domain.usecase.TimerAlarmScheduler

class AndroidTimerAlarmScheduler(context: Context) : TimerAlarmScheduler {
    private val app = context.applicationContext
    private val alarms = app.getSystemService(AlarmManager::class.java)
    private val notifications = app.getSystemService(NotificationManager::class.java)

    override fun readiness(): TimerAlarmResult {
        if (Build.VERSION.SDK_INT >= 31 && !alarms.canScheduleExactAlarms())
            return TimerAlarmResult.ALARM_PERMISSION_REQUIRED
        createChannel()
        val channel = notifications.getNotificationChannel(CHANNEL_ID)
        if (!notifications.areNotificationsEnabled() ||
            channel?.importance == NotificationManager.IMPORTANCE_NONE || channel?.sound == null ||
            (Build.VERSION.SDK_INT >= 33 &&
                app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED))
            return TimerAlarmResult.NOTIFICATION_PERMISSION_REQUIRED

        return TimerAlarmResult.SCHEDULED
    }

    override fun schedule(timer: Timer): TimerAlarmResult {
        val ready = readiness()
        if (ready != TimerAlarmResult.SCHEDULED) return ready
        notifications.activeNotifications.filter { it.notification.channelId == CHANNEL_ID }
            .forEach { notifications.cancel(it.tag, it.id) }
        val intent = PendingIntent.getBroadcast(app, 0,
            Intent(app, TimerAlarmReceiver::class.java).putExtra(TimerAlarmReceiver.TIMER_ID, timer.timerId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val showAlarm = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val deadline = System.currentTimeMillis() + timer.remainingSeconds * 1000L
        return try {
            alarms.setAlarmClock(AlarmManager.AlarmClockInfo(deadline, showAlarm), intent)
            TimerAlarmResult.SCHEDULED
        } catch (_: SecurityException) {
            TimerAlarmResult.ALARM_PERMISSION_REQUIRED
        }
    }

    override fun cancel() {
        val intent = PendingIntent.getBroadcast(app, 0, Intent(app, TimerAlarmReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        alarms.cancel(intent)
        intent.cancel()
    }

    override fun wasDelivered(timerId: String) = TimerAlarmDelivery.lastTimerId == timerId

    private fun createChannel() {
        if (notifications.getNotificationChannel(CHANNEL_ID) != null) return
        val sound = Uri.parse("android.resource://${app.packageName}/raw/timer_alert")
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL_ID, app.getString(R.string.timer_notification_channel),
            NotificationManager.IMPORTANCE_HIGH).apply { setSound(sound, attributes) })
    }

    companion object {
        const val CHANNEL_ID = "cooking_timer_alert_v1"
    }
}
