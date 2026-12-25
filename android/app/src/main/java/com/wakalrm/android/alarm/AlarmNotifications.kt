package com.wakalrm.android.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.wakalrm.android.MainActivity

object AlarmNotifications {

    const val CHANNEL_ID = "wakalrm_alarm_channel"
    const val NOTIFICATION_ID = 4201
    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_INSTANCE_ID = "extra_instance_id"
    const val EXTRA_ALARM_LABEL = "extra_alarm_label"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "WakAlrm Alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Full-screen wake-up alarm and custom audio nudge notifications"
            enableVibration(true)
            setBypassDnd(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun buildForegroundAlarmNotification(
        context: Context,
        alarmId: String?,
        instanceId: String?,
        label: String,
        subtitle: String = "Alarm active — tap to start solving your wake-up puzzle!"
    ): Notification {
        ensureChannel(context)

        val fullScreenIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (alarmId != null) {
                putExtra(EXTRA_ALARM_ID, alarmId)
            }
            if (instanceId != null) {
                putExtra(EXTRA_INSTANCE_ID, instanceId)
            }
            putExtra(EXTRA_ALARM_LABEL, label)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            (alarmId ?: label).hashCode(),
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("WakAlrm: $label")
            .setContentText(subtitle)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setFullScreenIntent(pendingIntent, true)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun showFullScreenAlarmNotification(
        context: Context,
        alarmId: String,
        instanceId: String?,
        label: String
    ) {
        val notification = buildForegroundAlarmNotification(context, alarmId, instanceId, label)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    fun updateNotificationText(
        context: Context,
        alarmId: String?,
        instanceId: String?,
        label: String,
        subtitle: String
    ) {
        val notification = buildForegroundAlarmNotification(context, alarmId, instanceId, label, subtitle)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    fun cancelAlarmNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIFICATION_ID)
    }
}
