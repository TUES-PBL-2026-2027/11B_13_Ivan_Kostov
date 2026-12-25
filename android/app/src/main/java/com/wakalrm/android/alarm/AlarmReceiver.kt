package com.wakalrm.android.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wakalrm.android.MainActivity

/**
 * Triggered by Android {@link android.app.AlarmManager} when a scheduled local alarm fires.
 * Starts {@link AlarmForegroundService} (holding the WebSocket + {@code USAGE_ALARM} MediaPlayer)
 * and brings the full-screen Ringing & Puzzle UI to the front.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getStringExtra(AlarmNotifications.EXTRA_ALARM_ID) ?: return
        val instanceId = intent.getStringExtra(AlarmNotifications.EXTRA_INSTANCE_ID)
        val label = intent.getStringExtra(AlarmNotifications.EXTRA_ALARM_LABEL) ?: "Wake Up"

        AlarmForegroundService.startForAlarm(
            context = context,
            alarmId = alarmId,
            instanceId = instanceId,
            label = label
        )

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(AlarmNotifications.EXTRA_ALARM_ID, alarmId)
            if (instanceId != null) {
                putExtra(AlarmNotifications.EXTRA_INSTANCE_ID, instanceId)
            }
            putExtra(AlarmNotifications.EXTRA_ALARM_LABEL, label)
        }
        runCatching { context.startActivity(launchIntent) }
    }
}
