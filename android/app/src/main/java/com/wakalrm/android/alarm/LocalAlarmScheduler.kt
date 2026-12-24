package com.wakalrm.android.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.wakalrm.android.MainActivity
import com.wakalrm.android.data.AlarmResponse
import java.time.Instant

/**
 * Schedules local device alarms with {@link AlarmManager#setAlarmClock} so alarms wake
 * the Android device reliably at the scheduled backend occurrence time.
 */
class LocalAlarmScheduler(private val context: Context) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun scheduleAlarm(alarm: AlarmResponse): Boolean {
        val next = alarm.nextInstance ?: return false
        if (!alarm.enabled) {
            cancelAlarm(alarm.id)
            return false
        }

        val triggerAtMillis = runCatching {
            Instant.parse(next.scheduledFor).toEpochMilli()
        }.getOrNull() ?: return false

        if (triggerAtMillis <= System.currentTimeMillis()) {
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            return false
        }

        val receiverIntent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(AlarmNotifications.EXTRA_ALARM_ID, alarm.id)
            putExtra(AlarmNotifications.EXTRA_INSTANCE_ID, next.id)
            putExtra(AlarmNotifications.EXTRA_ALARM_LABEL, alarm.label ?: "Wake Up")
        }
        val operationPendingIntent = PendingIntent.getBroadcast(
            context,
            alarm.id.hashCode(),
            receiverIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = PendingIntent.getActivity(
            context,
            alarm.id.hashCode() + 1,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val clockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent)
        return runCatching {
            alarmManager.setAlarmClock(clockInfo, operationPendingIntent)
            true
        }.getOrDefault(false)
    }

    fun cancelAlarm(alarmId: String) {
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarmId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }
}
